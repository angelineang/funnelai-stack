package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.PaymentProperties;
import com.clinicbot.domain.ExpertProfile;
import com.clinicbot.domain.ExpertReview;
import com.clinicbot.domain.MarketplaceJob;
import com.clinicbot.domain.MarketplaceMessage;
import com.clinicbot.domain.MarketplacePayment;
import com.clinicbot.domain.PlatformAuditLog;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ExpertProfileRepository;
import com.clinicbot.repository.ExpertReviewRepository;
import com.clinicbot.repository.MarketplaceJobRepository;
import com.clinicbot.repository.MarketplaceMessageRepository;
import com.clinicbot.repository.MarketplacePaymentRepository;
import com.clinicbot.repository.PlatformAuditLogRepository;
import com.clinicbot.repository.PlatformSettingRepository;
import com.stripe.Stripe;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Human Marketplace — real experts only.
 *
 * Experts sign up publicly at /expert, an Antcore superuser approves them,
 * and only APPROVED + email-verified experts are listed to tenants. There is
 * no seed/sample path: an empty marketplace shows an honest empty state.
 *
 * Money: tenant pays deposit + balance through the platform Stripe account
 * (same account as subscriptions). Commission (default 15%, expert side) and
 * deposit percent (default 50%) are admin-configurable and snapshotted onto
 * each job at quote acceptance. Payouts are recorded by admin after an
 * outside bank transfer; no automated payout rail is promised.
 *
 * Privacy: expert email/phone/WhatsApp are revealed to a tenant only after
 * that tenant's deposit is paid (audited). KYC refs and payout accounts are
 * never shown to tenants; payout account is encrypted and masked, with one
 * audited superuser reveal for making the transfer.
 */
@Service
public class MarketplaceService {

    private static final Logger log = LoggerFactory.getLogger(MarketplaceService.class);

    public static final List<String> CATEGORIES = Arrays.asList(
            "ads-marketing", "social-media", "seo", "copywriting", "design", "video-content", "photography", "web-landing", "whatsapp-crm", "it-software", "translation",
            "consulting", "accounting-finance", "legal", "hr-recruitment", "insurance", "retail-ecommerce", "logistics-delivery", "manufacturing", "agriculture",
            "fnb-cook", "catering", "cafe-restaurant", "events-wedding", "travel-hospitality",
            "beauty-wellness", "clinic-health", "fitness", "childcare", "elderly-care", "pet-services",
            "home-cleaning", "repair-maintenance", "construction-renovation", "property-real-estate", "automotive",
            "education-tuition", "training-coaching", "other");

    public static final int DEFAULT_COMMISSION_PERCENT = 15;
    public static final int DEFAULT_DEPOSIT_PERCENT = 50;

    private final ExpertProfileRepository experts;
    private final MarketplaceJobRepository jobs;
    private final MarketplaceMessageRepository messages;
    private final MarketplacePaymentRepository payments;
    private final ExpertReviewRepository reviews;
    private final PlatformSettingRepository settings;
    private final PlatformAuditLogRepository auditLogs;
    private final ModelKeyCrypto crypto;
    private final PaymentProperties paymentProperties;
    private final AppProperties appProperties;
    private final MarketplaceMailer mailer;

    // Optional browser key for Google Places Autocomplete on the Marketplace
    // location filter. Browser keys are public by design; restrict it by HTTP
    // referrer (antcore.ai) + Places API in Google Cloud. Empty = frontend
    // falls back to a typeable datalist of expert locations.
    @org.springframework.beans.factory.annotation.Value("${GOOGLE_MAPS_API_KEY:}")
    private String googleMapsApiKey;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeFileStore fileStore;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    public MarketplaceService(ExpertProfileRepository experts,
                              MarketplaceJobRepository jobs,
                              MarketplaceMessageRepository messages,
                              MarketplacePaymentRepository payments,
                              ExpertReviewRepository reviews,
                              PlatformSettingRepository settings,
                              PlatformAuditLogRepository auditLogs,
                              ModelKeyCrypto crypto,
                              PaymentProperties paymentProperties,
                              AppProperties appProperties,
                              MarketplaceMailer mailer) {
        this.experts = experts;
        this.jobs = jobs;
        this.messages = messages;
        this.payments = payments;
        this.reviews = reviews;
        this.settings = settings;
        this.auditLogs = auditLogs;
        this.crypto = crypto;
        this.paymentProperties = paymentProperties;
        this.appProperties = appProperties;
        this.mailer = mailer;
    }

    // ---------- config (commission / deposit) ----------

    @Transactional
    public Map<String, Object> config() {
        int[] cfg = configPercents();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("commissionPercent", Integer.valueOf(cfg[0]));
        out.put("depositPercent", Integer.valueOf(cfg[1]));
        out.put("categories", CATEGORIES);
        out.put("stripeConfigured", Boolean.valueOf(hasStripeSecret()));
        out.put("mockPayment", Boolean.valueOf(mockEnabled()));
        out.put("emailVerification", Boolean.valueOf(mailer.configured()));
        return out;
    }

    @Transactional
    public Map<String, Object> saveConfig(String actor, Integer commissionPercent, Integer depositPercent) {
        int commission = commissionPercent == null ? configPercents()[0] : commissionPercent.intValue();
        int deposit = depositPercent == null ? configPercents()[1] : depositPercent.intValue();
        if (commission < 0 || commission > 50) {
            throw new IllegalArgumentException("Commission percent must be between 0 and 50.");
        }
        if (deposit < 1 || deposit > 100) {
            throw new IllegalArgumentException("Deposit percent must be between 1 and 100.");
        }
        PlatformSetting row = settingRow();
        row.setMarketplaceConfig("{\"commissionPercent\":" + commission
                + ",\"depositPercent\":" + deposit + "}");
        settings.save(row);
        audit(null, null, actor, "marketplace.config", "config",
                "commission=" + commission + "% deposit=" + deposit + "%");
        return config();
    }

    int[] configPercents() {
        PlatformSetting row = settings.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        String json = row == null ? null : row.getMarketplaceConfig();
        int commission = jsonInt(json, "commissionPercent", DEFAULT_COMMISSION_PERCENT);
        int deposit = jsonInt(json, "depositPercent", DEFAULT_DEPOSIT_PERCENT);
        if (commission < 0 || commission > 50) commission = DEFAULT_COMMISSION_PERCENT;
        if (deposit < 1 || deposit > 100) deposit = DEFAULT_DEPOSIT_PERCENT;
        return new int[]{commission, deposit};
    }

    private PlatformSetting settingRow() {
        PlatformSetting row = settings.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        if (row == null) {
            row = new PlatformSetting();
        }
        return row;
    }

    static int jsonInt(String json, String key, int fallback) {
        if (json == null) return fallback;
        String needle = "\"" + key + "\":";
        int at = json.indexOf(needle);
        if (at < 0) return fallback;
        int start = at + needle.length();
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) {
            end++;
        }
        if (end == start) return fallback;
        try {
            return Integer.parseInt(json.substring(start, end));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    // ---------- expert signup / login / profile ----------

    @Transactional
    public Map<String, Object> signup(Map<String, Object> body) {
        String email = str(body.get("email")).trim().toLowerCase(Locale.ROOT);
        String password = str(body.get("password"));
        if (!email.contains("@") || email.length() < 5) {
            throw new IllegalArgumentException("A valid email is required.");
        }
        if (password.length() < 8) {
            throw new IllegalArgumentException("Password must be at least 8 characters.");
        }
        if (!Boolean.TRUE.equals(body.get("termsAccepted"))) {
            throw new IllegalArgumentException(
                    "Please accept the expert terms: you are an independent service provider, not an Antcore employee.");
        }
        if (experts.findByEmailIgnoreCase(email).isPresent()) {
            throw new IllegalStateException("That email already has an expert account. Sign in instead.");
        }
        ExpertProfile expert = new ExpertProfile();
        expert.setEmail(email);
        expert.setPasswordHash(encoder.encode(password));
        expert.setTermsAcceptedAt(Instant.now());
        applyProfile(expert, body, true);
        expert.setStatus(ExpertProfile.PENDING);

        boolean mailOn = mailer.configured();
        String verifyToken = null;
        if (mailOn) {
            verifyToken = newToken();
            expert.setVerifyTokenHash(sha256(verifyToken));
            expert.setVerifyExpires(Instant.now().plus(48, ChronoUnit.HOURS));
            expert.setEmailVerified(false);
        } else {
            // No mail server: admin approval is the verification gate. Said plainly
            // in the response and shown in the admin queue; never faked as emailed.
            expert.setEmailVerified(true);
        }
        ExpertProfile saved = experts.save(expert);
        audit(null, null, email, "marketplace.expert.signup", "expert:" + saved.getId(),
                "status=PENDING emailVerified=" + saved.isEmailVerified());
        if (mailOn && verifyToken != null) {
            try {
                mailer.send(email, "Verify your Antcore expert account",
                        "Welcome to the Antcore Human Marketplace.\n\n"
                                + "Verify your email (link works for 48 hours):\n"
                                + baseUrl() + "/expert?verify=" + verifyToken + "\n\n"
                                + "After verification, the Antcore team reviews your profile. "
                                + "You are listed to businesses only after approval.");
            } catch (RuntimeException ex) {
                log.warn("expert verify email failed ({})", ex.getClass().getSimpleName());
            }
        }
        Map<String, Object> out = expertSession(saved);
        out.put("emailVerificationSent", Boolean.valueOf(mailOn));
        out.put("message", mailOn
                ? "Account created. Verify your email, then the Antcore team reviews your profile before you are listed."
                : "Account created. The Antcore team reviews your profile before you are listed.");
        return out;
    }

    @Transactional
    public Map<String, Object> verifyEmail(String token) {
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("Verification link is missing.");
        }
        ExpertProfile expert = experts.findByVerifyTokenHash(sha256(token.trim())).orElse(null);
        if (expert == null || expert.getVerifyExpires() == null
                || expert.getVerifyExpires().isBefore(Instant.now())) {
            throw new IllegalArgumentException("That verification link is invalid or expired. Sign in and request a new one.");
        }
        expert.setEmailVerified(true);
        expert.setVerifyTokenHash(null);
        expert.setVerifyExpires(null);
        expert.setUpdatedAt(Instant.now());
        experts.save(expert);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("verified", Boolean.TRUE);
        out.put("status", expert.getStatus());
        out.put("message", "Email verified. Your profile is " + expert.getStatus().toLowerCase(Locale.ROOT) + ".");
        return out;
    }

