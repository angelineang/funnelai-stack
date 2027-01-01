package com.clinicbot.service;

import com.clinicbot.config.ChannelProperties;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChannelConnectTest {

    @Test
    void missingAppNamesTheEnvVar() {
        ChannelConnectService service = service(new ChannelProperties());
        Tenant tenant = tenant(1L, "acme");
        assertTrue(message(service, tenant, "instagram").contains("META_APP_ID"));
        assertTrue(message(service, tenant, "facebook-groups").contains("META_APP_ID"));
        assertTrue(message(service, tenant, "linkedin").contains("LINKEDIN_CLIENT_ID"));
        assertTrue(message(service, tenant, "x").contains("X_CLIENT_ID"));
        assertTrue(message(service, tenant, "youtube-shorts").contains("GOOGLE_CLIENT_ID"));
        assertTrue(message(service, tenant, "google-business").contains("GOOGLE_CLIENT_ID"));
        assertTrue(message(service, tenant, "tiktok").contains("TIKTOK_APP_ID"));
        assertTrue(message(service, tenant, "xhs").contains("XHS_APP_ID"));
    }

    @Test
    void missingSecretNamesTheEnvVar() {
        ChannelProperties properties = new ChannelProperties();
        properties.setFacebookAppId("meta-app");
        properties.setLinkedinClientId("li-id");
        properties.setXClientId("x-id");
        properties.setGoogleClientId("g-id");
        ChannelConnectService service = service(properties);
        Tenant tenant = tenant(1L, "acme");
        assertTrue(message(service, tenant, "instagram").contains("META_APP_SECRET"));
        assertTrue(message(service, tenant, "linkedin").contains("LINKEDIN_CLIENT_SECRET"));
        assertTrue(message(service, tenant, "x").contains("X_CLIENT_SECRET"));
        assertTrue(message(service, tenant, "youtube-shorts").contains("GOOGLE_CLIENT_SECRET"));
    }

    @Test
    void eachPlatformUsesItsOwnLoginUrl() {
        ChannelProperties properties = configured();
        ChannelConnectService service = service(properties);
        Tenant tenant = tenant(1L, "acme");

        String instagram = url(service, tenant, "instagram");
        assertTrue(instagram.startsWith("https://www.facebook.com/v21.0/dialog/oauth?"));
        assertTrue(instagram.contains("instagram_basic"));
        assertTrue(instagram.contains("pages_show_list"));
        assertTrue(instagram.contains("IG_API_ONBOARDING") || instagram.contains("setup"));
        assertTrue(instagram.contains("callback%2Finstagram") || instagram.contains("callback/instagram"));
        assertFalse(instagram.contains("meta-secret"));
        assertFalse(instagram.contains("instagram.com/oauth/authorize"));

        String groups = url(service, tenant, "facebook-groups");
        assertTrue(groups.startsWith("https://www.facebook.com/v21.0/dialog/oauth?"));
        assertTrue(groups.contains("groups_access_member_info"));
        assertTrue(groups.contains("callback%2Ffacebook-groups") || groups.contains("callback/facebook-groups"));

        String linkedin = url(service, tenant, "linkedin");
        assertTrue(linkedin.startsWith("https://www.linkedin.com/oauth/v2/authorization?"));
        assertTrue(linkedin.contains("w_organization_social"));
        assertFalse(linkedin.contains("li-secret"));

        String x = url(service, tenant, "x");
        assertTrue(x.startsWith("https://x.com/i/oauth2/authorize?"));
        assertTrue(x.contains("code_challenge="));
        assertTrue(x.contains("code_challenge_method=S256"));
        assertFalse(x.contains("x-secret"));

        String shorts = url(service, tenant, "youtube-shorts");
        assertTrue(shorts.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"));
        assertTrue(shorts.contains("youtube.upload"));
        assertTrue(shorts.contains("oauth%2Fgoogle%2Fcallback") || shorts.contains("oauth/google/callback"));
        assertFalse(shorts.contains("g-secret"));

        String facebook = url(service, tenant, "facebook");
        assertTrue(facebook.startsWith("https://www.facebook.com/v21.0/dialog/oauth?"));
        assertTrue(facebook.contains("pages_show_list"));
        // Enable Instagram from Facebook Page reads the linked IG account
        // with this login's Page token: instagram_basic must be granted here.
        assertTrue(facebook.contains("instagram_basic"));
        // Facebook connect auto-enables linked IG; DM sync needs these or
        // IG connects with media visible but 0 DM sessions.
        assertTrue(facebook.contains("instagram_manage_messages"));
        assertTrue(facebook.contains("instagram_manage_comments"));
        assertTrue(facebook.contains("pages_manage_posts"));
        assertTrue(facebook.contains("pages_read_engagement"));
        assertTrue(facebook.contains("pages_read_user_content"));
        assertTrue(facebook.contains("pages_manage_engagement"));
        assertTrue(facebook.contains("pages_messaging"));
        assertTrue(facebook.contains("pages_manage_metadata"));
        assertTrue(facebook.contains("callback%2Ffacebook") || facebook.contains("callback/facebook"));

        String disabled = "{\n  \"error\": {\n    \"code\": 403,\n    \"message\": \"My Business Account Management API has not been used in project 208027759935 before or it is disabled. Enable it by visiting https://console.developers.google.com/apis/api/mybusinessaccountmanagement.googleapis.com/overview?project=208027759935 then retry.\"\n  }\n}";
        String shown = ChannelConnectService.googleApiMessage(disabled);
        assertTrue(shown.contains("Turn on the My Business Account Management API"));
        assertTrue(shown.contains("project=208027759935"));
        assertFalse(shown.contains("<EOL>"));
        assertFalse(shown.contains("\"error\""));

        String business = url(service, tenant, "google-business");
        assertTrue(business.contains("business.manage"));
        assertTrue(business.contains("oauth%2Fgoogle%2Fcallback") || business.contains("oauth/google/callback"));
        assertFalse(shorts.equals(business));
    }

    @Test
    void whatsappSavesOnlyTheSignedInCompany() {
        TenantRepository tenants = mock(TenantRepository.class);
        ChannelConnectService service = new ChannelConnectService(new ChannelProperties(), mock(CompanyChannelRepository.class), tenants, new ObjectMapper());
        Tenant mine = tenant(1L, "acme");
        Tenant other = tenant(2L, "other");
        other.setMetaPhoneNumberId("99999999");
        when(tenants.findByMetaPhoneNumberId("12345678")).thenReturn(Optional.of(other));

        IllegalArgumentException rejected = assertThrows(IllegalArgumentException.class, () -> service.connectWhatsapp(mine, "12345678"));
        assertTrue(rejected.getMessage().contains("another company"));
        assertEquals("99999999", other.getMetaPhoneNumberId());
        assertEquals(null, mine.getMetaPhoneNumberId());
        verify(tenants, never()).save(any(Tenant.class));

        when(tenants.findByMetaPhoneNumberId("12345678")).thenReturn(Optional.empty());
        when(tenants.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        Map<String, Object> saved = service.connectWhatsapp(mine, " 12345678 ");
        assertEquals("12345678", mine.getMetaPhoneNumberId());
        assertEquals("99999999", other.getMetaPhoneNumberId());
        assertEquals(Boolean.TRUE, saved.get("connected"));
        assertEquals("12345678", saved.get("accountName"));
        verify(tenants).save(mine);
    }

    @Test
    void instagramFromFacebookErrorIsExact() {
        String noLinked = ChannelConnectService.instagramFromFacebookError(
                "Nuvo Clinic", true, "", "");
        assertTrue(noLinked.contains("Nuvo Clinic"));
        assertTrue(noLinked.contains("no linked Instagram professional account"));
        assertTrue(noLinked.contains("instagram_business_account"));
        assertTrue(noLinked.contains("Enable Instagram from Facebook Page again"));

        // Page token read the Page but Meta omitted the linked-IG fields:
        // a scope/link problem, never "Page not returned for stored login".
        String diagnostics = ChannelConnectService.instagramFromFacebookDiagnostics(
                true, true, 3, true, false);
        String pageMissing = ChannelConnectService.instagramFromFacebookError(
                "Nuvo Clinic", false, "", "", diagnostics);
        assertTrue(pageMissing.contains("returned no linked Instagram account"));
        assertTrue(pageMissing.contains("instagram_basic"));
        assertTrue(pageMissing.contains("Diagnostics:"));
        assertTrue(pageMissing.contains("3 Page(s) visible"));
        assertTrue(pageMissing.contains("NOT granted"));

        String graph = ChannelConnectService.instagramFromFacebookError(
                "Nuvo Clinic", false, "(#200) Requires instagram_basic permission", "(#190) token expired");
        assertTrue(graph.contains("Page-token error: (#200)"));
        assertTrue(graph.contains("Facebook-login error: (#190)"));
    }

    @Test
    void accountsDataUnwrapsGraphListRoot() throws Exception {
        // /me/accounts returns {data:[...]} — treating the root as the array
        // made every Page look "not returned for the stored Facebook login".
        ObjectMapper mapper = new ObjectMapper();
        com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(
                "{\"data\":[{\"id\":\"744\",\"name\":\"Nuvo Clinic\"}]}");
        assertEquals(1, ChannelConnectService.accountsData(root).size());
        assertEquals("744", ChannelConnectService.accountsData(root).get(0).path("id").asText());
        assertEquals(0, ChannelConnectService.accountsData(mapper.readTree("{}")).size());
        assertEquals(0, ChannelConnectService.accountsData(null).size());
        assertTrue(ChannelConnectService.scopeGranted("public_profile,instagram_basic,pages_show_list", "instagram_basic"));
        assertFalse(ChannelConnectService.scopeGranted("public_profile,pages_show_list", "instagram_basic"));
        assertFalse(ChannelConnectService.scopeGranted(null, "instagram_basic"));
    }

    @Test
    void instagramFromFacebookUrlsEncodeNestedFieldBraces() throws Exception {
        // Both Enable routes (Page token + Facebook-login /me/accounts) must
        // URL-encode Graph nested-field braces: raw { } in the query makes
        // URI.create throw "Illegal character in query".
        String[] urls = {
                ChannelConnectService.linkedInstagramPageUrl("123", "page token"),
                ChannelConnectService.linkedInstagramAccountsUrl("user token")
        };
        for (String url : urls) {
            java.net.URI uri = java.net.URI.create(url);
            assertFalse(url.contains("{"));
            assertFalse(url.contains("}"));
            assertTrue(url.contains("%7B"));
            assertTrue(url.contains("%7D"));
            String decoded = java.net.URLDecoder.decode(uri.getRawQuery(), "UTF-8");
            assertTrue(decoded.contains("instagram_business_account{id,username,name}"));
            assertTrue(decoded.contains("connected_instagram_account{id,username,name}"));
        }
    }

    @Test
    void disconnectClearsTheSavedAccount() {
        TenantRepository tenants = mock(TenantRepository.class);
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        ChannelConnectService service = new ChannelConnectService(new ChannelProperties(), channels, tenants, new ObjectMapper());
        Tenant mine = tenant(1L, "acme");
        mine.setMetaPhoneNumberId("12345678");
        when(tenants.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> cleared = service.disconnect(mine, "whatsapp");
        assertEquals(Boolean.FALSE, cleared.get("connected"));
        assertEquals(null, mine.getMetaPhoneNumberId());
        verify(tenants).save(mine);

        // Historical data retained: login clears, row + last-synced stay.
        CompanyChannel youtube = new CompanyChannel();
        youtube.setAccessToken("token");
        youtube.setAccountName("Channel");
        youtube.setSyncedAt(java.time.Instant.parse("2026-12-30T00:00:00Z"));
        when(channels.findByTenantIdAndPlatform(1L, "youtube-shorts")).thenReturn(Optional.of(youtube));
        Map<String, Object> yt = service.disconnect(mine, "youtube-shorts");
        assertEquals(Boolean.TRUE, yt.get("historicalDataRetained"));
        assertEquals(null, youtube.getAccessToken());
        assertEquals("Channel", youtube.getAccountName());
        assertTrue(youtube.getSyncedAt() != null);
        verify(channels).save(youtube);
        verify(channels, never()).delete(any(CompanyChannel.class));
    }

    @Test
    void disconnectFacebookAlsoDisconnectsInstagramTogether() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        ChannelConnectService service = new ChannelConnectService(
                new ChannelProperties(), channels, mock(TenantRepository.class), new ObjectMapper());
        Tenant mine = tenant(1L, "acme");
        CompanyChannel fb = new CompanyChannel();
        fb.setPlatform("facebook");
        fb.setAccessToken("fb-user");
        fb.setPageAccessToken("fb-page");
        fb.setGrantedScopes("instagram_basic,instagram_manage_messages");
        fb.setAccountName("Nuvo Clinic");
        fb.setSyncedAt(java.time.Instant.parse("2026-12-30T00:00:00Z"));
        CompanyChannel ig = new CompanyChannel();
        ig.setPlatform("instagram");
        ig.setAccessToken("ig-page");
        ig.setPageAccessToken("ig-page");
        ig.setGrantedScopes("instagram_basic");
        ig.setAccountName("@nuvo_clinic");
        ig.setSyncedAt(java.time.Instant.parse("2026-12-30T00:00:00Z"));
        when(channels.findByTenantIdAndPlatform(1L, "facebook")).thenReturn(Optional.of(fb));
        when(channels.findByTenantIdAndPlatform(1L, "instagram")).thenReturn(Optional.of(ig));

        Map<String, Object> out = service.disconnect(mine, "facebook");
        assertEquals(Boolean.FALSE, out.get("connected"));
        assertEquals(Boolean.FALSE, out.get("instagramConnected"));
        assertEquals(Boolean.TRUE, out.get("historicalDataRetained"));
        assertTrue(String.valueOf(out.get("disconnectedPlatforms")).contains("instagram"));
        for (CompanyChannel row : new CompanyChannel[]{fb, ig}) {
            assertEquals(null, row.getAccessToken());
            assertEquals(null, row.getPageAccessToken());
            assertEquals(null, row.getGrantedScopes());
            assertFalse(row.hasLogin());
            assertTrue(row.getSyncedAt() != null);
            assertTrue(row.getConnectionNote().contains("Historical"));
        }
        assertEquals("@nuvo_clinic", ig.getAccountName());
        verify(channels).save(fb);
        verify(channels).save(ig);
        verify(channels, never()).delete(any(CompanyChannel.class));
    }

    @Test
    void instagramNotConnectedNoteNamesReasonAndNextStep() {
        String declined = ChannelConnectService.instagramNotConnectedNote(
                "Nuvo Clinic", "public_profile,pages_show_list", false);
        assertTrue(declined.contains("instagram_basic was not granted"));
        assertTrue(declined.contains("instagram_manage_messages"));
        String config = ChannelConnectService.instagramNotConnectedNote(
                "Nuvo Clinic", "public_profile", true);
        assertTrue(config.contains("Login for Business configuration"));
        String noLink = ChannelConnectService.instagramNotConnectedNote(
                "Nuvo Clinic", "public_profile,instagram_basic,instagram_manage_messages", false);
        assertTrue(noLink.contains("no Instagram professional account is linked"));
        assertTrue(noLink.contains("Business Suite"));
        assertTrue(noLink.contains("connects together automatically"));
    }

    @Test
    void telegramRejectsATokenBeforeCallingTelegram() {
        ChannelConnectService service = service(new ChannelProperties());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.connectTelegram(tenant(1L, "acme"), "not-a-token"));
        assertTrue(ex.getMessage().contains("bot token"));
    }

    @Test
    void absolutePublicBaseRejectsBlankAndRelative() {
        assertEquals("https://antcore.ai", ChannelConnectService.absolutePublicBase(null));
        assertEquals("https://antcore.ai", ChannelConnectService.absolutePublicBase(""));
        assertEquals("https://antcore.ai", ChannelConnectService.absolutePublicBase("  /  "));
        assertEquals("https://antcore.ai", ChannelConnectService.absolutePublicBase("https://antcore.ai/"));
        assertEquals("https://antcore.ai", ChannelConnectService.absolutePublicBase("antcore.ai"));
        assertEquals("https://antcore.ai", ChannelConnectService.absolutePublicBase("https://"));
        assertEquals("https://antcore.ai", ChannelConnectService.absolutePublicBase("https://antcore.ai/extra/path"));
        assertEquals("https://staging.example.com", ChannelConnectService.absolutePublicBase("https://staging.example.com"));
    }

    @Test
    void blankPublicBaseStillSendsAbsoluteFacebookRedirect() {
        ChannelProperties properties = configured();
        properties.setPublicBaseUrl("");
        String facebook = url(service(properties), tenant(1L, "acme"), "facebook");
        assertTrue(facebook.contains("redirect_uri=")
                && (facebook.contains("https%3A%2F%2Fantcore.ai%2Fapi%2Fchannels%2Fcallback%2Ffacebook")
                || facebook.contains("https://antcore.ai/api/channels/callback/facebook")));
    }


    @Test
    void facebookLoginForBusinessUsesConfigIdWithoutScope() {
        ChannelProperties properties = configured();
        properties.setFacebookLoginConfigId("fb-config-123");
        ChannelConnectService service = service(properties);
        Tenant tenant = tenant(1L, "acme");

        Map<String, Object> started = service.start(tenant, "facebook");
        String facebook = String.valueOf(started.get("url"));
        assertTrue(facebook.contains("config_id=fb-config-123"));
        assertTrue(facebook.contains("response_type=code"));
        assertFalse(facebook.contains("scope="));
        assertEquals("facebook-login-for-business", started.get("flow"));
        assertEquals("personal-profile-admin", started.get("guidance"));

        // Instagram reuses the Facebook configuration unless its own is set.
        String instagram = url(service, tenant, "instagram");
        assertTrue(instagram.contains("config_id=fb-config-123"));
        assertFalse(instagram.contains("extras="));
        properties.setInstagramLoginConfigId("ig-config-456");
        assertTrue(url(service, tenant, "instagram").contains("config_id=ig-config-456"));
    }

    @Test
    void classicFacebookLoginFallbackAsksAgainAndReturnsScopes() {
        ChannelConnectService service = service(configured());
        Tenant tenant = tenant(1L, "acme");
        Map<String, Object> started = service.start(tenant, "facebook");
        String facebook = String.valueOf(started.get("url"));
        assertTrue(facebook.contains("auth_type=rerequest"));
        assertTrue(facebook.contains("return_scopes=true"));
        assertTrue(facebook.contains("response_type=code"));
        assertTrue(facebook.contains("business_management"));
        assertTrue(facebook.contains("public_profile"));
        assertFalse(facebook.contains("config_id="));
        assertEquals("facebook-login", started.get("flow"));
    }

    @Test
    void cancelledMetaLoginSaysNothingConnected() {
        ChannelConnectService service = service(configured());
        String redirect = service.finishDenied("facebook", "access_denied", "access_denied");
        assertTrue(redirect.contains("result=failed"));
        assertTrue(redirect.contains("cancelled") || redirect.contains("Cancelled"));
    }

    @Test
    void featureUnavailableErrorShowsMetaChecklist() {
        ChannelConnectService service = service(configured());
        String redirect = service.finishDenied("facebook", "server_error",
                "Feature unavailable: Facebook Login is currently unavailable for this app "
                        + "as we are updating additional details for this app.");
        assertTrue(redirect.contains("result=failed"));
        assertTrue(redirect.contains("public_profile"));
        assertTrue(redirect.contains("App+Roles") || redirect.contains("App%20Roles"));
    }

    @Test
    void pageSelectionIsTenantScopedAndExpires() {
        ChannelConnectService service = service(configured());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.pendingPages(tenant(2L, "other"), "facebook", "missing-selection"));
        assertTrue(ex.getMessage().contains("expired"));
        assertThrows(IllegalArgumentException.class,
                () -> service.selectPage(tenant(1L, "acme"), "facebook", "missing-selection", "123"));
    }

    @Test
    void selectPageSavesFastAndSyncsInBackground() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        when(channels.findByTenantIdAndPlatform(any(), any())).thenReturn(Optional.empty());
        ChannelConnectService service = new ChannelConnectService(configured(), channels,
                mock(TenantRepository.class), new ObjectMapper());
        List<Runnable> queued = new ArrayList<Runnable>();
        service.connectSyncExecutor = new java.util.concurrent.AbstractExecutorService() {
            public void execute(Runnable command) { queued.add(command); }
            public void shutdown() { }
            public List<Runnable> shutdownNow() { return Collections.emptyList(); }
            public boolean isShutdown() { return false; }
            public boolean isTerminated() { return false; }
            public boolean awaitTermination(long timeout, java.util.concurrent.TimeUnit unit) { return true; }
        };
        service.selections.put("sel-1", new ChannelConnectService.Selection("acme", "facebook", "user-token",
                Collections.singletonList(new ChannelConnectService.PageChoice(
                        "123", "Nuvo Clinic", "page-token", "456", "nuvo_clinic")),
                System.currentTimeMillis()));
        Map<String, Object> out = service.selectPage(tenant(1L, "acme"), "facebook", "sel-1", "123");
        assertEquals(Boolean.TRUE, out.get("connected"));
        assertEquals(Boolean.TRUE, out.get("syncStarted"));
        assertEquals(Boolean.TRUE, out.get("instagramConnected"));
        // FB + IG background sync queued, none ran inside the request.
        assertEquals(2, queued.size());
        verify(channels, org.mockito.Mockito.atLeast(2)).save(any(CompanyChannel.class));
    }

    private static String message(ChannelConnectService service, Tenant tenant, String platform) {
        return assertThrows(IllegalArgumentException.class, () -> service.start(tenant, platform)).getMessage();
    }

    private static String url(ChannelConnectService service, Tenant tenant, String platform) {
        return String.valueOf(service.start(tenant, platform).get("url"));
    }

    private static ChannelConnectService service(ChannelProperties properties) {
        return new ChannelConnectService(properties, mock(CompanyChannelRepository.class), mock(TenantRepository.class), new ObjectMapper());
    }

    private static ChannelProperties configured() {
        ChannelProperties properties = new ChannelProperties();
        properties.setPublicBaseUrl("https://antcore.ai");
        properties.setFacebookAppId("meta-app");
        properties.setFacebookAppSecret("meta-secret");
        properties.setLinkedinClientId("li-id");
        properties.setLinkedinClientSecret("li-secret");
        properties.setXClientId("x-id");
        properties.setXClientSecret("x-secret");
        properties.setGoogleClientId("g-id");
        properties.setGoogleClientSecret("g-secret");
        return properties;
    }

    private static Tenant tenant(Long id, String code) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setCode(code);
        return tenant;
    }
}
