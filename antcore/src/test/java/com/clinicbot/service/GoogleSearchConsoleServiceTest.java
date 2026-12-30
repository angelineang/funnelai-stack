package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleSearchConsoleServiceTest {

    private TenantRepository repo;
    private RestTemplate rest;
    private ModelKeyCrypto crypto;
    private GoogleSearchConsoleService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        repo = mock(TenantRepository.class);
        rest = mock(RestTemplate.class);
        crypto = new ModelKeyCrypto("test-encryption-secret-123", "fallback-secret-123");
        GoogleProperties google = new GoogleProperties();
        google.setClientId("client-id");
        google.setClientSecret("client-secret");
        AppProperties app = new AppProperties();
        app.setPublicBaseUrl("https://antcore.ai");
        service = new GoogleSearchConsoleService(google, app, repo, crypto, rest);
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        tenant.setName("Nuvo Clinic");
        tenant.setBusinessWebsite("https://www.nuvoclinic.com.my/");
        when(repo.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void connect() {
        tenant.setGscAccessToken(crypto.encrypt("access-token"));
        tenant.setGscRefreshToken(crypto.encrypt("refresh-token"));
        tenant.setGscTokenExpiry(Instant.now().plusSeconds(3600));
        tenant.setGscProperty("https://nuvoclinic.com.my/");
    }

    private Map<String, Object> row(String key, double clicks, double impressions, double ctr, double position) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        if (key != null) row.put("keys", Collections.singletonList(key));
        row.put("clicks", clicks);
        row.put("impressions", impressions);
        row.put("ctr", ctr);
        row.put("position", position);
        return row;
    }

    @SuppressWarnings("unchecked")
    private void stubGoogle() {
        when(rest.exchange(anyString(), any(HttpMethod.class), any(HttpEntity.class), eq(Map.class)))
                .thenAnswer(inv -> {
                    String url = inv.getArgument(0);
                    HttpEntity<Map<String, Object>> entity = inv.getArgument(2);
                    Map<String, Object> body = new LinkedHashMap<String, Object>();
                    if (url.endsWith("/sitemaps")) {
                        Map<String, Object> content = new LinkedHashMap<String, Object>();
                        content.put("submitted", "8");
                        content.put("indexed", "8");
                        Map<String, Object> sm = new LinkedHashMap<String, Object>();
                        sm.put("path", "https://nuvoclinic.com.my/sitemap.xml");
                        sm.put("isPending", Boolean.FALSE);
                        sm.put("errors", "0");
                        sm.put("warnings", "0");
                        sm.put("contents", Collections.singletonList(content));
                        body.put("sitemap", Collections.singletonList(sm));
                        return new ResponseEntity<Map>(body, HttpStatus.OK);
                    }
                    Object dims = entity.getBody() == null ? null : entity.getBody().get("dimensions");
                    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
                    if (dims == null) {
                        rows.add(row(null, 141, 2814, 0.05, 8.1));
                    } else {
                        String dim = String.valueOf(((List<?>) dims).get(0));
                        rows.add(row("query".equals(dim) ? "nuvo clinic" : "https://nuvoclinic.com.my/",
                                32, 123, 0.26, 1.4));
                    }
                    body.put("rows", rows);
                    return new ResponseEntity<Map>(body, HttpStatus.OK);
                });
    }

    @Test
    void pickPropertyMatchesWebsiteElseSingleElseNull() {
        List<Map<String, Object>> props = Arrays.asList(
                prop("https://example.com/"), prop("https://nuvoclinic.com.my/"));
        assertEquals("https://nuvoclinic.com.my/",
                GoogleSearchConsoleService.pickProperty(props, "www.nuvoclinic.com.my"));
        assertEquals("sc-domain:example.com", GoogleSearchConsoleService.pickProperty(
                Collections.singletonList(prop("sc-domain:example.com")), null));
        assertNull(GoogleSearchConsoleService.pickProperty(props, "https://other.com"));
        assertNull(GoogleSearchConsoleService.pickProperty(Collections.emptyList(), null));
    }

    private Map<String, Object> prop(String siteUrl) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("siteUrl", siteUrl);
        return row;
    }

    @Test
    void notConnectedViewIsHonestEmpty() {
        Map<String, Object> view = service.view(tenant);
        assertEquals(Boolean.FALSE, view.get("connected"));
        assertTrue(((List<?>) view.get("topQueries")).isEmpty());
        assertNull(view.get("range28"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void syncCachesTotalsQueriesAndSitemaps() {
        connect();
        stubGoogle();
        Map<String, Object> view = service.sync(tenant);
        assertEquals(Boolean.TRUE, view.get("connected"));
        Map<String, Object> range90 = (Map<String, Object>) view.get("range90");
        assertEquals(141L, ((Number) range90.get("clicks")).longValue());
        assertEquals(2814L, ((Number) range90.get("impressions")).longValue());
        assertEquals(5.0d, ((Number) range90.get("ctrPercent")).doubleValue(), 0.001);
        List<Map<String, Object>> queries = (List<Map<String, Object>>) view.get("topQueries");
        assertEquals("nuvo clinic", queries.get(0).get("query"));
        List<Map<String, Object>> sitemaps = (List<Map<String, Object>>) view.get("sitemaps");
        assertEquals(8L, ((Number) sitemaps.get(0).get("indexed")).longValue());
        assertTrue(tenant.getGscLastSyncAt() != null);
        assertNull(tenant.getGscSyncError());
        // Tokens stay encrypted at rest and never appear in the view.
        assertTrue(ModelKeyCrypto.isEncrypted(tenant.getGscRefreshToken()));
        assertFalse(view.toString().contains("refresh-token"));
        // Duplicate sync overwrites the same cache, no duplicated rows.
        Map<String, Object> again = service.sync(tenant);
        assertEquals(1, ((List<?>) again.get("topQueries")).size());
    }

    @Test
    void revokedTokenShowsReconnectAndKeepsOldCache() {
        connect();
        stubGoogle();
        service.sync(tenant);
        String cache = tenant.getGscCacheJson();
        tenant.setGscTokenExpiry(Instant.now().minusSeconds(10));
        when(rest.postForObject(anyString(), any(HttpEntity.class), eq(Map.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST));
        Map<String, Object> view = service.sync(tenant);
        assertEquals(Boolean.TRUE, view.get("needsReconnect"));
        assertEquals(cache, tenant.getGscCacheJson());
        assertTrue(view.get("range90") != null);
    }

    @Test
    void disconnectClearsTokensPropertyAndCache() {
        connect();
        tenant.setGscCacheJson("{}");
        service.disconnect(tenant);
        assertNull(tenant.getGscRefreshToken());
        assertNull(tenant.getGscProperty());
        assertNull(tenant.getGscCacheJson());
        assertEquals(Boolean.FALSE, service.view(tenant).get("connected"));
    }

    @Test
    void viewShowsConnectedAccountAndOldConnectionStaysUnknown() {
        connect();
        // Old connection without captured account: honest unknown, never fake.
        assertNull(service.view(tenant).get("connectedEmail"));
        tenant.setGscEmail("nuvoclinic.my@gmail.com");
        tenant.setGscName("Nuvo Clinic");
        Map<String, Object> view = service.view(tenant);
        assertEquals("nuvoclinic.my@gmail.com", view.get("connectedEmail"));
        assertEquals("Nuvo Clinic", view.get("connectedName"));
        service.disconnect(tenant);
        assertNull(tenant.getGscEmail());
        assertNull(service.view(tenant).get("connectedEmail"));
    }

    @Test
    void authUrlRequestsWebmastersReadonlyPlusIdentity() {
        String url = service.buildAuthUrl(tenant);
        assertTrue(url.contains("webmasters.readonly"));
        assertTrue(url.contains("openid+email+profile"));
        assertFalse(url.contains("youtube"));
        assertTrue(url.contains("state=gsc%3A7"));
    }
}
