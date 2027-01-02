package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.WalletProperties;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WalletPassRegistration;
import com.clinicbot.domain.WalletRedeemCode;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WalletPassRegistrationRepository;
import com.clinicbot.repository.WalletRedeemCodeRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Wallet stamp-card issuance and staff scan/redeem.
 *
 * Honest by construction: an Apple pass is only returned when it can be
 * signed with the configured Pass Type ID certificate, and a Google save
 * link only when the issuer service account can upsert the loyalty object.
 * Otherwise callers get NotConfigured with the exact missing env names.
 */
@Service
public class WalletPassService {

    private static final Logger log = LoggerFactory.getLogger(WalletPassService.class);
    static final long ADD_TOKEN_TTL_SECONDS = 30L * 24 * 3600;
    static final long REDEEM_TOKEN_TTL_SECONDS = 365L * 24 * 3600;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final WalletProperties properties;
    private final AppProperties appProperties;
    private final WalletTokenService tokens;
    private final LoyaltyService loyaltyService;
    private final WalletGoogleClient googleClient;
    private final TenantRepository tenantRepository;
    private final LeadRepository leadRepository;
    private final WalletPassRegistrationRepository registrations;
    private final WalletRedeemCodeRepository redeemCodes;
    private WalletConfigService configService;
    private com.clinicbot.repository.LoyaltyCardRepository loyaltyCards;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLoyaltyCards(com.clinicbot.repository.LoyaltyCardRepository loyaltyCards) {
        this.loyaltyCards = loyaltyCards;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setConfigService(WalletConfigService configService) {
        this.configService = configService;
    }

    private void ensureConfig() {
        if (configService != null) configService.ensureResolved();
    }

    public WalletPassService(WalletProperties properties,
                             AppProperties appProperties,
                             WalletTokenService tokens,
                             LoyaltyService loyaltyService,
                             WalletGoogleClient googleClient,
                             TenantRepository tenantRepository,
                             LeadRepository leadRepository,
                             WalletPassRegistrationRepository registrations,
                             WalletRedeemCodeRepository redeemCodes) {
        this.properties = properties;
        this.appProperties = appProperties;
        this.tokens = tokens;
        this.loyaltyService = loyaltyService;
        this.googleClient = googleClient;
        this.tenantRepository = tenantRepository;
        this.leadRepository = leadRepository;
        this.registrations = registrations;
        this.redeemCodes = redeemCodes;
    }

    public static class NotConfigured extends RuntimeException {
        public final String platform;
        public final List<String> missing;

        NotConfigured(String platform, List<String> missing) {
            super(platform + " Wallet is not configured yet. Missing: " + String.join(", ", missing));
            this.platform = platform;
            this.missing = missing;
        }
    }

    public static class ApplePass {
        public byte[] bytes;
        public String serialNumber;
        public Instant updatedAt;
    }

    // ---------- status / setup ----------

    public Map<String, Object> status() {
        ensureConfig();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tokenConfigured", Boolean.valueOf(tokens.configured()));
        out.put("anyConfigured", Boolean.valueOf(properties.anyConfigured() && tokens.configured()));
        Map<String, Object> apple = new LinkedHashMap<String, Object>();
        apple.put("configured", Boolean.valueOf(properties.appleConfigured()));
        apple.put("missing", properties.appleMissing());
        apple.put("pushConfigured", Boolean.valueOf(properties.apnsConfigured()));
        apple.put("pushMissing", properties.apnsMissing());
        out.put("apple", apple);
        Map<String, Object> google = new LinkedHashMap<String, Object>();
        google.put("configured", Boolean.valueOf(properties.googleConfigured()));
        google.put("missing", properties.googleMissing());
        out.put("google", google);
        out.put("envPlaceholders", envPlaceholders());
        return out;
    }

    // ---------- company Wallet tab: KPI + toggles + reward design ----------

    /** Real counts from stamp cards; honest zeros when none issued yet. */
    public Map<String, Object> overview(Tenant tenant) {
        Map<String, Object> out = status();
        long issued = 0L, active = 0L, redeemed = 0L, redeemedMonth = 0L, expired = 0L, totalStamps = 0L;
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur"));
        Instant startMonth = today.withDayOfMonth(1)
                .atStartOfDay(java.time.ZoneId.of("Asia/Kuala_Lumpur")).toInstant();
        if (loyaltyCards != null) {
            for (com.clinicbot.domain.LoyaltyCard card
                    : loyaltyCards.findByTenantIdOrderByIdDesc(tenant.getId())) {
                issued++;
                totalStamps += Math.max(0, card.getStamps());
                // Buckets must tally: issued = active + redeemed + expired on every surface.
                String status = card.getStatus() == null ? "" : card.getStatus().trim().toLowerCase();
                if ("redeemed".equals(status) || "claimed".equals(status)) {
                    redeemed++;
                    if (card.getRedeemedAt() != null && !card.getRedeemedAt().isBefore(startMonth)) {
                        redeemedMonth++;
                    }
                } else if ("expired".equals(status)) expired++;
                else active++;
            }
        }
        Map<String, Object> kpi = new LinkedHashMap<String, Object>();
        kpi.put("issued", Long.valueOf(issued));
        kpi.put("active", Long.valueOf(active));
        kpi.put("redeemed", Long.valueOf(redeemed));
        kpi.put("redeemedThisMonth", Long.valueOf(redeemedMonth));
        kpi.put("expired", Long.valueOf(expired));
        kpi.put("totalStamps", Long.valueOf(totalStamps));
        out.put("kpi", kpi);
        out.put("settings", settingsView(tenant));
        out.put("programs", loyaltyService == null
                ? java.util.Collections.emptyList() : loyaltyService.events(tenant));
        out.put("tenantName", tenant.getName());
        return out;
    }

    public Map<String, Object> settingsView(Tenant tenant) {
        Map<String, Object> s = new LinkedHashMap<String, Object>();
        s.put("sendEnabled", Boolean.valueOf(tenant.getWalletSendEnabled() == null
                || tenant.getWalletSendEnabled().booleanValue()));
        s.put("pushEnabled", Boolean.valueOf(tenant.getWalletPushEnabled() == null
                || tenant.getWalletPushEnabled().booleanValue()));
        s.put("nearbyEnabled", Boolean.valueOf(tenant.getWalletNearbyEnabled() != null
                && tenant.getWalletNearbyEnabled().booleanValue()));
        s.put("nearbyText", tenant.getWalletNearbyText() == null ? "" : tenant.getWalletNearbyText());
        s.put("nearbyLat", tenant.getWalletNearbyLat());
        s.put("nearbyLng", tenant.getWalletNearbyLng());
        s.put("cardColor", tenant.getWalletCardColor() == null ? "navy" : tenant.getWalletCardColor());
        // Name/goal/reward are read-only here: Promo event is the single source and
        // the stamp program already syncs from it. Wallet only owns design + toggles.
        Map<String, Object> program = loyaltyService == null ? null : loyaltyService.program(tenant);
        if (program != null && program.get("name") != null) {
            s.put("cardName", String.valueOf(program.get("name")));
            s.put("goal", program.get("goal"));
            s.put("reward", program.get("reward") == null ? "" : String.valueOf(program.get("reward")));
            s.put("syncedFromPromo", Boolean.TRUE);
        } else {
            s.put("cardName", tenant.getLoyaltyCardName() == null ? "" : tenant.getLoyaltyCardName());
            s.put("goal", tenant.getLoyaltyGoal());
            s.put("reward", tenant.getLoyaltyReward() == null ? "" : tenant.getLoyaltyReward());
            s.put("syncedFromPromo", Boolean.FALSE);
        }
        return s;
    }

    @org.springframework.transaction.annotation.Transactional
    public Map<String, Object> saveSettings(Tenant tenant, Map<String, Object> body) {
        Map<String, Object> safe = body == null ? new LinkedHashMap<String, Object>() : body;
        if (safe.containsKey("sendEnabled")) {
            tenant.setWalletSendEnabled(Boolean.valueOf(boolVal(safe.get("sendEnabled"))));
        }
        if (safe.containsKey("pushEnabled")) {
            tenant.setWalletPushEnabled(Boolean.valueOf(boolVal(safe.get("pushEnabled"))));
        }
        if (safe.containsKey("nearbyEnabled")) {
            tenant.setWalletNearbyEnabled(Boolean.valueOf(boolVal(safe.get("nearbyEnabled"))));
        }
        if (safe.containsKey("nearbyText")) {
            String text = safe.get("nearbyText") == null ? "" : String.valueOf(safe.get("nearbyText")).trim();
            tenant.setWalletNearbyText(text.length() > 128 ? text.substring(0, 128) : text);
        }
        if (safe.containsKey("nearbyLat")) tenant.setWalletNearbyLat(doubleOrNull(safe.get("nearbyLat"), -90, 90, "Latitude"));
        if (safe.containsKey("nearbyLng")) tenant.setWalletNearbyLng(doubleOrNull(safe.get("nearbyLng"), -180, 180, "Longitude"));
        if (tenant.getWalletNearbyEnabled() != null && tenant.getWalletNearbyEnabled().booleanValue()
                && (tenant.getWalletNearbyLat() == null || tenant.getWalletNearbyLng() == null)) {
            throw new IllegalArgumentException(
                    "Nearby reminder needs the shop latitude and longitude. Nothing was saved.");
        }
        if (safe.containsKey("cardColor")) {
            String color = String.valueOf(safe.get("cardColor")).trim().toLowerCase(java.util.Locale.ROOT);
            if (!"navy".equals(color) && !"emerald".equals(color)
                    && !"rose".equals(color) && !"charcoal".equals(color)) {
                throw new IllegalArgumentException("Card colour must be navy, emerald, rose or charcoal.");
            }
            tenant.setWalletCardColor(color);
            if (loyaltyService != null) {
                Object programId = safe.get("programId");
                loyaltyService.setProgramColor(tenant,
                        programId == null ? null : String.valueOf(programId), color);
            }
        }
        // cardName/goal/reward in the payload are ignored on purpose: they are
        // edited in Promo event only, so Wallet can never drift from the card.
        tenantRepository.save(tenant);
        return overview(tenant);
    }

    private static boolean boolVal(Object raw) {
        return raw instanceof Boolean ? ((Boolean) raw).booleanValue()
                : raw != null && "true".equalsIgnoreCase(String.valueOf(raw).trim());
    }

    private static Double doubleOrNull(Object raw, double min, double max, String label) {
        if (raw == null || String.valueOf(raw).trim().isEmpty()) return null;
        double value = Double.parseDouble(String.valueOf(raw).trim());
        if (value < min || value > max) {
            throw new IllegalArgumentException(label + " must be between " + min + " and " + max + ".");
        }
        return Double.valueOf(value);
    }

    /** Names + harmless examples for the portal setup instructions. Never values. */
    static List<Map<String, Object>> envPlaceholders() {
        String[][] rows = {
                {"WALLET_TOKEN_SECRET", "<long random value>"},
                {"APPLE_WALLET_PASS_TYPE_ID", "pass.ai.antcore.stamp"},
                {"APPLE_WALLET_TEAM_ID", "<10-char Apple team id>"},
                {"APPLE_WALLET_ORG_NAME", "AntcoreAI"},
                {"APPLE_WALLET_CERT_P12_BASE64", "<base64 of Pass Type ID .p12>"},
                {"APPLE_WALLET_CERT_PASSWORD", "<.p12 password>"},
                {"APPLE_WALLET_WWDR_PEM_BASE64", "<base64 of Apple WWDR cert PEM>"},
                {"APPLE_WALLET_APNS_KEY_ID", "<APNs key id>"},
                {"APPLE_WALLET_APNS_KEY_P8_BASE64", "<base64 of APNs .p8>"},
                {"GOOGLE_WALLET_ISSUER_ID", "<numeric issuer id>"},
                {"GOOGLE_WALLET_SERVICE_ACCOUNT_JSON_BASE64", "<base64 of service-account JSON>"},
        };
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (String[] row : rows) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("name", row[0]);
            item.put("example", row[1]);
            out.add(item);
        }
        return out;
    }

