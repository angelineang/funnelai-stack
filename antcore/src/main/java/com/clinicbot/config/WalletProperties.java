package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Apple / Google Wallet stamp-card configuration (app.wallet.*).
 * Every credential comes from the server environment only. When a platform is
 * not configured the API says so plainly (503 + missing env names) and never
 * returns a fake pass.
 *
 * Apple (needs a paid Apple Developer account):
 *   APPLE_WALLET_PASS_TYPE_ID        e.g. pass.ai.antcore.stamp
 *   APPLE_WALLET_TEAM_ID             10-char team id
 *   APPLE_WALLET_CERT_P12_BASE64     base64 of the Pass Type ID .p12
 *   APPLE_WALLET_CERT_PASSWORD       .p12 password
 *   APPLE_WALLET_WWDR_PEM_BASE64     base64 of Apple WWDR intermediate cert (PEM)
 *   APPLE_WALLET_APNS_KEY_ID         APNs auth key id (push updates)
 *   APPLE_WALLET_APNS_KEY_P8_BASE64  base64 of the APNs .p8 key
 * Google (needs a Google Wallet issuer account):
 *   GOOGLE_WALLET_ISSUER_ID
 *   GOOGLE_WALLET_SERVICE_ACCOUNT_JSON_BASE64  base64 of service-account JSON
 * Shared:
 *   WALLET_TOKEN_SECRET              long random value signing customer links / QR tokens
 */
@Component
@ConfigurationProperties(prefix = "app.wallet")
@Getter
@Setter
public class WalletProperties {

    private String tokenSecret = "";
    private final Apple apple = new Apple();
    private final Google google = new Google();

    @Getter
    @Setter
    public static class Apple {
        private String passTypeId = "";
        private String teamId = "";
        private String orgName = "";
        private String certP12Base64 = "";
        private String certPassword = "";
        private String wwdrPemBase64 = "";
        private String apnsKeyId = "";
        private String apnsKeyP8Base64 = "";
        private boolean apnsSandbox = false;
    }

    @Getter
    @Setter
    public static class Google {
        private String issuerId = "";
        private String serviceAccountJsonBase64 = "";
    }

    static boolean present(String value) {
        return value != null && !value.trim().isEmpty() && !"changeme".equalsIgnoreCase(value.trim());
    }

    public boolean tokenConfigured() {
        return present(tokenSecret);
    }

    public boolean appleConfigured() {
        return appleMissing().isEmpty();
    }

    public boolean apnsConfigured() {
        return present(apple.getTeamId()) && present(apple.getApnsKeyId())
                && present(apple.getApnsKeyP8Base64()) && present(apple.getPassTypeId());
    }

    public boolean googleConfigured() {
        return googleMissing().isEmpty();
    }

    public boolean anyConfigured() {
        return appleConfigured() || googleConfigured();
    }

    /** Env names still needed before a real Apple pass can be signed. */
    public List<String> appleMissing() {
        List<String> missing = new ArrayList<String>();
        if (!present(apple.getPassTypeId())) missing.add("APPLE_WALLET_PASS_TYPE_ID");
        if (!present(apple.getTeamId())) missing.add("APPLE_WALLET_TEAM_ID");
        if (!present(apple.getCertP12Base64())) missing.add("APPLE_WALLET_CERT_P12_BASE64");
        if (!present(apple.getCertPassword())) missing.add("APPLE_WALLET_CERT_PASSWORD");
        if (!present(apple.getWwdrPemBase64())) missing.add("APPLE_WALLET_WWDR_PEM_BASE64");
        return missing;
    }

    public List<String> apnsMissing() {
        List<String> missing = new ArrayList<String>();
        if (!present(apple.getApnsKeyId())) missing.add("APPLE_WALLET_APNS_KEY_ID");
        if (!present(apple.getApnsKeyP8Base64())) missing.add("APPLE_WALLET_APNS_KEY_P8_BASE64");
        return missing;
    }

    public List<String> googleMissing() {
        List<String> missing = new ArrayList<String>();
        if (!present(google.getIssuerId())) missing.add("GOOGLE_WALLET_ISSUER_ID");
        if (!present(google.getServiceAccountJsonBase64())) {
            missing.add("GOOGLE_WALLET_SERVICE_ACCOUNT_JSON_BASE64");
        }
        return missing;
    }
}
