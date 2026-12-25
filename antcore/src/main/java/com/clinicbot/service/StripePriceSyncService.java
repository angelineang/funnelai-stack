package com.clinicbot.service;

import com.clinicbot.config.PaymentProperties;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.domain.SubscriptionPlan;
import com.clinicbot.repository.PlatformSettingRepository;
import com.stripe.Stripe;
import com.stripe.exception.StripeException;
import com.stripe.model.Price;
import com.stripe.model.PriceCollection;
import com.stripe.model.Product;
import com.stripe.model.ProductCollection;
import com.stripe.net.RequestOptions;
import com.stripe.param.PriceCreateParams;
import com.stripe.param.PriceListParams;
import com.stripe.param.ProductCreateParams;
import com.stripe.param.ProductListParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds or creates the Stripe MYR products/prices for Sprout/Grove (monthly+yearly)
 * server-side, so nobody has to create Price IDs by hand in the Stripe Dashboard.
 *
 * Resolution order per price: env override (STRIPE_PRICE_*_MYR) wins, then the
 * price id persisted in platform_setting.stripe_myr_prices (JSON), then a sync
 * against Stripe (lookup_key antcore_<plan>_<interval>_myr) which persists what
 * it found/created. The Stripe secret key is only ever used server-side and is
 * never returned in any status/response.
 */
@Service
public class StripePriceSyncService {

    private static final Logger log = LoggerFactory.getLogger(StripePriceSyncService.class);

    /** One required MYR price. Amounts in sen (RM x 100). */
    static final class Spec {
        final String key;        // sprout_monthly
        final String plan;       // sprout
        final String interval;   // month | year
        final long amountSen;
        final String productName;

        Spec(String plan, String interval, long amountSen, String productName) {
            this.plan = plan;
            this.interval = interval;
            this.key = plan + "_" + interval;
            this.amountSen = amountSen;
            this.productName = productName;
        }

        String lookupKey() {
            return "antcore_" + plan + "_" + interval + "_myr";
        }
    }

    static final Spec[] SPECS = new Spec[] {
            new Spec("sprout", "month", 19900L, "AntcoreAI Sprout"),
            new Spec("sprout", "year", 202800L, "AntcoreAI Sprout"),   // RM169/mo billed yearly
            new Spec("grove", "month", 49900L, "AntcoreAI Grove"),
            new Spec("grove", "year", 508800L, "AntcoreAI Grove")      // RM424/mo billed yearly
    };

    /** Seam over the Stripe API so tests can fake find/create without network or keys. */
    interface Gateway {
        /** Existing price for lookup key, or null. Fields: id, productId, currency, unitAmount, interval, active. */
        Map<String, Object> findPriceByLookupKey(String secretKey, String lookupKey) throws Exception;
        /** Existing product id whose metadata antcore_plan matches, or null. */
        String findProductId(String secretKey, String plan) throws Exception;
        String createProduct(String secretKey, Spec spec) throws Exception;
        String createPrice(String secretKey, Spec spec, String productId, boolean transferLookupKey) throws Exception;
    }

    private final PaymentProperties paymentProperties;
    private final PlatformSettingRepository platformSettingRepository;
    private final Gateway gateway;
    private volatile String lastError;

    @Autowired
    public StripePriceSyncService(PaymentProperties paymentProperties,
                                  PlatformSettingRepository platformSettingRepository) {
        this(paymentProperties, platformSettingRepository, new StripeGateway());
    }

    StripePriceSyncService(PaymentProperties paymentProperties,
                           PlatformSettingRepository platformSettingRepository,
                           Gateway gateway) {
        this.paymentProperties = paymentProperties;
        this.platformSettingRepository = platformSettingRepository;
        this.gateway = gateway;
    }

    public boolean hasSecret() {
        String key = paymentProperties == null || paymentProperties.getStripe() == null
                ? null : paymentProperties.getStripe().getSecretKey();
        if (key == null) return false;
        String trimmed = key.trim();
        return trimmed.startsWith("sk_") && trimmed.length() > 10
                && !"sk_test_changeme".equals(trimmed);
    }

    private String secret() {
        return paymentProperties.getStripe().getSecretKey().trim();
    }

