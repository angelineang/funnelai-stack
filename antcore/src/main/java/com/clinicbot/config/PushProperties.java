package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Web Push (PWA) configuration (app.push.*). VAPID keys come from the server
 * environment only:
 *   WEB_PUSH_VAPID_PUBLIC_KEY    base64url uncompressed P-256 point (65 bytes)
 *   WEB_PUSH_VAPID_PRIVATE_KEY   base64url raw P-256 private scalar (32 bytes)
 *   WEB_PUSH_VAPID_SUBJECT       mailto:admin@antcore.ai or https://antcore.ai
 * Generate once with: npx web-push generate-vapid-keys
 * When blank, push endpoints answer gracefully (configured=false + missing
 * env names) and the PWA still installs; no fake notifications are sent.
 */
@Component
@ConfigurationProperties(prefix = "app.push")
@Getter
@Setter
public class PushProperties {

    private String vapidPublicKey = "";
    private String vapidPrivateKey = "";
    private String vapidSubject = "";

    static boolean present(String value) {
        return value != null && !value.trim().isEmpty() && !"changeme".equalsIgnoreCase(value.trim());
    }

    public boolean configured() {
        return missing().isEmpty();
    }

    public List<String> missing() {
        List<String> missing = new ArrayList<String>();
        if (!present(vapidPublicKey)) missing.add("WEB_PUSH_VAPID_PUBLIC_KEY");
        if (!present(vapidPrivateKey)) missing.add("WEB_PUSH_VAPID_PRIVATE_KEY");
        if (!present(vapidSubject)) missing.add("WEB_PUSH_VAPID_SUBJECT");
        return missing;
    }
}
