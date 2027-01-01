package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaCampaign;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaCampaignRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.Event;
import com.stripe.model.Invoice;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Customer payments: staff-approved deposit/full Stripe Checkout links for a
 * booking, promo or campaign, paid into the TENANT's own Stripe account.
 *
 * Rules that never bend:
 * - Amount is set and approved by staff at creation; the bot only ever sends
 *   a link whose amount still equals the approved amount (botMaySend).
 * - No card data touches this server: Stripe hosts Checkout; we store ids,
 *   status, method type, invoice/receipt links only.
 * - Mock links exist only when APP_MOCK_PAYMENT is explicitly on, and are
 *   labelled mock everywhere. Unconfigured Stripe is a clear setup error,
 *   never a silent fake success.
 * - FPX / GrabPay are offered when the tenant enables them; if Stripe says a
 *   method is not enabled on that account, we retry card-only and record why.
 */
@Service
public class CustomerPaymentService {

    private static final Logger log = LoggerFactory.getLogger(CustomerPaymentService.class);
    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
    public static final List<String> KNOWN_METHODS = Arrays.asList("card", "fpx", "grabpay");

    private final CustomerPaymentRepository payments;
    private final TenantRepository tenants;
    private final LeadRepository leads;
    private final BookingRequestRepository bookings;
    private final PromotionRepository promotions;
    private final WaCampaignRepository campaigns;
    private final ModelKeyCrypto crypto;
    private final AppProperties appProperties;

    public CustomerPaymentService(CustomerPaymentRepository payments,
                                  TenantRepository tenants,
                                  LeadRepository leads,
                                  BookingRequestRepository bookings,
                                  PromotionRepository promotions,
                                  WaCampaignRepository campaigns,
                                  ModelKeyCrypto crypto,
                                  AppProperties appProperties) {
        this.payments = payments;
        this.tenants = tenants;
        this.leads = leads;
        this.bookings = bookings;
        this.promotions = promotions;
        this.campaigns = campaigns;
        this.crypto = crypto;
        this.appProperties = appProperties;
    }

    private BookingServiceItemRepository serviceItems;
    private GoogleCalendarService googleCalendar;

    @Autowired(required = false)
    public void setServiceItems(BookingServiceItemRepository serviceItems) {
        this.serviceItems = serviceItems;
    }

    @Autowired(required = false)
    public void setGoogleCalendar(GoogleCalendarService googleCalendar) {
        this.googleCalendar = googleCalendar;
    }

    private IntegrationService integrationService;

    @Autowired(required = false)
    public void setIntegrationService(IntegrationService integrationService) {
        this.integrationService = integrationService;
    }

    public boolean mockEnabled() {
        return appProperties.getMockPayment().isEnabled();
    }

    // ---------- tenant Stripe config ----------

    @Transactional(readOnly = true)
    public Map<String, Object> configStatus(Tenant tenant) {
        boolean secretSet = notBlank(tenant.getStripePaymentsSecretEnc());
        boolean webhookSet = notBlank(tenant.getStripePaymentsWebhookSecretEnc());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("configured", Boolean.valueOf(secretSet && webhookSet));
        out.put("secretKeySet", Boolean.valueOf(secretSet));
        out.put("webhookSecretSet", Boolean.valueOf(webhookSet));
        out.put("mockPayment", Boolean.valueOf(mockEnabled()));
        out.put("methods", methodsOf(tenant));
        out.put("depositPercent", Integer.valueOf(depositPercentOf(tenant)));
        out.put("depositRule", depositRuleView(tenant));
        out.put("gateway", gatewayView(tenant));
        out.put("tenantName", tenant.getName());
        out.put("currency", "MYR");
        out.put("webhookUrl", baseUrl() + "/api/payments/webhook/stripe");
        out.put("setupSteps", setupSteps(tenant));
        return out;
    }

    static List<String> setupSteps(Tenant tenant) {
        return Arrays.asList(
                "In your own Stripe Dashboard (dashboard.stripe.com), activate payments and enable FPX / GrabPay under Settings > Payments if you want them.",
                "Developers > API keys: copy your Secret key (sk_live_... or a restricted rk_live_... with Checkout Sessions, Payment Intents, Refunds, Invoices and Charges write/read) and paste it here. It is encrypted on the server and never shown again.",
                "Developers > Webhooks > Add endpoint: paste the generic webhook URL shown here (the same URL for every company - AntcoreAI resolves your company from the payment metadata and your Stripe account signing secret), select checkout.session.completed, checkout.session.async_payment_succeeded, checkout.session.async_payment_failed, checkout.session.expired and charge.refunded, then paste that endpoint's signing secret (whsec_...) here. Replace any old company-specific webhook endpoint in Stripe; it no longer works.",
                "Create a test deposit link below and pay it; the payment turns PAID here only after Stripe's signed webhook arrives.");
    }

    @Transactional
    public Map<String, Object> saveConfig(Tenant tenant, String secretKey, String webhookSecret,
                                          List<String> methods, Integer depositPercent) {
        if (notBlank(secretKey)) {
            String key = secretKey.trim();
            if (!key.startsWith("sk_") && !key.startsWith("rk_")) {
                throw new IllegalArgumentException(
                        "That does not look like a Stripe secret key (sk_... or rk_...). Nothing was saved.");
            }
            tenant.setStripePaymentsSecretEnc(crypto.encrypt(key));
        }
        if (notBlank(webhookSecret)) {
            String secret = webhookSecret.trim();
            if (!secret.startsWith("whsec_")) {
                throw new IllegalArgumentException(
                        "That does not look like a Stripe webhook signing secret (whsec_...). Nothing was saved.");
            }
            tenant.setStripePaymentsWebhookSecretEnc(crypto.encrypt(secret));
        }
        if (methods != null) {
            tenant.setPaymentsMethods(String.join(",", normalizeMethods(methods)));
        }
        if (depositPercent != null) {
            int pct = depositPercent.intValue();
            if (pct < 1 || pct > 100) {
                throw new IllegalArgumentException("Deposit percent must be between 1 and 100.");
            }
            tenant.setPaymentsDepositPercent(Integer.valueOf(pct));
        }
        tenants.save(tenant);
        return configStatus(tenant);
    }

    // ---------- deposit rule (Payments page mock) ----------

    public static final String DEPOSIT_FIXED = "FIXED";
    public static final String DEPOSIT_PERCENT = "PERCENT";
    public static final String DEPOSIT_NONE = "NONE";

    static String depositTypeOf(Tenant tenant) {
        String type = tenant.getPaymentsDepositType();
        if (DEPOSIT_FIXED.equals(type) || DEPOSIT_PERCENT.equals(type)) {
            return type;
        }
        return DEPOSIT_NONE;
    }

    static boolean sendAfterConfirmOf(Tenant tenant) {
        return tenant.getPaymentsDepositSendAfterConfirm() == null
                || tenant.getPaymentsDepositSendAfterConfirm().booleanValue();
    }

    static boolean autoRefund24hOf(Tenant tenant) {
        return tenant.getPaymentsDepositAutoRefund24h() != null
                && tenant.getPaymentsDepositAutoRefund24h().booleanValue();
    }

    static boolean releaseUnpaidOf(Tenant tenant) {
        return tenant.getPaymentsDepositReleaseUnpaid() != null
                && tenant.getPaymentsDepositReleaseUnpaid().booleanValue();
    }

    static int releaseHoursOf(Tenant tenant) {
        Integer hours = tenant.getPaymentsDepositReleaseHours();
        return hours == null || hours.intValue() < 1 || hours.intValue() > 72 ? 3 : hours.intValue();
    }

    static int payWithinMinutesOf(Tenant tenant) {
        Integer m = tenant.getPaymentsDepositPayWithinMinutes();
        return m == null || m.intValue() < 5 ? 60 : m.intValue();
    }

    static int freeCancelHoursOf(Tenant tenant) {
        Integer h = tenant.getPaymentsDepositFreeCancelHours();
        return h == null || h.intValue() < 0 ? 24 : h.intValue();
    }

    static String attendanceModeOf(Tenant tenant) {
        String mode = tenant.getPaymentsDepositAttendanceMode();
        return "APPLY".equals(mode) || "CHOICE".equals(mode) ? mode : "REFUND";
    }

    static boolean firstBookingFreeOf(Tenant tenant) {
        return tenant.getPaymentsDepositFirstBookingFree() != null
                && tenant.getPaymentsDepositFirstBookingFree().booleanValue();
    }

    static boolean repeatNoShowRequiredOf(Tenant tenant) {
        return tenant.getPaymentsDepositRepeatNoShowRequired() == null
                || tenant.getPaymentsDepositRepeatNoShowRequired().booleanValue();
    }

    public Map<String, Object> depositRuleView(Tenant tenant) {
        Map<String, Object> rule = new LinkedHashMap<String, Object>();
        rule.put("type", depositTypeOf(tenant));
        rule.put("fixedRm", tenant.getPaymentsDepositFixedSen() == null ? Double.valueOf(50.0d)
                : Double.valueOf(tenant.getPaymentsDepositFixedSen().longValue() / 100.0d));
        rule.put("percent", Integer.valueOf(depositPercentOf(tenant)));
        rule.put("sendAfterConfirm", Boolean.valueOf(sendAfterConfirmOf(tenant)));
        rule.put("autoRefund24h", Boolean.valueOf(autoRefund24hOf(tenant)));
        rule.put("releaseUnpaid", Boolean.valueOf(releaseUnpaidOf(tenant)));
        rule.put("releaseHours", Integer.valueOf(releaseHoursOf(tenant)));
        rule.put("payWithinMinutes", Integer.valueOf(payWithinMinutesOf(tenant)));
        rule.put("freeCancelHours", Integer.valueOf(freeCancelHoursOf(tenant)));
        rule.put("attendanceMode", attendanceModeOf(tenant));
        rule.put("firstBookingFree", Boolean.valueOf(firstBookingFreeOf(tenant)));
        rule.put("repeatNoShowRequired", Boolean.valueOf(repeatNoShowRequiredOf(tenant)));
        return rule;
    }

