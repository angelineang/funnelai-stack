package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.PushPreference;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.VapidKeyService;
import com.clinicbot.service.PushNotificationService;
import com.clinicbot.service.WebPushService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * PWA / mobile endpoints: push subscription + per-user switches, badge
 * counts, mobile quick-reply inbox and bookings-today, plus generated
 * install icons. VAPID keys auto-generate (encrypted in DB) when env keys
 * are blank, so enabling push needs no manual secret pasting.
 */
@RestController
@RequestMapping("/api/pwa")
public class PwaController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final PushNotificationService push;
    private final WebPushService webPush;
    private final VapidKeyService vapid;

    public PwaController(PortalAuthService portalAuthService,
                         PortalAccessService portalAccessService,
                         PushNotificationService push,
                         WebPushService webPush,
                         VapidKeyService vapid) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.push = push;
        this.webPush = webPush;
        this.vapid = vapid;
    }

    /**
     * Public VAPID public key for pushManager.subscribe. Public by design
     * (browsers need it before/without a tenant session); the private key
     * never leaves the server. Also triggers one-time auto-generation.
     */
    @GetMapping("/vapid-public-key")
    public Map<String, Object> vapidPublicKey() {
        Map<String, Object> out = vapid.status();
        out.remove("subscriptionCount");
        return out;
    }

    /**
     * Rotate the auto-generated VAPID pair (superuser only). WARNING:
     * existing subscriptions are bound to the old key and are deleted;
     * every device must re-enable push afterwards.
     */
    @PostMapping("/{tenantCode}/vapid/rotate")
    public Map<String, Object> rotateVapid(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode) {
        portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = requireUser(auth);
        if (!portalAccessService.isSuperuser(user)) {
            throw new PortalForbiddenException("Only the Antcore superuser can rotate VAPID keys.");
        }
        Map<String, Object> out = vapid.rotate();
        out.put("canRotate", Boolean.TRUE);
        return out;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> home(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        Map<String, Object> out = status(tenant, user);
        out.put("badges", push.badges(tenant.getId()));
        out.put("inbox", push.inbox(tenant, 30));
        out.put("bookings", push.bookingsToday(tenant));
        return out;
    }

    @GetMapping("/{tenantCode}/badges")
    public Map<String, Object> badges(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return push.badges(tenant.getId());
    }

    @PutMapping("/{tenantCode}/preferences")
    public Map<String, Object> savePreferences(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = requireUser(auth);
        if (body == null) body = new LinkedHashMap<String, Object>();
        push.savePreference(tenant.getId(), user.getId(),
                boolOrNull(body.get("handover")), boolOrNull(body.get("newLead")),
                boolOrNull(body.get("booking")), boolOrNull(body.get("payment")),
                body.get("lang") == null ? null : String.valueOf(body.get("lang")));
        return status(tenant, user);
    }

    @PostMapping("/{tenantCode}/subscribe")
    public Map<String, Object> subscribe(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestHeader(value = "User-Agent", required = false) String userAgent,
            @PathVariable String tenantCode,
            @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = requireUser(auth);
        if (body == null) throw new IllegalArgumentException("Missing push subscription.");
        String endpoint = str(body.get("endpoint"));
        String p256dh = str(body.get("p256dh"));
        String authKey = str(body.get("auth"));
        Object keys = body.get("keys");
        if (keys instanceof Map) {
            Map<?, ?> keyMap = (Map<?, ?>) keys;
            if (p256dh.isEmpty()) p256dh = str(keyMap.get("p256dh"));
            if (authKey.isEmpty()) authKey = str(keyMap.get("auth"));
        }
        push.subscribe(tenant.getId(), user.getId(), endpoint, p256dh, authKey, userAgent);
        return status(tenant, user);
    }

    @PostMapping("/{tenantCode}/unsubscribe")
    public Map<String, Object> unsubscribe(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = requireUser(auth);
        push.unsubscribe(user.getId(), body == null ? null : str(body.get("endpoint")));
        return status(tenant, user);
    }

    @PostMapping("/{tenantCode}/test")
    public ResponseEntity<Map<String, Object>> test(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = requireUser(auth);
        Map<String, Object> out = status(tenant, user);
        if (!webPush.configured()) {
            out.put("message", "Push is not configured on the server yet.");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(out);
        }
        int sent = push.notifyUser(tenant.getId(), user.getId());
        out.put("sent", sent);
        if (sent == 0) {
            out.put("message", "No enabled device received the test. Enable push on this device first.");
        }
        return ResponseEntity.ok(out);
    }

    /**
     * Install icon: the ant/hexagon artwork on a bright ivory/gold field
     * (readable at home-screen size, maskable-safe padding), stored base64 in
     * {@code pwa-icon.b64} so the repo stays text-only, scaled per size.
     * Public: browsers fetch it before sign-in.
     */
    @GetMapping(value = "/icon/{size}.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> icon(@PathVariable int size) throws Exception {
        int px = size == 32 || size == 64 || size == 180 || size == 192 || size == 512
                ? size : 192;
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic())
                .contentType(MediaType.IMAGE_PNG)
                .body(iconPng(px));
    }

    private static volatile BufferedImage iconMaster;

    static byte[] iconPng(int px) throws Exception {
        BufferedImage master = iconMaster();
        if (master != null) {
            BufferedImage scaled = new BufferedImage(px, px, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(master, 0, 0, px, px, null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(scaled, "png", out);
            return out.toByteArray();
        }
        return generatedIconPng(px);
    }

    private static BufferedImage iconMaster() {
        BufferedImage cached = iconMaster;
        if (cached != null) {
            return cached;
        }
        try (InputStream in = PwaController.class.getResourceAsStream("/pwa-icon.b64")) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            byte[] png = Base64.getMimeDecoder().decode(buffer.toByteArray());
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            iconMaster = image;
            return image;
        } catch (Exception ex) {
            return null;
        }
    }

    /** Fallback if the icon resource is missing: ivory/gold + navy "A". */
    static byte[] generatedIconPng(int px) throws Exception {
        BufferedImage image = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        // Bright ivory field (full-bleed for maskable icons).
        g.setColor(new Color(0xf3, 0xdc, 0xa8));
        g.fillRect(0, 0, px, px);
        g.setColor(new Color(0xff, 0xf8, 0xec));
        g.fillOval(-px / 3, -px / 3, px, px);
        // Gold ring inside the maskable safe zone.
        int inset = Math.round(px * 0.14f);
        g.setColor(new Color(0xc9, 0xa2, 0x4b));
        g.setStroke(new BasicStroke(Math.max(2f, px * 0.022f)));
        g.drawOval(inset, inset, px - inset * 2, px - inset * 2);
        // Navy serif A.
        g.setColor(new Color(0x0b, 0x14, 0x26));
        g.setFont(new Font(Font.SERIF, Font.BOLD, Math.round(px * 0.52f)));
        FontMetrics metrics = g.getFontMetrics();
        String letter = "A";
        int x = (px - metrics.stringWidth(letter)) / 2;
        int y = (px - metrics.getHeight()) / 2 + metrics.getAscent();
        g.drawString(letter, x, y);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private Map<String, Object> status(Tenant tenant, PortalUser user) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.putAll(vapid.status());
        out.put("canRotate", Boolean.valueOf(user != null && portalAccessService.isSuperuser(user)));
        if (user != null) {
            PushPreference pref = push.preferenceFor(tenant.getId(), user.getId());
            Map<String, Object> prefs = new LinkedHashMap<String, Object>();
            prefs.put("handover", pref.isHandoverEnabled());
            prefs.put("newLead", pref.isNewLeadEnabled());
            prefs.put("booking", pref.isBookingEnabled());
            prefs.put("payment", pref.isPaymentEnabled());
            prefs.put("lang", pref.getLang());
            out.put("preferences", prefs);
            out.put("deviceCount", push.deviceCount(user.getId()));
        }
        return out;
    }

    private PortalUser requireUser(String auth) {
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null) {
            throw new IllegalArgumentException("Sign in again to change push settings.");
        }
        return user;
    }

    private static Boolean boolOrNull(Object value) {
        return value == null ? null : Boolean.valueOf(Boolean.TRUE.equals(value)
                || "true".equalsIgnoreCase(String.valueOf(value)));
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