    static boolean isConfiguredPriceId(String priceId) {
        if (priceId == null) return false;
        String trimmed = priceId.trim();
        return trimmed.startsWith("price_") && trimmed.length() > 10
                && !"price_starter".equals(trimmed) && !"price_growth".equals(trimmed)
                && !"price_pro".equals(trimmed);
    }

    private String envPriceId(Spec spec) {
        PaymentProperties.Stripe stripe = paymentProperties.getStripe();
        if ("sprout_month".equals(spec.key)) return stripe.getPriceSproutMonthlyMyr();
        if ("sprout_year".equals(spec.key)) return stripe.getPriceSproutYearlyMyr();
        if ("grove_month".equals(spec.key)) return stripe.getPriceGroveMonthlyMyr();
        return stripe.getPriceGroveYearlyMyr();
    }

    /** Persisted price ids from platform_setting JSON. Empty when none/unreadable. */
    @Transactional(readOnly = true)
    public Map<String, String> persistedPriceIds() {
        Map<String, String> out = new HashMap<String, String>();
        try {
            PlatformSetting row = platformSettingRepository
                    .findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
            if (row == null || row.getStripeMyrPrices() == null) return out;
            for (Spec spec : SPECS) {
                String value = jsonString(row.getStripeMyrPrices(), spec.key);
                if (isConfiguredPriceId(value)) out.put(spec.key, value.trim());
            }
        } catch (Exception e) {
            log.warn("Reading persisted Stripe MYR price ids failed ({})", e.getClass().getSimpleName());
        }
        return out;
    }

    /** Resolved price id for a plan/interval: env override first, then DB. Null when not configured yet. */
    public String resolvedPriceId(SubscriptionPlan plan, String interval) {
        Spec spec = specFor(plan, interval);
        if (spec == null) return null;
        String env = envPriceId(spec);
        if (isConfiguredPriceId(env)) return env.trim();
        return persistedPriceIds().get(spec.key);
    }

    public boolean isFullyConfigured() {
        Map<String, String> persisted = persistedPriceIds();
        for (Spec spec : SPECS) {
            if (!isConfiguredPriceId(envPriceId(spec)) && !persisted.containsKey(spec.key)) {
                return false;
            }
        }
        return true;
    }

    public String priceSource() {
        Map<String, String> persisted = persistedPriceIds();
        boolean env = false;
        boolean db = false;
        for (Spec spec : SPECS) {
            if (isConfiguredPriceId(envPriceId(spec))) env = true;
            else if (persisted.containsKey(spec.key)) db = true;
        }
        if (env && db) return "mixed";
        if (env) return "env";
        if (db) return "db";
        return "none";
    }

    public String lastError() {
        return lastError;
    }

    static Spec specFor(SubscriptionPlan plan, String interval) {
        String planKey = plan == SubscriptionPlan.GROWTH ? "grove"
                : plan == SubscriptionPlan.STARTER ? "sprout" : null;
        if (planKey == null) return null;
        String iv = "year".equals(interval) ? "year" : "month";
        for (Spec spec : SPECS) {
            if (spec.plan.equals(planKey) && spec.interval.equals(iv)) return spec;
        }
        return null;
    }

