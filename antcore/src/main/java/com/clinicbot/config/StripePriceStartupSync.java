package com.clinicbot.config;

import com.clinicbot.service.StripePriceSyncService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * On startup, if a Stripe secret key is configured but the MYR price ids are not
 * yet known (env or DB), find/create them in Stripe in the background so RM
 * checkout is real without anyone creating prices by hand. Never blocks or
 * fails boot; the Billing page Sync action can retry.
 */
@Component
public class StripePriceStartupSync implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(StripePriceStartupSync.class);

    private final StripePriceSyncService stripePriceSyncService;
    private final AppProperties appProperties;

    public StripePriceStartupSync(StripePriceSyncService stripePriceSyncService,
                                  AppProperties appProperties) {
        this.stripePriceSyncService = stripePriceSyncService;
        this.appProperties = appProperties;
    }

    @Override
    public void run(String... args) {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (appProperties.getMockPayment().isEnabled()) {
                        log.info("Stripe MYR price sync skipped: mock payment is enabled");
                        return;
                    }
                    if (!stripePriceSyncService.hasSecret()) {
                        log.warn("Stripe MYR prices not synced: STRIPE_SECRET_KEY is not configured on the server. "
                                + "Set it in the server .env and restart, or use Sync Stripe prices on the Billing page.");
                        return;
                    }
                    if (stripePriceSyncService.isFullyConfigured()) {
                        log.info("Stripe MYR prices already configured ({})", stripePriceSyncService.priceSource());
                        return;
                    }
                    Map<String, Object> result = stripePriceSyncService.sync();
                    if (Boolean.TRUE.equals(result.get("configured"))) {
                        log.info("Stripe MYR prices synced at startup; RM checkout is live");
                    } else {
                        log.warn("Stripe MYR price sync at startup did not complete: {}", result.get("error"));
                    }
                } catch (Exception e) {
                    log.warn("Stripe MYR price sync at startup failed ({})", e.getClass().getSimpleName());
                }
            }
        }, "stripe-myr-price-sync");
        thread.setDaemon(true);
        thread.start();
    }
}