    /** Honest gateway state: tenant Stripe is real; Billplz is not wired per-tenant yet. */
    public Map<String, Object> gatewayView(Tenant tenant) {
        boolean stripe = notBlank(tenant.getStripePaymentsSecretEnc())
                && notBlank(tenant.getStripePaymentsWebhookSecretEnc());
        Map<String, Object> gateway = new LinkedHashMap<String, Object>();
        gateway.put("stripeConnected", Boolean.valueOf(stripe));
        gateway.put("billplzConnected", Boolean.FALSE);
        gateway.put("label", stripe ? "Stripe connected" : "Stripe not set up yet");
        return gateway;
    }

    @Transactional
    public Map<String, Object> saveDepositRule(Tenant tenant, Map<String, Object> body) {
        Map<String, Object> safe = body == null ? new LinkedHashMap<String, Object>() : body;
        String type = str(safe.get("type"));
        type = type == null ? DEPOSIT_NONE : type.trim().toUpperCase(Locale.ROOT);
        if (!DEPOSIT_FIXED.equals(type) && !DEPOSIT_PERCENT.equals(type) && !DEPOSIT_NONE.equals(type)) {
            throw new IllegalArgumentException("Deposit type must be Fixed RM, % of price, or No deposit.");
        }
        if (DEPOSIT_FIXED.equals(type)) {
            long fixedSen = senFromRm(safe.get("fixedRm"));
            if (fixedSen < 100L) {
                throw new IllegalArgumentException("Fixed deposit must be at least RM1.00 (Stripe MYR minimum).");
            }
            tenant.setPaymentsDepositFixedSen(Long.valueOf(fixedSen));
        } else if (safe.get("fixedRm") != null && notBlank(String.valueOf(safe.get("fixedRm")))) {
            tenant.setPaymentsDepositFixedSen(Long.valueOf(senFromRm(safe.get("fixedRm"))));
        }
        if (safe.get("percent") != null && notBlank(String.valueOf(safe.get("percent")))) {
            int pct = Integer.parseInt(String.valueOf(safe.get("percent")).trim());
            if (pct < 1 || pct > 100) {
                throw new IllegalArgumentException("Deposit percent must be between 1 and 100.");
            }
            tenant.setPaymentsDepositPercent(Integer.valueOf(pct));
        }
        tenant.setPaymentsDepositType(type);
        if (safe.containsKey("sendAfterConfirm")) {
            tenant.setPaymentsDepositSendAfterConfirm(Boolean.valueOf(boolVal(safe.get("sendAfterConfirm"))));
        }
        if (safe.containsKey("autoRefund24h")) {
            tenant.setPaymentsDepositAutoRefund24h(Boolean.valueOf(boolVal(safe.get("autoRefund24h"))));
        }
        if (safe.containsKey("releaseUnpaid")) {
            tenant.setPaymentsDepositReleaseUnpaid(Boolean.valueOf(boolVal(safe.get("releaseUnpaid"))));
        }
        if (safe.get("releaseHours") != null && notBlank(String.valueOf(safe.get("releaseHours")))) {
            int hours = Integer.parseInt(String.valueOf(safe.get("releaseHours")).trim());
            if (hours < 1 || hours > 72) {
                throw new IllegalArgumentException("Release window must be between 1 and 72 hours.");
            }
            tenant.setPaymentsDepositReleaseHours(Integer.valueOf(hours));
            if (safe.get("payWithinMinutes") == null) {
                tenant.setPaymentsDepositPayWithinMinutes(Integer.valueOf(hours * 60));
            }
        }
        if (safe.get("payWithinMinutes") != null && notBlank(String.valueOf(safe.get("payWithinMinutes")))) {
            int minutes = Integer.parseInt(String.valueOf(safe.get("payWithinMinutes")).trim());
            if (minutes < 5) throw new IllegalArgumentException("Pay-within window must be at least 5 minutes.");
            tenant.setPaymentsDepositPayWithinMinutes(Integer.valueOf(minutes));
            tenant.setPaymentsDepositReleaseHours(Integer.valueOf(Math.max(1, (minutes + 59) / 60)));
        }
        if (safe.get("freeCancelHours") != null && notBlank(String.valueOf(safe.get("freeCancelHours")))) {
            int hours = Integer.parseInt(String.valueOf(safe.get("freeCancelHours")).trim());
            if (hours < 0) throw new IllegalArgumentException("Free-cancel window cannot be negative.");
            tenant.setPaymentsDepositFreeCancelHours(Integer.valueOf(hours));
            tenant.setPaymentsDepositAutoRefund24h(Boolean.TRUE);
        }
        if (safe.get("attendanceMode") != null && notBlank(String.valueOf(safe.get("attendanceMode")))) {
            String mode = String.valueOf(safe.get("attendanceMode")).trim().toUpperCase(Locale.ROOT);
            if (!"REFUND".equals(mode) && !"APPLY".equals(mode) && !"CHOICE".equals(mode)) {
                throw new IllegalArgumentException("On attendance must be refund, apply to bill, or customer chooses.");
            }
            tenant.setPaymentsDepositAttendanceMode(mode);
        }
        if (safe.containsKey("firstBookingFree")) {
            tenant.setPaymentsDepositFirstBookingFree(Boolean.valueOf(boolVal(safe.get("firstBookingFree"))));
        }
        if (safe.containsKey("repeatNoShowRequired")) {
            tenant.setPaymentsDepositRepeatNoShowRequired(Boolean.valueOf(boolVal(safe.get("repeatNoShowRequired"))));
        }
        tenants.save(tenant);
        return configStatus(tenant);
    }

    static boolean boolVal(Object raw) {
        return raw instanceof Boolean ? ((Boolean) raw).booleanValue()
                : raw != null && "true".equalsIgnoreCase(String.valueOf(raw).trim());
    }

    /**
     * Deposit amount for a confirmed booking under the rule, in sen.
     * FIXED = configured amount. PERCENT = percent of the matched service
     * price (Booking calendar > Services); no priced service -> 0, and the
     * caller must not invent an amount. NONE -> 0.
     */
    long depositSenFor(Tenant tenant, BookingRequest booking) {
        String type = depositTypeOf(tenant);
        if (DEPOSIT_FIXED.equals(type)) {
            Long fixed = tenant.getPaymentsDepositFixedSen();
            return fixed == null ? 0L : fixed.longValue();
        }
        if (DEPOSIT_PERCENT.equals(type)) {
            BookingServiceItem svc = serviceFor(tenant, booking);
            if (svc == null || svc.getPriceSen() == null || svc.getPriceSen().longValue() <= 0) {
                return 0L;
            }
            return Math.round(svc.getPriceSen().longValue() * depositPercentOf(tenant) / 100.0d);
        }
        return 0L;
    }