    /**
     * Find-or-create every missing MYR price in Stripe and persist the ids.
     * Env-overridden prices are left alone. Returns a status map safe to show a
     * superuser (price ids are not secret; the secret key is never included).
     */
    @Transactional
    public synchronized Map<String, Object> sync() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (!hasSecret()) {
            String error = "Stripe secret key is not configured on the server. "
                    + "Set STRIPE_SECRET_KEY in the server .env and restart, then Sync Stripe prices. "
                    + "No prices were created and no card can be charged until then.";
            lastError = error;
            out.put("configured", Boolean.FALSE);
            out.put("error", error);
            return out;
        }
        Map<String, String> persisted = persistedPriceIds();
        Map<String, Object> prices = new LinkedHashMap<String, Object>();
        List<String> created = new ArrayList<String>();
        List<String> found = new ArrayList<String>();
        try {
            Map<String, String> productByPlan = new HashMap<String, String>();
            for (Spec spec : SPECS) {
                String env = envPriceId(spec);
                if (isConfiguredPriceId(env)) {
                    prices.put(spec.key, priceView(spec, env.trim(), "env"));
                    continue;
                }
                if (persisted.containsKey(spec.key)) {
                    prices.put(spec.key, priceView(spec, persisted.get(spec.key), "db"));
                    continue;
                }
                String priceId = findOrCreatePrice(spec, productByPlan, created, found);
                persisted.put(spec.key, priceId);
                prices.put(spec.key, priceView(spec, priceId, "db"));
            }
            persist(persisted, null);
            lastError = null;
            out.put("configured", Boolean.TRUE);
            out.put("prices", prices);
            out.put("created", created);
            out.put("found", found);
            out.put("source", priceSource());
            out.put("message", "Stripe MYR prices are ready: Sprout RM199/mo or RM169/mo billed yearly, "
                    + "Grove RM499/mo or RM424/mo billed yearly. Checkout is live in RM.");
            log.info("Stripe MYR price sync complete (created={}, found={})", created, found);
            return out;
        } catch (Exception e) {
            String error = "Stripe MYR price sync failed: " + safeMessage(e)
                    + " Check STRIPE_SECRET_KEY is a valid secret key with Products/Prices write access, then Sync again.";
            lastError = error;
            try {
                persist(persisted, error);
            } catch (Exception ignored) {
                // Keep the original error.
            }
            out.put("configured", Boolean.valueOf(isFullyConfigured()));
            out.put("prices", prices);
            out.put("error", error);
            log.warn("Stripe MYR price sync failed ({})", e.getClass().getSimpleName());
            return out;
        }
    }

    private String findOrCreatePrice(Spec spec, Map<String, String> productByPlan,
                                     List<String> created, List<String> found) throws Exception {
        Map<String, Object> existing = gateway.findPriceByLookupKey(secret(), spec.lookupKey());
        boolean transferLookupKey = false;
        if (existing != null) {
            if (matches(spec, existing)) {
                found.add(spec.key);
                return String.valueOf(existing.get("id"));
            }
            // Same lookup key but wrong amount/currency/interval: create the correct
            // price and move the lookup key to it. The old price is left untouched.
            transferLookupKey = true;
            Object productId = existing.get("productId");
            if (productId != null && String.valueOf(productId).length() > 0) {
                productByPlan.put(spec.plan, String.valueOf(productId));
            }
        }
        String productId = productByPlan.get(spec.plan);
        if (productId == null) {
            productId = gateway.findProductId(secret(), spec.plan);
        }
        if (productId == null) {
            productId = gateway.createProduct(secret(), spec);
        }
        productByPlan.put(spec.plan, productId);
        String priceId = gateway.createPrice(secret(), spec, productId, transferLookupKey);
        created.add(spec.key);
        return priceId;
    }

    static boolean matches(Spec spec, Map<String, Object> price) {
        if (price == null || price.get("id") == null) return false;
        if (!Boolean.TRUE.equals(price.get("active"))) return false;
        if (!"myr".equalsIgnoreCase(String.valueOf(price.get("currency")))) return false;
        Object amount = price.get("unitAmount");
        if (!(amount instanceof Number) || ((Number) amount).longValue() != spec.amountSen) return false;
        return spec.interval.equals(String.valueOf(price.get("interval")));
    }

    private Map<String, Object> priceView(Spec spec, String priceId, String source) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("priceId", priceId);
        view.put("source", source);
        view.put("currency", "MYR");
        view.put("interval", spec.interval);
        view.put("amountRm", Long.valueOf(spec.amountSen / 100L));
        return view;
    }

    private void persist(Map<String, String> priceIds, String error) {
        PlatformSetting row = platformSettingRepository
                .findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        if (row == null) {
            row = new PlatformSetting();
            row.setId(Long.valueOf(PlatformSetting.ROW_ID));
        }
        StringBuilder json = new StringBuilder("{");
        boolean first = true;
        for (Spec spec : SPECS) {
            String value = priceIds.get(spec.key);
            if (!isConfiguredPriceId(value)) continue;
            if (!first) json.append(",");
            first = false;
            json.append("\"").append(spec.key).append("\":\"").append(value.trim()).append("\"");
        }
        if (!first) json.append(",");
        json.append("\"syncedAt\":\"").append(Instant.now().toString()).append("\"");
        if (error != null) {
            json.append(",\"lastError\":\"")
                    .append(error.replace("\\", " ").replace("\"", "'")).append("\"");
        }
        json.append("}");
        row.setStripeMyrPrices(json.toString());
        platformSettingRepository.save(row);
    }

    private static String jsonString(String json, String key) {
        String needle = "\"" + key + "\":\"";
        int at = json.indexOf(needle);
        if (at < 0) return null;
        int start = at + needle.length();
        int end = json.indexOf('"', start);
        return end < 0 ? null : json.substring(start, end);
    }

    /** Stripe error text without ever echoing key material. */
    static String safeMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.trim().length() == 0) {
            message = e.getClass().getSimpleName();
        }
        return message.replaceAll("sk_(live|test)_[A-Za-z0-9_\\-]+", "sk_***").trim();
    }

    /** Real Stripe API gateway. Secret is set per call, server-side only. */
    static final class StripeGateway implements Gateway {
        @Override
        public Map<String, Object> findPriceByLookupKey(String secretKey, String lookupKey) throws Exception {
            Stripe.apiKey = secretKey;
            PriceCollection prices = Price.list(PriceListParams.builder()
                    .addLookupKey(lookupKey)
                    .setLimit(10L)
                    .build());
            for (Price price : prices.getData()) {
                Map<String, Object> view = new HashMap<String, Object>();
                view.put("id", price.getId());
                view.put("productId", price.getProduct());
                view.put("currency", price.getCurrency());
                view.put("unitAmount", price.getUnitAmount());
                view.put("active", price.getActive());
                view.put("interval", price.getRecurring() == null ? null : price.getRecurring().getInterval());
                return view;
            }
            return null;
        }

        @Override
        public String findProductId(String secretKey, String plan) throws Exception {
            Stripe.apiKey = secretKey;
            ProductCollection products = Product.list(ProductListParams.builder()
                    .setActive(Boolean.TRUE)
                    .setLimit(100L)
                    .build());
            for (Product product : products.getData()) {
                Map<String, String> metadata = product.getMetadata();
                if (metadata != null && plan.equals(metadata.get("antcore_plan"))
                        && "MYR".equals(metadata.get("antcore_currency"))) {
                    return product.getId();
                }
            }
            return null;
        }

        @Override
        public String createProduct(String secretKey, Spec spec) throws Exception {
            Stripe.apiKey = secretKey;
            Product product = Product.create(ProductCreateParams.builder()
                    .setName(spec.productName)
                    .setDescription("AntcoreAI " + spec.plan + " plan, billed in RM")
                    .putMetadata("antcore_plan", spec.plan)
                    .putMetadata("antcore_currency", "MYR")
                    .build(), RequestOptions.builder()
                    .setIdempotencyKey("antcore-product-" + spec.plan + "-myr-v1")
                    .build());
            return product.getId();
        }

        @Override
        public String createPrice(String secretKey, Spec spec, String productId,
                                  boolean transferLookupKey) throws Exception {
            Stripe.apiKey = secretKey;
            PriceCreateParams.Recurring.Interval interval = "year".equals(spec.interval)
                    ? PriceCreateParams.Recurring.Interval.YEAR
                    : PriceCreateParams.Recurring.Interval.MONTH;
            Price price = Price.create(PriceCreateParams.builder()
                    .setProduct(productId)
                    .setCurrency("myr")
                    .setUnitAmount(Long.valueOf(spec.amountSen))
                    .setLookupKey(spec.lookupKey())
                    .setTransferLookupKey(Boolean.valueOf(transferLookupKey))
                    .setRecurring(PriceCreateParams.Recurring.builder()
                            .setInterval(interval)
                            .build())
                    .putMetadata("antcore_plan", spec.plan)
                    .putMetadata("antcore_interval", spec.interval)
                    .putMetadata("antcore_currency", "MYR")
                    .build(), RequestOptions.builder()
                    .setIdempotencyKey("antcore-price-" + spec.plan + "-" + spec.interval
                            + "-myr-" + spec.amountSen + "-v1")
                    .build());
            return price.getId();
        }
    }
}
