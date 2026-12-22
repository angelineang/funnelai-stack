package com.clinicbot.service;

import com.clinicbot.config.PushProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.EllipticCurve;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * Web Push sender: VAPID (RFC 8292, ES256 JWT) + aes128gcm payload
 * encryption (RFC 8291), implemented with plain JCE so no extra dependency
 * is needed. When the VAPID env vars are blank the service reports
 * configured=false and sends nothing — the PWA still installs and works.
 */
@Service
public class WebPushService {

    private static final Logger log = LoggerFactory.getLogger(WebPushService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RECORD_SIZE = 4096;

    private final PushProperties properties;

    public WebPushService(PushProperties properties) {
        this.properties = properties;
    }

    public boolean configured() {
        return properties.configured() && validKeyPair();
    }

    public List<String> missing() {
        return properties.missing();
    }

    public String publicKey() {
        return properties.getVapidPublicKey() == null ? "" : properties.getVapidPublicKey().trim();
    }

    private boolean validKeyPair() {
        try {
            return base64UrlDecode(publicKey()).length == 65
                    && base64UrlDecode(properties.getVapidPrivateKey().trim()).length == 32;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * Send one encrypted push. Returns the push-service HTTP status
     * (201 = accepted, 404/410 = subscription gone), or -1 on a local
     * error / when VAPID is not configured.
     */
    public int send(String endpoint, String p256dh, String auth, String payloadJson, String topic) {
        if (!configured() || endpoint == null || !endpoint.startsWith("https://")) {
            return -1;
        }
        HttpURLConnection conn = null;
        try {
            byte[] body = encrypt(payloadJson.getBytes(StandardCharsets.UTF_8),
                    base64UrlDecode(p256dh), base64UrlDecode(auth));
            String jwt = vapidJwt(endpoint);
            conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Authorization", "vapid t=" + jwt + ", k=" + publicKey());
            conn.setRequestProperty("Content-Encoding", "aes128gcm");
            conn.setRequestProperty("Content-Type", "application/octet-stream");
            conn.setRequestProperty("TTL", "86400");
            conn.setRequestProperty("Urgency", "high");
            String cleanTopic = topic == null ? "" : topic.replaceAll("[^A-Za-z0-9_-]", "-");
            if (!cleanTopic.isEmpty()) {
                conn.setRequestProperty("Topic", cleanTopic.substring(0, Math.min(32, cleanTopic.length())));
            }
            conn.setFixedLengthStreamingMode(body.length);
            OutputStream out = conn.getOutputStream();
            out.write(body);
            out.close();
            int status = conn.getResponseCode();
            if (status >= 400 && status != 404 && status != 410) {
                log.warn("Web push rejected status={} host={}", status, new URL(endpoint).getHost());
            }
            return status;
        } catch (Exception ex) {
            log.warn("Web push send failed: {}", ex.getMessage());
            return -1;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    // ---- VAPID ----

    String vapidJwt(String endpoint) throws Exception {
        URL url = new URL(endpoint);
        String aud = url.getProtocol() + "://" + url.getHost()
                + (url.getPort() > 0 ? ":" + url.getPort() : "");
        long exp = System.currentTimeMillis() / 1000L + 12L * 3600L;
        String header = "{\"typ\":\"JWT\",\"alg\":\"ES256\"}";
        String claims = "{\"aud\":\"" + aud + "\",\"exp\":" + exp
                + ",\"sub\":\"" + properties.getVapidSubject().trim().replace("\"", "") + "\"}";
        String signingInput = base64UrlEncode(header.getBytes(StandardCharsets.UTF_8))
                + "." + base64UrlEncode(claims.getBytes(StandardCharsets.UTF_8));
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(vapidPrivateKey());
        signer.update(signingInput.getBytes(StandardCharsets.US_ASCII));
        return signingInput + "." + base64UrlEncode(derToRaw(signer.sign(), 32));
    }

    private PrivateKey vapidPrivateKey() throws Exception {
        byte[] scalar = base64UrlDecode(properties.getVapidPrivateKey().trim());
        ECPrivateKeySpec spec = new ECPrivateKeySpec(new BigInteger(1, scalar), p256Params());
        return KeyFactory.getInstance("EC").generatePrivate(spec);
    }

    /** DER ECDSA signature -> raw r||s of fixed width (JWS ES256 form). */
    static byte[] derToRaw(byte[] der, int width) {
        int offset = 2;
        if ((der[1] & 0x80) != 0) offset += der[1] & 0x7f;
        // r
        int rLen = der[offset + 1];
        byte[] r = Arrays.copyOfRange(der, offset + 2, offset + 2 + rLen);
        offset += 2 + rLen;
        int sLen = der[offset + 1];
        byte[] s = Arrays.copyOfRange(der, offset + 2, offset + 2 + sLen);
        byte[] raw = new byte[width * 2];
        copyPadded(r, raw, 0, width);
        copyPadded(s, raw, width, width);
        return raw;
    }

    private static void copyPadded(byte[] value, byte[] target, int targetOffset, int width) {
        int start = 0;
        while (start < value.length - 1 && value[start] == 0) start++;
        int len = Math.min(width, value.length - start);
        System.arraycopy(value, start + (value.length - start - len),
                target, targetOffset + (width - len), len);
    }

    // ---- RFC 8291 aes128gcm encryption ----

    static byte[] encrypt(byte[] payload, byte[] clientPublic, byte[] authSecret) throws Exception {
        if (clientPublic.length != 65 || clientPublic[0] != 4) {
            throw new IllegalArgumentException("p256dh must be a 65-byte uncompressed point");
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
        KeyPair ephemeral = generator.generateKeyPair();
        byte[] serverPublic = encodePoint(((ECPublicKey) ephemeral.getPublic()).getW());

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(ephemeral.getPrivate());
        agreement.doPhase(decodePoint(clientPublic), true);
        byte[] sharedSecret = agreement.generateSecret();

        byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII),
                clientPublic, serverPublic);
        byte[] ikm = hkdf(authSecret, sharedSecret, keyInfo, 32);

        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] cek = hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce = hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);

        byte[] plaintext = Arrays.copyOf(payload, payload.length + 1);
        plaintext[payload.length] = 2; // final-record padding delimiter
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] ciphertext = cipher.doFinal(plaintext);

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(salt);
        body.write((RECORD_SIZE >>> 24) & 0xff);
        body.write((RECORD_SIZE >>> 16) & 0xff);
        body.write((RECORD_SIZE >>> 8) & 0xff);
        body.write(RECORD_SIZE & 0xff);
        body.write(serverPublic.length);
        body.write(serverPublic);
        body.write(ciphertext);
        return body.toByteArray();
    }

    /** HKDF-SHA256 extract+expand (single info string, output <= 32*255). */
    static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt.length == 0 ? new byte[32] : salt, "HmacSHA256"));
        byte[] prk = mac.doFinal(ikm);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] previous = new byte[0];
        int counter = 1;
        while (out.size() < length) {
            mac.init(new SecretKeySpec(prk, "HmacSHA256"));
            mac.update(previous);
            mac.update(info);
            mac.update((byte) counter++);
            previous = mac.doFinal();
            out.write(previous);
        }
        return Arrays.copyOf(out.toByteArray(), length);
    }

    // ---- EC point + base64url helpers ----

    static ECParameterSpec p256Params() throws Exception {
        java.security.AlgorithmParameters params = java.security.AlgorithmParameters.getInstance("EC");
        params.init(new ECGenParameterSpec("secp256r1"));
        return params.getParameterSpec(ECParameterSpec.class);
    }

    static ECPublicKey decodePoint(byte[] point) throws Exception {
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(point, 1, 33));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(point, 33, 65));
        ECPublicKeySpec spec = new ECPublicKeySpec(new ECPoint(x, y), p256Params());
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(spec);
    }

    static byte[] encodePoint(ECPoint point) {
        byte[] out = new byte[65];
        out[0] = 4;
        copyPadded(point.getAffineX().toByteArray(), out, 1, 32);
        copyPadded(point.getAffineY().toByteArray(), out, 33, 32);
        return out;
    }

    static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] part : parts) total += part.length;
        byte[] out = new byte[total];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, offset, part.length);
            offset += part.length;
        }
        return out;
    }

    public static String base64UrlEncode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static byte[] base64UrlDecode(String value) {
        if (value == null) throw new IllegalArgumentException("missing base64url value");
        String clean = value.trim().replaceAll("\\s", "");
        int pad = (4 - clean.length() % 4) % 4;
        StringBuilder padded = new StringBuilder(clean);
        for (int i = 0; i < pad; i++) padded.append('=');
        return Base64.getUrlDecoder().decode(padded.toString());
    }

    /** True when a curve is the one we expect (guards against bad env keys). */
    static boolean isP256(EllipticCurve curve) {
        return curve != null && curve.getField().getFieldSize() == 256;
    }
}