    @Transactional
    public Map<String, Object> resendVerification(ExpertProfile expert) {
        if (expert.isEmailVerified()) {
            throw new IllegalStateException("Your email is already verified.");
        }
        if (!mailer.configured()) {
            throw new IllegalStateException("Email sending is not set up on this server yet. The Antcore team will verify you during approval.");
        }
        String token = newToken();
        expert.setVerifyTokenHash(sha256(token));
        expert.setVerifyExpires(Instant.now().plus(48, ChronoUnit.HOURS));
        experts.save(expert);
        mailer.send(expert.getEmail(), "Verify your Antcore expert account",
                "Verify your email (link works for 48 hours):\n"
                        + baseUrl() + "/expert?verify=" + token);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sent", Boolean.TRUE);
        return out;
    }

    @Transactional
    public Map<String, Object> expertLogin(String email, String password) {
        ExpertProfile expert = email == null ? null
                : experts.findByEmailIgnoreCase(email.trim()).orElse(null);
        if (expert == null || password == null
                || !encoder.matches(password, expert.getPasswordHash())) {
            throw new PortalForbiddenException("Email or password is wrong.");
        }
        return expertSession(expert);
    }

    private Map<String, Object> expertSession(ExpertProfile expert) {
        String token = newToken();
        expert.setSessionToken(token);
        expert.setSessionSeenAt(Instant.now());
        experts.save(expert);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("token", token);
        out.put("expert", expertSelfView(expert));
        return out;
    }

    @Transactional
    public ExpertProfile requireExpert(String authorization) {
        String token = bearer(authorization);
        ExpertProfile expert = token.isEmpty() ? null
                : experts.findBySessionToken(token).orElse(null);
        if (expert == null) {
            throw new PortalForbiddenException("Sign in to your expert account again.");
        }
        expert.setSessionSeenAt(Instant.now());
        experts.save(expert);
        return expert;
    }

    @Transactional
    public void expertLogout(String authorization) {
        String token = bearer(authorization);
        if (token.isEmpty()) return;
        ExpertProfile expert = experts.findBySessionToken(token).orElse(null);
        if (expert != null) {
            expert.setSessionToken(null);
            experts.save(expert);
        }
    }

    @Transactional
    public Map<String, Object> updateProfile(ExpertProfile expert, Map<String, Object> body) {
        applyProfile(expert, body, false);
        expert.setUpdatedAt(Instant.now());
        // A rejected / info-requested expert who fixes their profile goes back
        // into the approval queue. Approved stays approved (admin sees updates
        // in the audit log); suspended stays suspended until admin reinstates.
        if (ExpertProfile.REJECTED.equals(expert.getStatus())
                || ExpertProfile.INFO_REQUESTED.equals(expert.getStatus())) {
            expert.setStatus(ExpertProfile.PENDING);
        }
        experts.save(expert);
        audit(null, null, expert.getEmail(), "marketplace.expert.profile", "expert:" + expert.getId(),
                "status=" + expert.getStatus());
        return expertSelfView(expert);
    }

    private void applyProfile(ExpertProfile expert, Map<String, Object> body, boolean signup) {
        String name = firstNonBlank(str(body.get("displayName")), expert.getDisplayName());
        if (name.isEmpty()) throw new IllegalArgumentException("Your name is required.");
        expert.setDisplayName(limit(name, 128));

        String headline = firstNonBlank(str(body.get("headline")), expert.getHeadline());
        if (headline.isEmpty()) throw new IllegalArgumentException("A headline is required (e.g. Facebook Ads specialist).");
        expert.setHeadline(limit(headline, 200));

        if (body.containsKey("bio")) expert.setBio(limit(str(body.get("bio")), 4000));

        List<String> categories = cleanList(body.get("categories"));
        if (!categories.isEmpty()) {
            List<String> valid = new ArrayList<String>();
            for (String c : categories) {
                if (CATEGORIES.contains(c) && !valid.contains(c)) valid.add(c);
            }
            if (valid.isEmpty()) throw new IllegalArgumentException("Choose at least one valid category.");
            expert.setCategories(String.join(",", valid));
        } else if (signup) {
            throw new IllegalArgumentException("Choose at least one category.");
        }

        List<String> skills = cleanList(body.get("skills"));
        if (!skills.isEmpty()) expert.setSkills(String.join(",", skills));
        else if (signup) throw new IllegalArgumentException("Add at least one skill.");

        List<String> languages = cleanList(body.get("languages"));
        if (!languages.isEmpty()) expert.setLanguages(String.join(",", languages));
        else if (signup) throw new IllegalArgumentException("Add at least one language.");

        if (body.containsKey("location")) expert.setLocation(limit(str(body.get("location")), 128));
        if (body.containsKey("remote")) expert.setRemote(Boolean.TRUE.equals(body.get("remote")));

        Long hourly = senOrNull(body.get("hourlyRateRm"));
        Long fixed = senOrNull(body.get("fixedRateRm"));
        if (hourly != null) expert.setHourlyRateSen(hourly);
        if (fixed != null) expert.setFixedRateSen(fixed);
        if (body.containsKey("hourlyRateRm") && hourly == null) expert.setHourlyRateSen(null);
        if (body.containsKey("fixedRateRm") && fixed == null) expert.setFixedRateSen(null);
        if (expert.getHourlyRateSen() == null && expert.getFixedRateSen() == null) {
            throw new IllegalArgumentException("Set an hourly rate, a fixed/package rate, or both (RM).");
        }
        expert.setRateType(expert.getHourlyRateSen() != null && expert.getFixedRateSen() != null
                ? "BOTH" : expert.getHourlyRateSen() != null ? "HOURLY" : "FIXED");

        if (body.containsKey("portfolioUrls")) {
            List<String> urls = cleanList(body.get("portfolioUrls"));
            for (String url : urls) {
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    throw new IllegalArgumentException("Portfolio links must start with http:// or https://");
                }
            }
            expert.setPortfolioUrls(String.join("\n", urls));
        }
        if (body.containsKey("avatarUrl")) {
            String avatar = str(body.get("avatarUrl")).trim();
            if (!avatar.isEmpty() && !avatar.startsWith("http://") && !avatar.startsWith("https://")) {
                throw new IllegalArgumentException("Avatar link must start with http:// or https://");
            }
            expert.setAvatarUrl(avatar.isEmpty() ? null : limit(avatar, 500));
        }
        if (body.containsKey("linkedinUrl")) {
            String linkedin = str(body.get("linkedinUrl")).trim();
            if (!linkedin.isEmpty()) {
                String lower = linkedin.toLowerCase(Locale.ROOT);
                boolean valid = (lower.startsWith("https://linkedin.com/") || lower.startsWith("https://www.linkedin.com/")
                        || lower.matches("https://[a-z]{2,3}\\.linkedin\\.com/.*"));
                if (!valid) throw new IllegalArgumentException("LinkedIn must be a linkedin.com profile link (https://www.linkedin.com/in/…).");
            }
            expert.setLinkedinUrl(linkedin.isEmpty() ? null : limit(linkedin, 500));
        }
        if (body.containsKey("phone")) expert.setPhone(limit(str(body.get("phone")), 32));
        if (body.containsKey("whatsapp")) expert.setWhatsapp(limit(str(body.get("whatsapp")), 32));

        String availability = str(body.get("availability")).trim().toUpperCase(Locale.ROOT);
        if (!availability.isEmpty()) {
            if (!ExpertProfile.AVAILABLE.equals(availability)
                    && !ExpertProfile.BUSY.equals(availability)
                    && !ExpertProfile.UNAVAILABLE.equals(availability)) {
                throw new IllegalArgumentException("Availability must be AVAILABLE, BUSY or UNAVAILABLE.");
            }
            expert.setAvailability(availability);
        }
        if (body.containsKey("availabilityNote")) {
            expert.setAvailabilityNote(limit(str(body.get("availabilityNote")), 200));
        }