    private BookingServiceItem serviceFor(Tenant tenant, BookingRequest booking) {
        if (serviceItems == null || booking == null) {
            return null;
        }
        if (booking.getServiceId() != null) {
            BookingServiceItem byId = serviceItems.findById(booking.getServiceId()).orElse(null);
            if (byId != null && tenant.getId().equals(byId.getTenantId())) {
                return byId;
            }
        }
        String needle = booking.getTreatment() == null ? ""
                : booking.getTreatment().trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            return null;
        }
        for (BookingServiceItem svc : serviceItems.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (!svc.isActive()) continue;
            String name = svc.getName() == null ? "" : svc.getName().trim().toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && (needle.contains(name) || name.contains(needle))) {
                return svc;
            }
        }
        return null;
    }

    /**
     * Team just confirmed a booking: create the deposit link under the rule
     * and return the customer message to send in their own chat, or null
     * when no deposit applies. Never fails the confirmation: unconfigured
     * Stripe / unpriced %-service returns an honest team-will-send note and
     * creates no fake link. Idempotent per booking (pending/paid deposit
     * already exists -> no second link).
     */
    @Transactional
    public String onBookingConfirmed(Tenant tenant, BookingRequest booking) {
        if (booking == null || !BookingRequest.CONFIRMED.equals(booking.getStatus())) {
            return null;
        }
        if (!sendAfterConfirmOf(tenant)) {
            return null;
        }
        boolean repeatRisk = repeatNoShowRequiredOf(tenant) && noShowCount(tenant, booking) >= 1;
        if (DEPOSIT_NONE.equals(depositTypeOf(tenant)) && !repeatRisk) {
            return null;
        }
        if (firstBookingFreeOf(tenant) && !repeatRisk && priorBookingCount(tenant, booking) == 0) {
            return null;
        }
        for (CustomerPayment existing : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (booking.getId() != null && booking.getId().equals(existing.getBookingId())
                    && CustomerPayment.DEPOSIT.equals(existing.getKind())
                    && (CustomerPayment.PENDING.equals(existing.getStatus())
                        || CustomerPayment.PAID.equals(existing.getStatus()))) {
                return null;
            }
        }
        long depositSen = depositSenFor(tenant, booking);
        if (depositSen < 100L && repeatRisk && tenant.getPaymentsDepositFixedSen() != null) {
            depositSen = tenant.getPaymentsDepositFixedSen().longValue();
        }
        if (depositSen < 100L && repeatRisk) {
            depositSen = 5000L;
        }
        String treatment = notBlank(booking.getTreatment()) ? booking.getTreatment().trim() : "your booking";
        if (depositSen < 100L) {
            return "Our team will send you the deposit payment link for " + treatment
                    + " shortly to lock in your slot. Please do not send card details in this chat.";
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("kind", CustomerPayment.DEPOSIT);
        body.put("amountRm", Double.valueOf(depositSen / 100.0d));
        body.put("bookingId", booking.getId());
        if (booking.getLeadId() != null) {
            body.put("leadId", booking.getLeadId());
        }
        body.put("title", treatment + " deposit");
        BookingServiceItem svc = serviceFor(tenant, booking);
        if (svc != null && svc.getPriceSen() != null && svc.getPriceSen().longValue() >= depositSen) {
            body.put("totalRm", Double.valueOf(svc.getPriceSen().longValue() / 100.0d));
        }
        Map<String, Object> created;
        try {
            created = create(tenant, "deposit-rule", body);
        } catch (RuntimeException ex) {
            log.warn("deposit link on confirm failed tenant={} booking={}: {}",
                    tenant.getId(), booking.getId(), ex.getMessage());
            return "Our team will send you the deposit payment link for " + treatment
                    + " shortly to lock in your slot. Please do not send card details in this chat.";
        }
        // Pay-within window shortens the link expiry (Stripe session is
        // capped at creation too; see create()).
        Long paymentId = longOrNull(created.get("id"));
        if (paymentId != null) {
            CustomerPayment payment = payments.findById(paymentId).orElse(null);
            if (payment != null) {
                payment.setExpiresAt(Instant.now().plus(payWithinMinutesOf(tenant), ChronoUnit.MINUTES));
                payments.save(payment);
            }
        }
        String name = notBlank(booking.getName()) ? booking.getName().trim() : "there";
        String attendance = "APPLY".equals(attendanceModeOf(tenant))
                ? "applied to your final bill when you attend"
                : "CHOICE".equals(attendanceModeOf(tenant))
                    ? "refunded or applied to your bill when you attend - your choice"
                    : "refunded to your original payment method when you attend";
        return "Hi " + name + ", good news - your " + treatment
                + " slot is confirmed by our team 🎉 To lock it in, please pay the "
                + rm(depositSen) + " deposit within "
                + (payWithinMinutesOf(tenant) % 60 == 0
                    ? (payWithinMinutesOf(tenant) / 60) + " hour(s)"
                    : payWithinMinutesOf(tenant) + " minutes")
                + ": " + created.get("checkoutUrl")
                + "\nCancel at least " + freeCancelHoursOf(tenant)
                + " hours before and it's fully refunded. When you attend, it's " + attendance + ".";
    }

    /**
     * Booking cancelled: auto-refund a paid deposit when the rule is on and
     * the slot was >24h away; inside 24h the deposit is forfeited. Pending
     * links are cancelled. Returns a short outcome for logs/UI, never throws.
     */
    @Transactional
    public String onBookingCancelled(Tenant tenant, BookingRequest booking) {
        if (booking == null || booking.getId() == null) {
            return null;
        }
        Instant slot = booking.getSlotStart();
        boolean moreThan24h = slot == null
                || slot.isAfter(Instant.now().plus(freeCancelHoursOf(tenant), ChronoUnit.HOURS));
        String outcome = null;
        for (CustomerPayment payment : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (!booking.getId().equals(payment.getBookingId())
                    || !CustomerPayment.DEPOSIT.equals(payment.getKind())) {
                continue;
            }
            try {
                if (CustomerPayment.PENDING.equals(payment.getStatus())) {
                    cancel(tenant, payment.getId());
                    outcome = "pending deposit link cancelled";
                } else if (CustomerPayment.PAID.equals(payment.getStatus())
                        || CustomerPayment.PARTIALLY_REFUNDED.equals(payment.getStatus())) {
                    if ((autoRefund24hOf(tenant) || freeCancelHoursOf(tenant) > 0) && moreThan24h) {
                        refund(tenant, payment.getId(), null);
                        outcome = "deposit auto-refunded (cancelled before free-cancel window)";
                    } else if (!moreThan24h) {
                        payment.setStatus(CustomerPayment.FORFEITED);
                        payment.setUpdatedAt(Instant.now());
                        payments.save(payment);
                        outcome = "deposit forfeited (cancelled inside free-cancel window)";
                    }
                }
            } catch (RuntimeException ex) {
                log.warn("deposit on cancel failed payment={}: {}", payment.getId(), ex.getMessage());
                outcome = "deposit action failed: " + ex.getMessage();
            }
        }
        return outcome;
    }

    /** Team marks a confirmed booking no-show: paid deposit forfeits. */
    @Transactional
    public Map<String, Object> markNoShow(Tenant tenant, Long paymentId) {
        CustomerPayment payment = require(tenant, paymentId);
        if (!CustomerPayment.DEPOSIT.equals(payment.getKind())) {
            throw new IllegalArgumentException("Only a booking deposit can be forfeited for a no-show.");
        }
        if (!CustomerPayment.PAID.equals(payment.getStatus())
                && !CustomerPayment.PARTIALLY_REFUNDED.equals(payment.getStatus())) {
            throw new IllegalArgumentException("Only a paid deposit can be forfeited for a no-show.");
        }
        if (payment.isMock()) {
            throw new IllegalArgumentException("A mock deposit cannot mark a real booking no-show.");
        }
        if (payment.getBookingId() != null) {
            BookingRequest linked = bookings.findById(payment.getBookingId()).orElse(null);
            if (linked == null || !tenant.getId().equals(linked.getTenantId())
                    || !BookingRequest.CONFIRMED.equals(linked.getStatus())) {
                throw new IllegalArgumentException("Only a confirmed booking can be marked no-show.");
            }
            if (linked.getSlotStart() != null && linked.getSlotStart().isAfter(Instant.now())) {
                throw new IllegalArgumentException("That booking has not started yet - it cannot be a no-show yet.");
            }
        }
        payment.setStatus(CustomerPayment.FORFEITED);
        payment.setUpdatedAt(Instant.now());
        payments.save(payment);
        if (payment.getBookingId() != null) {
            BookingRequest booking = bookings.findById(payment.getBookingId()).orElse(null);
            if (booking != null && tenant.getId().equals(booking.getTenantId())
                    && BookingRequest.CONFIRMED.equals(booking.getStatus())) {
                booking.setStatus(BookingRequest.NO_SHOW);
                bookings.save(booking);
            }
        }
        return view(payment);
    }


    long priorBookingCount(Tenant tenant, BookingRequest booking) {
        long count = 0;
        for (BookingRequest other : bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (booking.getId() != null && booking.getId().equals(other.getId())) continue;
            boolean same = (booking.getLeadId() != null && booking.getLeadId().equals(other.getLeadId()))
                    || (notBlank(booking.getWaUser()) && booking.getWaUser().equals(other.getWaUser()));
            if (same) count++;
        }
        return count;
    }

    long noShowCount(Tenant tenant, BookingRequest booking) {
        long count = 0;
        for (BookingRequest other : bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            boolean same = (booking.getLeadId() != null && booking.getLeadId().equals(other.getLeadId()))
                    || (notBlank(booking.getWaUser()) && booking.getWaUser().equals(other.getWaUser()));
            if (same && BookingRequest.NO_SHOW.equals(other.getStatus())) count++;
        }
        return count;
    }

    /** Customer attended: refund or apply the deposit per rule/choice. */
    @Transactional
    public Map<String, Object> markAttended(Tenant tenant, Long paymentId, String choice) {
        CustomerPayment payment = require(tenant, paymentId);
        if (!CustomerPayment.DEPOSIT.equals(payment.getKind())) {
            throw new IllegalArgumentException("Only a booking deposit can be settled on attendance.");
        }
        if (!CustomerPayment.PAID.equals(payment.getStatus())
                && !CustomerPayment.PARTIALLY_REFUNDED.equals(payment.getStatus())) {
            throw new IllegalArgumentException("Only a paid deposit can be refunded/applied on attendance.");
        }
        String mode = attendanceModeOf(tenant);
        if ("CHOICE".equals(mode) && choice != null && !choice.trim().isEmpty()) {
            mode = choice.trim().toUpperCase(Locale.ROOT);
        }
        if ("APPLY".equals(mode)) {
            payment.setStatus(CustomerPayment.APPLIED);
            payment.setUpdatedAt(Instant.now());
            payments.save(payment);
        } else {
            refund(tenant, paymentId, null);
            payment = require(tenant, paymentId);
        }
        if (payment.getBookingId() != null) {
            BookingRequest booking = bookings.findById(payment.getBookingId()).orElse(null);
            if (booking != null && tenant.getId().equals(booking.getTenantId())
                    && BookingRequest.CONFIRMED.equals(booking.getStatus())) {
                booking.setStatus(BookingRequest.COMPLETED);
                bookings.save(booking);
            }
        }
        Map<String, Object> out = view(payment);
        out.put("attendanceMode", mode);
        return out;
    }

    /** Repeat no-show risk rows from real booking/payment history. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> riskFlags(Tenant tenant) {
        Map<String, Map<String, Object>> byCustomer = new LinkedHashMap<String, Map<String, Object>>();
        for (BookingRequest booking : bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            String key = booking.getLeadId() != null ? "lead:" + booking.getLeadId()
                    : "wa:" + String.valueOf(booking.getWaUser());
            Map<String, Object> row = byCustomer.get(key);
            if (row == null) {
                row = new LinkedHashMap<String, Object>();
                row.put("name", notBlank(booking.getName()) ? booking.getName() : "Customer");
                row.put("bookings", Integer.valueOf(0));
                row.put("noShows", Integer.valueOf(0));
                row.put("forfeited", Integer.valueOf(0));
                row.put("refunded", Integer.valueOf(0));
                row.put("earlyCancels", Integer.valueOf(0));
                byCustomer.put(key, row);
            }
            row.put("bookings", Integer.valueOf(((Integer) row.get("bookings")).intValue() + 1));
            if (BookingRequest.NO_SHOW.equals(booking.getStatus())) {
                row.put("noShows", Integer.valueOf(((Integer) row.get("noShows")).intValue() + 1));
            }
            if (BookingRequest.CANCELLED.equals(booking.getStatus())) {
                row.put("earlyCancels", Integer.valueOf(((Integer) row.get("earlyCancels")).intValue() + 1));
            }
        }
        for (CustomerPayment payment : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (!CustomerPayment.DEPOSIT.equals(payment.getKind()) || payment.isMock()) continue;
            String key = payment.getLeadId() != null ? "lead:" + payment.getLeadId()
                    : "wa:" + String.valueOf(payment.getWaUser());
            Map<String, Object> row = byCustomer.get(key);
            if (row == null) continue;
            if (CustomerPayment.FORFEITED.equals(payment.getStatus())) {
                row.put("forfeited", Integer.valueOf(((Integer) row.get("forfeited")).intValue() + 1));
            }
            if (CustomerPayment.REFUNDED.equals(payment.getStatus())) {
                row.put("refunded", Integer.valueOf(((Integer) row.get("refunded")).intValue() + 1));
            }
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : byCustomer.values()) {
            int noShows = ((Integer) row.get("noShows")).intValue();
            int total = ((Integer) row.get("bookings")).intValue();
            if (noShows >= 1) {
                row.put("level", "HIGH RISK — deposit required");
                row.put("tone", "red");
            } else if (total >= 3) {
                row.put("level", "TRUSTED — deposit waived");
                row.put("tone", "green");
            } else {
                row.put("level", "NORMAL");
                row.put("tone", "grey");
            }
            out.add(row);
            if (out.size() >= 20) break;
        }
        return out;
    }

    /**
     * Release unpaid deposit slots: pending booking-deposit links past their
     * expiry turn EXPIRED and a still-confirmed future booking is cancelled
     * so the slot frees up. Runs on a schedule and on Payments list reads.
     */
    @Scheduled(fixedDelay = 300000L, initialDelay = 120000L)
    public void releaseUnpaidDepositsScheduled() {
        try {
            for (Tenant tenant : tenants.findAll()) {
                releaseUnpaidDeposits(tenant);
            }
        } catch (RuntimeException ex) {
            log.warn("release unpaid deposits failed: {}", ex.getMessage());
        }
    }

    @Transactional
    public int releaseUnpaidDeposits(Tenant tenant) {
        if (!releaseUnpaidOf(tenant)) {
            return 0;
        }
        int released = 0;
        Instant now = Instant.now();
        for (CustomerPayment payment : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (!CustomerPayment.PENDING.equals(payment.getStatus())
                    || !CustomerPayment.DEPOSIT.equals(payment.getKind())
                    || payment.getBookingId() == null
                    || payment.getExpiresAt() == null
                    || payment.getExpiresAt().isAfter(now)) {
                continue;
            }
            payment.setStatus(CustomerPayment.EXPIRED);
            payment.setUpdatedAt(now);
            payments.save(payment);
            BookingRequest booking = bookings.findById(payment.getBookingId()).orElse(null);
            if (booking != null && tenant.getId().equals(booking.getTenantId())
                    && BookingRequest.CONFIRMED.equals(booking.getStatus())
                    && (booking.getSlotStart() == null || booking.getSlotStart().isAfter(now))) {
                if (googleCalendar != null) {
                    try {
                        googleCalendar.deleteEvent(tenant, booking);
                    } catch (RuntimeException ex) {
                        log.warn("google delete on deposit release failed: {}", ex.getMessage());
                    }
                }
                booking.setStatus(BookingRequest.CANCELLED);
                booking.setCancelledAt(now);
                booking.setHoldExpiresAt(null);
                bookings.save(booking);
                released++;
            }
        }
        return released;
    }

    @Transactional
    public Map<String, Object> clearConfig(Tenant tenant) {
        tenant.setStripePaymentsSecretEnc(null);
        tenant.setStripePaymentsWebhookSecretEnc(null);
        tenants.save(tenant);
        return configStatus(tenant);
    }

    static List<String> normalizeMethods(List<String> raw) {
        List<String> out = new ArrayList<String>();
        if (raw != null) {
            for (String item : raw) {
                String method = item == null ? "" : item.trim().toLowerCase(Locale.ROOT);
                if (KNOWN_METHODS.contains(method) && !out.contains(method)) {
                    out.add(method);
                }
            }
        }
        if (out.isEmpty()) {
            out.add("card");
        }
        if (!out.contains("card")) {
            out.add(0, "card");
        }
        return out;
    }

    List<String> methodsOf(Tenant tenant) {
        String stored = tenant.getPaymentsMethods();
        if (!notBlank(stored)) {
            return new ArrayList<String>(KNOWN_METHODS);
        }
        return normalizeMethods(Arrays.asList(stored.split(",")));
    }

    static int depositPercentOf(Tenant tenant) {
        Integer pct = tenant.getPaymentsDepositPercent();
        return pct == null || pct.intValue() < 1 || pct.intValue() > 100 ? 30 : pct.intValue();
    }

    private String secretKeyOf(Tenant tenant) {
        if (!notBlank(tenant.getStripePaymentsSecretEnc())) {
            return null;
        }
        return crypto.decrypt(tenant.getStripePaymentsSecretEnc());
    }

    // ---------- create link (staff-approved amount) ----------

    @Transactional
    public Map<String, Object> create(Tenant tenant, String approvedBy, Map<String, Object> body) {
        if (!notBlank(approvedBy)) {
            throw new IllegalArgumentException("A staff member must approve the amount before a payment link is created.");
        }
        long amountSen = senFromRm(body.get("amountRm"));
        if (amountSen < 100L) {
            throw new IllegalArgumentException("Amount must be at least RM1.00 (Stripe MYR minimum). No link was created.");
        }
        String kind = CustomerPayment.DEPOSIT.equalsIgnoreCase(str(body.get("kind")))
                ? CustomerPayment.DEPOSIT : CustomerPayment.FULL;
        Long totalSen = null;
        if (body.get("totalRm") != null && notBlank(String.valueOf(body.get("totalRm")))) {
            totalSen = Long.valueOf(senFromRm(body.get("totalRm")));
            if (totalSen.longValue() < amountSen) {
                throw new IllegalArgumentException("Total price cannot be less than the amount to pay now.");
            }
        }
        CustomerPayment payment = new CustomerPayment();
        payment.setTenantId(tenant.getId());
        payment.setKind(kind);
        payment.setAmountSen(amountSen);
        payment.setApprovedAmountSen(amountSen);
        payment.setApprovedBy(approvedBy.trim());
        payment.setApprovedAt(Instant.now());
        payment.setTotalSen(totalSen);
        payment.setCurrency("MYR");

        Lead lead = resolveLead(tenant, body);
        if (lead != null) {
            payment.setLeadId(lead.getId());
            payment.setWaUser(lead.getWaUser());
            payment.setCustomerName(lead.getName());
        } else if (notBlank(str(body.get("waUser")))) {
            payment.setWaUser(str(body.get("waUser")).trim());
        }
        if (notBlank(str(body.get("customerName")))) {
            payment.setCustomerName(str(body.get("customerName")).trim());
        }

        String purpose = CustomerPayment.PURPOSE_GENERAL;
        Long bookingId = longOrNull(body.get("bookingId"));
        Long promotionId = longOrNull(body.get("promotionId"));
        Long campaignId = longOrNull(body.get("campaignId"));
        String defaultTitle = null;
        if (bookingId != null) {
            BookingRequest booking = bookings.findById(bookingId).orElse(null);
            if (booking == null || !tenant.getId().equals(booking.getTenantId())) {
                throw new IllegalArgumentException("That booking does not belong to this company.");
            }
            if (CustomerPayment.DEPOSIT.equals(kind)
                    && !BookingRequest.CONFIRMED.equals(booking.getStatus())
                    && !BookingRequest.COMPLETED.equals(booking.getStatus())) {
                throw new IllegalArgumentException(
                        "A deposit link can only be created after the team confirms the booking.");
            }
            payment.setBookingId(bookingId);
            payment.setBranchId(booking.getBranchId());
            if (payment.getLeadId() == null) {
                payment.setLeadId(booking.getLeadId());
            }
            if (!notBlank(payment.getWaUser())) {
                payment.setWaUser(booking.getWaUser());
            }
            if (!notBlank(payment.getCustomerName())) {
                payment.setCustomerName(booking.getName());
            }
            purpose = CustomerPayment.PURPOSE_BOOKING;
            defaultTitle = (CustomerPayment.DEPOSIT.equals(kind) ? "Booking deposit" : "Booking payment")
                    + (notBlank(booking.getTreatment()) ? " - " + booking.getTreatment().trim() : "");
        } else if (promotionId != null) {
            Promotion promo = promotions.findById(promotionId).orElse(null);
            if (promo == null || !tenant.getId().equals(promo.getTenantId())) {
                throw new IllegalArgumentException("That promotion does not belong to this company.");
            }
            payment.setPromotionId(promotionId);
            purpose = CustomerPayment.PURPOSE_PROMO;
            defaultTitle = promo.getTitle();
        } else if (campaignId != null) {
            WaCampaign campaign = campaigns.findById(campaignId).orElse(null);
            if (campaign == null || !tenant.getId().equals(campaign.getTenantId())) {
                throw new IllegalArgumentException("That campaign does not belong to this company.");
            }
            payment.setCampaignId(campaignId);
            if (campaign.getPromotionId() != null) {
                payment.setPromotionId(campaign.getPromotionId());
            }
            purpose = CustomerPayment.PURPOSE_CAMPAIGN;
            defaultTitle = campaign.getName();
        }
        payment.setPurpose(purpose);
        String title = notBlank(str(body.get("title"))) ? str(body.get("title")).trim() : defaultTitle;
        if (!notBlank(title)) {
            title = CustomerPayment.DEPOSIT.equals(kind) ? "Deposit" : "Payment";
        }
        payment.setTitle(title.length() > 255 ? title.substring(0, 255) : title);
        // Stripe Checkout sessions expire within 24h max; deposit links use
        // the pay-within window so link and release countdown agree.
        payment.setExpiresAt(CustomerPayment.DEPOSIT.equals(kind) && bookingId != null
                ? Instant.now().plus(Math.min(payWithinMinutesOf(tenant), 23 * 60), ChronoUnit.MINUTES)
                : Instant.now().plus(23, ChronoUnit.HOURS));

        String secret = secretKeyOf(tenant);
        if (mockEnabled()) {
            payment.setMock(true);
            payment.setMethodsOffered(String.join(",", methodsOf(tenant)));
            payment = payments.save(payment);
            payment.setCheckoutUrl(baseUrl() + "/payments?mockPayment=" + payment.getId());
            payment.setStripeSessionId("mock_cs_" + payment.getId());
            payment.setUpdatedAt(Instant.now());
            return view(payments.save(payment));
        }
        if (!notBlank(secret)) {
            throw new IllegalStateException("Stripe is not set up for this company yet. "
                    + "Add your Stripe secret key and webhook secret in Payments > Stripe setup, then create the link again. "
                    + "No link was created and no charge was made.");
        }
        payment = payments.save(payment);
        createCheckoutSession(tenant, secret, payment);
        return view(payments.save(payment));
    }

    private void createCheckoutSession(Tenant tenant, String secret, CustomerPayment payment) {
        List<String> methods = methodsOf(tenant);
        try {
            Session session = Session.create(sessionParams(tenant, payment, methods), options(secret));
            applySession(payment, session, methods, null);
        } catch (StripeException ex) {
            // Graceful FPX/e-wallet fallback: method not enabled on this Stripe
            // account -> retry card-only and say so on the payment record.
            if (methods.size() > 1 && isMethodNotEnabled(ex)) {
                List<String> cardOnly = Arrays.asList("card");
                try {
                    Session session = Session.create(sessionParams(tenant, payment, cardOnly), options(secret));
                    applySession(payment, session, cardOnly,
                            "FPX/GrabPay is not enabled on this Stripe account yet, so this link offers card only. "
                                    + "Enable them in Stripe Dashboard > Settings > Payments, then new links will include them.");
                    return;
                } catch (StripeException retryEx) {
                    throw checkoutFailed(retryEx);
                }
            }
            throw checkoutFailed(ex);
        }
    }

    private IllegalStateException checkoutFailed(StripeException ex) {
        log.warn("customer payment checkout failed code={}", ex.getCode());
        String detail = ex.getMessage() == null ? "" : ex.getMessage();
        if (detail.length() > 220) {
            detail = detail.substring(0, 220);
        }
        return new IllegalStateException("Stripe could not create the payment link"
                + (detail.isEmpty() ? "." : ": " + detail) + " No charge was made.");
    }

    static boolean isMethodNotEnabled(StripeException ex) {
        String message = (ex.getMessage() == null ? "" : ex.getMessage()).toLowerCase(Locale.ROOT);
        String code = ex.getCode() == null ? "" : ex.getCode().toLowerCase(Locale.ROOT);
        return message.contains("payment method") || message.contains("fpx")
                || message.contains("grabpay") || code.contains("payment_method");
    }

    private SessionCreateParams sessionParams(Tenant tenant, CustomerPayment payment, List<String> methods) {
        String description = payment.getTitle()
                + (CustomerPayment.DEPOSIT.equals(payment.getKind()) && payment.getTotalSen() != null
                ? " (deposit of " + rm(payment.getAmountSen()) + " toward " + rm(payment.getTotalSen().longValue()) + ")"
                : "");
        SessionCreateParams.Builder params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .setSuccessUrl(baseUrl() + "/payments?paid=" + payment.getId())
                .setCancelUrl(baseUrl() + "/payments?cancelled=" + payment.getId())
                .setClientReferenceId(String.valueOf(payment.getId()))
                .setExpiresAt(payment.getExpiresAt().getEpochSecond())
                .putMetadata("antcore_payment_id", String.valueOf(payment.getId()))
                .putMetadata("tenant_code", tenant.getCode())
                .putMetadata("antcore_tenant_id", String.valueOf(tenant.getId()))
                .putMetadata("kind", payment.getKind())
                .putMetadata("purpose", payment.getPurpose())
                .setInvoiceCreation(SessionCreateParams.InvoiceCreation.builder()
                        .setEnabled(true)
                        .setInvoiceData(SessionCreateParams.InvoiceCreation.InvoiceData.builder()
                                .setDescription(description)
                                .putMetadata("antcore_payment_id", String.valueOf(payment.getId()))
                                .putMetadata("tenant_code", tenant.getCode())
                                .putMetadata("antcore_tenant_id", String.valueOf(tenant.getId()))
                                .build())
                        .build())
                .setPaymentIntentData(SessionCreateParams.PaymentIntentData.builder()
                        .setDescription(description)
                        .putMetadata("antcore_payment_id", String.valueOf(payment.getId()))
                        .putMetadata("tenant_code", tenant.getCode())
                        .putMetadata("antcore_tenant_id", String.valueOf(tenant.getId()))
                        .build())
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency("myr")
                                .setUnitAmount(Long.valueOf(payment.getAmountSen()))
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName(payment.getTitle())
                                        .setDescription(description)
                                        .build())
                                .build())
                        .build());
        for (String method : methods) {
            params.addPaymentMethodType(methodType(method));
        }
        return params.build();
    }

    static SessionCreateParams.PaymentMethodType methodType(String method) {
        if ("fpx".equals(method)) {
            return SessionCreateParams.PaymentMethodType.FPX;
        }
        if ("grabpay".equals(method)) {
            return SessionCreateParams.PaymentMethodType.GRABPAY;
        }
        return SessionCreateParams.PaymentMethodType.CARD;
    }

    private void applySession(CustomerPayment payment, Session session, List<String> methods, String fallbackNote) {
        payment.setStripeSessionId(session.getId());
        payment.setCheckoutUrl(session.getUrl());
        payment.setMethodsOffered(String.join(",", methods));
        payment.setMethodFallbackNote(fallbackNote);
        if (session.getExpiresAt() != null) {
            payment.setExpiresAt(Instant.ofEpochSecond(session.getExpiresAt().longValue()));
        }
        payment.setUpdatedAt(Instant.now());
    }

    private Lead resolveLead(Tenant tenant, Map<String, Object> body) {
        Long leadId = longOrNull(body.get("leadId"));
        if (leadId != null) {
            Lead lead = leads.findById(leadId).orElse(null);
            if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
                throw new IllegalArgumentException("That customer does not belong to this company.");
            }
            return lead;
        }
        String waUser = str(body.get("waUser"));
        if (notBlank(waUser)) {
            return leads.findByTenantIdAndWaUser(tenant.getId(), waUser.trim()).orElse(null);
        }
        return null;
    }

    // ---------- cancel / refund / mock ----------

    @Transactional
    public Map<String, Object> cancel(Tenant tenant, Long id) {
        CustomerPayment payment = require(tenant, id);
        if (CustomerPayment.PAID.equals(payment.getStatus())
                || CustomerPayment.PARTIALLY_REFUNDED.equals(payment.getStatus())) {
            throw new IllegalArgumentException("This payment is already paid. Refund it instead of cancelling.");
        }
        if (!CustomerPayment.PENDING.equals(payment.getStatus())) {
            throw new IllegalArgumentException("Only a pending payment link can be cancelled.");
        }
        if (!payment.isMock() && notBlank(payment.getStripeSessionId())) {
            String secret = secretKeyOf(tenant);
            if (notBlank(secret)) {
                try {
                    Session session = Session.retrieve(payment.getStripeSessionId(), options(secret));
                    if ("open".equals(session.getStatus())) {
                        session.expire(options(secret));
                    }
                } catch (StripeException ex) {
                    log.warn("expire checkout session failed code={}", ex.getCode());
                }
            }
        }
        payment.setStatus(CustomerPayment.CANCELLED);
        payment.setUpdatedAt(Instant.now());
        return view(payments.save(payment));
    }

    @Transactional
    public Map<String, Object> refund(Tenant tenant, Long id, Object amountRmRaw) {
        CustomerPayment payment = require(tenant, id);
        if (!CustomerPayment.PAID.equals(payment.getStatus())
                && !CustomerPayment.PARTIALLY_REFUNDED.equals(payment.getStatus())) {
            throw new IllegalArgumentException("Only a paid payment can be refunded.");
        }
        long remaining = payment.getAmountSen() - payment.getRefundedSen();
        long refundSen = amountRmRaw == null || !notBlank(String.valueOf(amountRmRaw))
                ? remaining : senFromRm(amountRmRaw);
        if (refundSen <= 0 || refundSen > remaining) {
            throw new IllegalArgumentException("Refund must be between RM0.01 and " + rm(remaining) + ".");
        }
        if (payment.isMock()) {
            if (!mockEnabled()) {
                throw new IllegalStateException("This is a mock payment and mock payments are off. No refund was made.");
            }
            payment.setStripeRefundId("mock_re_" + payment.getId() + "_" + System.currentTimeMillis());
        } else {
            String secret = secretKeyOf(tenant);
            if (!notBlank(secret) || !notBlank(payment.getStripePaymentIntentId())) {
                throw new IllegalStateException("Stripe is not set up for this company, so the refund cannot be sent. No refund was made.");
            }
            try {
                Refund refund = Refund.create(RefundCreateParams.builder()
                        .setPaymentIntent(payment.getStripePaymentIntentId())
                        .setAmount(Long.valueOf(refundSen))
                        .putMetadata("antcore_payment_id", String.valueOf(payment.getId()))
                        .build(), options(secret));
                payment.setStripeRefundId(refund.getId());
            } catch (StripeException ex) {
                log.warn("refund failed code={}", ex.getCode());
                throw new IllegalStateException("Stripe could not refund this payment"
                        + (ex.getMessage() == null ? "." : ": " + ex.getMessage()) + " No refund was made.");
            }
        }
        payment.setRefundedSen(payment.getRefundedSen() + refundSen);
        payment.setStatus(payment.getRefundedSen() >= payment.getAmountSen()
                ? CustomerPayment.REFUNDED : CustomerPayment.PARTIALLY_REFUNDED);
        payment.setUpdatedAt(Instant.now());
        return view(payments.save(payment));
    }

    /** Explicit demo only: completes a mock link. Refused unless APP_MOCK_PAYMENT is on. */
    @Transactional
    public Map<String, Object> mockComplete(Tenant tenant, Long id) {
        if (!mockEnabled()) {
            throw new IllegalStateException("Mock payments are off (APP_MOCK_PAYMENT). Real payments complete via Stripe webhook only.");
        }
        CustomerPayment payment = require(tenant, id);
        if (!payment.isMock()) {
            throw new IllegalArgumentException("That is a real Stripe payment; it completes via the Stripe webhook.");
        }
        if (!CustomerPayment.PENDING.equals(payment.getStatus())) {
            throw new IllegalArgumentException("Only a pending mock payment can be completed.");
        }
        markPaid(payment, "mock_pi_" + payment.getId(), "card", null, null, null, null);
        return view(payments.save(payment));
    }

    // ---------- generic webhook (signature-verified, tenant resolved) ----------

    /**
     * Generic Stripe webhook: POST /api/payments/webhook/stripe for every
     * company (no company/demo-clinic path). The tenant is resolved from
     * the event metadata (tenant_code / antcore_tenant_id /
     * antcore_payment_id), the stored payment record (session / payment
     * intent), or - for events without metadata such as charge.refunded -
     * the Stripe account itself: the one tenant webhook signing secret that
     * verifies the signature. Metadata is only a lookup hint; nothing is
     * processed until the signature verifies against that tenant's secret.
     */
    @Transactional
    public Map<String, Object> handleGenericWebhook(String payload, String signature) {
        java.util.LinkedHashSet<Long> candidateIds = candidateTenantIds(payload);
        Tenant verifiedTenant = null;
        Event verifiedEvent = null;
        for (Long tenantId : candidateIds) {
            Tenant candidate = tenants.findById(tenantId).orElse(null);
            Event event = tryVerify(candidate, payload, signature);
            if (event != null) {
                verifiedTenant = candidate;
                verifiedEvent = event;
                break;
            }
        }
        if (verifiedTenant == null) {
            // Account resolution fallback: exactly one tenant signing secret
            // may verify. Zero = bad signature; more than one = ambiguous.
            for (Tenant candidate : tenants.findAll()) {
                if (candidateIds.contains(candidate.getId())) {
                    continue;
                }
                Event event = tryVerify(candidate, payload, signature);
                if (event != null) {
                    if (verifiedTenant != null) {
                        throw new IllegalArgumentException(
                                "Stripe webhook signature matches more than one company; "
                                + "cannot resolve the account");
                    }
                    verifiedTenant = candidate;
                    verifiedEvent = event;
                }
            }
        }
        if (verifiedTenant == null) {
            throw new IllegalArgumentException("Invalid Stripe webhook signature");
        }
        return processEvent(verifiedTenant, verifiedEvent);
    }

    private Event tryVerify(Tenant tenant, String payload, String signature) {
        if (tenant == null || !notBlank(tenant.getStripePaymentsWebhookSecretEnc())
                || !notBlank(signature)) {
            return null;
        }
        try {
            String webhookSecret = crypto.decrypt(tenant.getStripePaymentsWebhookSecretEnc());
            return Webhook.constructEvent(payload, signature, webhookSecret);
        } catch (SignatureVerificationException ex) {
            return null;
        } catch (RuntimeException ex) {
            log.warn("Stripe webhook verify skipped for tenant {}: {}",
                    tenant.getCode(), ex.getMessage());
            return null;
        }
    }

    /** Unverified payload hints for tenant lookup only; signature decides. */
    private java.util.LinkedHashSet<Long> candidateTenantIds(String payload) {
        java.util.LinkedHashSet<Long> ids = new java.util.LinkedHashSet<Long>();
        try {
            com.fasterxml.jackson.databind.JsonNode root =
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(payload);
            com.fasterxml.jackson.databind.JsonNode object = root.path("data").path("object");
            com.fasterxml.jackson.databind.JsonNode metadata = object.path("metadata");
            String tenantCode = textOrNull(metadata.path("tenant_code"));
            if (notBlank(tenantCode)) {
                tenants.findByCode(tenantCode.trim())
                        .ifPresent(t -> ids.add(t.getId()));
            }
            addLong(ids, textOrNull(metadata.path("antcore_tenant_id")));
            addPaymentTenant(ids, textOrNull(metadata.path("antcore_payment_id")));
            addPaymentTenant(ids, textOrNull(object.path("client_reference_id")));
            String objectId = textOrNull(object.path("id"));
            if (notBlank(objectId) && objectId.startsWith("cs_")) {
                payments.findFirstByStripeSessionId(objectId)
                        .ifPresent(p -> ids.add(p.getTenantId()));
            }
            String paymentIntent = textOrNull(object.path("payment_intent"));
            if (!notBlank(paymentIntent) && notBlank(objectId) && objectId.startsWith("pi_")) {
                paymentIntent = objectId;
            }
            if (notBlank(paymentIntent)) {
                payments.findFirstByStripePaymentIntentId(paymentIntent)
                        .ifPresent(p -> ids.add(p.getTenantId()));
            }
        } catch (Exception ex) {
            log.warn("Stripe webhook payload hint parse failed: {}", ex.getMessage());
        }
        return ids;
    }

    private void addPaymentTenant(java.util.Set<Long> ids, String paymentId) {
        if (!notBlank(paymentId)) {
            return;
        }
        try {
            payments.findById(Long.valueOf(paymentId.trim()))
                    .ifPresent(p -> ids.add(p.getTenantId()));
        } catch (NumberFormatException ignored) {
            // hint only
        }
    }

    private static void addLong(java.util.Set<Long> ids, String value) {
        if (!notBlank(value)) {
            return;
        }
        try {
            ids.add(Long.valueOf(value.trim()));
        } catch (NumberFormatException ignored) {
            // hint only
        }
    }

    private static String textOrNull(com.fasterxml.jackson.databind.JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? null : node.asText(null);
    }

    private Map<String, Object> processEvent(Tenant tenant, Event event) {
        String type = event.getType() == null ? "" : event.getType();
        StripeObject object = event.getDataObjectDeserializer().getObject().orElse(null);
        if (object == null) {
            // Tenant Stripe account API version newer than this library:
            // getObject() is empty, but the signed payload is still valid.
            try {
                object = event.getDataObjectDeserializer().deserializeUnsafe();
            } catch (Exception ex) {
                log.warn("Stripe webhook object deserialize failed: {}", ex.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("received", Boolean.TRUE);
        out.put("type", type);
        if (object instanceof Session) {
            Session session = (Session) object;
            CustomerPayment payment = findForSession(tenant, session);
            if (payment == null) {
                out.put("ignored", "no matching payment");
                return out;
            }
            if ("checkout.session.completed".equals(type)
                    || "checkout.session.async_payment_succeeded".equals(type)) {
                if ("paid".equals(session.getPaymentStatus())) {
                    if (CustomerPayment.EXPIRED.equals(payment.getStatus())
                            || CustomerPayment.CANCELLED.equals(payment.getStatus())
                            || CustomerPayment.FORFEITED.equals(payment.getStatus())
                            || CustomerPayment.REFUNDED.equals(payment.getStatus())) {
                        out.put("ignored", "payment already " + payment.getStatus());
                        out.put("paymentId", payment.getId());
                        out.put("status", payment.getStatus());
                        return out;
                    }
                    enrichAndMarkPaid(tenant, payment, session);
                } else {
                    // FPX/e-wallet can complete before funds settle; async event follows.
                    payment.setStripePaymentIntentId(session.getPaymentIntent());
                    payment.setUpdatedAt(Instant.now());
                    payments.save(payment);
                }
            } else if ("checkout.session.async_payment_failed".equals(type)
                    && CustomerPayment.PENDING.equals(payment.getStatus())) {
                payment.setStatus(CustomerPayment.FAILED);
                payment.setUpdatedAt(Instant.now());
                payments.save(payment);
            } else if ("checkout.session.expired".equals(type)
                    && CustomerPayment.PENDING.equals(payment.getStatus())) {
                payment.setStatus(CustomerPayment.EXPIRED);
                payment.setUpdatedAt(Instant.now());
                payments.save(payment);
            }
            out.put("paymentId", payment.getId());
            out.put("status", payment.getStatus());
        } else if (object instanceof Charge && "charge.refunded".equals(type)) {
            Charge charge = (Charge) object;
            CustomerPayment payment = charge.getPaymentIntent() == null ? null
                    : payments.findFirstByStripePaymentIntentId(charge.getPaymentIntent()).orElse(null);
            if (payment != null && tenant.getId().equals(payment.getTenantId())
                    && !CustomerPayment.FORFEITED.equals(payment.getStatus())
                    && charge.getAmountRefunded() != null) {
                payment.setRefundedSen(Math.min(payment.getAmountSen(), charge.getAmountRefunded().longValue()));
                if (payment.getRefundedSen() > 0) {
                    payment.setStatus(payment.getRefundedSen() >= payment.getAmountSen()
                            ? CustomerPayment.REFUNDED : CustomerPayment.PARTIALLY_REFUNDED);
                }
                payment.setUpdatedAt(Instant.now());
                payments.save(payment);
                out.put("paymentId", payment.getId());
                out.put("status", payment.getStatus());
            }
        }
        return out;
    }

    private CustomerPayment findForSession(Tenant tenant, Session session) {
        CustomerPayment payment = null;
        if (session.getMetadata() != null && notBlank(session.getMetadata().get("antcore_payment_id"))) {
            try {
                payment = payments.findById(Long.valueOf(session.getMetadata().get("antcore_payment_id"))).orElse(null);
            } catch (NumberFormatException ignored) {
                payment = null;
            }
        }
        if (payment == null && notBlank(session.getId())) {
            payment = payments.findFirstByStripeSessionId(session.getId()).orElse(null);
        }
        if (payment != null && !tenant.getId().equals(payment.getTenantId())) {
            return null;
        }
        return payment;
    }

    /** Fetch invoice/receipt/method from Stripe (best effort), then mark PAID. */
    private void enrichAndMarkPaid(Tenant tenant, CustomerPayment payment, Session session) {
        boolean wasPaid = CustomerPayment.PAID.equals(payment.getStatus());
        String methodType = null;
        String receiptUrl = null;
        String invoiceId = session.getInvoice();
        String invoiceUrl = null;
        String invoicePdf = null;
        String secret = secretKeyOf(tenant);
        if (notBlank(secret)) {
            try {
                if (notBlank(session.getPaymentIntent())) {
                    PaymentIntent intent = PaymentIntent.retrieve(session.getPaymentIntent(), options(secret));
                    if (intent.getPaymentMethodTypes() != null && !intent.getPaymentMethodTypes().isEmpty()) {
                        methodType = intent.getPaymentMethodTypes().get(0);
                    }
                    if (notBlank(intent.getLatestCharge())) {
                        Charge charge = Charge.retrieve(intent.getLatestCharge(), options(secret));
                        receiptUrl = charge.getReceiptUrl();
                        if (charge.getPaymentMethodDetails() != null
                                && notBlank(charge.getPaymentMethodDetails().getType())) {
                            methodType = charge.getPaymentMethodDetails().getType();
                        }
                    }
                }
                if (notBlank(invoiceId)) {
                    Invoice invoice = Invoice.retrieve(invoiceId, options(secret));
                    invoiceUrl = invoice.getHostedInvoiceUrl();
                    invoicePdf = invoice.getInvoicePdf();
                }
            } catch (StripeException ex) {
                log.warn("payment enrich failed code={}", ex.getCode());
            }
        }
        markPaid(payment, session.getPaymentIntent(), methodType, invoiceId, invoiceUrl, invoicePdf, receiptUrl);
        payments.save(payment);
        if (!wasPaid && integrationService != null) {
            // Real Stripe-paid only (mock completions never emit). Duplicate webhooks: wasPaid guard.
            java.util.Map<String, Object> data = new LinkedHashMap<String, Object>();
            Lead lead = payment.getLeadId() == null ? null : leads.findById(payment.getLeadId()).orElse(null);
            if (lead != null && tenant.getId().equals(lead.getTenantId())) {
                data.putAll(IntegrationService.leadData(lead));
            }
            data.put("paymentId", payment.getId());
            data.put("leadId", payment.getLeadId());
            data.put("bookingId", payment.getBookingId());
            data.put("name", payment.getCustomerName());
            data.put("kind", payment.getKind());
            data.put("purpose", payment.getPurpose());
            data.put("value", Double.valueOf(payment.getAmountSen() / 100.0));
            data.put("currency", payment.getCurrency());
            data.put("paidAt", payment.getPaidAt() == null ? null : payment.getPaidAt().toString());
            integrationService.emitQuietly(tenant, "payment.paid", data);
        }
    }

    private void markPaid(CustomerPayment payment, String paymentIntentId, String methodType,
                          String invoiceId, String invoiceUrl, String invoicePdf, String receiptUrl) {
        payment.setStatus(CustomerPayment.PAID);
        payment.setPaidAt(Instant.now());
        if (notBlank(paymentIntentId)) {
            payment.setStripePaymentIntentId(paymentIntentId);
        }
        if (notBlank(methodType)) {
            payment.setPaymentMethodType(methodType);
        }
        if (notBlank(invoiceId)) {
            payment.setStripeInvoiceId(invoiceId);
        }
        if (notBlank(invoiceUrl)) {
            payment.setInvoiceUrl(invoiceUrl);
        }
        if (notBlank(invoicePdf)) {
            payment.setInvoicePdfUrl(invoicePdf);
        }
        if (notBlank(receiptUrl)) {
            payment.setReceiptUrl(receiptUrl);
        }
        payment.setUpdatedAt(Instant.now());
    }

    // ---------- reads: list, lead history, revenue, bot ----------

    @Transactional
    public Map<String, Object> list(Tenant tenant) {
        releaseUnpaidDeposits(tenant);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (CustomerPayment payment : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            rows.add(view(payment));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("payments", rows);
        out.put("revenue", revenueSummary(tenant));
        out.put("config", configStatus(tenant));
        out.put("riskFlags", riskFlags(tenant));
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> leadHistory(Tenant tenant, Long leadId) {
        Lead lead = leads.findById(leadId).orElse(null);
        if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
            throw new IllegalArgumentException("That customer does not belong to this company.");
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        long paidSen = 0L;
        // Merged customer: payment history spans every channel lead.
        java.util.List<Long> leadIds = new ArrayList<Long>();
        leadIds.add(leadId);
        if (lead.getCustomerId() != null) {
            for (Lead sibling : leads.findByTenantIdAndCustomerId(tenant.getId(), lead.getCustomerId())) {
                if (!leadIds.contains(sibling.getId())) leadIds.add(sibling.getId());
            }
        }
        java.util.List<CustomerPayment> all = new ArrayList<CustomerPayment>();
        for (Long id : leadIds) {
            all.addAll(payments.findByTenantIdAndLeadIdOrderByCreatedAtDesc(tenant.getId(), id));
        }
        java.util.Collections.sort(all, new java.util.Comparator<CustomerPayment>() {
            public int compare(CustomerPayment x, CustomerPayment y) {
                java.time.Instant a = x.getCreatedAt(), b = y.getCreatedAt();
                if (a == null) return 1;
                if (b == null) return -1;
                return b.compareTo(a);
            }
        });
        for (CustomerPayment payment : all) {
            rows.add(view(payment));
            paidSen += payment.netSen();
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("leadId", leadId);
        out.put("payments", rows);
        out.put("totalPaidRm", Double.valueOf(paidSen / 100.0d));
        return out;
    }

    /** Real revenue from payments: paid minus refunded, mock excluded. */
    @Transactional(readOnly = true)
    public Map<String, Object> revenueSummary(Tenant tenant) {
        LocalDate today = LocalDate.now(KL);
        Instant startToday = today.atStartOfDay(KL).toInstant();
        Instant startMonth = today.withDayOfMonth(1).atStartOfDay(KL).toInstant();
        long totalNet = 0L;
        long todayNet = 0L;
        long monthNet = 0L;
        long pendingSen = 0L;
        long paidCount = 0L;
        Map<String, Long> byPurpose = new LinkedHashMap<String, Long>();
        for (CustomerPayment payment : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (payment.isMock()) {
                continue;
            }
            if (CustomerPayment.PENDING.equals(payment.getStatus())) {
                pendingSen += payment.getAmountSen();
            }
            long net = payment.netSen();
            if (net > 0 || CustomerPayment.REFUNDED.equals(payment.getStatus())) {
                paidCount++;
            }
            totalNet += net;
            Instant paidAt = payment.getPaidAt();
            if (paidAt != null && !paidAt.isBefore(startMonth)) {
                monthNet += net;
                if (!paidAt.isBefore(startToday)) {
                    todayNet += net;
                }
            }
            Long purposeTotal = byPurpose.get(payment.getPurpose());
            byPurpose.put(payment.getPurpose(), Long.valueOf((purposeTotal == null ? 0L : purposeTotal.longValue()) + net));
        }
        Map<String, Object> byPurposeRm = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Long> entry : byPurpose.entrySet()) {
            byPurposeRm.put(entry.getKey(), Double.valueOf(entry.getValue().longValue() / 100.0d));
        }
        // Last 6 months net revenue for the Analytics chart.
        List<Map<String, Object>> byMonth = new ArrayList<Map<String, Object>>();
        for (int i = 5; i >= 0; i--) {
            LocalDate month = today.withDayOfMonth(1).minusMonths(i);
            Instant from = month.atStartOfDay(KL).toInstant();
            Instant to = month.plusMonths(1).atStartOfDay(KL).toInstant();
            long net = 0L;
            for (CustomerPayment payment : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                if (payment.isMock() || payment.getPaidAt() == null) continue;
                if (!payment.getPaidAt().isBefore(from) && payment.getPaidAt().isBefore(to)) {
                    net += payment.netSen();
                }
            }
            Map<String, Object> point = new LinkedHashMap<String, Object>();
            point.put("label", month.toString().substring(0, 7));
            point.put("amount", Double.valueOf(net / 100.0d));
            byMonth.add(point);
        }
        // Payments mock KPIs, all from real rows (mock excluded above).
        Instant startYesterday = today.minusDays(1).atStartOfDay(KL).toInstant();
        long yesterdayNet = 0L;
        long depositsHeldSen = 0L;
        long awaitingCount = 0L;
        java.util.Set<Long> upcomingBookingIds = new java.util.HashSet<Long>();
        Map<Long, BookingRequest> bookingById = new LinkedHashMap<Long, BookingRequest>();
        java.util.List<BookingRequest> bookingRows =
                bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        if (bookingRows != null) {
            for (BookingRequest b : bookingRows) {
                bookingById.put(b.getId(), b);
            }
        }
        for (CustomerPayment payment : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (payment.isMock()) continue;
            if (payment.getPaidAt() != null && !payment.getPaidAt().isBefore(startYesterday)
                    && payment.getPaidAt().isBefore(startToday)) {
                yesterdayNet += payment.netSen();
            }
            if (CustomerPayment.PENDING.equals(payment.getStatus())) {
                awaitingCount++;
            }
            if (CustomerPayment.DEPOSIT.equals(payment.getKind())
                    && (CustomerPayment.PAID.equals(payment.getStatus())
                        || CustomerPayment.PARTIALLY_REFUNDED.equals(payment.getStatus()))) {
                BookingRequest b = payment.getBookingId() == null ? null
                        : bookingById.get(payment.getBookingId());
                boolean upcoming = b == null
                        || (BookingRequest.CONFIRMED.equals(b.getStatus())
                            && (b.getSlotStart() == null || b.getSlotStart().isAfter(Instant.now())));
                if (upcoming) {
                    depositsHeldSen += payment.netSen();
                    if (b != null) upcomingBookingIds.add(b.getId());
                }
            }
        }
        long noShowMonth = 0L;
        long noShowLastMonth = 0L;
        Instant startLastMonth = today.withDayOfMonth(1).minusMonths(1).atStartOfDay(KL).toInstant();
        for (BookingRequest b : bookingById.values()) {
            if (!BookingRequest.NO_SHOW.equals(b.getStatus())) continue;
            Instant when = b.getSlotStart() != null ? b.getSlotStart() : b.getCancelledAt();
            if (when == null) continue;
            if (!when.isBefore(startMonth)) noShowMonth++;
            else if (!when.isBefore(startLastMonth)) noShowLastMonth++;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("collectedTodayRm", Double.valueOf(todayNet / 100.0d));
        out.put("collectedYesterdayRm", Double.valueOf(yesterdayNet / 100.0d));
        out.put("collectedVsYesterdayPct", yesterdayNet > 0
                ? Double.valueOf(Math.round((todayNet - yesterdayNet) * 1000.0d / yesterdayNet) / 10.0d)
                : null);
        out.put("depositsHeldRm", Double.valueOf(depositsHeldSen / 100.0d));
        out.put("depositsHeldBookings", Long.valueOf(upcomingBookingIds.size()));
        out.put("awaitingRm", Double.valueOf(pendingSen / 100.0d));
        out.put("awaitingCount", Long.valueOf(awaitingCount));
        out.put("noShowMonth", Long.valueOf(noShowMonth));
        out.put("noShowLastMonth", Long.valueOf(noShowLastMonth));
        out.put("revenueByMonth", byMonth);
        out.put("currency", "MYR");
        out.put("totalRm", Double.valueOf(totalNet / 100.0d));
        out.put("todayRm", Double.valueOf(todayNet / 100.0d));
        out.put("monthRm", Double.valueOf(monthNet / 100.0d));
        out.put("pendingRm", Double.valueOf(pendingSen / 100.0d));
        out.put("paidCount", Long.valueOf(paidCount));
        out.put("byPurposeRm", byPurposeRm);
        return out;
    }

    /**
     * Bot payment reply: only a team-approved, still-pending link for this
     * customer, at the exact approved amount. No approved link -> the bot
     * says the team will confirm the amount first. It never invents a price
     * or a link.
     */
    @Transactional(readOnly = true)
    public String botPaymentReply(Tenant tenant, Lead lead, String waUser, String locale) {
        CustomerPayment approved = null;
        List<CustomerPayment> rows = lead != null && lead.getId() != null
                ? payments.findByTenantIdAndLeadIdOrderByCreatedAtDesc(tenant.getId(), lead.getId())
                : payments.findByTenantIdAndWaUserOrderByCreatedAtDesc(tenant.getId(), waUser == null ? "" : waUser);
        for (CustomerPayment payment : rows) {
            if (payment.botMaySend()) {
                approved = payment;
                break;
            }
        }
        String code = locale == null ? "" : locale.toLowerCase(Locale.ROOT);
        boolean ms = code.startsWith("ms") || code.startsWith("my") || code.startsWith("bm");
        boolean zh = code.startsWith("zh") || code.startsWith("yue");
        if (approved == null) {
            if (ms) {
                return "Untuk pembayaran, pasukan kami akan sahkan jumlah yang tepat dahulu, kemudian saya akan hantar pautan pembayaran yang selamat di sini. Anda tidak perlu hantar butiran kad dalam chat ini.";
            }
            if (zh) {
                return "关于付款，我们的团队会先确认准确金额，然后我会在这里发送安全的付款链接。您无需在此聊天中发送银行卡信息。";
            }
            return "For payment, our team will confirm the exact amount first, then I will send you a secure payment link here. Please do not send card details in this chat.";
        }
        String amount = rm(approved.getApprovedAmountSen());
        String mockNote = approved.isMock() ? " (demo link - no real charge)" : "";
        if (ms) {
            return "Berikut pautan pembayaran selamat anda untuk " + approved.getTitle() + ": " + amount
                    + mockNote + "\n" + approved.getCheckoutUrl()
                    + "\nAnda boleh bayar dengan kad, FPX atau e-dompet jika tersedia pada halaman pembayaran.";
        }
        if (zh) {
            return "这是您 " + approved.getTitle() + " 的安全付款链接：" + amount + mockNote + "\n"
                    + approved.getCheckoutUrl() + "\n您可以在付款页面使用银行卡、FPX 或电子钱包（如有提供）付款。";
        }
        return "Here is your secure payment link for " + approved.getTitle() + ": " + amount + mockNote + "\n"
                + approved.getCheckoutUrl()
                + "\nYou can pay by card, FPX or e-wallet where available on the payment page.";
    }

    // ---------- helpers ----------

    private CustomerPayment require(Tenant tenant, Long id) {
        CustomerPayment payment = id == null ? null
                : payments.findByIdAndTenantId(id, tenant.getId()).orElse(null);
        if (payment == null) {
            throw new IllegalArgumentException("Payment not found for this company.");
        }
        return payment;
    }

    private RequestOptions options(String secret) {
        return RequestOptions.builder().setApiKey(secret).build();
    }

    private String baseUrl() {
        String base = appProperties.getPublicBaseUrl();
        if (!notBlank(base)) {
            base = "https://antcore.ai";
        }
        return base.trim().replaceAll("/+$", "");
    }

    public Map<String, Object> view(CustomerPayment payment) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", payment.getId());
        out.put("leadId", payment.getLeadId());
        out.put("waUser", payment.getWaUser());
        out.put("customerName", payment.getCustomerName());
        out.put("bookingId", payment.getBookingId());
        out.put("promotionId", payment.getPromotionId());
        out.put("campaignId", payment.getCampaignId());
        out.put("kind", payment.getKind());
        out.put("purpose", payment.getPurpose());
        out.put("title", payment.getTitle());
        out.put("amountRm", Double.valueOf(payment.getAmountSen() / 100.0d));
        out.put("approvedAmountRm", Double.valueOf(payment.getApprovedAmountSen() / 100.0d));
        out.put("approvedBy", payment.getApprovedBy());
        out.put("approvedAt", text(payment.getApprovedAt()));
        out.put("totalRm", payment.getTotalSen() == null ? null
                : Double.valueOf(payment.getTotalSen().longValue() / 100.0d));
        out.put("currency", payment.getCurrency());
        out.put("status", payment.getStatus());
        out.put("mock", Boolean.valueOf(payment.isMock()));
        out.put("checkoutUrl", payment.getCheckoutUrl());
        out.put("invoiceUrl", payment.getInvoiceUrl());
        out.put("invoicePdfUrl", payment.getInvoicePdfUrl());
        out.put("receiptUrl", payment.getReceiptUrl());
        out.put("paymentMethodType", payment.getPaymentMethodType());
        out.put("methodsOffered", payment.getMethodsOffered());
        out.put("methodFallbackNote", payment.getMethodFallbackNote());
        out.put("refundedRm", Double.valueOf(payment.getRefundedSen() / 100.0d));
        out.put("netRm", Double.valueOf(payment.netSen() / 100.0d));
        out.put("expiresAt", text(payment.getExpiresAt()));
        out.put("paidAt", text(payment.getPaidAt()));
        out.put("createdAt", text(payment.getCreatedAt()));
        return out;
    }

    static long senFromRm(Object raw) {
        if (raw == null || !notBlank(String.valueOf(raw))) {
            throw new IllegalArgumentException("Enter the amount in RM that the team approved.");
        }
        try {
            double rmValue = Double.parseDouble(String.valueOf(raw).trim().replace(",", ""));
            if (Double.isNaN(rmValue) || Double.isInfinite(rmValue) || rmValue <= 0) {
                throw new IllegalArgumentException("Amount must be more than RM0.");
            }
            return Math.round(rmValue * 100.0d);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Enter the amount in RM, for example 50 or 49.90.");
        }
    }

    static String rm(long sen) {
        return "RM" + String.format(Locale.ROOT, "%,.2f", Double.valueOf(sen / 100.0d));
    }

    private static Long longOrNull(Object raw) {
        if (raw == null || !notBlank(String.valueOf(raw))) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid linked record id.");
        }
    }

    private static String str(Object raw) {
        return raw == null ? null : String.valueOf(raw);
    }

    private static String text(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
