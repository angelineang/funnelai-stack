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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.Security;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WalletPassTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private WalletProperties properties;
    private WalletTokenService tokens;
    private LoyaltyService loyalty;
    private WalletPassRegistrationRepository registrations;
    private WalletRedeemCodeRepository redeemCodes;
    private WalletPassService service;
    private Tenant tenant;
    private Lead lead;
    private Map<String, Object> cardView;

    @BeforeEach
    void setUp() {
        properties = new WalletProperties();
        properties.setTokenSecret("test-wallet-secret-123456");
        tokens = new WalletTokenService(properties, "", "");
        loyalty = mock(LoyaltyService.class);
        registrations = mock(WalletPassRegistrationRepository.class);
        redeemCodes = mock(WalletRedeemCodeRepository.class);
        TenantRepository tenantRepository = mock(TenantRepository.class);
        LeadRepository leadRepository = mock(LeadRepository.class);
        AppProperties appProperties = new AppProperties();
        appProperties.setPublicBaseUrl("https://antcore.ai");
        WalletGoogleClient googleClient = new WalletGoogleClient(properties, mock(RestTemplate.class));
        service = new WalletPassService(properties, appProperties, tokens, loyalty, googleClient,
                tenantRepository, leadRepository, registrations, redeemCodes);

        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("kopi");
        tenant.setName("Kopi House");
        lead = new Lead();
        lead.setTenantId(7L);
        lead.setWaUser("60123456789");
        lead.setName("Aina");
        cardView = new LinkedHashMap<String, Object>();
        cardView.put("id", "kopi");
        cardView.put("event", "Kopi Card");
        cardView.put("reward", "a free drink");
        cardView.put("stamps", Integer.valueOf(3));
        cardView.put("goal", Integer.valueOf(3));
        cardView.put("status", "active");
        cardView.put("month", "2026-12");
        cardView.put("cardId", Long.valueOf(42L));

        when(tenantRepository.findById(7L)).thenReturn(Optional.of(tenant));
        when(leadRepository.findByTenantIdAndWaUser(7L, "60123456789")).thenReturn(Optional.of(lead));
        when(loyalty.cards(eq(tenant), eq(lead))).thenReturn(Collections.singletonList(cardView));
        when(loyalty.card(eq(tenant), eq(lead), anyString())).thenReturn(cardView);
        when(registrations.findBySerialNumberAndDeviceLibraryIdentifier(anyString(), eq("")))
                .thenReturn(Optional.empty());
        when(registrations.save(any(WalletPassRegistration.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(redeemCodes.findByCodeHash(anyString())).thenReturn(Optional.empty());
        when(redeemCodes.save(any(WalletRedeemCode.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void signedTokenRoundTripAndTamperFails() {
        String token = tokens.sign(WalletTokenService.PURPOSE_REDEEM, 7L, "60123456789", "kopi", 42L, 3600);
        WalletTokenService.Claims claims = tokens.verify(token, WalletTokenService.PURPOSE_REDEEM);
        assertEquals(Long.valueOf(7L), claims.tenantId);
        assertEquals(Long.valueOf(42L), claims.cardId);
        assertThrows(IllegalArgumentException.class,
                () -> tokens.verify(token, WalletTokenService.PURPOSE_ADD));
        String tampered = token.substring(0, token.length() - 2) + "aa";
        assertThrows(IllegalArgumentException.class,
                () -> tokens.verify(tampered, WalletTokenService.PURPOSE_REDEEM));
        String expired = tokens.sign(WalletTokenService.PURPOSE_REDEEM, 7L, "60123456789", "kopi", 42L, -10);
        assertThrows(IllegalArgumentException.class,
                () -> tokens.verify(expired, WalletTokenService.PURPOSE_REDEEM));
    }

    @Test
    void notConfiguredIsGracefulWithMissingEnvNames() {
        String token = tokens.sign(WalletTokenService.PURPOSE_ADD, 7L, "60123456789", "kopi", 42L, 3600);
        WalletPassService.NotConfigured apple = assertThrows(WalletPassService.NotConfigured.class,
                () -> service.applePass(token));
        assertTrue(apple.missing.contains("APPLE_WALLET_CERT_P12_BASE64"));
        WalletPassService.NotConfigured google = assertThrows(WalletPassService.NotConfigured.class,
                () -> service.googleSaveUrl(token));
        assertTrue(google.missing.contains("GOOGLE_WALLET_ISSUER_ID"));
        Map<String, Object> status = service.status();
        assertEquals(Boolean.FALSE, status.get("anyConfigured"));
        assertFalse(String.valueOf(status.get("envPlaceholders")).contains("test-wallet-secret"));
    }

    @Test
    void applePassIsRealSignedPkpass() throws Exception {
        configureApple();
        String token = tokens.sign(WalletTokenService.PURPOSE_ADD, 7L, "60123456789", "kopi", 42L, 3600);
        WalletPassService.ApplePass pass = service.applePass(token);
        Map<String, byte[]> entries = unzip(pass.bytes);
        assertTrue(entries.containsKey("pass.json"));
        assertTrue(entries.containsKey("manifest.json"));
        assertTrue(entries.containsKey("signature"));
        assertTrue(entries.containsKey("icon.png"));
        JsonNode passJson = JSON.readTree(entries.get("pass.json"));
        assertEquals("pass.ai.antcore.stamp", passJson.path("passTypeIdentifier").asText());
        assertEquals("rgb(10, 22, 48)", passJson.path("backgroundColor").asText());
        assertEquals("https://antcore.ai/api/wallet/apple", passJson.path("webServiceURL").asText());
        String barcode = passJson.path("barcodes").get(0).path("message").asText();
        WalletTokenService.Claims claims = tokens.verify(barcode, WalletTokenService.PURPOSE_REDEEM);
        assertEquals(Long.valueOf(42L), claims.cardId);
        JsonNode manifest = JSON.readTree(entries.get("manifest.json"));
        String expectedHash = WalletTokenService.hex(
                MessageDigest.getInstance("SHA-1").digest(entries.get("pass.json")));
        assertEquals(expectedHash, manifest.path("pass.json").asText());
        CMSSignedData signed = new CMSSignedData(
                new CMSProcessableByteArray(entries.get("manifest.json")), entries.get("signature"));
        assertEquals(1, signed.getSignerInfos().size());
    }

    @Test
    void googleSaveUrlIsSignedJwtAfterUpsert() throws Exception {
        configureGoogle();
        RestTemplate rest = mock(RestTemplate.class);
        when(rest.postForEntity(anyString(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"access_token\":\"tok\",\"expires_in\":3600}"));
        when(rest.exchange(anyString(), any(), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{}"));
        WalletGoogleClient client = new WalletGoogleClient(properties, rest);
        WalletPassService googleService = new WalletPassService(properties, appProps(), tokens, loyalty,
                client, tenantRepo(), leadRepo(), registrations, redeemCodes);
        String token = tokens.sign(WalletTokenService.PURPOSE_ADD, 7L, "60123456789", "kopi", 42L, 3600);
        String url = googleService.googleSaveUrl(token);
        assertTrue(url.startsWith("https://pay.google.com/gp/v/save/"), url);
        String jwt = url.substring("https://pay.google.com/gp/v/save/".length());
        String[] parts = jwt.split("\\.");
        assertEquals(3, parts.length);
        JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
        assertEquals("savetowallet", claims.path("typ").asText());
        JsonNode object = claims.path("payload").path("loyaltyObjects").get(0);
        assertEquals(3, object.path("loyaltyPoints").path("balance").path("int").asInt());
        assertEquals("#0a1630", object.path("hexBackgroundColor").asText());
        String barcode = object.path("barcode").path("value").asText();
        assertEquals(Long.valueOf(42L),
                tokens.verify(barcode, WalletTokenService.PURPOSE_REDEEM).cardId);
    }

    @Test
    void landingAndGoogleRejectMismatchedCardClaim() throws Exception {
        String matching = tokens.sign(WalletTokenService.PURPOSE_ADD, 7L, "60123456789", "kopi", 42L, 3600);
        assertEquals("Kopi House", service.landing(matching).get("tenantName"));
        String mismatched = tokens.sign(WalletTokenService.PURPOSE_ADD, 7L, "60123456789", "kopi", 99L, 3600);
        IllegalArgumentException landingError = assertThrows(IllegalArgumentException.class,
                () -> service.landing(mismatched));
        assertTrue(landingError.getMessage().contains("older stamp card"));
        configureGoogle();
        IllegalArgumentException googleError = assertThrows(IllegalArgumentException.class,
                () -> service.googleSaveUrl(mismatched));
        assertTrue(googleError.getMessage().contains("older stamp card"));
    }

    @Test
    void scanQrPreviewAndRedeemBindsCard() {
        String qr = tokens.sign(WalletTokenService.PURPOSE_REDEEM, 7L, "60123456789", "kopi", 42L, 3600);
        Map<String, Object> preview = service.scanPreview(tenant, qr);
        assertEquals(Boolean.TRUE, preview.get("canRedeem"));
        assertEquals(Boolean.FALSE, preview.get("canStamp"));
        when(loyalty.redeem(eq(tenant), eq("60123456789"), eq("kopi"), eq(true), eq("wallet_qr")))
                .thenReturn(new HashMap<String, Object>());
        Map<String, Object> out = service.scanAction(tenant, qr, "redeem", true);
        assertEquals("redeem", out.get("action"));
        verify(loyalty).redeem(tenant, "60123456789", "kopi", true, "wallet_qr");
        String otherTenant = tokens.sign(WalletTokenService.PURPOSE_REDEEM, 9L, "60123456789", "kopi", 42L, 3600);
        assertThrows(IllegalArgumentException.class, () -> service.scanPreview(tenant, otherTenant));
    }

    @Test
    void manualCodeRedeemIsSingleUse() {
        String code = service.manualCode(tenant, lead, "kopi", 42L);
        assertEquals(9, code.length());
        WalletRedeemCode row = new WalletRedeemCode();
        row.setTenantId(7L);
        row.setWaUser("60123456789");
        row.setProgramId("kopi");
        row.setCardId(42L);
        row.setCodeHash(tokens.manualCodeHash(code));
        row.setExpiresAt(Instant.now().plusSeconds(3600));
        when(redeemCodes.findByCodeHash(tokens.manualCodeHash(code))).thenReturn(Optional.of(row));
        when(loyalty.redeem(eq(tenant), eq("60123456789"), eq("kopi"), eq(true), eq("wallet_code")))
                .thenReturn(new HashMap<String, Object>());
        service.scanAction(tenant, code.toLowerCase(), "redeem", true);
        assertNotNull(row.getUsedAt());
        assertThrows(IllegalArgumentException.class, () -> service.scanPreview(tenant, code));
    }

    @Test
    void syncPushesAppleAndPatchesGoogle() {
        properties.getGoogle().setIssuerId("3388000000022000000");
        properties.getGoogle().setServiceAccountJsonBase64("e30=");
        WalletPassRegistration apple = registration("apple");
        apple.setPushToken("device-push-token");
        WalletPassRegistration google = registration("google");
        google.setGoogleObjectId("3388000000022000000.antcore_x");
        when(registrations.findByTenantIdAndWaUserAndProgramId(7L, "60123456789", "kopi"))
                .thenReturn(java.util.Arrays.asList(apple, google));
        WalletApnsClient apns = mock(WalletApnsClient.class);
        when(apns.push("device-push-token")).thenReturn("");
        WalletGoogleClient googleClient = mock(WalletGoogleClient.class);
        WalletSyncService sync = new WalletSyncService(properties, registrations, apns, googleClient, tokens);
        int touched = sync.syncNow(tenant, lead, cardView);
        assertEquals(2, touched);
        verify(apns).push("device-push-token");
        verify(googleClient).patchObject(any());
        assertEquals(3, apple.getLastStamps());
        assertNotNull(apple.getLastSyncAt());
    }

    @Test
    void apnsClientConstructs() {
        // Regression: OkHttp requires HTTP/1.1 alongside HTTP/2 or the whole
        // app fails to boot (prod 502 on first wallet deploy).
        assertNotNull(new WalletApnsClient(properties));
    }

    @Test
    void apnsDerSignatureConvertsToJose() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = generator.generateKeyPair();
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(pair.getPrivate());
        signature.update("hello".getBytes(StandardCharsets.UTF_8));
        byte[] jose = WalletApnsClient.derToJose(signature.sign());
        assertEquals(64, jose.length);
    }

    private WalletPassRegistration registration(String platform) {
        WalletPassRegistration row = new WalletPassRegistration();
        row.setTenantId(7L);
        row.setWaUser("60123456789");
        row.setProgramId("kopi");
        row.setCardId(42L);
        row.setPlatform(platform);
        row.setSerialNumber("antcore-7-test");
        row.setDeviceLibraryIdentifier("");
        return row;
    }

    private AppProperties appProps() {
        AppProperties props = new AppProperties();
        props.setPublicBaseUrl("https://antcore.ai");
        return props;
    }

    private TenantRepository tenantRepo() {
        TenantRepository repo = mock(TenantRepository.class);
        when(repo.findById(7L)).thenReturn(Optional.of(tenant));
        return repo;
    }

    private LeadRepository leadRepo() {
        LeadRepository repo = mock(LeadRepository.class);
        when(repo.findByTenantIdAndWaUser(7L, "60123456789")).thenReturn(Optional.of(lead));
        return repo;
    }

    private void configureApple() throws Exception {
        if (Security.getProvider("BC") == null) Security.addProvider(new BouncyCastleProvider());
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        X500Name name = new X500Name("CN=Pass Type ID: pass.ai.antcore.stamp");
        Date now = new Date();
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(name,
                BigInteger.valueOf(now.getTime()), now, new Date(now.getTime() + 86400000L),
                name, pair.getPublic());
        X509Certificate cert = new JcaX509CertificateConverter().setProvider("BC")
                .getCertificate(builder.build(
                        new JcaContentSignerBuilder("SHA256withRSA").setProvider("BC").build(pair.getPrivate())));
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        keyStore.load(null, null);
        keyStore.setKeyEntry("pass", pair.getPrivate(), "changeit".toCharArray(),
                new java.security.cert.Certificate[]{cert});
        ByteArrayOutputStream p12 = new ByteArrayOutputStream();
        keyStore.store(p12, "changeit".toCharArray());
        String pem = "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(cert.getEncoded())
                + "\n-----END CERTIFICATE-----";
        properties.getApple().setPassTypeId("pass.ai.antcore.stamp");
        properties.getApple().setTeamId("TEAM123456");
        properties.getApple().setOrgName("AntcoreAI");
        properties.getApple().setCertP12Base64(Base64.getEncoder().encodeToString(p12.toByteArray()));
        properties.getApple().setCertPassword("changeit");
        properties.getApple().setWwdrPemBase64(
                Base64.getEncoder().encodeToString(pem.getBytes(StandardCharsets.UTF_8)));
    }

    private void configureGoogle() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(pair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Map<String, Object> account = new LinkedHashMap<String, Object>();
        account.put("client_email", "wallet@test.iam.gserviceaccount.com");
        account.put("private_key", pem);
        properties.getGoogle().setIssuerId("3388000000022000000");
        properties.getGoogle().setServiceAccountJsonBase64(
                Base64.getEncoder().encodeToString(JSON.writeValueAsBytes(account)));
    }

    private Map<String, byte[]> unzip(byte[] raw) throws Exception {
        Map<String, byte[]> entries = new HashMap<String, byte[]>();
        ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(raw));
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = zip.read(buffer)) > 0) out.write(buffer, 0, read);
            entries.put(entry.getName(), out.toByteArray());
        }
        return entries;
    }

    @Test
    void expiredAndInactiveCardsCannotBeAddedToWallet() {
        java.util.Map<String, Object> expired = new java.util.LinkedHashMap<String, Object>();
        expired.put("status", "expired");
        assertEquals("This stamp card has expired.", WalletPassService.blockedReason(expired));
        assertThrows(IllegalArgumentException.class, () -> WalletPassService.requireUsableCard(expired));
        java.util.Map<String, Object> inactive = new java.util.LinkedHashMap<String, Object>();
        inactive.put("status", "inactive");
        assertEquals("This stamp promotion is not active.", WalletPassService.blockedReason(inactive));
        assertThrows(IllegalArgumentException.class, () -> WalletPassService.requireUsableCard(inactive));
        java.util.Map<String, Object> active = new java.util.LinkedHashMap<String, Object>();
        active.put("status", "active");
        WalletPassService.requireUsableCard(active);
        // Issued pass payloads void inactive/expired passes.
        WalletPassPayloads.Card card = WalletPassPayloads.cardFrom(inactive, "Nuvo Clinic", "Angeline");
        assertTrue(WalletPassPayloads.voided(card));
        assertEquals("Not active", WalletPassPayloads.statusLabel(card));
        assertEquals("INACTIVE", WalletPassPayloads.googleObject(card, "1.class", "1.object", "tok").get("state"));
    }
}