        if (body.containsKey("kycDocType")) expert.setKycDocType(limit(str(body.get("kycDocType")), 32));
        if (body.containsKey("kycDocRef")) {
            String ref = str(body.get("kycDocRef")).trim();
            expert.setKycDocRef(ref.isEmpty() ? null : limit(ref, 500));
            if (ref.isEmpty()) {
                expert.setKycStatus(ExpertProfile.KYC_NOT_SUBMITTED);
            } else if (!ExpertProfile.KYC_VERIFIED.equals(expert.getKycStatus())) {
                expert.setKycStatus(ExpertProfile.KYC_SUBMITTED);
            }
        }
        if (body.containsKey("payoutBank")) {
            String bank = str(body.get("payoutBank")).trim();
            expert.setPayoutBank(bank.isEmpty() ? null : limit(bank, 128));
        }
        if (body.containsKey("payoutName")) {
            // Only the expert's own saved payout name — never default to display/owner name.
            String payoutName = str(body.get("payoutName")).trim();
            expert.setPayoutName(payoutName.isEmpty() ? null : limit(payoutName, 128));
        }
        String account = str(body.get("payoutAccount")).trim();
        if (!account.isEmpty()) {
            expert.setPayoutAccountEnc(crypto.encrypt(account));
        }
    }

    // ---------- tenant browse (approved experts only) ----------

    @Transactional(readOnly = true)
    public Map<String, Object> browse(String q, String category, String language,
                                      Long maxHourlySen, boolean availableOnly, String sort,
                                      String location) {
        List<ExpertProfile> approved = experts
                .findByStatusAndEmailVerifiedTrueOrderByCreatedAtAsc(ExpertProfile.APPROVED);
        List<ExpertProfile> filtered = filterExperts(approved, q, category, language,
                maxHourlySen, availableOnly, location);
        sortExperts(filtered, sort);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (ExpertProfile e : filtered) {
            rows.add(expertPublicView(e));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("experts", rows);
        out.put("total", Integer.valueOf(rows.size()));
        out.put("categories", CATEGORIES);
        // Distinct locations from all approved experts (unfiltered) so the
        // location dropdown stays stable while other filters change.
        java.util.TreeSet<String> locations = new java.util.TreeSet<String>(
                String.CASE_INSENSITIVE_ORDER);
        boolean hasRemote = false;
        for (ExpertProfile e : approved) {
            if (e.getLocation() != null && !e.getLocation().trim().isEmpty()) {
                locations.add(e.getLocation().trim());
            }
            if (e.isRemote()) hasRemote = true;
        }
        out.put("locations", new ArrayList<String>(locations));
        out.put("hasRemote", Boolean.valueOf(hasRemote));
        out.put("googleMapsApiKey", googleMapsApiKey == null ? "" : googleMapsApiKey.trim());
        int[] cfg = configPercents();
        out.put("commissionPercent", Integer.valueOf(cfg[0]));
        out.put("depositPercent", Integer.valueOf(cfg[1]));
        return out;
    }

    static List<ExpertProfile> filterExperts(List<ExpertProfile> all, String q, String category,
                                             String language, Long maxHourlySen, boolean availableOnly,
                                             String location) {
        List<ExpertProfile> out = new ArrayList<ExpertProfile>();
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        for (ExpertProfile e : all) {
            if (!ExpertProfile.APPROVED.equals(e.getStatus()) || !e.isEmailVerified()) continue;
            if (availableOnly && !ExpertProfile.AVAILABLE.equals(e.getAvailability())) continue;
            if (category != null && !category.trim().isEmpty()
                    && !splitCsv(e.getCategories()).contains(category.trim())) continue;
            if (language != null && !language.trim().isEmpty()) {
                boolean match = false;
                for (String lang : splitCsv(e.getLanguages())) {
                    if (lang.equalsIgnoreCase(language.trim())) match = true;
                }
                if (!match) continue;
            }
            if (location != null && !location.trim().isEmpty()) {
                String want = location.trim().toLowerCase(Locale.ROOT);
                if ("__remote".equals(want) || "remote".equals(want)
                        || "jarak jauh".equals(want) || "\u8fdc\u7a0b".equals(want)) {
                    if (!e.isRemote()) continue;
                } else {
                    // Free-text / Google Places value: substring match either
                    // way, so "kuala" and "Kuala Lumpur, Malaysia" both match
                    // an expert located in "Kuala Lumpur".
                    String loc = e.getLocation() == null ? ""
                            : e.getLocation().trim().toLowerCase(Locale.ROOT);
                    if (loc.isEmpty() || (!loc.contains(want) && !want.contains(loc))) {
                        continue;
                    }
                }
            }
            if (maxHourlySen != null && e.getHourlyRateSen() != null
                    && e.getHourlyRateSen().longValue() > maxHourlySen.longValue()) continue;
            if (!needle.isEmpty()) {
                String hay = (safe(e.getDisplayName()) + " " + safe(e.getHeadline()) + " "
                        + safe(e.getSkills()) + " " + safe(e.getBio()) + " "
                        + safe(e.getLocation())).toLowerCase(Locale.ROOT);
                if (!hay.contains(needle)) continue;
            }
            out.add(e);
        }
        return out;
    }

    static void sortExperts(List<ExpertProfile> list, String sort) {
        String mode = sort == null ? "rating" : sort.trim().toLowerCase(Locale.ROOT);
        if ("rate-low".equals(mode)) {
            list.sort(Comparator.comparingLong((ExpertProfile e) ->
                    e.getHourlyRateSen() == null ? Long.MAX_VALUE : e.getHourlyRateSen().longValue()));
        } else if ("rate-high".equals(mode)) {
            list.sort(Comparator.comparingLong((ExpertProfile e) ->
                    e.getHourlyRateSen() == null ? Long.MIN_VALUE : e.getHourlyRateSen().longValue()).reversed());
        } else if ("newest".equals(mode)) {
            list.sort(Comparator.comparing(ExpertProfile::getCreatedAt).reversed());
        } else {
            list.sort(Comparator.comparingDouble((ExpertProfile e) -> ratingAvg(e)).reversed()
                    .thenComparing(Comparator.comparingInt(ExpertProfile::getCompletedJobs).reversed()));
        }
    }

    static double ratingAvg(ExpertProfile e) {
        return e.getRatingCount() <= 0 ? 0.0 : (double) e.getRatingSum() / e.getRatingCount();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> expertDetail(Long expertId) {
        ExpertProfile e = experts.findById(expertId).orElse(null);
        if (e == null || !ExpertProfile.APPROVED.equals(e.getStatus()) || !e.isEmailVerified()) {
            throw new IllegalArgumentException("That expert is not listed.");
        }
        Map<String, Object> out = expertPublicView(e);
        List<Map<String, Object>> reviewRows = new ArrayList<Map<String, Object>>();
        for (ExpertReview r : reviews.findByExpertIdAndVisibleTrueOrderByCreatedAtDesc(e.getId())) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("rating", Integer.valueOf(r.getRating()));
            row.put("text", r.getText());
            row.put("createdAt", r.getCreatedAt());
            reviewRows.add(row);
        }
        out.put("reviews", reviewRows);
        return out;
    }

    // ---------- hire flow ----------

    @Transactional
    public Map<String, Object> hire(Tenant tenant, String actor, Map<String, Object> body) {
        Long expertId = longOrNull(body.get("expertId"));
        if (expertId == null) throw new IllegalArgumentException("Choose an expert first.");
        ExpertProfile expert = experts.findById(expertId).orElse(null);
        if (expert == null || !ExpertProfile.APPROVED.equals(expert.getStatus())
                || !expert.isEmailVerified()) {
            throw new IllegalArgumentException("That expert is not listed. No hire request was created.");
        }
        if (expert.isSample()) {
            throw new IllegalStateException("Sample profile — for preview only. No hire request was created.");
        }
        if (ExpertProfile.UNAVAILABLE.equals(expert.getAvailability())) {
            throw new IllegalStateException("This expert is currently unavailable. No hire request was created.");
        }
        String title = str(body.get("title")).trim();
        String brief = str(body.get("brief")).trim();
        if (title.isEmpty()) throw new IllegalArgumentException("A job title is required.");
        if (brief.length() < 10) throw new IllegalArgumentException("Describe the work in the brief (at least 10 characters).");
        MarketplaceJob job = new MarketplaceJob();
        job.setTenantId(tenant.getId());
        job.setTenantCode(tenant.getCode());
        job.setExpertId(expert.getId());
        job.setTitle(limit(title, 200));
        job.setBrief(limit(brief, 8000));
        job.setBudgetSen(senOrNull(body.get("budgetRm")));
        job.setDeadline(limit(str(body.get("deadline")), 32));
        job.setStatus(MarketplaceJob.REQUESTED);
        job.setCreatedBy(actor);
        MarketplaceJob saved = jobs.save(job);
        systemMessage(saved, "Hire request sent to " + expert.getDisplayName()
                + ". No payment has been taken. The expert replies with a quote.");
        audit(tenant, actor, "marketplace.job.request", "job:" + saved.getId(),
                "expert=" + expert.getId());
        notifyExpert(expert, "New hire request on Antcore: " + saved.getTitle(),
                "A business sent you a hire request.\n\nJob: " + saved.getTitle()
                        + "\nBrief: " + saved.getBrief()
                        + "\n\nSign in at " + baseUrl() + "/expert to send your quote.");
        return jobView(saved, "tenant");
    }

    @Transactional
    public Map<String, Object> quote(ExpertProfile expert, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = expertJob(expert, jobId);
        if (!MarketplaceJob.REQUESTED.equals(job.getStatus())
                && !MarketplaceJob.QUOTED.equals(job.getStatus())) {
            throw new IllegalStateException("This job can no longer be quoted (status " + job.getStatus() + ").");
        }
        Long quoteSen = senOrNull(body.get("quoteRm"));
        if (quoteSen == null || quoteSen.longValue() < 100L) {
            throw new IllegalArgumentException("Quote must be at least RM1.00.");
        }
        job.setQuoteSen(quoteSen);
        job.setQuoteNote(limit(str(body.get("quoteNote")), 4000));
        job.setQuotedAt(Instant.now());
        job.setStatus(MarketplaceJob.QUOTED);
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        int[] cfg = configPercents();
        long commission = commissionSen(quoteSen.longValue(), cfg[0]);
        systemMessage(job, expert.getDisplayName() + " quoted RM" + rm(quoteSen)
                + ". Platform commission " + cfg[0] + "% (RM" + rm(commission)
                + ") is taken from the expert side; expert net RM" + rm(quoteSen.longValue() - commission) + ".");
        audit(null, null, expert.getEmail(), "marketplace.job.quote", "job:" + job.getId(),
                "quoteSen=" + quoteSen);
        return jobView(job, "expert");
    }

    @Transactional
    public Map<String, Object> decline(ExpertProfile expert, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = expertJob(expert, jobId);
        if (!MarketplaceJob.REQUESTED.equals(job.getStatus())
                && !MarketplaceJob.QUOTED.equals(job.getStatus())) {
            throw new IllegalStateException("This job can no longer be declined.");
        }
        job.setStatus(MarketplaceJob.DECLINED);
        job.setCancelReason(limit(str(body.get("reason")), 1000));
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        systemMessage(job, "The expert declined this request. No payment was taken.");
        return jobView(job, "expert");
    }

    @Transactional
    public Map<String, Object> acceptQuote(Tenant tenant, String actor, Long jobId) {
        MarketplaceJob job = tenantJob(tenant, jobId);
        if (!MarketplaceJob.QUOTED.equals(job.getStatus()) || job.getQuoteSen() == null) {
            throw new IllegalStateException("There is no quote to accept on this job.");
        }
        int[] cfg = configPercents();
        long quote = job.getQuoteSen().longValue();
        long deposit = depositSen(quote, cfg[1]);
        job.setCommissionPercent(Integer.valueOf(cfg[0]));
        job.setDepositPercent(Integer.valueOf(cfg[1]));
        job.setDepositSen(Long.valueOf(deposit));
        job.setBalanceSen(Long.valueOf(quote - deposit));
        job.setCommissionSen(Long.valueOf(commissionSen(quote, cfg[0])));
        job.setExpertNetSen(Long.valueOf(quote - commissionSen(quote, cfg[0])));
        job.setAcceptedAt(Instant.now());
        job.setStatus(MarketplaceJob.ACCEPTED);
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        systemMessage(job, "Quote accepted. Pay the " + cfg[1] + "% deposit (RM" + rm(deposit)
                + ") to start the job. Expert contact details are revealed after the deposit is paid.");
        audit(tenant, actor, "marketplace.job.accept", "job:" + job.getId(),
                "quoteSen=" + quote + " commission=" + cfg[0] + "% deposit=" + cfg[1] + "%");
        return jobView(job, "tenant");
    }

    @Transactional
    public Map<String, Object> cancel(Tenant tenant, String actor, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = tenantJob(tenant, jobId);
        if (job.getDepositPaidAt() != null) {
            throw new IllegalStateException(
                    "The deposit is already paid, so this job cannot be cancelled directly. Open a dispute and the Antcore team will decide the split.");
        }
        if (MarketplaceJob.CANCELLED.equals(job.getStatus())
                || MarketplaceJob.DECLINED.equals(job.getStatus())
                || MarketplaceJob.CONFIRMED.equals(job.getStatus())) {
            throw new IllegalStateException("This job is already " + job.getStatus().toLowerCase(Locale.ROOT) + ".");
        }
        job.setStatus(MarketplaceJob.CANCELLED);
        job.setCancelReason(limit(str(body.get("reason")), 1000));
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        systemMessage(job, "The business cancelled this job before payment. No payment was taken.");
        audit(tenant, actor, "marketplace.job.cancel", "job:" + job.getId(), "");
        return jobView(job, "tenant");
    }

    @Transactional
    public Map<String, Object> deliver(ExpertProfile expert, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = expertJob(expert, jobId);
        if (!MarketplaceJob.IN_PROGRESS.equals(job.getStatus())
                && !MarketplaceJob.DELIVERED.equals(job.getStatus())) {
            throw new IllegalStateException("Deliver after the deposit is paid and work has started.");
        }
        String note = str(body.get("note")).trim();
        String url = str(body.get("attachmentUrl")).trim();
        if (note.isEmpty() && url.isEmpty()) {
            throw new IllegalArgumentException("Add a delivery note or a deliverable link.");
        }
        if (!url.isEmpty() && !url.startsWith("http://") && !url.startsWith("https://")) {
            throw new IllegalArgumentException("Deliverable link must start with http:// or https://");
        }
        MarketplaceMessage msg = new MarketplaceMessage();
        msg.setJobId(job.getId());
        msg.setSenderType(MarketplaceMessage.EXPERT);
        msg.setSenderLabel(expert.getDisplayName());
        msg.setBody(limit(note.isEmpty() ? "Deliverable submitted." : note, 8000));
        msg.setDeliverable(true);
        msg.setAttachmentUrl(url.isEmpty() ? null : limit(url, 500));
        messages.save(msg);
        job.setStatus(MarketplaceJob.DELIVERED);
        job.setDeliveredAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        audit(null, null, expert.getEmail(), "marketplace.job.deliver", "job:" + job.getId(), "");
        return jobView(job, "expert");
    }

    @Transactional
    public Map<String, Object> confirmDelivery(Tenant tenant, String actor, Long jobId) {
        MarketplaceJob job = tenantJob(tenant, jobId);
        if (!MarketplaceJob.DELIVERED.equals(job.getStatus())) {
            throw new IllegalStateException("Confirm after the expert delivers.");
        }
        job.setStatus(MarketplaceJob.CONFIRMED);
        job.setConfirmedAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        refreshPayoutDue(job);
        jobs.save(job);
        ExpertProfile expert = experts.findById(job.getExpertId()).orElse(null);
        if (expert != null) {
            expert.setCompletedJobs(expert.getCompletedJobs() + 1);
            expert.setUpdatedAt(Instant.now());
            experts.save(expert);
            notifyExpert(expert, "Delivery confirmed: " + job.getTitle(),
                    "The business confirmed your delivery."
                            + (job.getBalancePaidAt() == null
                                ? " Payout is released after the balance is paid."
                                : " Your payout is now due; the Antcore team pays out within 3 working days.")
                            + "\n\nDashboard: " + baseUrl() + "/expert");
        }
        systemMessage(job, "Delivery confirmed by the business."
                + (job.getBalancePaidAt() == null
                    ? " Pay the balance to release the expert payout."
                    : " Expert payout is now due."));
        audit(tenant, actor, "marketplace.job.confirm", "job:" + job.getId(), "");
        return jobView(job, "tenant");
    }

    @Transactional
    public Map<String, Object> dispute(Tenant tenant, String actor, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = tenantJob(tenant, jobId);
        if (job.getDepositPaidAt() == null) {
            throw new IllegalStateException("No payment has been taken yet, so there is nothing to dispute. Cancel instead.");
        }
        if (MarketplaceJob.DISPUTED.equals(job.getStatus())
                || MarketplaceJob.CANCELLED.equals(job.getStatus())) {
            throw new IllegalStateException("This job is already " + job.getStatus().toLowerCase(Locale.ROOT) + ".");
        }
        String reason = str(body.get("reason")).trim();
        if (reason.length() < 10) throw new IllegalArgumentException("Describe the dispute (at least 10 characters).");
        job.setStatus(MarketplaceJob.DISPUTED);
        job.setDisputeReason(limit(reason, 4000));
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        systemMessage(job, "A dispute was opened. The Antcore team will review the job ledger and messages and decide the split.");
        audit(tenant, actor, "marketplace.job.dispute", "job:" + job.getId(), "");
        return jobView(job, "tenant");
    }

    @Transactional
    public Map<String, Object> review(Tenant tenant, String actor, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = tenantJob(tenant, jobId);
        if (!MarketplaceJob.CONFIRMED.equals(job.getStatus()) || job.getDepositPaidAt() == null) {
            throw new IllegalStateException("Review after delivery is confirmed on a paid job.");
        }
        if (reviews.findByJobId(job.getId()).isPresent()) {
            throw new IllegalStateException("This job already has a review.");
        }
        int rating = intOr(body.get("rating"), 0);
        if (rating < 1 || rating > 5) throw new IllegalArgumentException("Rating must be between 1 and 5.");
        ExpertReview review = new ExpertReview();
        review.setJobId(job.getId());
        review.setTenantId(tenant.getId());
        review.setExpertId(job.getExpertId());
        review.setRating(rating);
        review.setText(limit(str(body.get("text")), 2000));
        reviews.save(review);
        ExpertProfile expert = experts.findById(job.getExpertId()).orElse(null);
        if (expert != null) {
            expert.setRatingSum(expert.getRatingSum() + rating);
            expert.setRatingCount(expert.getRatingCount() + 1);
            expert.setUpdatedAt(Instant.now());
            experts.save(expert);
        }
        audit(tenant, actor, "marketplace.job.review", "job:" + job.getId(), "rating=" + rating);
        return jobView(job, "tenant");
    }

    // ---------- messages ----------

    @Transactional
    public Map<String, Object> postMessage(String senderType, String senderLabel,
                                           MarketplaceJob job, Map<String, Object> body) {
        String text = str(body.get("body")).trim();
        if (text.isEmpty()) throw new IllegalArgumentException("Write a message first.");
        MarketplaceMessage msg = new MarketplaceMessage();
        msg.setJobId(job.getId());
        msg.setSenderType(senderType);
        msg.setSenderLabel(senderLabel);
        msg.setBody(limit(text, 8000));
        String url = str(body.get("attachmentUrl")).trim();
        if (!url.isEmpty()) {
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                throw new IllegalArgumentException("Attachment link must start with http:// or https://");
            }
            msg.setAttachmentUrl(limit(url, 500));
        }
        messages.save(msg);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("message", messageView(msg));
        return out;
    }

    private void systemMessage(MarketplaceJob job, String text) {
        MarketplaceMessage msg = new MarketplaceMessage();
        msg.setJobId(job.getId());
        msg.setSenderType(MarketplaceMessage.SYSTEM);
        msg.setSenderLabel("Antcore");
        msg.setBody(text);
        messages.save(msg);
    }

    // ---------- job lists / detail ----------

    @Transactional
    public Map<String, Object> tenantJobs(Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (MarketplaceJob job : jobs.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            rows.add(jobView(job, "tenant"));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("jobs", rows);
        return out;
    }

    @Transactional
    public Map<String, Object> tenantJobDetail(Tenant tenant, String actor, Long jobId) {
        MarketplaceJob job = tenantJob(tenant, jobId);
        Map<String, Object> out = jobView(job, "tenant");
        out.put("messages", messageRows(job));
        out.put("payments", paymentRows(job));
        if (job.getDepositPaidAt() != null && job.getContactRevealedAt() == null) {
            job.setContactRevealedAt(Instant.now());
            jobs.save(job);
            audit(tenant, actor, "marketplace.contact.reveal", "job:" + job.getId(),
                    "expert=" + job.getExpertId());
        }
        return out;
    }

    @Transactional
    public Map<String, Object> expertJobs(ExpertProfile expert) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (MarketplaceJob job : jobs.findByExpertIdOrderByCreatedAtDesc(expert.getId())) {
            rows.add(jobView(job, "expert"));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("jobs", rows);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> expertJobDetail(ExpertProfile expert, Long jobId) {
        MarketplaceJob job = expertJob(expert, jobId);
        Map<String, Object> out = jobView(job, "expert");
        out.put("messages", messageRows(job));
        out.put("payments", paymentRows(job));
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> expertDashboard(ExpertProfile expert) {
        long gross = 0, net = 0, paidOut = 0, payoutDue = 0, inProgress = 0;
        int open = 0, awaitingQuote = 0;
        for (MarketplaceJob job : jobs.findByExpertIdOrderByCreatedAtDesc(expert.getId())) {
            if (MarketplaceJob.REQUESTED.equals(job.getStatus())) awaitingQuote++;
            if (!MarketplaceJob.CANCELLED.equals(job.getStatus())
                    && !MarketplaceJob.DECLINED.equals(job.getStatus())
                    && !MarketplaceJob.CONFIRMED.equals(job.getStatus())) open++;
            if (job.getDepositPaidAt() != null && job.getQuoteSen() != null) {
                gross += job.getQuoteSen().longValue();
                net += job.getExpertNetSen() == null ? 0 : job.getExpertNetSen().longValue();
            }
            if (MarketplaceJob.PAYOUT_PAID.equals(job.getPayoutStatus())
                    && job.getExpertNetSen() != null) {
                paidOut += job.getExpertNetSen().longValue();
            } else if (MarketplaceJob.PAYOUT_DUE.equals(job.getPayoutStatus())
                    && job.getExpertNetSen() != null) {
                payoutDue += job.getExpertNetSen().longValue();
            } else if (job.getDepositPaidAt() != null && job.getExpertNetSen() != null
                    && !MarketplaceJob.CANCELLED.equals(job.getStatus())) {
                inProgress += job.getExpertNetSen().longValue();
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("expert", expertSelfView(expert));
        out.put("grossSen", Long.valueOf(gross));
        out.put("netSen", Long.valueOf(net));
        out.put("paidOutSen", Long.valueOf(paidOut));
        out.put("payoutDueSen", Long.valueOf(payoutDue));
        out.put("inProgressSen", Long.valueOf(inProgress));
        out.put("openJobs", Integer.valueOf(open));
        out.put("awaitingQuote", Integer.valueOf(awaitingQuote));
        List<Map<String, Object>> ledger = new ArrayList<Map<String, Object>>();
        for (MarketplacePayment p : payments.findByExpertIdOrderByCreatedAtDesc(expert.getId())) {
            ledger.add(paymentView(p));
        }
        out.put("ledger", ledger);
        return out;
    }

    public MarketplaceJob tenantJob(Tenant tenant, Long jobId) {
        MarketplaceJob job = jobId == null ? null : jobs.findById(jobId).orElse(null);
        if (job == null || !tenant.getId().equals(job.getTenantId())) {
            throw new IllegalArgumentException("That job does not belong to this company.");
        }
        return job;
    }

    public MarketplaceJob expertJob(ExpertProfile expert, Long jobId) {
        MarketplaceJob job = jobId == null ? null : jobs.findById(jobId).orElse(null);
        if (job == null || !expert.getId().equals(job.getExpertId())) {
            throw new IllegalArgumentException("That job does not belong to your expert account.");
        }
        return job;
    }

    // ---------- payments (platform Stripe) ----------

    boolean mockEnabled() {
        return appProperties.getMockPayment().isEnabled();
    }

    boolean hasStripeSecret() {
        String key = paymentProperties.getStripe().getSecretKey();
        return key != null && key.trim().length() > 10
                && !"sk_test_changeme".equals(key.trim());
    }

    @Transactional
    public Map<String, Object> pay(Tenant tenant, String actor, Long jobId, String kindRaw) {
        MarketplaceJob job = tenantJob(tenant, jobId);
        String kind = MarketplacePayment.BALANCE.equalsIgnoreCase(kindRaw)
                ? MarketplacePayment.BALANCE : MarketplacePayment.DEPOSIT;
        long amount;
        if (MarketplacePayment.DEPOSIT.equals(kind)) {
            if (!MarketplaceJob.ACCEPTED.equals(job.getStatus()) || job.getDepositSen() == null) {
                throw new IllegalStateException("Accept the quote first, then pay the deposit.");
            }
            if (job.getDepositPaidAt() != null) {
                throw new IllegalStateException("The deposit is already paid.");
            }
            amount = job.getDepositSen().longValue();
        } else {
            if (job.getDepositPaidAt() == null || job.getBalanceSen() == null) {
                throw new IllegalStateException("Pay the deposit first; the balance is due on delivery.");
            }
            if (job.getBalancePaidAt() != null) {
                throw new IllegalStateException("The balance is already paid.");
            }
            if (job.getBalanceSen().longValue() <= 0) {
                throw new IllegalStateException("There is no balance on this job.");
            }
            amount = job.getBalanceSen().longValue();
        }
        if (amount < 100L) {
            throw new IllegalStateException("Amount must be at least RM1.00 (Stripe MYR minimum). No charge was made.");
        }
        ExpertProfile expert = experts.findById(job.getExpertId()).orElse(null);
        MarketplacePayment payment = new MarketplacePayment();
        payment.setJobId(job.getId());
        payment.setTenantId(tenant.getId());
        payment.setExpertId(job.getExpertId());
        payment.setKind(kind);
        payment.setAmountSen(amount);
        payment.setCommissionSen(job.getCommissionSen());
        payment.setExpertNetSen(job.getExpertNetSen());

        if (mockEnabled()) {
            payment.setProvider("MOCK");
            payment.setStatus(MarketplacePayment.PAID);
            payment.setStripeSessionId("mock_market_" + job.getId() + "_" + kind.toLowerCase(Locale.ROOT)
                    + "_" + System.currentTimeMillis());
            payment.setPaidAt(Instant.now());
            payments.save(payment);
            applyPaid(job, kind, payment);
            Map<String, Object> out = jobView(job, "tenant");
            out.put("mockPayment", Boolean.TRUE);
            out.put("message", "Mock payment recorded (mock payments are on). No real charge was made.");
            return out;
        }
        if (!hasStripeSecret()) {
            throw new IllegalStateException("Stripe is not configured on the server "
                    + "(STRIPE_SECRET_KEY). No charge was made. Ask the Antcore team to finish Stripe setup.");
        }
        payment.setProvider("STRIPE");
        payment.setStatus(MarketplacePayment.PENDING);
        MarketplacePayment saved = payments.save(payment);
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            String label = (MarketplacePayment.DEPOSIT.equals(kind) ? "Deposit" : "Balance")
                    + " — " + job.getTitle()
                    + (expert == null ? "" : " (" + expert.getDisplayName() + ")");
            SessionCreateParams params = SessionCreateParams.builder()
                    .setMode(SessionCreateParams.Mode.PAYMENT)
                    .setSuccessUrl(baseUrl() + "/login?page=market&marketPaid=1&session_id={CHECKOUT_SESSION_ID}")
                    .setCancelUrl(baseUrl() + "/login?page=market&marketCancelled=1")
                    .putMetadata("marketplace_job_id", String.valueOf(job.getId()))
                    .putMetadata("marketplace_kind", kind)
                    .putMetadata("tenant_code", tenant.getCode())
                    .addLineItem(SessionCreateParams.LineItem.builder()
                            .setQuantity(1L)
                            .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                    .setCurrency("myr")
                                    .setUnitAmount(Long.valueOf(amount))
                                    .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                            .setName(limit(label, 120))
                                            .build())
                                    .build())
                            .build())
                    .build();
            Session session = Session.create(params);
            saved.setStripeSessionId(session.getId());
            payments.save(saved);
            audit(tenant, actor, "marketplace.payment.checkout", "job:" + job.getId(),
                    kind + " amountSen=" + amount);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("checkoutUrl", session.getUrl());
            out.put("sessionId", session.getId());
            out.put("amountSen", Long.valueOf(amount));
            out.put("kind", kind);
            return out;
        } catch (Exception ex) {
            saved.setStatus(MarketplacePayment.FAILED);
            payments.save(saved);
            log.error("marketplace Stripe checkout failed ({})", ex.getClass().getSimpleName());
            throw new IllegalStateException("Unable to create Stripe checkout. No charge was made.");
        }
    }

    /** Confirm-by-retrieve: the server asks Stripe directly; a browser claim alone never marks paid. */
    @Transactional
    public Map<String, Object> confirmPayment(Tenant tenant, String actor, String sessionId) {
        if (sessionId == null || sessionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Checkout session is missing.");
        }
        MarketplacePayment payment = payments.findByStripeSessionId(sessionId.trim()).orElse(null);
        if (payment == null || !tenant.getId().equals(payment.getTenantId())) {
            throw new IllegalArgumentException("That checkout does not belong to this company.");
        }
        MarketplaceJob job = jobs.findById(payment.getJobId()).orElse(null);
        if (job == null) throw new IllegalArgumentException("That job no longer exists.");
        if (MarketplacePayment.PAID.equals(payment.getStatus())) {
            return jobView(job, "tenant");
        }
        if (!hasStripeSecret()) {
            throw new IllegalStateException("Stripe is not configured on the server.");
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            Session session = Session.retrieve(sessionId.trim());
            String metaJob = session.getMetadata() == null ? null
                    : session.getMetadata().get("marketplace_job_id");
            if (metaJob == null || !metaJob.equals(String.valueOf(job.getId()))) {
                throw new IllegalArgumentException("Checkout session does not match this job.");
            }
            if (!"paid".equals(session.getPaymentStatus())) {
                throw new IllegalStateException("Stripe has not confirmed this payment yet ("
                        + session.getPaymentStatus() + "). Nothing was marked paid.");
            }
            if (session.getAmountTotal() != null
                    && session.getAmountTotal().longValue() != payment.getAmountSen()) {
                throw new IllegalStateException("Paid amount does not match the job amount. Nothing was marked paid.");
            }
            payment.setStatus(MarketplacePayment.PAID);
            payment.setPaidAt(Instant.now());
            payment.setStripePaymentIntentId(session.getPaymentIntent());
            payments.save(payment);
            applyPaid(job, payment.getKind(), payment);
            audit(tenant, actor, "marketplace.payment.confirmed", "job:" + job.getId(),
                    payment.getKind());
            return jobView(job, "tenant");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("marketplace Stripe confirm failed ({})", ex.getClass().getSimpleName());
            throw new IllegalStateException("Unable to confirm checkout with Stripe.");
        }
    }

    /** Signed Stripe webhook. Without STRIPE_WEBHOOK_SECRET this refuses; confirm-by-retrieve still works. */
    @Transactional
    public Map<String, Object> stripeWebhook(String payload, String signature) {
        String secret = paymentProperties.getStripe().getWebhookSecret();
        if (secret == null || secret.trim().isEmpty()) {
            throw new IllegalStateException("Stripe webhook secret is not configured (STRIPE_WEBHOOK_SECRET).");
        }
        Event event;
        try {
            event = Webhook.constructEvent(payload, signature, secret.trim());
        } catch (Exception ex) {
            throw new PortalForbiddenException("Invalid Stripe signature.");
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("received", Boolean.TRUE);
        out.put("type", event.getType());
        if ("checkout.session.completed".equals(event.getType())
                || "checkout.session.async_payment_succeeded".equals(event.getType())) {
            Session session = (Session) event.getDataObjectDeserializer().getObject().orElse(null);
            if (session != null && "paid".equals(session.getPaymentStatus())) {
                MarketplacePayment payment = payments.findByStripeSessionId(session.getId()).orElse(null);
                if (payment != null && !MarketplacePayment.PAID.equals(payment.getStatus())) {
                    MarketplaceJob job = jobs.findById(payment.getJobId()).orElse(null);
                    if (job != null) {
                        payment.setStatus(MarketplacePayment.PAID);
                        payment.setPaidAt(Instant.now());
                        payment.setStripePaymentIntentId(session.getPaymentIntent());
                        payments.save(payment);
                        applyPaid(job, payment.getKind(), payment);
                        out.put("applied", Boolean.TRUE);
                    }
                }
            }
        }
        return out;
    }

    private void applyPaid(MarketplaceJob job, String kind, MarketplacePayment payment) {
        Instant now = Instant.now();
        if (MarketplacePayment.DEPOSIT.equals(kind) && job.getDepositPaidAt() == null) {
            job.setDepositPaidAt(now);
            if (MarketplaceJob.ACCEPTED.equals(job.getStatus())) {
                job.setStatus(MarketplaceJob.IN_PROGRESS);
            }
            systemMessage(job, "Deposit paid (RM" + rm(payment.getAmountSen())
                    + "). Work can start; expert contact details are now visible to the business.");
            ExpertProfile expert = experts.findById(job.getExpertId()).orElse(null);
            if (expert != null) {
                notifyExpert(expert, "Deposit paid: " + job.getTitle(),
                        "The deposit for \"" + job.getTitle() + "\" is paid. You can start work.\n\n"
                                + baseUrl() + "/expert");
            }
        } else if (MarketplacePayment.BALANCE.equals(kind) && job.getBalancePaidAt() == null) {
            job.setBalancePaidAt(now);
            systemMessage(job, "Balance paid (RM" + rm(payment.getAmountSen()) + ").");
        }
        refreshPayoutDue(job);
        job.setUpdatedAt(now);
        jobs.save(job);
    }

    static void refreshPayoutDue(MarketplaceJob job) {
        if (MarketplaceJob.PAYOUT_PAID.equals(job.getPayoutStatus())) return;
        boolean balanceDone = job.getBalancePaidAt() != null
                || (job.getBalanceSen() != null && job.getBalanceSen().longValue() <= 0);
        if (MarketplaceJob.CONFIRMED.equals(job.getStatus())
                && job.getDepositPaidAt() != null && balanceDone) {
            job.setPayoutStatus(MarketplaceJob.PAYOUT_DUE);
        }
    }

    // ---------- admin (superuser) ----------

    @Transactional(readOnly = true)
    public Map<String, Object> adminOverview() {
        List<Map<String, Object>> expertRows = new ArrayList<Map<String, Object>>();
        for (ExpertProfile e : experts.findAllByOrderByCreatedAtDesc()) {
            expertRows.add(expertAdminView(e));
        }
        List<Map<String, Object>> jobRows = new ArrayList<Map<String, Object>>();
        long payoutDueSen = 0;
        for (MarketplaceJob job : jobs.findAllByOrderByCreatedAtDesc()) {
            jobRows.add(jobView(job, "admin"));
            if (MarketplaceJob.PAYOUT_DUE.equals(job.getPayoutStatus())
                    && job.getExpertNetSen() != null) {
                payoutDueSen += job.getExpertNetSen().longValue();
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("experts", expertRows);
        out.put("jobs", jobRows);
        out.put("pendingExperts", Long.valueOf(experts.countByStatus(ExpertProfile.PENDING)
                + experts.countByStatus(ExpertProfile.INFO_REQUESTED)));
        out.put("approvedExperts", Long.valueOf(experts.countByStatus(ExpertProfile.APPROVED)));
        out.put("payoutDueSen", Long.valueOf(payoutDueSen));
        out.put("config", config());
        return out;
    }

    @Transactional
    public Map<String, Object> adminExpertDecision(String actor, Long expertId, String action,
                                                   Map<String, Object> body) {
        ExpertProfile expert = experts.findById(expertId).orElse(null);
        if (expert == null) throw new IllegalArgumentException("That expert does not exist.");
        String note = limit(str(body.get("note")), 2000);
        String act = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if ("approve".equals(act)) {
            if (!expert.isEmailVerified()) {
                throw new IllegalStateException("Email is not verified yet, so this expert cannot be listed. Ask them to verify first.");
            }
            if (ExpertProfile.KYC_NOT_SUBMITTED.equals(expert.getKycStatus())
                    || expert.getKycDocRef() == null || expert.getKycDocRef().trim().isEmpty()) {
                throw new IllegalStateException("KYC document is not submitted yet. Request info instead of approving.");
            }
            expert.setStatus(ExpertProfile.APPROVED);
            expert.setKycStatus(ExpertProfile.KYC_VERIFIED);
            expert.setApprovedAt(Instant.now());
            expert.setApprovedBy(actor);
            expert.setAdminNote(note.isEmpty() ? expert.getAdminNote() : note);
            notifyExpert(expert, "You are approved on the Antcore Human Marketplace",
                    "Your profile is approved and now listed to businesses.\n\n" + baseUrl() + "/expert");
        } else if ("reject".equals(act)) {
            expert.setStatus(ExpertProfile.REJECTED);
            expert.setAdminNote(note);
            notifyExpert(expert, "Antcore expert application update",
                    "Your expert profile was not approved." + (note.isEmpty() ? "" : "\n\nNote: " + note)
                            + "\n\nYou can update your profile and resubmit: " + baseUrl() + "/expert");
        } else if ("request-info".equals(act)) {
            if (note.isEmpty()) throw new IllegalArgumentException("Say what info you need from the expert.");
            expert.setStatus(ExpertProfile.INFO_REQUESTED);
            expert.setAdminNote(note);
            notifyExpert(expert, "More info needed for your Antcore expert profile",
                    note + "\n\nUpdate your profile: " + baseUrl() + "/expert");
        } else if ("suspend".equals(act)) {
            expert.setStatus(ExpertProfile.SUSPENDED);
            expert.setAdminNote(note);
            notifyExpert(expert, "Your Antcore expert listing is suspended",
                    "Your listing is hidden from businesses." + (note.isEmpty() ? "" : "\n\nNote: " + note));
        } else if ("reinstate".equals(act)) {
            expert.setStatus(ExpertProfile.APPROVED);
            expert.setAdminNote(note);
        } else if ("kyc-reject".equals(act)) {
            expert.setKycStatus(ExpertProfile.KYC_REJECTED);
            expert.setAdminNote(note);
        } else {
            throw new IllegalArgumentException("Unknown action: " + action);
        }
        expert.setUpdatedAt(Instant.now());
        experts.save(expert);
        audit(null, null, actor, "marketplace.expert." + act, "expert:" + expert.getId(),
                "status=" + expert.getStatus() + " kyc=" + expert.getKycStatus());
        return expertAdminView(expert);
    }

    /** Full payout account for making the transfer. Superuser only, audited, never listed. */
    @Transactional
    public Map<String, Object> adminRevealPayout(String actor, Long expertId) {
        ExpertProfile expert = experts.findById(expertId).orElse(null);
        if (expert == null) throw new IllegalArgumentException("That expert does not exist.");
        if (expert.getPayoutAccountEnc() == null || expert.getPayoutAccountEnc().trim().isEmpty()) {
            throw new IllegalStateException("This expert has not saved payout account details.");
        }
        audit(null, null, actor, "marketplace.payout.reveal", "expert:" + expert.getId(), "");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("payoutBank", expert.getPayoutBank());
        out.put("payoutName", expert.getPayoutName());
        out.put("payoutAccount", crypto.decrypt(expert.getPayoutAccountEnc()));
        return out;
    }

    @Transactional
    public Map<String, Object> adminMarkPayout(String actor, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = jobs.findById(jobId).orElse(null);
        if (job == null) throw new IllegalArgumentException("That job does not exist.");
        if (!MarketplaceJob.PAYOUT_DUE.equals(job.getPayoutStatus())) {
            throw new IllegalStateException("Payout is not due on this job (status "
                    + job.getStatus() + ", payout " + job.getPayoutStatus() + ").");
        }
        String ref = str(body.get("reference")).trim();
        if (ref.isEmpty()) throw new IllegalArgumentException("Add the bank transfer reference.");
        job.setPayoutStatus(MarketplaceJob.PAYOUT_PAID);
        job.setPayoutRef(limit(ref, 128));
        job.setPayoutAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        MarketplacePayment payout = new MarketplacePayment();
        payout.setJobId(job.getId());
        payout.setTenantId(job.getTenantId());
        payout.setExpertId(job.getExpertId());
        payout.setKind(MarketplacePayment.PAYOUT);
        payout.setAmountSen(job.getExpertNetSen() == null ? 0 : job.getExpertNetSen().longValue());
        payout.setCommissionSen(job.getCommissionSen());
        payout.setExpertNetSen(job.getExpertNetSen());
        payout.setStatus(MarketplacePayment.RECORDED);
        payout.setProvider("MANUAL");
        payout.setExternalRef(job.getPayoutRef());
        payout.setPaidAt(Instant.now());
        payments.save(payout);
        systemMessage(job, "Expert payout sent (RM" + rm(payout.getAmountSen())
                + ", ref " + job.getPayoutRef() + ").");
        audit(null, null, actor, "marketplace.payout.paid", "job:" + job.getId(),
                "amountSen=" + payout.getAmountSen());
        ExpertProfile expert = experts.findById(job.getExpertId()).orElse(null);
        if (expert != null) {
            notifyExpert(expert, "Payout sent: RM" + rm(payout.getAmountSen()),
                    "Your payout for \"" + job.getTitle() + "\" was sent (ref " + job.getPayoutRef()
                            + ").\n\nDashboard: " + baseUrl() + "/expert");
        }
        return jobView(job, "admin");
    }

    @Transactional
    public Map<String, Object> adminResolveDispute(String actor, Long jobId, Map<String, Object> body) {
        MarketplaceJob job = jobs.findById(jobId).orElse(null);
        if (job == null) throw new IllegalArgumentException("That job does not exist.");
        if (!MarketplaceJob.DISPUTED.equals(job.getStatus())) {
            throw new IllegalStateException("This job is not disputed.");
        }
        String outcome = str(body.get("outcome")).trim().toLowerCase(Locale.ROOT);
        String decision = limit(str(body.get("decision")), 4000);
        if (decision.isEmpty()) throw new IllegalArgumentException("Write the dispute decision.");
        job.setDisputeDecision(decision);
        if ("refund".equals(outcome)) {
            job.setStatus(MarketplaceJob.CANCELLED);
            job.setPayoutStatus(MarketplaceJob.PAYOUT_NOT_DUE);
            MarketplacePayment refund = new MarketplacePayment();
            refund.setJobId(job.getId());
            refund.setTenantId(job.getTenantId());
            refund.setExpertId(job.getExpertId());
            refund.setKind(MarketplacePayment.REFUND);
            long paid = (job.getDepositPaidAt() == null || job.getDepositSen() == null ? 0 : job.getDepositSen().longValue())
                    + (job.getBalancePaidAt() == null || job.getBalanceSen() == null ? 0 : job.getBalanceSen().longValue());
            refund.setAmountSen(paid);
            refund.setStatus(MarketplacePayment.RECORDED);
            refund.setProvider("MANUAL");
            refund.setExternalRef(limit(str(body.get("reference")), 128));
            refund.setPaidAt(Instant.now());
            payments.save(refund);
            systemMessage(job, "Dispute decided: refund to the business (RM" + rm(paid)
                    + ", recorded by admin; Stripe refund/bank transfer done outside). " + decision);
        } else if ("release".equals(outcome)) {
            job.setStatus(MarketplaceJob.CONFIRMED);
            if (job.getConfirmedAt() == null) job.setConfirmedAt(Instant.now());
            refreshPayoutDue(job);
            systemMessage(job, "Dispute decided: payment released to the expert. " + decision);
        } else if ("resume".equals(outcome)) {
            job.setStatus(job.getDeliveredAt() != null
                    ? MarketplaceJob.DELIVERED : MarketplaceJob.IN_PROGRESS);
            systemMessage(job, "Dispute reviewed: job resumes. " + decision);
        } else {
            throw new IllegalArgumentException("Outcome must be refund, release or resume.");
        }
        job.setUpdatedAt(Instant.now());
        jobs.save(job);
        audit(null, null, actor, "marketplace.dispute." + outcome, "job:" + job.getId(), "");
        return jobView(job, "admin");
    }

    @Transactional
    public Map<String, Object> adminHideReview(String actor, Long reviewId, boolean visible) {
        ExpertReview review = reviews.findById(reviewId).orElse(null);
        if (review == null) throw new IllegalArgumentException("That review does not exist.");
        if (review.isVisible() != visible) {
            review.setVisible(visible);
            reviews.save(review);
            ExpertProfile expert = experts.findById(review.getExpertId()).orElse(null);
            if (expert != null) {
                int delta = visible ? review.getRating() : -review.getRating();
                expert.setRatingSum(Math.max(0, expert.getRatingSum() + delta));
                expert.setRatingCount(Math.max(0, expert.getRatingCount() + (visible ? 1 : -1)));
                experts.save(expert);
            }
        }
        audit(null, null, actor, "marketplace.review." + (visible ? "show" : "hide"),
                "review:" + reviewId, "");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", review.getId());
        out.put("visible", Boolean.valueOf(review.isVisible()));
        return out;
    }

    // ---------- resume (private) ----------

    public static class ResumeFile {
        public final byte[] bytes; public final String filename; public final String contentType;
        ResumeFile(byte[] b, String f, String c) { bytes = b; filename = f; contentType = c; }
    }

    @Transactional
    public Map<String, Object> uploadResume(ExpertProfile expert, String filename, String contentType, byte[] bytes) {
        if (fileStore == null) throw new IllegalArgumentException("Resume upload is not available right now.");
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Choose a resume file first.");
        if (bytes.length > 5 * 1024 * 1024) throw new IllegalArgumentException("Resume must be 5 MB or smaller.");
        String name = filename == null ? "" : filename.trim();
        String lower = name.toLowerCase(Locale.ROOT);
        boolean pdf = lower.endsWith(".pdf"), doc = lower.endsWith(".doc"), docx = lower.endsWith(".docx");
        if (!pdf && !doc && !docx) throw new IllegalArgumentException("Resume must be PDF, DOC or DOCX.");
        boolean magic = pdf ? startsWith(bytes, "%PDF")
                : docx ? (bytes.length > 2 && bytes[0] == 'P' && bytes[1] == 'K')
                : (bytes.length > 4 && (bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF);
        if (!magic) throw new IllegalArgumentException("That file does not look like a valid " + (pdf ? "PDF" : docx ? "DOCX" : "DOC") + " resume.");
        String key = fileStore.save(0L, "expert-resume-" + expert.getId() + "-" + java.util.UUID.randomUUID(), name, bytes);
        if (expert.getResumeStorageKey() != null) fileStore.delete(expert.getResumeStorageKey());
        expert.setResumeStorageKey(key);
        expert.setResumeFilename(limit(name, 255));
        expert.setResumeContentType(pdf ? "application/pdf" : docx
                ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document" : "application/msword");
        expert.setResumeSize(Long.valueOf(bytes.length));
        expert.setResumeUploadedAt(Instant.now());
        experts.save(expert);
        audit(null, null, expert.getEmail(), "marketplace.expert.resume", "expert:" + expert.getId(), "uploaded");
        return expertSelfView(expert);
    }

    private boolean startsWith(byte[] bytes, String prefix) {
        if (bytes.length < prefix.length()) return false;
        for (int i = 0; i < prefix.length(); i++) if (bytes[i] != (byte) prefix.charAt(i)) return false;
        return true;
    }

    @Transactional
    public Map<String, Object> removeResume(ExpertProfile expert) {
        if (fileStore != null && expert.getResumeStorageKey() != null) fileStore.delete(expert.getResumeStorageKey());
        expert.setResumeStorageKey(null); expert.setResumeFilename(null);
        expert.setResumeContentType(null); expert.setResumeSize(null); expert.setResumeUploadedAt(null);
        experts.save(expert);
        audit(null, null, expert.getEmail(), "marketplace.expert.resume", "expert:" + expert.getId(), "removed");
        return expertSelfView(expert);
    }

    public ResumeFile resumeFor(ExpertProfile expert) {
        if (expert == null || expert.getResumeStorageKey() == null || fileStore == null) {
            throw new IllegalArgumentException("No resume uploaded.");
        }
        return new ResumeFile(fileStore.read(expert.getResumeStorageKey()),
                expert.getResumeFilename() == null ? "resume" : expert.getResumeFilename(),
                expert.getResumeContentType() == null ? "application/octet-stream" : expert.getResumeContentType());
    }

    public ResumeFile adminResume(Long expertId) {
        return resumeFor(experts.findById(expertId)
                .orElseThrow(() -> new IllegalArgumentException("Expert not found.")));
    }

    public ResumeFile tenantResume(Tenant tenant, Long expertId) {
        boolean unlocked = false;
        for (MarketplaceJob job : jobs.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (expertId != null && expertId.equals(job.getExpertId()) && job.getDepositPaidAt() != null) unlocked = true;
        }
        if (!unlocked) throw new IllegalArgumentException("Resume unlocks after the hiring deposit is paid.");
        return adminResume(expertId);
    }

    // ---------- views ----------

    /** Public listing view: no email, phone, WhatsApp, KYC or payout data. */
    Map<String, Object> expertPublicView(ExpertProfile e) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", e.getId());
        out.put("name", e.getDisplayName());
        out.put("headline", e.getHeadline());
        out.put("bio", e.getBio());
        out.put("categories", splitCsv(e.getCategories()));
        out.put("skills", splitCsv(e.getSkills()));
        out.put("languages", splitCsv(e.getLanguages()));
        out.put("location", e.getLocation());
        out.put("remote", Boolean.valueOf(e.isRemote()));
        out.put("rateType", e.getRateType());
        out.put("hourlyRateSen", e.getHourlyRateSen());
        out.put("fixedRateSen", e.getFixedRateSen());
        out.put("portfolioUrls", splitLines(e.getPortfolioUrls()));
        out.put("avatarUrl", e.getAvatarUrl());
        out.put("linkedinUrl", e.isSample() ? null : e.getLinkedinUrl());
        out.put("availability", e.getAvailability());
        out.put("availabilityNote", e.getAvailabilityNote());
        out.put("rating", Double.valueOf(Math.round(ratingAvg(e) * 10.0) / 10.0));
        out.put("ratingCount", Integer.valueOf(e.getRatingCount()));
        out.put("completedJobs", Integer.valueOf(e.getCompletedJobs()));
        out.put("isSample", Boolean.valueOf(e.isSample()));
        out.put("kycVerified", Boolean.valueOf(ExpertProfile.KYC_VERIFIED.equals(e.getKycStatus())));
        out.put("hasResume", Boolean.valueOf(e.getResumeStorageKey() != null && !e.isSample()));
        out.put("contactMasked", Boolean.TRUE);
        return out;
    }

    public Map<String, Object> expertSelfView(ExpertProfile e) {
        Map<String, Object> out = expertPublicView(e);
        out.put("resumeFilename", e.getResumeFilename());
        out.put("resumeSize", e.getResumeSize());
        out.put("resumeUploadedAt", e.getResumeUploadedAt());
        out.put("email", e.getEmail());
        out.put("phone", e.getPhone());
        out.put("whatsapp", e.getWhatsapp());
        out.put("status", e.getStatus());
        out.put("adminNote", e.getAdminNote());
        out.put("emailVerified", Boolean.valueOf(e.isEmailVerified()));
        out.put("kycDocType", e.getKycDocType());
        out.put("kycDocRef", e.getKycDocRef());
        out.put("kycStatus", e.getKycStatus());
        out.put("payoutBank", e.getPayoutBank());
        out.put("payoutName", e.getPayoutName());
        out.put("payoutAccountMasked", maskedAccount(e));
        out.put("createdAt", e.getCreatedAt());
        return out;
    }

    Map<String, Object> expertAdminView(ExpertProfile e) {
        Map<String, Object> out = expertSelfView(e);
        out.put("approvedAt", e.getApprovedAt());
        out.put("approvedBy", e.getApprovedBy());
        out.put("updatedAt", e.getUpdatedAt());
        return out;
    }

    private String maskedAccount(ExpertProfile e) {
        if (e.getPayoutAccountEnc() == null || e.getPayoutAccountEnc().trim().isEmpty()) {
            return null;
        }
        try {
            return maskAccount(crypto.decrypt(e.getPayoutAccountEnc()));
        } catch (RuntimeException ex) {
            return "••••";
        }
    }

    static String maskAccount(String account) {
        if (account == null) return null;
        String digits = account.replaceAll("[^0-9A-Za-z]", "");
        if (digits.length() <= 4) return "••••";
        return "••••" + digits.substring(digits.length() - 4);
    }

    Map<String, Object> jobView(MarketplaceJob job, String viewer) {
        ExpertProfile expert = experts.findById(job.getExpertId()).orElse(null);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", job.getId());
        out.put("tenantCode", job.getTenantCode());
        out.put("expertId", job.getExpertId());
        out.put("expertName", expert == null ? "" : expert.getDisplayName());
        out.put("expertHeadline", expert == null ? "" : expert.getHeadline());
        out.put("hasResume", Boolean.valueOf(expert != null && expert.getResumeStorageKey() != null));
        out.put("title", job.getTitle());
        out.put("brief", job.getBrief());
        out.put("budgetSen", job.getBudgetSen());
        out.put("deadline", job.getDeadline());
        out.put("status", job.getStatus());
        out.put("quoteSen", job.getQuoteSen());
        out.put("quoteNote", job.getQuoteNote());
        out.put("commissionPercent", job.getCommissionPercent());
        out.put("depositPercent", job.getDepositPercent());
        out.put("depositSen", job.getDepositSen());
        out.put("balanceSen", job.getBalanceSen());
        out.put("commissionSen", job.getCommissionSen());
        out.put("expertNetSen", job.getExpertNetSen());
        out.put("depositPaidAt", job.getDepositPaidAt());
        out.put("balancePaidAt", job.getBalancePaidAt());
        out.put("deliveredAt", job.getDeliveredAt());
        out.put("confirmedAt", job.getConfirmedAt());
        out.put("payoutStatus", job.getPayoutStatus());
        out.put("payoutRef", job.getPayoutRef());
        out.put("payoutAt", job.getPayoutAt());
        out.put("cancelReason", job.getCancelReason());
        out.put("disputeReason", job.getDisputeReason());
        out.put("disputeDecision", job.getDisputeDecision());
        out.put("createdAt", job.getCreatedAt());
        out.put("updatedAt", job.getUpdatedAt());
        boolean contactRevealed = job.getDepositPaidAt() != null;
        out.put("contactRevealed", Boolean.valueOf(contactRevealed));
        if (expert != null && ("admin".equals(viewer) || contactRevealed)) {
            Map<String, Object> contact = new LinkedHashMap<String, Object>();
            contact.put("email", expert.getEmail());
            contact.put("phone", expert.getPhone());
            contact.put("whatsapp", expert.getWhatsapp());
            out.put("contact", contact);
        }
        ExpertReview review = reviews.findByJobId(job.getId()).orElse(null);
        if (review != null) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", review.getId());
            row.put("rating", Integer.valueOf(review.getRating()));
            row.put("text", review.getText());
            row.put("visible", Boolean.valueOf(review.isVisible()));
            row.put("createdAt", review.getCreatedAt());
            out.put("review", row);
        }
        return out;
    }

    private List<Map<String, Object>> messageRows(MarketplaceJob job) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (MarketplaceMessage msg : messages.findByJobIdOrderByCreatedAtAsc(job.getId())) {
            rows.add(messageView(msg));
        }
        return rows;
    }

    static Map<String, Object> messageView(MarketplaceMessage msg) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", msg.getId());
        row.put("senderType", msg.getSenderType());
        row.put("senderLabel", msg.getSenderLabel());
        row.put("body", msg.getBody());
        row.put("deliverable", Boolean.valueOf(msg.isDeliverable()));
        row.put("attachmentUrl", msg.getAttachmentUrl());
        row.put("createdAt", msg.getCreatedAt());
        return row;
    }

    private List<Map<String, Object>> paymentRows(MarketplaceJob job) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (MarketplacePayment p : payments.findByJobIdOrderByCreatedAtAsc(job.getId())) {
            rows.add(paymentView(p));
        }
        return rows;
    }

    static Map<String, Object> paymentView(MarketplacePayment p) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", p.getId());
        row.put("jobId", p.getJobId());
        row.put("kind", p.getKind());
        row.put("amountSen", Long.valueOf(p.getAmountSen()));
        row.put("commissionSen", p.getCommissionSen());
        row.put("expertNetSen", p.getExpertNetSen());
        row.put("status", p.getStatus());
        row.put("provider", p.getProvider());
        row.put("externalRef", p.getExternalRef());
        row.put("createdAt", p.getCreatedAt());
        row.put("paidAt", p.getPaidAt());
        return row;
    }

    // ---------- helpers ----------

    static long commissionSen(long quoteSen, int percent) {
        return Math.round(quoteSen * percent / 100.0);
    }

    static long depositSen(long quoteSen, int percent) {
        long deposit = (long) Math.ceil(quoteSen * percent / 100.0);
        return Math.min(deposit, quoteSen);
    }

    static String rm(Long sen) {
        return sen == null ? "0.00" : rm(sen.longValue());
    }

    static String rm(long sen) {
        return String.format(Locale.ROOT, "%.2f", sen / 100.0);
    }

    private void notifyExpert(ExpertProfile expert, String subject, String text) {
        try {
            mailer.send(expert.getEmail(), subject, text);
        } catch (RuntimeException ex) {
            log.warn("expert notification email failed ({})", ex.getClass().getSimpleName());
        }
    }

    private void audit(Tenant tenant, String actor, String action, String target, String detail) {
        audit(tenant == null ? null : tenant.getId(),
                tenant == null ? null : tenant.getCode(), actor, action, target, detail);
    }

    private void audit(Long tenantId, String tenantCode, String actor,
                       String action, String target, String detail) {
        try {
            PlatformAuditLog row = new PlatformAuditLog();
            row.setTenantId(tenantId);
            row.setTenantCode(tenantCode);
            row.setActor(limit(actor == null ? "" : actor, 160));
            row.setAction(limit(action, 48));
            row.setTarget(limit(target, 64));
            row.setDetail(limit(detail == null ? "" : detail, 500));
            auditLogs.save(row);
        } catch (RuntimeException ex) {
            log.warn("marketplace audit failed ({})", ex.getClass().getSimpleName());
        }
    }

    private String baseUrl() {
        String base = appProperties.getPublicBaseUrl();
        if (base == null || base.trim().isEmpty()) return "https://antcore.ai";
        String trimmed = base.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", Byte.valueOf(b)));
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    static String bearer(String authorization) {
        if (authorization == null) return "";
        String value = authorization.trim();
        return value.toLowerCase(Locale.ROOT).startsWith("bearer ")
                ? value.substring(7).trim() : value;
    }

    static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    static String safe(String value) {
        return value == null ? "" : value;
    }

    static String firstNonBlank(String first, String fallback) {
        if (first != null && !first.trim().isEmpty()) return first.trim();
        return fallback == null ? "" : fallback.trim();
    }

    static String limit(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    static List<String> splitCsv(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) return out;
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !out.contains(trimmed)) out.add(trimmed);
        }
        return out;
    }

    static List<String> splitLines(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) return out;
        for (String part : raw.split("\\r?\\n")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static List<String> cleanList(Object raw) {
        List<String> out = new ArrayList<String>();
        if (raw instanceof List) {
            for (Object item : (List<Object>) raw) {
                String value = str(item).trim();
                if (!value.isEmpty() && !out.contains(value)) out.add(limit(value, 200));
            }
        } else if (raw != null) {
            for (String part : str(raw).split("[,\\n]")) {
                String value = part.trim();
                if (!value.isEmpty() && !out.contains(value)) out.add(limit(value, 200));
            }
        }
        return out;
    }

    static Long senOrNull(Object raw) {
        if (raw == null) return null;
        String text = str(raw).trim();
        if (text.isEmpty()) return null;
        try {
            double rmValue = Double.parseDouble(text);
            if (rmValue < 0) throw new IllegalArgumentException("Amount cannot be negative.");
            long sen = Math.round(rmValue * 100.0);
            return sen <= 0 ? null : Long.valueOf(sen);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Amount must be a number in RM.");
        }
    }

    static Long longOrNull(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number) return Long.valueOf(((Number) raw).longValue());
        String text = str(raw).trim();
        if (text.isEmpty()) return null;
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static int intOr(Object raw, int fallback) {
        Long value = longOrNull(raw);
        return value == null ? fallback : value.intValue();
    }
}
