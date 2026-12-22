package com.clinicbot.service;

import com.clinicbot.config.PushProperties;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.repository.PlatformSettingRepository;
import com.clinicbot.repository.PushSubscriptionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VapidKeyServiceTest {

    private PlatformSettingRepository settings(AtomicReference<PlatformSetting> stored) {
        PlatformSettingRepository repo = Mockito.mock(PlatformSettingRepository.class);
        when(repo.findById(PlatformSetting.ROW_ID))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(repo.save(any(PlatformSetting.class))).thenAnswer(inv -> {
            PlatformSetting row = inv.getArgument(0);
            stored.set(row);
            return row;
        });
        return repo;
    }

    @Test
    void autoGeneratesPersistsEncryptedAndReuses() {
        AtomicReference<PlatformSetting> stored = new AtomicReference<PlatformSetting>();
        ModelKeyCrypto crypto = new ModelKeyCrypto("test-encryption-secret-123", "");
        VapidKeyService service = new VapidKeyService(new PushProperties(),
                settings(stored), Mockito.mock(PushSubscriptionRepository.class), crypto);

        VapidKeyService.Keys first = service.keys();
        assertTrue(first.configured());
        assertEquals("db", first.source);
        assertEquals(65, WebPushService.base64UrlDecode(first.publicKey).length);
        assertEquals(32, WebPushService.base64UrlDecode(first.privateKey).length);

        // Persisted private key is encrypted, never plaintext.
        PlatformSetting row = stored.get();
        assertEquals(first.publicKey, row.getVapidPublicKey());
        assertTrue(ModelKeyCrypto.isEncrypted(row.getVapidPrivateKeyEnc()), row.getVapidPrivateKeyEnc());
        assertFalse(row.getVapidPrivateKeyEnc().contains(first.privateKey));
        assertEquals(first.privateKey, crypto.decrypt(row.getVapidPrivateKeyEnc()));

        // A fresh service (restart) reuses the same pair — subscriptions survive.
        VapidKeyService restarted = new VapidKeyService(new PushProperties(),
                settings(stored), Mockito.mock(PushSubscriptionRepository.class), crypto);
        assertEquals(first.publicKey, restarted.publicKey());
        assertTrue(restarted.configured());
        assertTrue(restarted.missing().isEmpty());
    }

    @Test
    void envPairWinsAndIsNotCopiedToDb() {
        VapidKeyService.Keys generated = VapidKeyService.generate();
        PushProperties properties = new PushProperties();
        properties.setVapidPublicKey(generated.publicKey);
        properties.setVapidPrivateKey(generated.privateKey);
        AtomicReference<PlatformSetting> stored = new AtomicReference<PlatformSetting>();
        VapidKeyService service = new VapidKeyService(properties, settings(stored),
                Mockito.mock(PushSubscriptionRepository.class),
                new ModelKeyCrypto("test-encryption-secret-123", ""));
        assertEquals("env", service.keys().source);
        assertEquals(generated.publicKey, service.publicKey());
        assertEquals(null, stored.get());
        // Env keys cannot rotate through the app.
        assertThrows(IllegalStateException.class, service::rotate);
    }

    @Test
    void noEncryptionNoPlaintextFallback() {
        AtomicReference<PlatformSetting> stored = new AtomicReference<PlatformSetting>();
        VapidKeyService service = new VapidKeyService(new PushProperties(), settings(stored),
                Mockito.mock(PushSubscriptionRepository.class), new ModelKeyCrypto("", ""));
        assertFalse(service.configured());
        assertEquals("", service.publicKey());
        assertTrue(service.missing().get(0).contains("MODEL_KEY_ENCRYPTION_KEY"));
        assertEquals(null, stored.get());
    }

    @Test
    void rotateInvalidatesSubscriptionsWithWarning() {
        AtomicReference<PlatformSetting> stored = new AtomicReference<PlatformSetting>();
        PushSubscriptionRepository subscriptions = Mockito.mock(PushSubscriptionRepository.class);
        when(subscriptions.count()).thenReturn(7L);
        VapidKeyService service = new VapidKeyService(new PushProperties(), settings(stored),
                subscriptions, new ModelKeyCrypto("test-encryption-secret-123", ""));
        String before = service.publicKey();
        Map<String, Object> out = service.rotate();
        assertNotEquals(before, service.publicKey());
        assertEquals(7L, out.get("subscriptionsRemoved"));
        assertTrue(String.valueOf(out.get("warning")).contains("re-enable"));
        verify(subscriptions).deleteAll();
        // New private key still encrypted at rest.
        assertTrue(ModelKeyCrypto.isEncrypted(stored.get().getVapidPrivateKeyEnc()));
    }
}
