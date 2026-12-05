package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class GoogleSearchConsoleService {

    private static final String GSC_BASE = "https://searchconsole.googleapis.com/webmasters/v3";

    private final GoogleOAuthService googleOAuthService;
    private final RestTemplate restTemplate;

    public GoogleSearchConsoleService(GoogleOAuthService googleOAuthService, RestTemplate restTemplate) {
        this.googleOAuthService = googleOAuthService;
        this.restTemplate = restTemplate;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> fetchSeoData(Tenant tenant) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("connected", false);

        if (!tenant.isGoogleConnected()) {
            return result;
        }

        try {
            String accessToken = googleOAuthService.getValidAccessToken(tenant);
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            // List verified sites
            ResponseEntity<Map> sitesResponse = restTemplate.exchange(
                    GSC_BASE + "/sites",
                    HttpMethod.GET,
                    entity,
                    Map.class
            );
            Map<String, Object> sitesBody = sitesResponse.getBody();
            if (sitesBody == null) return result;

            List<Map<String, Object>> siteEntries = (List<Map<String, Object>>) sitesBody.get("siteEntry");
            if (siteEntries == null || siteEntries.isEmpty()) {
                result.put("connected", true);
                result.put("keywords", Collections.emptyList());
                result.put("message", "No verified sites found in Search Console");
                return result;
            }

            // Use the first site
            String siteUrl = (String) siteEntries.get(0).get("siteUrl");
            result.put("siteUrl", siteUrl);

            // Query top keywords
            Map<String, Object> queryBody = new LinkedHashMap<>();
            queryBody.put("startDate", thirtyDaysAgo());
            queryBody.put("endDate", today());
            queryBody.put("dimensions", new String[]{"query"});
            queryBody.put("rowLimit", 20);

            HttpEntity<Map<String, Object>> queryEntity = new HttpEntity<>(queryBody, headers);
            ResponseEntity<Map> queryResponse = restTemplate.exchange(
                    GSC_BASE + "/sites/" + encodeSiteUrl(siteUrl) + "/searchAnalytics/query",
                    HttpMethod.POST,
                    queryEntity,
                    Map.class
            );
            Map<String, Object> queryResult = queryResponse.getBody();

            List<Map<String, Object>> rows = queryResult != null
                    ? (List<Map<String, Object>>) queryResult.get("rows")
                    : null;

            List<Map<String, Object>> keywords = new ArrayList<>();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    Map<String, Object> kw = new LinkedHashMap<>();
                    List<String> keys = (List<String>) row.get("keys");
                    kw.put("query", keys != null && !keys.isEmpty() ? keys.get(0) : "");
                    kw.put("position", toDouble(row.get("position")));
                    kw.put("clicks", toDouble(row.get("clicks")));
                    kw.put("impressions", toDouble(row.get("impressions")));
                    keywords.add(kw);
                }
            }

            result.put("connected", true);
            result.put("keywords", keywords);
            result.put("searchConsoleConnected", true);

        } catch (HttpClientErrorException.Unauthorized e) {
            result.put("connected", false);
            result.put("error", "Token expired — please reconnect Google");
        } catch (Exception e) {
            result.put("connected", false);
            result.put("error", e.getMessage());
        }

        return result;
    }

    private static String today() {
        return java.time.LocalDate.now().toString();
    }

    private static String thirtyDaysAgo() {
        return java.time.LocalDate.now().minusDays(30).toString();
    }

    private static String encodeSiteUrl(String siteUrl) {
        try {
            return java.net.URLEncoder.encode(siteUrl, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return siteUrl;
        }
    }

    private static Double toDouble(Object val) {
        if (val instanceof Number) return ((Number) val).doubleValue();
        return null;
    }
}
