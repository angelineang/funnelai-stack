package com.clinicbot.service;

import com.clinicbot.config.WalletProperties;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/**
 * APNs push for Apple Wallet updates: an empty payload tells the phone to
 * fetch the fresh pass from our PassKit web service. Token-based auth
 * (ES256 JWT from the .p8 key), HTTP/2 via OkHttp, topic = pass type id.
 */
@Service
public class WalletApnsClient {

    private final WalletProperties properties;
    private final OkHttpClient http = new OkHttpClient.Builder()
            .protocols(java.util.Arrays.asList(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build();
    private String cachedJwt = "";
    private long cachedJwtAt = 0;

    public WalletApnsClient(WalletProperties properties) {
        this.properties = properties;
    }

    /** Returns "" on success (HTTP 200), otherwise a short error for the sync log. */
    public String push(String pushToken) {
        if (!properties.apnsConfigured()) {
            return "APNs not configured";
        }
        String host = properties.getApple().isApnsSandbox()
                ? "https://api.sandbox.push.apple.com" : "https://api.push.apple.com";
        Request request = new Request.Builder()
                .url(host + "/3/device/" + pushToken)
                .header("authorization", "bearer " + jwt())
                .header("apns-topic", properties.getApple().getPassTypeId().trim())
                .header("apns-push-type", "background")
                .header("apns-priority", "5")
                .post(RequestBody.create("{}", MediaType.get("application/json")))
                .build();
        try (Response response = http.newCall(request).execute()) {
            if (response.isSuccessful()) {
                return "";
            }
            String body = response.body() == null ? "" : response.body().string();
            return "APNs " + response.code() + (body.isEmpty() ? "" : " " + clip(body));
        } catch (Exception ex) {
            return "APNs failed: " + clip(String.valueOf(ex.getMessage()));
        }
    }

    synchronized String jwt() {
        long now = Instant.now().getEpochSecond();
        if (!cachedJwt.isEmpty() && now - cachedJwtAt < 45 * 60) {
            return cachedJwt;
        }
        String header = "{\"alg\":\"ES256\",\"kid\":"
                + WalletTokenService.quote(properties.getApple().getApnsKeyId().trim()) + "}";
        String payload = "{\"iss\":" + WalletTokenService.quote(properties.getApple().getTeamId().trim())
                + ",\"iat\":" + now + "}";
        String signingInput = WalletTokenService.b64(header.getBytes(StandardCharsets.UTF_8))
                + "." + WalletTokenService.b64(payload.getBytes(StandardCharsets.UTF_8));
        try {
            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initSign(ecKey(properties.getApple().getApnsKeyP8Base64()));
            signature.update(signingInput.getBytes(StandardCharsets.UTF_8));
            cachedJwt = signingInput + "." + WalletTokenService.b64(derToJose(signature.sign()));
            cachedJwtAt = now;
            return cachedJwt;
        } catch (Exception ex) {
            throw new IllegalStateException("Could not sign APNs token. Check APPLE_WALLET_APNS_KEY_P8_BASE64.", ex);
        }
    }

    static PrivateKey ecKey(String p8Base64) throws Exception {
        byte[] raw = Base64.getDecoder().decode(p8Base64.trim());
        String text = new String(raw, StandardCharsets.UTF_8);
        String body = text.contains("BEGIN")
                ? text.replaceAll("-----[^-]+-----", "").replaceAll("\\s", "")
                : p8Base64.trim().replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(body);
        return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    /** ECDSA DER signature -> raw r||s (64 bytes for P-256), as JOSE requires. */
    static byte[] derToJose(byte[] der) {
        int offset = 2;
        if ((der[1] & 0x80) != 0) {
            offset = 2 + (der[1] & 0x7f);
        }
        // r
        int rLength = der[offset + 1] & 0xff;
        byte[] r = new byte[rLength];
        System.arraycopy(der, offset + 2, r, 0, rLength);
        offset += 2 + rLength;
        int sLength = der[offset + 1] & 0xff;
        byte[] s = new byte[sLength];
        System.arraycopy(der, offset + 2, s, 0, sLength);
        byte[] jose = new byte[64];
        copyPadded(r, jose, 0);
        copyPadded(s, jose, 32);
        return jose;
    }

    private static void copyPadded(byte[] value, byte[] target, int targetOffset) {
        int start = 0;
        while (start < value.length - 1 && value[start] == 0) {
            start++;
        }
        int length = Math.min(32, value.length - start);
        System.arraycopy(value, value.length - length, target, targetOffset + 32 - length, length);
    }

    private static String clip(String value) {
        return value.length() > 200 ? value.substring(0, 200) : value;
    }
}
