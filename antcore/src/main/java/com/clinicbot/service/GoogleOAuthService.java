package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Service
public class GoogleOAuthService {

    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    private static final List<String> SCOPES = Arrays.asList(
            "https://www.googleapis.com/auth/webmasters.readonly",
            "https://www.googleapis.com/auth/youtube.readonly",
            "openid", "email", "profile"
    );

    private final GoogleProperties googleProperties;
    private final AppProperties appProperties;
    private final TenantRepository tenantRepository;
    private final RestTemplate restTemplate;

    public GoogleOAuthService(GoogleProperties googleProperties,
                               AppProperties appProperties,
                               TenantRepository tenantRepository,
                               RestTemplate restTemplate) {
        this.googleProperties = googleProperties;
        this.appProperties = appProperties;
        this.tenantRepository = tenantRepository;
        this.restTemplate = restTemplate;
    }

    public String buildAuthUrl(Long tenantId) {
        String redirectUri = appProperties.getPublicBaseUrl() + "/api/oauth/google/callback";
        String scope = String.join(" ", SCOPES);
        try {
            return AUTH_URL
                    + "?client_id=" + encode(googleProperties.getClientId())
                    + "&redirect_uri=" + encode(redirectUri)
                    + "&response_type=code"
                    + "&scope=" + encode(scope)
                    + "&access_type=offline"
                    + "&prompt=consent"
                    + "&state=" + tenantId;
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException("Failed to build Google auth URL", e);
        }
    }

    @SuppressWarnings("unchecked")
    public Tenant handleCallback(String code, Long tenantId) {
        String redirectUri = appProperties.getPublicBaseUrl() + "/api/oauth/google/callback";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("code", code);
        params.add("client_id", googleProperties.getClientId());
        params.add("client_secret", googleProperties.getClientSecret());
        params.add("redirect_uri", redirectUri);
        params.add("grant_type", "authorization_code");

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(params, headers);
        Map<String, Object> response = restTemplate.postForObject(TOKEN_URL, request, Map.class);

        if (response == null || !response.containsKey("access_token")) {
            throw new RuntimeException("Failed to exchange code for tokens");
        }

        String accessToken = (String) response.get("access_token");
        String refreshToken = (String) response.get("refresh_token");
        Number expiresIn = (Number) response.get("expires_in");

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Tenant not found: " + tenantId));

        tenant.setGoogleAccessToken(accessToken);
        if (refreshToken != null) {
            tenant.setGoogleRefreshToken(refreshToken);
        }
        if (expiresIn != null) {
            tenant.setGoogleTokenExpiry(Instant.now().plusSeconds(expiresIn.longValue()));
        }
        String[] account = GoogleAccountInfo.fetch(restTemplate, accessToken);
        tenant.setGoogleEmail(account[0]);
        tenant.setGoogleName(account[1]);

        return tenantRepository.save(tenant);
    }

    @SuppressWarnings("unchecked")
    public String refreshAccessToken(Tenant tenant) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("client_id", googleProperties.getClientId());
        params.add("client_secret", googleProperties.getClientSecret());
        params.add("refresh_token", tenant.getGoogleRefreshToken());
        params.add("grant_type", "refresh_token");

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(params, headers);
        Map<String, Object> response;
        try {
            response = restTemplate.postForObject(TOKEN_URL, request, Map.class);
        } catch (HttpStatusCodeException e) {
            // invalid_grant etc.: friendly reconnect guidance, never raw JSON.
            throw new RuntimeException(
                    "Google connection expired — reconnect Google to resume sync.");
        }

        if (response == null || !response.containsKey("access_token")) {
            throw new RuntimeException(
                    "Google connection expired — reconnect Google to resume sync.");
        }

        String accessToken = (String) response.get("access_token");
        Number expiresIn = (Number) response.get("expires_in");

        tenant.setGoogleAccessToken(accessToken);
        if (expiresIn != null) {
            tenant.setGoogleTokenExpiry(Instant.now().plusSeconds(expiresIn.longValue()));
        }
        tenantRepository.save(tenant);

        return accessToken;
    }

    public String getValidAccessToken(Tenant tenant) {
        if (!tenant.isGoogleConnected()) {
            throw new RuntimeException("Google not connected for tenant: " + tenant.getCode());
        }
        if (tenant.getGoogleTokenExpiry() != null
                && Instant.now().isAfter(tenant.getGoogleTokenExpiry().minusSeconds(60))) {
            return refreshAccessToken(tenant);
        }
        return tenant.getGoogleAccessToken();
    }

    private static String encode(String value) throws UnsupportedEncodingException {
        return URLEncoder.encode(value, "UTF-8");
    }
}
