package com.clinicbot.service;

import com.clinicbot.config.PushProperties;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebPushServiceTest {

    private static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }

    @Test
    void hkdfMatchesRfc5869Vector() throws Exception {
        byte[] ikm = new byte[22];
        Arrays.fill(ikm, (byte) 0x0b);
        byte[] okm = WebPushService.hkdf(
                hex("000102030405060708090a0b0c"), ikm,
                hex("f0f1f2f3f4f5f6f7f8f9"), 42);
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5"
                + "bf34007208d5b887185865", hex(okm));
    }

    @Test
    void aes128gcmRoundTripDecryptsAsReceiver() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
        KeyPair client = generator.generateKeyPair();
        byte[] clientPublic = WebPushService.encodePoint(((ECPublicKey) client.getPublic()).getW());
        byte[] auth = new byte[16];
        new SecureRandom().nextBytes(auth);
        byte[] payload = "{\"title\":\"AntcoreAI\"}".getBytes(StandardCharsets.UTF_8);

        byte[] body = WebPushService.encrypt(payload, clientPublic, auth);

        // Header: salt(16) + record size(4) + key length(1) + server public key.
        byte[] salt = Arrays.copyOfRange(body, 0, 16);
        int recordSize = ((body[16] & 0xff) << 24) | ((body[17] & 0xff) << 16)
                | ((body[18] & 0xff) << 8) | (body[19] & 0xff);
        assertEquals(4096, recordSize);
        assertEquals(65, body[20]);
        byte[] serverPublic = Arrays.copyOfRange(body, 21, 86);
        byte[] ciphertext = Arrays.copyOfRange(body, 86, body.length);

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(client.getPrivate());
        agreement.doPhase(WebPushService.decodePoint(serverPublic), true);
        byte[] shared = agreement.generateSecret();
        byte[] keyInfo = WebPushService.concat(
                "WebPush: info\0".getBytes(StandardCharsets.US_ASCII), clientPublic, serverPublic);
        byte[] ikm = WebPushService.hkdf(auth, shared, keyInfo, 32);
        byte[] cek = WebPushService.hkdf(salt, ikm,
                "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce = WebPushService.hkdf(salt, ikm,
                "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"),
                new GCMParameterSpec(128, nonce));
        byte[] plaintext = cipher.doFinal(ciphertext);
        assertEquals(2, plaintext[plaintext.length - 1]); // padding delimiter
        assertArrayEquals(payload, Arrays.copyOf(plaintext, plaintext.length - 1));
    }

    @Test
    void vapidJwtVerifiesWithPublicKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
        KeyPair pair = generator.generateKeyPair();
        byte[] publicPoint = WebPushService.encodePoint(((ECPublicKey) pair.getPublic()).getW());
        // Raw private scalar from the PKCS8 tail is fragile; derive via spec instead.
        java.security.interfaces.ECPrivateKey priv =
                (java.security.interfaces.ECPrivateKey) pair.getPrivate();
        byte[] scalar = new byte[32];
        byte[] raw = priv.getS().toByteArray();
        System.arraycopy(raw, Math.max(0, raw.length - 32), scalar,
                Math.max(0, 32 - raw.length), Math.min(32, raw.length));

        PushProperties properties = new PushProperties();
        properties.setVapidPublicKey(WebPushService.base64UrlEncode(publicPoint));
        properties.setVapidPrivateKey(WebPushService.base64UrlEncode(scalar));
        properties.setVapidSubject("mailto:admin@antcore.ai");
        WebPushService service = new WebPushService(properties);
        assertTrue(service.configured());

        String jwt = service.vapidJwt("https://fcm.googleapis.com/fcm/send/abc");
        String[] parts = jwt.split("\\.");
        assertEquals(3, parts.length);
        String claims = new String(WebPushService.base64UrlDecode(parts[1]), StandardCharsets.UTF_8);
        assertTrue(claims.contains("\"aud\":\"https://fcm.googleapis.com\""), claims);
        assertTrue(claims.contains("mailto:admin@antcore.ai"), claims);

        byte[] signature = WebPushService.base64UrlDecode(parts[2]);
        assertEquals(64, signature.length);
        // raw r||s -> DER for JCE verification
        byte[] der = rawToDer(signature);
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(pair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(verifier.verify(der));
    }

    private static byte[] rawToDer(byte[] raw) {
        byte[] r = derInt(Arrays.copyOfRange(raw, 0, 32));
        byte[] s = derInt(Arrays.copyOfRange(raw, 32, 64));
        byte[] der = new byte[2 + r.length + s.length];
        der[0] = 0x30;
        der[1] = (byte) (r.length + s.length);
        System.arraycopy(r, 0, der, 2, r.length);
        System.arraycopy(s, 0, der, 2 + r.length, s.length);
        return der;
    }

    private static byte[] derInt(byte[] value) {
        int start = 0;
        while (start < value.length - 1 && value[start] == 0) start++;
        int len = value.length - start;
        boolean pad = (value[start] & 0x80) != 0;
        byte[] out = new byte[2 + len + (pad ? 1 : 0)];
        out[0] = 0x02;
        out[1] = (byte) (len + (pad ? 1 : 0));
        System.arraycopy(value, start, out, 2 + (pad ? 1 : 0), len);
        return out;
    }

    @Test
    void unconfiguredIsGraceful() {
        WebPushService service = new WebPushService(new PushProperties());
        assertFalse(service.configured());
        assertEquals(3, service.missing().size()); // both keys + subject (yml defaults subject)
        assertEquals(-1, service.send("https://example.com/push", "x", "y", "{}", "t"));
    }

    @Test
    void base64UrlRoundTrip() {
        byte[] bytes = new byte[]{0, 1, 2, (byte) 250, (byte) 251, (byte) 252};
        assertArrayEquals(bytes,
                WebPushService.base64UrlDecode(WebPushService.base64UrlEncode(bytes)));
    }
}
