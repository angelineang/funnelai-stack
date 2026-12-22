package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Embeddable website widget + public booking page guard rails:
 * public tenant key, domain allowlist, branding validation, spam checks and
 * per-IP rate limiting. The key is public by design (it ships in page HTML);
 * safety comes from the allowlist, consent, rate limits and team-confirm.
 */
@Service
public class WidgetService {

    public static final String DEFAULT_COLOR = "#0b1426";
    public static final String DEFAULT_ACCENT = "#d8b46a";

    private final TenantRepository tenantRepository;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, List<Long>> hits = new ConcurrentHashMap<String, List<Long>>();

    public WidgetService(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    public boolean widgetEnabled(Tenant t) {
        return t != null && Boolean.TRUE.equals(t.getWidgetEnabled());
    }

    public boolean bookingEnabled(Tenant t) {
        return t != null && Boolean.TRUE.equals(t.getBookingPageEnabled());
    }

    /** Generate the public key once; rotate=true replaces it (old snippets stop working). */
    @Transactional
    public String ensureKey(Tenant tenant, boolean rotate) {
        if (!rotate && tenant.getWidgetKey() != null && !tenant.getWidgetKey().trim().isEmpty()) {
            return tenant.getWidgetKey();
        }
        String key;
        do {
            key = "wk_" + randomToken(24);
        } while (tenantRepository.findByWidgetKey(key).isPresent());
        tenant.setWidgetKey(key);
        tenantRepository.save(tenant);
        return key;
    }

    String randomToken(int len) {
        String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return sb.toString();
    }

    public Tenant byKey(String key) {
        if (key == null || key.trim().isEmpty()) return null;
        Tenant t = tenantRepository.findByWidgetKey(key.trim()).orElse(null);
        if (t == null || !t.isActive() || t.isRemoved()) return null;
        return t;
    }

    // ---- domain allowlist ----

    /** Normalise owner input to a clean comma list of hostnames; invalid entries dropped. */
    public static String normalizeDomains(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw != null) {
            for (String part : raw.split("[,\\n;\\s]+")) {
                String host = hostOf(part);
                if (host != null && !out.contains(host)) out.add(host);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String h : out) {
            if (sb.length() > 0) sb.append(",");
            sb.append(h);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    static String hostOf(String value) {
        if (value == null) return null;
        String v = value.trim().toLowerCase();
        if (v.isEmpty()) return null;
        boolean wildcard = v.startsWith("*.");
        if (wildcard) v = v.substring(2);
        try {
            if (v.contains("://")) v = new URI(v).getHost();
        } catch (Exception ignored) {
            return null;
        }
        if (v == null) return null;
        int slash = v.indexOf('/');
        if (slash >= 0) v = v.substring(0, slash);
        int colon = v.indexOf(':');
        if (colon >= 0) v = v.substring(0, colon);
        if (!v.matches("[a-z0-9.-]+") || !v.contains(".") || v.startsWith(".") || v.endsWith(".")) return null;
        return (wildcard ? "*." : "") + v;
    }

    /**
     * Empty allowlist = any domain. The hosted booking page on our own origin
     * is always allowed so owners can share the link without listing antcore.ai.
     */
    public static boolean domainAllowed(String allowlist, String origin, String ownHost) {
        String normalized = normalizeDomains(allowlist);
        if (normalized == null) return true;
        String host = hostOf(origin);
        if (host == null) return false;
        if (ownHost != null && host.equals(hostOf(ownHost))) return true;
        if ("localhost".equals(host) || host.endsWith(".localhost")) return true;
        for (String entry : normalized.split(",")) {
            if (entry.startsWith("*.")) {
                String suffix = entry.substring(1); // .example.com
                if (host.endsWith(suffix) || host.equals(entry.substring(2))) return true;
            } else if (host.equals(entry) || host.equals("www." + entry) || ("www." + host).equals(entry)) {
                return true;
            }
        }
        return false;
    }

    // ---- branding ----

    public static String validColor(String value, String fallback) {
        if (value != null && value.trim().matches("#[0-9a-fA-F]{6}")) return value.trim().toLowerCase();
        return fallback;
    }

    public static String validLogoUrl(String value) {
        if (value == null) return null;
        String v = value.trim();
        if (v.isEmpty()) return null;
        if (v.length() > 500 || !(v.startsWith("https://") || v.startsWith("http://"))) return null;
        return v;
    }

    // ---- spam / rate limit ----

    /** Honeypot filled, link-stuffed or oversized text is spam. */
    public static boolean looksSpam(String text, String honeypot) {
        if (honeypot != null && !honeypot.trim().isEmpty()) return true;
        if (text == null) return false;
        if (text.length() > 2000) return true;
        String lower = text.toLowerCase();
        int links = 0;
        for (String marker : new String[]{"http://", "https://", "www."}) {
            int idx = 0;
            while ((idx = lower.indexOf(marker, idx)) >= 0) { links++; idx += marker.length(); }
        }
        return links > 3;
    }

    /** Sliding-window limit; returns false when the caller must slow down (HTTP 429). */
    public boolean allow(String bucket, int max, long windowMs) {
        long now = System.currentTimeMillis();
        List<Long> list = hits.get(bucket);
        if (list == null) {
            list = new ArrayList<Long>();
            hits.put(bucket, list);
        }
        synchronized (list) {
            while (!list.isEmpty() && now - list.get(0).longValue() > windowMs) list.remove(0);
            if (list.size() >= max) return false;
            list.add(Long.valueOf(now));
            return true;
        }
    }

    /** Test hook / housekeeping. */
    public void clearRateLimits() { hits.clear(); }

    // ---- snippets ----

    public static String snippet(String baseUrl, String key) {
        String base = trimSlash(baseUrl);
        return "<script src=\"" + base + "/widget.js\" data-antcore-key=\"" + key
                + "\" async></script>";
    }

    public static String bookingUrl(String baseUrl, String key) {
        return trimSlash(baseUrl) + "/book/" + key;
    }

    static String trimSlash(String baseUrl) {
        String base = baseUrl == null || baseUrl.trim().isEmpty() ? "https://antcore.ai" : baseUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base;
    }

    /** Visitor session id -> lead waUser. Bounded to the 64-char column. */
    public static String webUser(String sessionId) {
        if (sessionId == null) return null;
        String clean = sessionId.trim().replaceAll("[^A-Za-z0-9_-]", "");
        if (clean.length() < 8) return null;
        if (clean.length() > 56) clean = clean.substring(0, 56);
        return "web:" + clean;
    }
}
