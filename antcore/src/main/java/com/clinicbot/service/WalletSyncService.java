package com.clinicbot.service;

import com.clinicbot.config.WalletProperties;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WalletPassRegistration;
import com.clinicbot.repository.WalletPassRegistrationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps issued passes in step with the stamp balance. Called after every
 * stamp / redeem / apply / remove. Apple: bump updatedAt and APNs-push each
 * registered device, which then fetches the fresh pass. Google: PATCH the
 * loyalty object. Runs off the request thread and never fails the stamp.
 */
@Service
public class WalletSyncService {

    private static final Logger log = LoggerFactory.getLogger(WalletSyncService.class);

    private final WalletProperties properties;
    private final WalletPassRegistrationRepository registrations;
    private final WalletApnsClient apns;
    private final WalletGoogleClient google;
    private final WalletTokenService tokens;
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "wallet-sync");
        thread.setDaemon(true);
        return thread;
    });

    public WalletSyncService(WalletProperties properties,
                             WalletPassRegistrationRepository registrations,
                             WalletApnsClient apns,
                             WalletGoogleClient google,
                             WalletTokenService tokens) {
        this.properties = properties;
        this.registrations = registrations;
        this.apns = apns;
        this.google = google;
        this.tokens = tokens;
    }

    public void syncAsync(Tenant tenant, Lead lead, Map<String, Object> cardView) {
        if (tenant == null || lead == null || cardView == null || !properties.anyConfigured()) {
            return;
        }
        if (tenant.getWalletPushEnabled() != null && !tenant.getWalletPushEnabled().booleanValue()) {
            return;
        }
        executor.submit(() -> {
            try {
                syncNow(tenant, lead, cardView);
            } catch (RuntimeException ex) {
                log.warn("Wallet sync failed for tenant {}: {}", tenant.getCode(), ex.getMessage());
            }
        });
    }

    /** Synchronous core (also used by tests). Returns passes touched. */
    int syncNow(Tenant tenant, Lead lead, Map<String, Object> cardView) {
        String programId = LoyaltyService.baseProgramId(String.valueOf(cardView.get("id")));
        List<WalletPassRegistration> rows = registrations
                .findByTenantIdAndWaUserAndProgramId(tenant.getId(), lead.getWaUser(), programId);
        WalletPassPayloads.Card card = WalletPassPayloads.cardFrom(
                cardView, tenant.getName(), lead.getName());
        WalletPassPayloads.applyDesign(card, tenant);
        int touched = 0;
        for (WalletPassRegistration row : rows) {
            String error = "";
            try {
                row.setLastStamps(card.stamps);
                row.setLastStatus(card.status);
                if (cardView.get("cardId") instanceof Number) {
                    row.setCardId(Long.valueOf(((Number) cardView.get("cardId")).longValue()));
                }
                row.setUpdatedAt(Instant.now());
                if ("apple".equals(row.getPlatform())) {
                    if (row.getPushToken() != null && !row.getPushToken().isEmpty()) {
                        error = apns.push(row.getPushToken());
                    }
                } else if ("google".equals(row.getPlatform()) && properties.googleConfigured()) {
                    String classId = WalletPassPayloads.googleClassId(
                            properties.getGoogle().getIssuerId().trim(), tenant.getId(), programId);
                    String objectId = row.getGoogleObjectId() == null || row.getGoogleObjectId().isEmpty()
                            ? WalletPassPayloads.googleObjectId(
                                    properties.getGoogle().getIssuerId().trim(), row.getSerialNumber())
                            : row.getGoogleObjectId();
                    String redeemToken = tokens.sign(WalletTokenService.PURPOSE_REDEEM,
                            tenant.getId(), lead.getWaUser(), programId, row.getCardId(),
                            WalletPassService.REDEEM_TOKEN_TTL_SECONDS);
                    google.patchObject(WalletPassPayloads.googleObject(
                            card, classId, objectId, redeemToken));
                }
            } catch (RuntimeException ex) {
                error = ex.getMessage() == null ? "sync failed" : ex.getMessage();
            }
            row.setLastSyncAt(Instant.now());
            row.setLastSyncError(error == null || error.isEmpty() ? null : clip(error));
            registrations.save(row);
            touched++;
        }
        return touched;
    }

    private static String clip(String value) {
        return value.length() > 480 ? value.substring(0, 480) : value;
    }
}
