package com.clinicbot.service;

import com.clinicbot.config.PaymentProperties;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.domain.SubscriptionPlan;
import com.clinicbot.repository.PlatformSettingRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Auto-create/find Stripe MYR prices, persist ids, env override, secret handling. */
class StripePriceSyncServiceTest {

    static final class FakeGateway implements StripePriceSyncService.Gateway {
        final Map<String, Map<String, Object>> byLookup = new HashMap<String, Map<String, Object>>();
        final List<String> createdProducts = new ArrayList<String>();
        final List<String> createdPrices = new ArrayList<String>();
        String failWith;

        public Map<String, Object> findPriceByLookupKey(String secretKey, String lookupKey) throws Exception {
            if (failWith != null) throw new RuntimeException(failWith);
            return byLookup.get(lookupKey);
        }

        public String findProductId(String secretKey, String plan) {
            return null;
        }

        public String createProduct(String secretKey, StripePriceSyncService.Spec spec) {
            createdProducts.add(spec.plan);
            return "prod_" + spec.plan;
        }

        public String createPrice(String secretKey, StripePriceSyncService.Spec spec,
                                  String productId, boolean transferLookupKey) {
            createdPrices.add(spec.key + ":" + spec.amountSen + ":" + productId);
            return "price_" + spec.key + "_myr1";
        }
    }

    private PlatformSetting row;
    private FakeGateway gateway;
    private PaymentProperties props;
    private StripePriceSyncService sync;

    private StripePriceSyncService service(String secret) {
        row = new PlatformSetting();
        row.setId(Long.valueOf(PlatformSetting.ROW_ID));
        PlatformSettingRepository repo = mock(PlatformSettingRepository.class);
        when(repo.findById(Long.valueOf(PlatformSetting.ROW_ID)))
                .thenAnswer(inv -> Optional.ofNullable(row));
        when(repo.save(any(PlatformSetting.class))).thenAnswer(inv -> {
            row = inv.getArgument(0);
            return row;
        });
        props = new PaymentProperties();
        props.getStripe().setSecretKey(secret);
        gateway = new FakeGateway();
        sync = new StripePriceSyncService(props, repo, gateway);
        return sync;
    }

    @Test
    void syncCreatesAllMyrPricesAndPersistsIds() {
        service("sk_test_fake");
        assertFalse(sync.isFullyConfigured());
        Map<String, Object> out = sync.sync();
        assertEquals(Boolean.TRUE, out.get("configured"));
        assertEquals(2, gateway.createdProducts.size());
        assertEquals(4, gateway.createdPrices.size());
        assertTrue(gateway.createdPrices.contains("sprout_month:19900:prod_sprout"));
        assertTrue(gateway.createdPrices.contains("sprout_year:202800:prod_sprout"));
        assertTrue(gateway.createdPrices.contains("grove_month:49900:prod_grove"));
        assertTrue(gateway.createdPrices.contains("grove_year:508800:prod_grove"));
        assertTrue(sync.isFullyConfigured());
        assertEquals("db", sync.priceSource());
        assertEquals("price_sprout_month_myr1", sync.resolvedPriceId(SubscriptionPlan.STARTER, "month"));
        assertEquals("price_grove_year_myr1", sync.resolvedPriceId(SubscriptionPlan.GROWTH, "year"));
        assertTrue(row.getStripeMyrPrices().contains("price_grove_month_myr1"));
        assertFalse(String.valueOf(out).contains("sk_test_fake"));
        // Second sync is a no-op: ids come from DB.
        gateway.createdPrices.clear();
        assertEquals(Boolean.TRUE, sync.sync().get("configured"));
        assertEquals(0, gateway.createdPrices.size());
    }

    @Test
    void syncFindsExistingPriceByLookupKey() {
        service("sk_test_fake");
        Map<String, Object> existing = new HashMap<String, Object>();
        existing.put("id", "price_existing_sprout_month");
        existing.put("productId", "prod_sprout");
        existing.put("currency", "myr");
        existing.put("unitAmount", Long.valueOf(19900L));
        existing.put("active", Boolean.TRUE);
        existing.put("interval", "month");
        gateway.byLookup.put("antcore_sprout_month_myr", existing);
        Map<String, Object> out = sync.sync();
        assertEquals(Boolean.TRUE, out.get("configured"));
        assertEquals("price_existing_sprout_month", sync.resolvedPriceId(SubscriptionPlan.STARTER, "month"));
        assertEquals(3, gateway.createdPrices.size());
    }

    @Test
    void envOverrideWinsAndSkipsCreation() {
        service("sk_test_fake");
        props.getStripe().setPriceSproutMonthlyMyr("price_env_sprout_month");
        Map<String, Object> out = sync.sync();
        assertEquals(Boolean.TRUE, out.get("configured"));
        assertEquals("price_env_sprout_month", sync.resolvedPriceId(SubscriptionPlan.STARTER, "month"));
        assertEquals(3, gateway.createdPrices.size());
        assertEquals("mixed", sync.priceSource());
    }

    @Test
    void missingSecretIsClearSetupErrorAndCreatesNothing() {
        service("");
        Map<String, Object> out = sync.sync();
        assertEquals(Boolean.FALSE, out.get("configured"));
        assertTrue(String.valueOf(out.get("error")).contains("STRIPE_SECRET_KEY"));
        assertEquals(0, gateway.createdPrices.size());
        assertFalse(sync.hasSecret());
    }

    @Test
    void stripeFailureIsSanitizedAndNotConfigured() {
        service("sk_test_fake");
        gateway.failWith = "Invalid API Key provided: sk_test_fake123456";
        Map<String, Object> out = sync.sync();
        assertEquals(Boolean.FALSE, out.get("configured"));
        assertFalse(String.valueOf(out.get("error")).contains("sk_test_fake123456"));
        assertTrue(String.valueOf(out.get("error")).contains("Sync again"));
    }
}
