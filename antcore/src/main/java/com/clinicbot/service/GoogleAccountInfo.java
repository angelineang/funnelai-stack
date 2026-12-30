package com.clinicbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Which Google account a connection belongs to (Angeline 2026-12-30:
 * "show indicator on what is the acc i m currently connect").
 * Every Google OAuth flow also requests the non-sensitive identity scopes
 * (openid email profile — already used by portal Google sign-in on the same
 * client) and captures email + display name from userinfo at callback time.
 * Display only: never used for auth decisions, tokens stay encrypted.
 * Best-effort — a failed lookup leaves the account unknown (honest UI state:
 * "account unknown — reconnect to show"), never blocks the connection.
 */
final class GoogleAccountInfo {

    private static final Logger log = LoggerFactory.getLogger(GoogleAccountInfo.class);
    static final String IDENTITY_SCOPES = "openid email profile";
    private static final String USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo";

    private GoogleAccountInfo() {
    }

    /** Returns {email, name}; either may be null when Google does not provide it. */
    @SuppressWarnings("unchecked")
    static String[] fetch(RestTemplate restTemplate, String accessToken) {
        if (restTemplate == null || accessToken == null || accessToken.trim().isEmpty()) {
            return new String[]{null, null};
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            Map<String, Object> profile = restTemplate.exchange(
                    USERINFO_URL, HttpMethod.GET, new HttpEntity<Object>(headers), Map.class).getBody();
            return parse(profile);
        } catch (Exception e) {
            // Old tokens without identity scopes land here; account stays unknown.
            log.debug("Google userinfo lookup failed: {}", e.getMessage());
            return new String[]{null, null};
        }
    }

    static String[] parse(Map<String, Object> profile) {
        if (profile == null) return new String[]{null, null};
        return new String[]{clean(profile.get("email")), clean(profile.get("name"))};
    }

    private static String clean(Object value) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }
}