    // ---------- customer links ----------

    public String baseUrl() {
        String base = appProperties.getPublicBaseUrl();
        if (base == null || base.trim().isEmpty()) base = "https://antcore.ai";
        base = base.trim();
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    public String landingUrl(Tenant tenant, Lead lead, String programId, Long cardId) {
        String token = tokens.sign(WalletTokenService.PURPOSE_ADD,
                tenant.getId(), lead.getWaUser(), programId, cardId, ADD_TOKEN_TTL_SECONDS);
        return baseUrl() + "/wallet/" + token;
    }

    /** Staff generates the customer links for one card (enrolling first if needed). */
    public Map<String, Object> links(Tenant tenant, String waUser, String programId) {
        ensureConfig();
        Lead lead = requireLead(tenant, waUser);
        String program = resolveProgram(tenant, lead, programId);
        Map<String, Object> card = ensureEnrolled(tenant, lead, program);
        requireUsableCard(card);
        Long cardId = cardIdOf(card);
        String token = tokens.sign(WalletTokenService.PURPOSE_ADD,
                tenant.getId(), lead.getWaUser(), program, cardId, ADD_TOKEN_TTL_SECONDS);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("card", card);
        out.put("landingUrl", baseUrl() + "/wallet/" + token);
        out.put("appleUrl", baseUrl() + "/api/wallet/add/" + token + "/apple.pkpass");
        out.put("googleUrl", baseUrl() + "/api/wallet/add/" + token + "/google?redirect=1");
        out.put("appleConfigured", Boolean.valueOf(properties.appleConfigured()));
        out.put("googleConfigured", Boolean.valueOf(properties.googleConfigured()));
        out.put("appleMissing", properties.appleMissing());
        out.put("googleMissing", properties.googleMissing());
        out.put("tokenConfigured", Boolean.valueOf(properties.tokenConfigured()));
        out.put("manualCode", manualCode(tenant, lead, program, cardId));
        return out;
    }

    /** Public landing data behind a signed add token. */
    public Map<String, Object> landing(String token) {
        WalletTokenService.Claims claims = tokens.verify(token, WalletTokenService.PURPOSE_ADD);
        Tenant tenant = requireTenant(claims.tenantId);
        Lead lead = requireLead(tenant, claims.waUser);
        Map<String, Object> card = loyaltyService.card(tenant, lead, claims.programId);
        requireCardClaim(claims, card);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantName", tenant.getName());
        out.put("customerName", lead.getName() == null ? "" : lead.getName());
        out.put("card", card);
        boolean usable = "active".equals(String.valueOf(card.get("status")));
        out.put("usable", Boolean.valueOf(usable));
        out.put("blockedReason", usable ? "" : blockedReason(card));
        out.put("appleConfigured", Boolean.valueOf(usable && properties.appleConfigured()));
        out.put("googleConfigured", Boolean.valueOf(usable && properties.googleConfigured()));
        out.put("appleUrl", usable ? baseUrl() + "/api/wallet/add/" + token.trim() + "/apple.pkpass" : "");
        out.put("googleUrl", usable ? baseUrl() + "/api/wallet/add/" + token.trim() + "/google?redirect=1" : "");
        out.put("manualCode", usable ? manualCode(tenant, lead, claims.programId, cardIdOf(card)) : "");
        out.put("status", status());
        return out;
    }

    // ---------- Apple pass ----------

    public ApplePass applePass(String token) {
        ensureConfig();
        if (!properties.appleConfigured()) {
            throw new NotConfigured("Apple", properties.appleMissing());
        }
        WalletTokenService.Claims claims = tokens.verify(token, WalletTokenService.PURPOSE_ADD);
        Tenant tenant = requireTenant(claims.tenantId);
        Lead lead = requireLead(tenant, claims.waUser);
        Map<String, Object> card = enrolledCardForClaims(tenant, lead, claims);
        requireUsableCard(card);
        Long cardId = cardIdOf(card);
        String serial = tokens.serialNumber(tenant.getId(), lead.getWaUser(), claims.programId, cardId);
        WalletPassRegistration row = upsertRegistration(tenant, lead, claims.programId, cardId,
                "apple", serial, null);
        ApplePass pass = new ApplePass();
        pass.bytes = buildPkpass(tenant, lead, claims.programId, card, serial, cardId);
        pass.serialNumber = serial;
        pass.updatedAt = row.getUpdatedAt();
        return pass;
    }

    byte[] buildPkpass(Tenant tenant, Lead lead, String programId,
                       Map<String, Object> cardView, String serial, Long cardId) {
        WalletPassPayloads.Card card = WalletPassPayloads.cardFrom(
                cardView, tenant.getName(), lead.getName());
        WalletPassPayloads.applyDesign(card, tenant);
        String redeemToken = tokens.sign(WalletTokenService.PURPOSE_REDEEM,
                tenant.getId(), lead.getWaUser(), programId, cardId, REDEEM_TOKEN_TTL_SECONDS);
        Map<String, Object> passJson = WalletPassPayloads.applePass(card,
                properties.getApple().getPassTypeId().trim(),
                properties.getApple().getTeamId().trim(),
                properties.getApple().getOrgName(),
                serial,
                tokens.appleAuthToken(serial),
                baseUrl() + "/api/wallet/apple",
                redeemToken);
        try {
            Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
            files.put("pass.json", JSON.writeValueAsBytes(passJson));
            files.put("icon.png", iconPng(29));
            files.put("icon@2x.png", iconPng(58));
            files.put("icon@3x.png", iconPng(87));
            files.put("logo.png", iconPng(50));
            files.put("logo@2x.png", iconPng(100));
            Map<String, String> manifest = new LinkedHashMap<String, String>();
            for (Map.Entry<String, byte[]> entry : files.entrySet()) {
                manifest.put(entry.getKey(), sha1Hex(entry.getValue()));
            }
            byte[] manifestBytes = JSON.writeValueAsBytes(manifest);
            byte[] signature = signManifest(manifestBytes);
            ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
            ZipOutputStream zip = new ZipOutputStream(zipBytes);
            for (Map.Entry<String, byte[]> entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(manifestBytes);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("signature"));
            zip.write(signature);
            zip.closeEntry();
            zip.close();
            return zipBytes.toByteArray();
        } catch (NotConfigured ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Apple pass could not be signed. Check the Pass Type ID certificate env values.", ex);
        }
    }

    /** Detached PKCS#7 (CMS) signature over manifest.json, as PassKit requires. */
    byte[] signManifest(byte[] manifestBytes) throws Exception {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        byte[] p12 = Base64.getDecoder().decode(
                properties.getApple().getCertP12Base64().trim().replaceAll("\\s", ""));
        char[] password = properties.getApple().getCertPassword().toCharArray();
        keyStore.load(new ByteArrayInputStream(p12), password);
        PrivateKey privateKey = null;
        X509Certificate certificate = null;
        Enumeration<String> aliases = keyStore.aliases();
        while (aliases.hasMoreElements()) {
            String alias = aliases.nextElement();
            if (keyStore.isKeyEntry(alias)) {
                privateKey = (PrivateKey) keyStore.getKey(alias, password);
                Certificate cert = keyStore.getCertificate(alias);
                if (cert instanceof X509Certificate) {
                    certificate = (X509Certificate) cert;
                }
                break;
            }
        }
        if (privateKey == null || certificate == null) {
            throw new IllegalStateException("Pass Type ID .p12 has no key entry.");
        }
        X509Certificate wwdr = wwdrCertificate();
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
        ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA")
                .setProvider("BC").build(privateKey);
        generator.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
                new JcaDigestCalculatorProviderBuilder().setProvider("BC").build())
                .build(signer, certificate));
        List<X509Certificate> chain = new ArrayList<X509Certificate>();
        chain.add(certificate);
        if (wwdr != null) chain.add(wwdr);
        generator.addCertificates(new JcaCertStore(chain));
        CMSSignedData signed = generator.generate(new CMSProcessableByteArray(manifestBytes), false);
        return signed.getEncoded();
    }

    private X509Certificate wwdrCertificate() throws Exception {
        String encoded = properties.getApple().getWwdrPemBase64().trim();
        byte[] raw = Base64.getDecoder().decode(encoded.replaceAll("\\s", ""));
        String text = new String(raw, StandardCharsets.UTF_8);
        byte[] der = text.contains("BEGIN")
                ? Base64.getDecoder().decode(
                        text.replaceAll("-----[^-]+-----", "").replaceAll("\\s", ""))
                : raw;
        Certificate cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(der));
        return cert instanceof X509Certificate ? (X509Certificate) cert : null;
    }

    private byte[] iconPng(int size) throws Exception {
        BufferedImage source = null;
        InputStream in = getClass().getResourceAsStream("/antcore-logo.png");
        if (in != null) {
            try {
                source = ImageIO.read(in);
            } finally {
                in.close();
            }
        }
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = out.createGraphics();
        graphics.setColor(new Color(10, 22, 48));
        graphics.fillRect(0, 0, size, size);
        if (source != null) {
            graphics.drawImage(source, 0, 0, size, size, null);
        } else {
            graphics.setColor(new Color(216, 180, 106));
            int pad = Math.max(2, size / 5);
            graphics.fillOval(pad, pad, size - pad * 2, size - pad * 2);
        }
        graphics.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "png", bytes);
        return bytes.toByteArray();
    }

    static String sha1Hex(byte[] raw) throws Exception {
        return WalletTokenService.hex(MessageDigest.getInstance("SHA-1").digest(raw));
    }

    // ---------- Google pass ----------

    public String googleSaveUrl(String token) {
        ensureConfig();
        if (!properties.googleConfigured()) {
            throw new NotConfigured("Google", properties.googleMissing());
        }
        WalletTokenService.Claims claims = tokens.verify(token, WalletTokenService.PURPOSE_ADD);
        Tenant tenant = requireTenant(claims.tenantId);
        Lead lead = requireLead(tenant, claims.waUser);
        Map<String, Object> cardView = enrolledCardForClaims(tenant, lead, claims);
        requireUsableCard(cardView);
        Long cardId = cardIdOf(cardView);
        String issuerId = properties.getGoogle().getIssuerId().trim();
        String serial = tokens.serialNumber(tenant.getId(), lead.getWaUser(), claims.programId, cardId);
        String classId = WalletPassPayloads.googleClassId(issuerId, tenant.getId(), claims.programId);
        String objectId = WalletPassPayloads.googleObjectId(issuerId, serial);
        WalletPassPayloads.Card card = WalletPassPayloads.cardFrom(
                cardView, tenant.getName(), lead.getName());
        WalletPassPayloads.applyDesign(card, tenant);
        String redeemToken = tokens.sign(WalletTokenService.PURPOSE_REDEEM,
                tenant.getId(), lead.getWaUser(), claims.programId, cardId, REDEEM_TOKEN_TTL_SECONDS);
        Map<String, Object> loyaltyClass = WalletPassPayloads.googleClass(
                card, classId, googleProgramLogoUrl(tenant));
        Map<String, Object> loyaltyObject = WalletPassPayloads.googleObject(
                card, classId, objectId, redeemToken);
        // Real upsert first: a broken issuer setup errors here, never a fake link.
        googleClient.upsert(loyaltyClass, loyaltyObject);
        upsertRegistration(tenant, lead, claims.programId, cardId, "google", serial, objectId);
        return googleClient.saveUrl(loyaltyClass, loyaltyObject, baseUrl());
    }

    /**
     * Google requires a public https programLogo on the loyalty class.
     * Prefer the company's own uploaded logo (served publicly by company
     * code), then its widget logo URL, then the Antcore fallback mark.
     */
    String googleProgramLogoUrl(Tenant tenant) {
        String mime = tenant.getLogoMime() == null ? "" : tenant.getLogoMime().trim().toLowerCase();
        if (tenant.getLogoBase64() != null && !tenant.getLogoBase64().trim().isEmpty()
                && ("image/png".equals(mime) || "image/jpeg".equals(mime))
                && tenant.getCode() != null && !tenant.getCode().trim().isEmpty()) {
            return WalletPassPayloads.programLogoUrl(
                    baseUrl() + "/api/auth/logo/" + tenant.getCode().trim());
        }
        if (tenant.getWidgetLogoUrl() != null
                && tenant.getWidgetLogoUrl().trim().startsWith("https://")) {
            return WalletPassPayloads.programLogoUrl(tenant.getWidgetLogoUrl());
        }
        return WalletPassPayloads.programLogoUrl(baseUrl() + "/antcore-mark.png");
    }

    // ---------- Apple PassKit web service ----------

    /** Device registers for pass updates. Returns true when newly registered. */
    public boolean registerDevice(String deviceId, String passTypeId, String serial,
                                  String authToken, String pushToken) {
        requireAppleAuth(serial, authToken);
        WalletPassRegistration issued = issuedRow(serial);
        WalletPassRegistration existing = registrations
                .findBySerialNumberAndDeviceLibraryIdentifier(serial, deviceId).orElse(null);
        boolean created = existing == null;
        WalletPassRegistration row = created ? copyOf(issued) : existing;
        row.setDeviceLibraryIdentifier(deviceId);
        row.setPassTypeId(passTypeId);
        if (pushToken != null && !pushToken.trim().isEmpty()) {
            row.setPushToken(pushToken.trim());
        }
        row.setUpdatedAt(Instant.now());
        registrations.save(row);
        return created;
    }

    public void unregisterDevice(String deviceId, String serial, String authToken) {
        requireAppleAuth(serial, authToken);
        registrations.findBySerialNumberAndDeviceLibraryIdentifier(serial, deviceId)
                .ifPresent(row -> {
                    row.setPushToken(null);
                    row.setUpdatedAt(Instant.now());
                    registrations.save(row);
                });
    }

    /** Serials updated since the tag (epoch seconds), or null when none. */
    public Map<String, Object> registrationsSince(String deviceId, String passTypeId, String sinceTag) {
        long since = 0;
        try {
            since = sinceTag == null ? 0 : Long.parseLong(sinceTag.trim());
        } catch (NumberFormatException ignored) {
            since = 0;
        }
        List<String> serials = new ArrayList<String>();
        long latest = since;
        for (WalletPassRegistration row : registrations
                .findByDeviceLibraryIdentifierAndPassTypeId(deviceId, passTypeId)) {
            long updated = row.getUpdatedAt() == null ? 0 : row.getUpdatedAt().getEpochSecond();
            if (updated > since && row.getPushToken() != null) {
                serials.add(row.getSerialNumber());
                latest = Math.max(latest, updated);
            }
        }
        if (serials.isEmpty()) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("serialNumbers", serials);
        out.put("lastUpdated", String.valueOf(latest));
        return out;
    }

    /** Latest signed pass for a registered serial (balance already synced). */
    public ApplePass latestApplePass(String serial, String authToken) {
        if (!properties.appleConfigured()) {
            throw new NotConfigured("Apple", properties.appleMissing());
        }
        requireAppleAuth(serial, authToken);
        WalletPassRegistration row = issuedRow(serial);
        Tenant tenant = requireTenant(row.getTenantId());
        Lead lead = requireLead(tenant, row.getWaUser());
        Map<String, Object> card = loyaltyService.card(tenant, lead, row.getProgramId());
        ApplePass pass = new ApplePass();
        pass.bytes = buildPkpass(tenant, lead, row.getProgramId(), card, serial, cardIdOf(card));
        pass.serialNumber = serial;
        pass.updatedAt = row.getUpdatedAt();
        return pass;
    }

    private void requireAppleAuth(String serial, String authToken) {
        String presented = authToken == null ? "" : authToken.trim();
        if (presented.toLowerCase().startsWith("applepass ")) {
            presented = presented.substring("applepass ".length()).trim();
        }
        if (!tokens.appleAuthMatches(serial, presented)) {
            throw new IllegalArgumentException("Wallet pass authentication failed.");
        }
    }

    private WalletPassRegistration issuedRow(String serial) {
        List<WalletPassRegistration> rows = registrations.findBySerialNumber(serial);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Wallet pass not found.");
        }
        return rows.get(0);
    }

    private WalletPassRegistration copyOf(WalletPassRegistration source) {
        WalletPassRegistration row = new WalletPassRegistration();
        row.setTenantId(source.getTenantId());
        row.setWaUser(source.getWaUser());
        row.setProgramId(source.getProgramId());
        row.setCardId(source.getCardId());
        row.setPlatform(source.getPlatform());
        row.setSerialNumber(source.getSerialNumber());
        row.setPassTypeId(source.getPassTypeId());
        row.setAuthTokenHash(source.getAuthTokenHash());
        row.setGoogleObjectId(source.getGoogleObjectId());
        row.setLastStamps(source.getLastStamps());
        row.setLastStatus(source.getLastStatus());
        return row;
    }

    private WalletPassRegistration upsertRegistration(Tenant tenant, Lead lead, String programId,
                                                      Long cardId, String platform, String serial,
                                                      String googleObjectId) {
        WalletPassRegistration row = registrations
                .findBySerialNumberAndDeviceLibraryIdentifier(serial, "").orElse(null);
        if (row == null) {
            row = new WalletPassRegistration();
            row.setSerialNumber(serial);
            row.setDeviceLibraryIdentifier("");
            row.setCreatedAt(Instant.now());
        }
        row.setTenantId(tenant.getId());
        row.setWaUser(lead.getWaUser());
        row.setProgramId(LoyaltyService.baseProgramId(programId));
        row.setCardId(cardId);
        row.setPlatform(platform);
        row.setPassTypeId("apple".equals(platform)
                ? properties.getApple().getPassTypeId().trim() : null);
        row.setAuthTokenHash(tokens.authTokenHash(tokens.appleAuthToken(serial)));
        if (googleObjectId != null) row.setGoogleObjectId(googleObjectId);
        Map<String, Object> card = loyaltyService.card(tenant, lead, programId);
        row.setLastStamps(card.get("stamps") instanceof Number
                ? ((Number) card.get("stamps")).intValue() : 0);
        row.setLastStatus(String.valueOf(card.get("status")));
        row.setUpdatedAt(Instant.now());
        return registrations.save(row);
    }

    // ---------- staff scan / manual code ----------

    public Map<String, Object> scanPreview(Tenant tenant, String code) {
        Resolved resolved = resolve(tenant, code);
        return preview(tenant, resolved);
    }

    public Map<String, Object> scanAction(Tenant tenant, String code, String action, boolean notify) {
        Resolved resolved = resolve(tenant, code);
        Map<String, Object> card = loyaltyService.card(tenant, resolved.lead, resolved.programId);
        Long currentCardId = cardIdOf(card);
        if (resolved.cardId != null && currentCardId != null
                && !resolved.cardId.equals(currentCardId)) {
            throw new IllegalArgumentException(
                    "This code belongs to an older stamp card. Ask the customer to open their current pass.");
        }
        Map<String, Object> result;
        if ("stamp".equals(action)) {
            result = loyaltyService.stamp(tenant, resolved.lead.getWaUser(), resolved.programId, notify);
        } else if ("redeem".equals(action)) {
            result = loyaltyService.redeem(tenant, resolved.lead.getWaUser(), resolved.programId,
                    notify, resolved.manual ? "wallet_code" : "wallet_qr");
            if (resolved.manualCodeRow != null && resolved.manualCodeRow.getUsedAt() == null) {
                resolved.manualCodeRow.setUsedAt(Instant.now());
                redeemCodes.save(resolved.manualCodeRow);
            }
        } else {
            throw new IllegalArgumentException("Choose stamp or redeem.");
        }
        Map<String, Object> out = preview(tenant, resolved);
        out.put("result", result);
        out.put("action", action);
        return out;
    }

    private static class Resolved {
        Lead lead;
        String programId;
        Long cardId;
        boolean manual;
        WalletRedeemCode manualCodeRow;
    }

    private Resolved resolve(Tenant tenant, String code) {
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("Scan the QR code or type the manual code.");
        }
        Resolved resolved = new Resolved();
        if (WalletTokenService.looksLikeToken(code)) {
            WalletTokenService.Claims claims = tokens.verify(code, WalletTokenService.PURPOSE_REDEEM);
            if (!tenant.getId().equals(claims.tenantId)) {
                throw new IllegalArgumentException("This pass belongs to another business.");
            }
            resolved.lead = requireLead(tenant, claims.waUser);
            resolved.programId = claims.programId;
            resolved.cardId = claims.cardId;
            resolved.manual = false;
            return resolved;
        }
        String normalized = WalletTokenService.normalizeManualCode(code);
        if (normalized.length() != 8) {
            throw new IllegalArgumentException("Manual code must be 8 characters, like ABCD-2345.");
        }
        WalletRedeemCode row = null;
        for (String hash : tokens.manualCodeHashes(normalized)) {
            row = redeemCodes.findByCodeHash(hash).orElse(null);
            if (row != null) break;
        }
        if (row == null || !tenant.getId().equals(row.getTenantId())) {
            throw new IllegalArgumentException("Manual code not found for this business.");
        }
        if (row.getUsedAt() != null) {
            throw new IllegalArgumentException("This manual code was already used to redeem.");
        }
        if (row.getExpiresAt() != null && row.getExpiresAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("This manual code has expired. Ask the customer to reopen their wallet link.");
        }
        resolved.lead = requireLead(tenant, row.getWaUser());
        resolved.programId = row.getProgramId();
        resolved.cardId = row.getCardId();
        resolved.manual = true;
        resolved.manualCodeRow = row;
        return resolved;
    }

    private Map<String, Object> preview(Tenant tenant, Resolved resolved) {
        Map<String, Object> card = loyaltyService.card(tenant, resolved.lead, resolved.programId);
        int stamps = card.get("stamps") instanceof Number ? ((Number) card.get("stamps")).intValue() : 0;
        int goal = card.get("goal") instanceof Number ? ((Number) card.get("goal")).intValue() : 0;
        boolean active = "active".equals(String.valueOf(card.get("status")));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("customerName", resolved.lead.getName() == null ? "" : resolved.lead.getName());
        out.put("waUser", resolved.lead.getWaUser());
        out.put("programId", resolved.programId);
        out.put("card", card);
        out.put("canStamp", Boolean.valueOf(active && stamps < goal));
        out.put("canRedeem", Boolean.valueOf(active && goal > 0 && stamps >= goal));
        out.put("blockedReason", active ? "" : blockedReason(card));
        out.put("source", resolved.manual ? "manual_code" : "qr");
        return out;
    }

    /** Current manual code for a card; hash row controls expiry + single-use redeem. */
    String manualCode(Tenant tenant, Lead lead, String programId, Long cardId) {
        long bucket = Instant.now().getEpochSecond() / (7L * 24 * 3600);
        String seed = tenant.getId() + "|" + lead.getWaUser() + "|" + programId + "|" + cardId + "|" + bucket;
        String code = tokens.derivedManualCode(seed);
        String hash = tokens.manualCodeHash(code);
        WalletRedeemCode row = redeemCodes.findByCodeHash(hash).orElse(null);
        if (row == null) {
            row = new WalletRedeemCode();
            row.setTenantId(tenant.getId());
            row.setWaUser(lead.getWaUser());
            row.setProgramId(LoyaltyService.baseProgramId(programId));
            row.setCardId(cardId);
            row.setCodeHash(hash);
            row.setExpiresAt(Instant.now().plus(9, ChronoUnit.DAYS));
            redeemCodes.save(row);
        }
        return code;
    }

    // ---------- helpers ----------

    private String resolveProgram(Tenant tenant, Lead lead, String programId) {
        if (programId != null && !programId.trim().isEmpty()) {
            return LoyaltyService.baseProgramId(programId.trim());
        }
        for (Map<String, Object> card : loyaltyService.cards(tenant, lead)) {
            if ("active".equals(String.valueOf(card.get("status")))) {
                return LoyaltyService.baseProgramId(String.valueOf(card.get("id")));
            }
        }
        List<Map<String, Object>> events = loyaltyService.events(tenant);
        if (!events.isEmpty()) {
            return LoyaltyService.baseProgramId(String.valueOf(events.get(0).get("id")));
        }
        throw new IllegalArgumentException("Create a stamp card event first.");
    }

    /**
     * A signed add link that names a card must resolve to that exact card.
     * Never silently enrol/issue a different card for an old or mismatched link.
     */
    private Map<String, Object> enrolledCardForClaims(Tenant tenant, Lead lead,
                                                      WalletTokenService.Claims claims) {
        if (claims.cardId == null) {
            return ensureEnrolled(tenant, lead, claims.programId);
        }
        Map<String, Object> card = loyaltyService.card(tenant, lead, claims.programId);
        requireCardClaim(claims, card);
        return card;
    }

    static void requireCardClaim(WalletTokenService.Claims claims, Map<String, Object> card) {
        if (claims != null && claims.cardId != null && !claims.cardId.equals(cardIdOf(card))) {
            throw new IllegalArgumentException(
                    "This wallet link belongs to an older stamp card. Ask the business for a fresh link.");
        }
    }

    private Map<String, Object> ensureEnrolled(Tenant tenant, Lead lead, String programId) {
        for (Map<String, Object> card : loyaltyService.cards(tenant, lead)) {
            if ("active".equals(String.valueOf(card.get("status")))
                    && LoyaltyService.baseProgramId(String.valueOf(card.get("id")))
                            .equals(LoyaltyService.baseProgramId(programId))) {
                return loyaltyService.card(tenant, lead, programId);
            }
        }
        loyaltyService.apply(tenant, lead.getWaUser(), programId);
        return loyaltyService.card(tenant, lead, programId);
    }

    /** Plain customer/staff reason a card cannot be added, stamped or redeemed. */
    static String blockedReason(Map<String, Object> card) {
        String status = card == null ? "" : String.valueOf(card.get("status"));
        if ("expired".equals(status)) return "This stamp card has expired.";
        if ("inactive".equals(status)) return "This stamp promotion is not active.";
        if ("redeemed".equals(status)) return "This stamp card is already redeemed.";
        if ("removed".equals(status)) return "This stamp card was removed.";
        return "This stamp card is not active.";
    }

    static void requireUsableCard(Map<String, Object> card) {
        if (card == null || !"active".equals(String.valueOf(card.get("status")))) {
            throw new IllegalArgumentException(blockedReason(card));
        }
    }

    static Long cardIdOf(Map<String, Object> card) {
        Object value = card == null ? null : card.get("cardId");
        return value instanceof Number ? Long.valueOf(((Number) value).longValue()) : null;
    }

    private Tenant requireTenant(Long tenantId) {
        Tenant tenant = tenantId == null ? null : tenantRepository.findById(tenantId).orElse(null);
        if (tenant == null || tenant.isRemoved()) {
            throw new IllegalArgumentException("Business not found.");
        }
        return tenant;
    }

    private Lead requireLead(Tenant tenant, String waUser) {
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("Customer is required.");
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser.trim()).orElse(null);
        if (lead == null) {
            throw new IllegalArgumentException("Customer not found.");
        }
        return lead;
    }
}
