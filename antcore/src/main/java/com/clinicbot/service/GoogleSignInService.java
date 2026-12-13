package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Google sign-in for an email that is already a workspace user.
 * Uses the same Google client and redirect as Search Console, with a state prefix
 * so channel connect and portal login do not share a callback by accident.
 * Password login stays. Unknown Google emails are not created.
 */
@Service
public class GoogleSignInService {

    static final String STATE_PREFIX = "sso.";
    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo";
    private static final String SCOPE = "openid email profile";
    private static final long STATE_MS = 10L * 60L * 1000L;
    private static final long TICKET_MS = 2L * 60L * 1000L;

    private final GoogleProperties googleProperties;
    private final AppProperties appProperties;
    private final RestTemplate restTemplate = new RestTemplate();
    private final PortalAuthService portalAuthService;
    private final ConcurrentHashMap<String, Long> states = new ConcurrentHashMap<String, Long>();
    private final ConcurrentHashMap<String, Ticket> tickets = new ConcurrentHashMap<String, Ticket>();

    public GoogleSignInService(GoogleProperties googleProperties,
                               AppProperties appProperties,
                               PortalAuthService portalAuthService) {
        this.googleProperties = googleProperties;
        this.appProperties = appProperties;
        this.portalAuthService = portalAuthService;
    }

    public static boolean isPortalState(String state) {
        return state != null && state.startsWith(STATE_PREFIX) && state.length() > STATE_PREFIX.length() + 8;
    }

    /** Browser redirect: Google, or the sign-in page when the client is not configured. */
    public String startRedirect() {
        if (!configured()) {
            return "/login?google_error=not_configured";
        }
        String state = STATE_PREFIX + UUID.randomUUID().toString().replace("-", "");
        states.put(state, Long.valueOf(System.currentTimeMillis()));
        try {
            return AUTH_URL
                    + "?client_id=" + encode(googleProperties.getClientId().trim())
                    + "&redirect_uri=" + encode(redirectUri())
                    + "&response_type=code"
                    + "&scope=" + encode(SCOPE)
                    + "&prompt=select_account"
                    + "&state=" + encode(state);
        } catch (UnsupportedEncodingException e) {
            return "/login?google_error=failed";
        }
    }

    /** Google callback. Returns a path on this site, never a token. */
    public String finish(String code, String state) {
        if (!consumeState(state)) {
            return "/login?google_error=failed";
        }
        if (code == null || code.trim().isEmpty()) {
            return "/login?google_error=failed";
        }
        try {
            String email = verifiedEmail(profile(exchangeCode(code.trim())));
            if (email == null) {
                return "/login?google_error=failed";
            }
            if (!portalAuthService.canSignInWithEmail(email)) {
                return "/login?google_error=unknown";
            }
            String ticket = STATE_PREFIX + UUID.randomUUID().toString().replace("-", "");
            tickets.put(ticket, new Ticket(email, System.currentTimeMillis()));
            return "/login?google=" + encode(ticket);
        } catch (RuntimeException ex) {
            return "/login?google_error=failed";
        } catch (UnsupportedEncodingException ex) {
            return "/login?google_error=failed";
        }
    }

    /**
     * Turns a one-time ticket into the same session map as password login.
     * Null when the ticket is missing, used, or expired.
     */
    public Map<String, Object> exchange(String ticket) {
        Ticket row = takeTicket(ticket);
        if (row == null) {
            return null;
        }
        return portalAuthService.issueSessionForEmail(row.email);
    }

    /** Accepts a verified email from Google's userinfo. Unverified or missing emails are rejected. */
    static String verifiedEmail(Map<String, Object> profile) {
        if (profile == null) {
            return null;
        }
        Object verified = profile.get("email_verified");
        boolean ok = Boolean.TRUE.equals(verified) || "true".equalsIgnoreCase(String.valueOf(verified));
        if (!ok) {
            return null;
        }
        Object email = profile.get("email");
        if (email == null) {
            return null;
        }
        String value = String.valueOf(email).trim();
        if (value.indexOf('@') < 1 || value.indexOf(' ') >= 0) {
            return null;
        }
        return value;
    }

    private boolean configured() {
        return googleProperties.getClientId() != null && !googleProperties.getClientId().trim().isEmpty()
                && googleProperties.getClientSecret() != null && !googleProperties.getClientSecret().trim().isEmpty();
    }

    private String redirectUri() {
        String base = appProperties.getPublicBaseUrl();
        if (base == null || base.trim().isEmpty()) {
            base = "https://antcore.ai";
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/api/oauth/google/callback";
    }

    private boolean consumeState(String state) {
        if (!isPortalState(state)) {
            return false;
        }
        Long created = states.remove(state);
        return created != null && System.currentTimeMillis() - created.longValue() <= STATE_MS;
    }

    private Ticket takeTicket(String ticket) {
        if (ticket == null || ticket.trim().isEmpty()) {
            return null;
        }
        Ticket row = tickets.remove(ticket.trim());
        if (row == null) {
            return null;
        }
        if (System.currentTimeMillis() - row.created > TICKET_MS) {
            return null;
        }
        return row;
    }

    @SuppressWarnings("unchecked")
    private String exchangeCode(String code) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> params = new LinkedMultiValueMap<String, String>();
        params.add("code", code);
        params.add("client_id", googleProperties.getClientId().trim());
        params.add("client_secret", googleProperties.getClientSecret().trim());
        params.add("redirect_uri", redirectUri());
        params.add("grant_type", "authorization_code");
        Map<String, Object> response;
        try {
            response = restTemplate.postForObject(TOKEN_URL, new HttpEntity<MultiValueMap<String, String>>(params, headers), Map.class);
        } catch (RestClientException ex) {
            throw new IllegalStateException("Google token exchange failed");
        }
        if (response == null || response.get("access_token") == null) {
            throw new IllegalStateException("Google token exchange failed");
        }
        return String.valueOf(response.get("access_token"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> profile(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        try {
            return restTemplate.exchange(USERINFO_URL, HttpMethod.GET, new HttpEntity<Void>(headers), Map.class).getBody();
        } catch (RestClientException ex) {
            throw new IllegalStateException("Google profile lookup failed");
        }
    }

    private static String encode(String value) throws UnsupportedEncodingException {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static final class Ticket {
        private final String email;
        private final long created;

        private Ticket(String email, long created) {
            this.email = email;
            this.created = created;
        }
    }
}
