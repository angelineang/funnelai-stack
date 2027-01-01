package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.CatalogProduct;
import com.clinicbot.domain.CustomerCart;
import com.clinicbot.domain.CustomerCartItem;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.CatalogProductRepository;
import com.clinicbot.repository.CustomerCartItemRepository;
import com.clinicbot.repository.CustomerCartRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * P1d catalog distinction: one home for business type (SERVICE / RETAIL /
 * HYBRID), the service menu, sellable products, customer carts and product
 * orders.
 *
 * Single source rules:
 * - Services come from the booking calendar rows (duration + price). This
 *   service never copies them; editing stays in Booking calendar.
 * - Product prices come from catalog_product rows only. Knowledge price
 *   lines are shown to the owner as reference, never priced from in chat.
 * - Money moves only through the existing CustomerPayment Stripe flow,
 *   after an owner/admin confirms the exact cart total. Checkout alone
 *   creates no payment link and never claims success.
 * - FPX is offered only through Stripe Checkout (existing fallback says so
 *   when the tenant's Stripe account has not enabled it). DuitNow is not a
 *   Stripe Checkout payment method, so it is reported as unavailable
 *   instead of being faked.
 */
@Service
public class CatalogService {

    private static final Logger log = LoggerFactory.getLogger(CatalogService.class);

    public static final String SERVICE = "SERVICE";
    public static final String RETAIL = "RETAIL";
    public static final String HYBRID = "HYBRID";

    static final int DEFAULT_RECOVERY_HOURS = 4;
    static final int MAX_QTY = 99;

    private static final Pattern ADD_NUMBER = Pattern.compile(
            "^(?:add|tambah|加入|加)\\s+(\\d{1,3})(?:\\s*[x×]\\s*(\\d{1,3})|\\s+(\\d{1,3}))?$");
    private static final Pattern REMOVE_NUMBER = Pattern.compile(
            "^(?:remove|buang|删除|移除)\\s+(\\d{1,3})$");
    private static final Pattern RM_LINE = Pattern.compile("(?i)\\brm\\s*\\d");

    private final TenantRepository tenants;
    private final BookingServiceItemRepository serviceItems;
    private final CatalogProductRepository products;
    private final CustomerCartRepository carts;
    private final CustomerCartItemRepository cartItems;
    private final BookingRequestRepository bookings;
    private final CustomerPaymentRepository payments;
    private final KnowledgeChunkRepository knowledgeChunks;
    private CustomerPaymentService customerPaymentService;

    public CatalogService(TenantRepository tenants,
                          BookingServiceItemRepository serviceItems,
                          CatalogProductRepository products,
                          CustomerCartRepository carts,
                          CustomerCartItemRepository cartItems,
                          BookingRequestRepository bookings,
                          CustomerPaymentRepository payments,
                          KnowledgeChunkRepository knowledgeChunks) {
        this.tenants = tenants;
        this.serviceItems = serviceItems;
        this.products = products;
        this.carts = carts;
        this.cartItems = cartItems;
        this.bookings = bookings;
        this.payments = payments;
        this.knowledgeChunks = knowledgeChunks;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomerPaymentService(CustomerPaymentService customerPaymentService) {
        this.customerPaymentService = customerPaymentService;
    }

    // ---------- business type ----------

    /** Normalised type, or null when unset/unknown (old rows stay unset). */
    public static String normalizeType(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (SERVICE.equals(value) || RETAIL.equals(value) || HYBRID.equals(value)) {
            return value;
        }
        return null;
    }

    public static String typeOf(Tenant tenant) {
        return tenant == null ? null : normalizeType(tenant.getBusinessType());
    }

    /** Customer menu options in display order for a type. Unset keeps the old book/team flow. */
    public static List<String> menuOptions(String type) {
        if (RETAIL.equals(type)) {
            return Arrays.asList("shop", "team");
        }
        if (HYBRID.equals(type)) {
            return Arrays.asList("book", "shop", "team");
        }
        return Arrays.asList("book", "team");
    }

    public static boolean canShop(String type) {
        return RETAIL.equals(type) || HYBRID.equals(type);
    }

    public static boolean canBook(String type) {
        return !RETAIL.equals(type);
    }

    @Transactional
    public Map<String, Object> setBusinessType(Tenant tenant, String actor, Map<String, Object> body) {
        String type = normalizeType(str(body == null ? null : body.get("businessType")));
        if (type == null) {
            throw new IllegalArgumentException("Choose Service, Retail or Hybrid.");
        }
        String previous = typeOf(tenant);
        tenant.setBusinessType(type);
        tenant.setBusinessTypeSetBy(actor);
        tenant.setBusinessTypeSetAt(Instant.now());
        if (body != null && body.containsKey("deliveryFeeRm")) {
            tenant.setCatalogDeliveryFeeSen(Long.valueOf(senFromRm(body.get("deliveryFeeRm"), true)));
        }
        if (body != null && body.get("recoveryHours") != null
                && !String.valueOf(body.get("recoveryHours")).trim().isEmpty()) {
            int hours = parseInt(body.get("recoveryHours"), "Recovery hours");
            if (hours < 1 || hours > 72) {
                throw new IllegalArgumentException("Recovery hours must be between 1 and 72.");
            }
            tenant.setCatalogCartRecoveryHours(Integer.valueOf(hours));
        }
        tenants.save(tenant);
        Map<String, Object> out = view(tenant, true);
        List<String> warnings = new ArrayList<String>();
        if (previous != null && !previous.equals(type)) {
            // Switching never deletes history: open carts, products and
            // bookings stay readable; only the customer flow changes.
            if (SERVICE.equals(type) && countOpenCarts(tenant) > 0) {
                warnings.add("openCartsKept");
            }
            if (RETAIL.equals(type) && activeServices(tenant).size() > 0) {
                warnings.add("servicesHiddenFromMenu");
            }
            if (SERVICE.equals(type) && activeProducts(tenant).size() > 0) {
                warnings.add("productsHiddenFromMenu");
            }
        }
        out.put("warnings", warnings);
        return out;
    }

    private int countOpenCarts(Tenant tenant) {
        int count = 0;
        for (CustomerCart cart : carts.findByTenantIdOrderByUpdatedAtDesc(tenant.getId())) {
            if (CustomerCart.OPEN.equals(cart.getStatus())
                    || CustomerCart.PENDING_OWNER_CONFIRM.equals(cart.getStatus())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Auto-detect suggestion only — never writes the tenant. Evidence:
     * booking services with duration/slots vs products with stock/SKU/
     * delivery, plus knowledge wording. Owner still chooses.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> suggestion(Tenant tenant) {
        List<BookingServiceItem> services = activeServices(tenant);
        List<CatalogProduct> productRows = activeProducts(tenant);
        int withDuration = 0;
        int servicePriced = 0;
        for (BookingServiceItem service : services) {
            if (service.getDurationMinutes() > 0) {
                withDuration++;
            }
            if (service.getPriceSen() != null) {
                servicePriced++;
            }
        }
        int withSku = 0;
        int withStock = 0;
        int withDelivery = 0;
        for (CatalogProduct product : productRows) {
            if (notBlank(product.getSku())) {
                withSku++;
            }
            if (product.getStockQty() != null) {
                withStock++;
            }
            if (product.isDeliveryAvailable()) {
                withDelivery++;
            }
        }
        int[] knowledge = knowledgeSignals(tenant);
        String suggested = suggest(services.size(), productRows.size(), knowledge[0], knowledge[1]);
        String confidence = "none";
        if (suggested != null) {
            confidence = services.size() > 0 || productRows.size() > 0 ? "high" : "low";
            if ((services.size() > 0) != (productRows.size() > 0)
                    && knowledge[0] > 0 && knowledge[1] > 0) {
                confidence = "medium";
            }
        }
        Map<String, Object> evidence = new LinkedHashMap<String, Object>();
        evidence.put("activeServices", Integer.valueOf(services.size()));
        evidence.put("servicesWithDuration", Integer.valueOf(withDuration));
        evidence.put("servicesPriced", Integer.valueOf(servicePriced));
        evidence.put("calendarEnabled", Boolean.valueOf(Boolean.TRUE.equals(tenant.getCalendarEnabled())));
        evidence.put("activeProducts", Integer.valueOf(productRows.size()));
        evidence.put("productsWithSku", Integer.valueOf(withSku));
        evidence.put("productsWithStock", Integer.valueOf(withStock));
        evidence.put("productsWithDelivery", Integer.valueOf(withDelivery));
        evidence.put("knowledgeServiceSignals", Integer.valueOf(knowledge[0]));
        evidence.put("knowledgeRetailSignals", Integer.valueOf(knowledge[1]));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("suggestedType", suggested);
        out.put("confidence", confidence);
        out.put("evidence", evidence);
        return out;
    }

    static String suggest(int serviceCount, int productCount, int knowledgeService, int knowledgeRetail) {
        if (serviceCount > 0 && productCount > 0) {
            return HYBRID;
        }
        if (serviceCount > 0) {
            return SERVICE;
        }
        if (productCount > 0) {
            return RETAIL;
        }
        if (knowledgeService > 0 && knowledgeRetail > 0) {
            return HYBRID;
        }
        if (knowledgeService > 0) {
            return SERVICE;
        }
        if (knowledgeRetail > 0) {
            return RETAIL;
        }
        return null;
    }

    /** [serviceSignals, retailSignals] chunk counts from stored knowledge. */
    private int[] knowledgeSignals(Tenant tenant) {
        int service = 0;
        int retail = 0;
        List<String> contents = knowledgeChunks == null ? null
                : knowledgeChunks.findContentsByTenantId(tenant.getId());
        if (contents != null) {
            for (String content : contents) {
                if (content == null) {
                    continue;
                }
                String lower = content.toLowerCase(Locale.ROOT);
                if (containsAny(lower, "treatment", "session", "appointment", "duration",
                        "rawatan", "sesi", "temujanji", "护理", "疗程", "预约")) {
                    service++;
                }
                if (containsAny(lower, "stock", "sku", "delivery", "shipping", "postage",
                        "courier", "stok", "penghantaran", "库存", "配送", "邮寄")) {
                    retail++;
                }
            }
        }
        return new int[]{service, retail};
    }

    /** Price lines from Train-the-bot knowledge, reference only for the owner. */
    @Transactional(readOnly = true)
    public List<String> knowledgePriceLines(Tenant tenant) {
        Set<String> lines = new LinkedHashSet<String>();
        List<String> contents = knowledgeChunks == null ? null
                : knowledgeChunks.findContentsByTenantId(tenant.getId());
        if (contents != null) {
            for (String content : contents) {
                if (content == null) {
                    continue;
                }
                for (String raw : content.split("\\n")) {
                    String line = raw.trim();
                    if (line.length() >= 6 && line.length() <= 180 && RM_LINE.matcher(line).find()) {
                        lines.add(line);
                        if (lines.size() >= 20) {
                            return new ArrayList<String>(lines);
                        }
                    }
                }
            }
        }
        return new ArrayList<String>(lines);
    }

    // ---------- portal view ----------

    @Transactional(readOnly = true)
    public Map<String, Object> view(Tenant tenant, boolean canManage) {
        String type = typeOf(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("businessType", type);
        out.put("businessTypeSetBy", tenant.getBusinessTypeSetBy());
        out.put("businessTypeSetAt", instant(tenant.getBusinessTypeSetAt()));
        out.put("canManage", Boolean.valueOf(canManage));
        out.put("suggestion", suggestion(tenant));
        out.put("menuOptions", menuOptions(type));
        out.put("deliveryFeeRm", Double.valueOf(deliveryFeeSen(tenant) / 100.0d));
        out.put("recoveryHours", Integer.valueOf(recoveryHours(tenant)));
        out.put("depositPercent", Integer.valueOf(depositPercent(tenant)));

        List<Map<String, Object>> serviceRows = new ArrayList<Map<String, Object>>();
        for (BookingServiceItem service : serviceItems.findByTenantIdOrderByNameAsc(tenant.getId())) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", service.getId());
            row.put("name", service.getName());
            row.put("durationMinutes", Integer.valueOf(service.getDurationMinutes()));
            row.put("bufferMinutes", Integer.valueOf(service.getBufferMinutes()));
            row.put("priceRm", service.getPriceSen() == null ? null
                    : Double.valueOf(service.getPriceSen().longValue() / 100.0d));
            row.put("active", Boolean.valueOf(service.isActive()));
            row.put("source", "booking_calendar");
            serviceRows.add(row);
        }
        out.put("services", serviceRows);

        List<Map<String, Object>> productRows = new ArrayList<Map<String, Object>>();
        for (CatalogProduct product : products.findByTenantIdOrderByNameAsc(tenant.getId())) {
            productRows.add(productView(product));
        }
        out.put("products", productRows);
        out.put("knowledgePriceLines", knowledgePriceLines(tenant));
        out.put("paymentMethods", paymentMethodState(tenant));

        List<Map<String, Object>> cartRows = new ArrayList<Map<String, Object>>();
        List<CustomerCart> all = carts.findByTenantIdOrderByUpdatedAtDesc(tenant.getId());
        for (CustomerCart cart : all) {
            if (cartRows.size() >= 50) {
                break;
            }
            cartRows.add(cartView(tenant, cart));
        }
        out.put("carts", cartRows);
        return out;
    }

    /**
     * Honest payment-method state. FPX rides on the tenant's own Stripe
     * Checkout and only appears when that Stripe account enabled it;
     * DuitNow is not a Stripe Checkout method and is never offered here.
     */
    Map<String, Object> paymentMethodState(Tenant tenant) {
        boolean stripeConfigured = notBlank(tenant.getStripePaymentsSecretEnc())
                && notBlank(tenant.getStripePaymentsWebhookSecretEnc());
        List<String> methods = new ArrayList<String>();
        String raw = tenant.getPaymentsMethods();
        if (raw == null || raw.trim().isEmpty()) {
            methods.addAll(Arrays.asList("card", "fpx", "grabpay"));
        } else {
            for (String part : raw.split(",")) {
                String method = part.trim().toLowerCase(Locale.ROOT);
                if (!method.isEmpty() && CustomerPaymentService.KNOWN_METHODS.contains(method)
                        && !methods.contains(method)) {
                    methods.add(method);
                }
            }
            if (methods.isEmpty()) {
                methods.add("card");
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("stripeConfigured", Boolean.valueOf(stripeConfigured));
        out.put("methods", methods);
        out.put("fpxOfferedOnLink", Boolean.valueOf(methods.contains("fpx")));
        out.put("fpxNoteCode", stripeConfigured ? "fpxIfEnabledInStripe" : "stripeNotSetUp");
        out.put("duitNowSupported", Boolean.FALSE);
        out.put("duitNowNoteCode", "duitNowNotOnStripeCheckout");
        return out;
    }

    static int depositPercent(Tenant tenant) {
        Integer pct = tenant.getPaymentsDepositPercent();
        return pct == null || pct.intValue() < 1 || pct.intValue() > 100 ? 30 : pct.intValue();
    }

    static long deliveryFeeSen(Tenant tenant) {
        Long fee = tenant.getCatalogDeliveryFeeSen();
        return fee == null || fee.longValue() < 0 ? 0L : fee.longValue();
    }

    static int recoveryHours(Tenant tenant) {
        Integer hours = tenant.getCatalogCartRecoveryHours();
        return hours == null || hours.intValue() < 1 || hours.intValue() > 72
                ? DEFAULT_RECOVERY_HOURS : hours.intValue();
    }

    // ---------- products (owner/admin) ----------

    @Transactional
    public Map<String, Object> saveProduct(Tenant tenant, Long productId, Map<String, Object> body) {
        Map<String, Object> safe = body == null ? new LinkedHashMap<String, Object>() : body;
        CatalogProduct product;
        if (productId == null) {
            product = new CatalogProduct();
            product.setTenantId(tenant.getId());
        } else {
            product = products.findByIdAndTenantId(productId, tenant.getId()).orElse(null);
            if (product == null) {
                throw new IllegalArgumentException("That product does not belong to this company.");
            }
        }
        String name = str(safe.get("name"));
        if (!notBlank(name)) {
            throw new IllegalArgumentException("Add a product name.");
        }
        product.setName(name.trim().length() > 160 ? name.trim().substring(0, 160) : name.trim());
        String sku = str(safe.get("sku"));
        sku = notBlank(sku) ? sku.trim() : null;
        if (sku != null) {
            CatalogProduct clash = products.findFirstByTenantIdAndSkuIgnoreCase(tenant.getId(), sku)
                    .orElse(null);
            if (clash != null && (product.getId() == null || !clash.getId().equals(product.getId()))) {
                throw new IllegalArgumentException(
                        "SKU " + sku + " is already used by " + clash.getName() + ". Use a different SKU.");
            }
        }
        product.setSku(sku);
        String description = str(safe.get("description"));
        product.setDescription(notBlank(description)
                ? (description.trim().length() > 500 ? description.trim().substring(0, 500)
                        : description.trim())
                : null);
        long priceSen = senFromRm(safe.get("priceRm"), true);
        product.setPriceSen(priceSen);
        if (safe.containsKey("stockQty")) {
            Object rawStock = safe.get("stockQty");
            if (rawStock == null || String.valueOf(rawStock).trim().isEmpty()) {
                product.setStockQty(null);
            } else {
                int stock = parseInt(rawStock, "Stock");
                if (stock < 0) {
                    throw new IllegalArgumentException("Stock cannot be negative.");
                }
                product.setStockQty(Integer.valueOf(stock));
            }
        }
        boolean delivery = safe.containsKey("deliveryAvailable")
                ? boolVal(safe.get("deliveryAvailable")) : product.isDeliveryAvailable();
        boolean pickup = safe.containsKey("pickupAvailable")
                ? boolVal(safe.get("pickupAvailable")) : product.isPickupAvailable();
        if (!delivery && !pickup) {
            throw new IllegalArgumentException("Choose delivery, pickup, or both for this product.");
        }
        product.setDeliveryAvailable(Boolean.valueOf(delivery));
        product.setPickupAvailable(Boolean.valueOf(pickup));
        if (safe.containsKey("active")) {
            product.setActive(boolVal(safe.get("active")));
        }
        product.setUpdatedAt(Instant.now());
        return productView(products.save(product));
    }

    Map<String, Object> productView(CatalogProduct product) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", product.getId());
        row.put("name", product.getName());
        row.put("sku", product.getSku());
        row.put("description", product.getDescription());
        row.put("priceRm", Double.valueOf(product.getPriceSen() / 100.0d));
        row.put("stockQty", product.getStockQty());
        row.put("deliveryAvailable", Boolean.valueOf(product.isDeliveryAvailable()));
        row.put("pickupAvailable", Boolean.valueOf(product.isPickupAvailable()));
        row.put("active", Boolean.valueOf(product.isActive()));
        return row;
    }

    private List<BookingServiceItem> activeServices(Tenant tenant) {
        List<BookingServiceItem> out = new ArrayList<BookingServiceItem>();
        for (BookingServiceItem service : serviceItems.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (service.isActive()) {
                out.add(service);
            }
        }
        return out;
    }

    private List<CatalogProduct> activeProducts(Tenant tenant) {
        List<CatalogProduct> out = new ArrayList<CatalogProduct>();
        for (CatalogProduct product : products.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (product.isActive()) {
                out.add(product);
            }
        }
        return out;
    }

    // ---------- customer chat (WhatsApp / Messenger) ----------

    /** Menu text for the tenant's type, plain EN/MS/ZH. */
    public String menuText(Tenant tenant, String locale) {
        String type = typeOf(tenant);
        StringBuilder out = new StringBuilder();
        out.append(pick(locale, "How can we help?", "Bagaimana kami boleh bantu?", "有什么可以帮您？"));
        for (String option : menuOptions(type)) {
            out.append("\n• ");
            if ("book".equals(option)) {
                out.append(pick(locale, "Book treatment — reply \"book\" with the service, date and time",
                        "Tempah rawatan — balas \"tempah\" dengan servis, tarikh dan masa",
                        "预约护理 — 回复「预约」并告诉我们服务、日期和时间"));
            } else if ("shop".equals(option)) {
                out.append(HYBRID.equals(type)
                        ? pick(locale, "Shop products — add-on after your booking, reply \"shop\"",
                                "Beli produk — tambahan selepas tempahan, balas \"shop\"",
                                "购买产品 — 预约后加购，回复「产品」")
                        : pick(locale, "Shop products — reply \"shop\"",
                                "Beli produk — balas \"shop\"",
                                "购买产品 — 回复「产品」"));
            } else {
                out.append(pick(locale, "Talk to team — reply \"talk to team\"",
                        "Cakap dengan pasukan — balas \"cakap dengan pasukan\"",
                        "联系团队 — 回复「人工」"));
            }
        }
        return out.toString();
    }

    /**
     * Deterministic catalog reply, or null when the message is not a
     * catalog/menu/cart command (normal bot flow continues). A SERVICE
     * business (or one that has not chosen yet) never gets a cart row.
     */
    @Transactional
    public String chatReply(Tenant tenant, Lead lead, String userId, String text, String locale) {
        if (tenant == null || text == null || userId == null) {
            return null;
        }
        String raw = text.trim();
        String lower = raw.toLowerCase(Locale.ROOT);
        String type = typeOf(tenant);

        if (isMenuAsk(lower)) {
            return menuText(tenant, locale);
        }
        if (isPriceListAsk(lower)) {
            return priceListText(tenant, locale);
        }
        boolean shopAsk = isShopAsk(lower);
        Matcher add = ADD_NUMBER.matcher(lower);
        Matcher remove = REMOVE_NUMBER.matcher(lower);
        boolean cartAsk = isCartAsk(lower);
        boolean clearAsk = lower.equals("clear cart") || lower.equals("kosongkan troli")
                || lower.equals("清空购物车");
        boolean checkoutAsk = isCheckoutAsk(lower);
        if (!shopAsk && !add.matches() && !remove.matches() && !cartAsk && !clearAsk && !checkoutAsk
                && !isAddByName(lower)) {
            return null;
        }
        if (!canShop(type)) {
            // Clinic/service main flow: no retail cart, booking stays first.
            return pick(locale,
                    "We take bookings here rather than product orders.\n",
                    "Kami menerima tempahan di sini, bukan pesanan produk.\n",
                    "我们这里接受预约，不接受产品订单。\n") + menuText(tenant, locale);
        }
        if (shopAsk) {
            return productListText(tenant, locale);
        }
        if (add.matches()) {
            int index = Integer.parseInt(add.group(1));
            int qty = add.group(2) != null ? Integer.parseInt(add.group(2))
                    : add.group(3) != null ? Integer.parseInt(add.group(3)) : 1;
            List<CatalogProduct> list = activeProducts(tenant);
            if (index < 1 || index > list.size()) {
                return pick(locale, "Please reply \"shop\" first, then add by number, for example: add 1 x2",
                        "Sila balas \"shop\" dahulu, kemudian tambah ikut nombor, contoh: add 1 x2",
                        "请先回复「产品」，再按编号加入，例如：加入 1 x2");
            }
            return addToCart(tenant, lead, userId, list.get(index - 1), qty, locale);
        }
        if (isAddByName(lower)) {
            String wanted = lower.replaceFirst("^(add|tambah|加入|加)\\s+", "").trim();
            for (CatalogProduct product : activeProducts(tenant)) {
                if (product.getName().toLowerCase(Locale.ROOT).contains(wanted)
                        || (notBlank(product.getSku())
                                && product.getSku().equalsIgnoreCase(wanted))) {
                    return addToCart(tenant, lead, userId, product, 1, locale);
                }
            }
            return pick(locale, "I could not find that product. Reply \"shop\" to see the list.",
                    "Saya tidak jumpa produk itu. Balas \"shop\" untuk lihat senarai.",
                    "找不到这个产品。回复「产品」查看列表。");
        }
        if (remove.matches()) {
            return removeFromCart(tenant, userId, Integer.parseInt(remove.group(1)), locale);
        }
        if (clearAsk) {
            CustomerCart cart = openCart(tenant, userId);
            if (cart == null) {
                return emptyCartText(locale);
            }
            cart.setStatus(CustomerCart.CANCELLED);
            cart.setUpdatedAt(Instant.now());
            carts.save(cart);
            return pick(locale, "Your cart is cleared.", "Troli anda telah dikosongkan.",
                    "购物车已清空。");
        }
        if (cartAsk) {
            CustomerCart pending = pendingCart(tenant, userId);
            if (pending != null) {
                return orderStatusText(tenant, pending, locale);
            }
            CustomerCart cart = openCart(tenant, userId);
            if (cart == null || cartItems.findByCartIdOrderByIdAsc(cart.getId()).isEmpty()) {
                return emptyCartText(locale);
            }
            return cartText(tenant, cart, locale, true);
        }
        // checkout
        return checkout(tenant, lead, userId, raw, lower, locale);
    }

    private String priceListText(Tenant tenant, String locale) {
        String type = typeOf(tenant);
        StringBuilder out = new StringBuilder();
        if (canBook(type)) {
            List<BookingServiceItem> services = activeServices(tenant);
            if (!services.isEmpty()) {
                out.append(pick(locale, "Services:", "Servis:", "服务："));
                for (BookingServiceItem service : services) {
                    out.append("\n• ").append(service.getName());
                    if (service.getDurationMinutes() > 0) {
                        out.append(" (").append(service.getDurationMinutes()).append(" min)");
                    }
                    if (service.getPriceSen() != null) {
                        out.append(" — ").append(rm(service.getPriceSen().longValue()));
                    }
                }
            }
        }
        if (canShop(type)) {
            if (out.length() > 0) {
                out.append("\n\n");
            }
            out.append(productListText(tenant, locale));
        }
        if (out.length() == 0) {
            return menuText(tenant, locale);
        }
        return out.toString();
    }

    private String productListText(Tenant tenant, String locale) {
        List<CatalogProduct> list = activeProducts(tenant);
        if (list.isEmpty()) {
            return pick(locale,
                    "No products are listed yet. Our team can help — reply \"talk to team\".",
                    "Tiada produk disenaraikan lagi. Pasukan kami boleh bantu — balas \"cakap dengan pasukan\".",
                    "暂时还没有产品。回复「人工」，我们的团队可以帮您。");
        }
        StringBuilder out = new StringBuilder();
        out.append(HYBRID.equals(typeOf(tenant))
                ? pick(locale, "Products (add-on after your booking):",
                        "Produk (tambahan selepas tempahan):", "产品（预约后加购）：")
                : pick(locale, "Products:", "Produk:", "产品："));
        int index = 1;
        for (CatalogProduct product : list) {
            out.append("\n").append(index++).append(". ").append(product.getName())
                    .append(" — ").append(rm(product.getPriceSen()));
            if (product.getStockQty() != null) {
                out.append(product.getStockQty().intValue() <= 0
                        ? pick(locale, " (out of stock)", " (stok habis)", "（缺货）")
                        : pick(locale, " (stock ", " (stok ", "（库存 ")
                                + product.getStockQty() + ")");
            }
            out.append(" · ").append(fulfilmentLabel(product, locale));
        }
        out.append("\n").append(pick(locale,
                "Reply \"add 1\" or \"add 1 x2\" to put items in your cart, then \"cart\" to check out.",
                "Balas \"add 1\" atau \"add 1 x2\" untuk masukkan ke troli, kemudian \"cart\" untuk semak.",
                "回复「加入 1」或「加入 1 x2」加入购物车，再回复「购物车」查看。"));
        return out.toString();
    }

    private String fulfilmentLabel(CatalogProduct product, String locale) {
        if (product.isDeliveryAvailable() && product.isPickupAvailable()) {
            return pick(locale, "delivery/pickup", "penghantaran/ambil sendiri", "配送/自取");
        }
        return product.isDeliveryAvailable()
                ? pick(locale, "delivery only", "penghantaran sahaja", "仅配送")
                : pick(locale, "pickup only", "ambil sendiri sahaja", "仅自取");
    }

    private CustomerCart openCart(Tenant tenant, String userId) {
        CustomerCart cart = carts.findFirstByTenantIdAndWaUserAndStatusOrderByUpdatedAtDesc(
                tenant.getId(), userId, CustomerCart.OPEN).orElse(null);
        if (cart == null) {
            cart = carts.findFirstByTenantIdAndWaUserAndStatusOrderByUpdatedAtDesc(
                    tenant.getId(), userId, CustomerCart.ABANDONED).orElse(null);
        }
        return cart;
    }

    private CustomerCart pendingCart(Tenant tenant, String userId) {
        CustomerCart cart = carts.findFirstByTenantIdAndWaUserAndStatusOrderByUpdatedAtDesc(
                tenant.getId(), userId, CustomerCart.PENDING_OWNER_CONFIRM).orElse(null);
        if (cart == null) {
            cart = carts.findFirstByTenantIdAndWaUserAndStatusOrderByUpdatedAtDesc(
                    tenant.getId(), userId, CustomerCart.PAYMENT_LINK_SENT).orElse(null);
        }
        return cart;
    }

    private String addToCart(Tenant tenant, Lead lead, String userId, CatalogProduct product,
                             int qty, String locale) {
        if (qty < 1 || qty > MAX_QTY) {
            return pick(locale, "Quantity must be between 1 and " + MAX_QTY + ".",
                    "Kuantiti mesti antara 1 dan " + MAX_QTY + ".",
                    "数量必须在 1 到 " + MAX_QTY + " 之间。");
        }
        CustomerCart cart = openCart(tenant, userId);
        List<CustomerCartItem> items = cart == null
                ? new ArrayList<CustomerCartItem>()
                : cartItems.findByCartIdOrderByIdAsc(cart.getId());
        int already = 0;
        CustomerCartItem existing = null;
        for (CustomerCartItem item : items) {
            if (item.getProductId().equals(product.getId())) {
                existing = item;
                already = item.getQuantity();
            }
        }
        if (!product.canCover(already + qty)) {
            return pick(locale,
                    "Sorry, only " + product.getStockQty() + " left for " + product.getName() + ".",
                    "Maaf, hanya " + product.getStockQty() + " lagi untuk " + product.getName() + ".",
                    "抱歉，" + product.getName() + " 只剩 " + product.getStockQty() + " 件。");
        }
        if (cart == null) {
            cart = new CustomerCart();
            cart.setTenantId(tenant.getId());
            cart.setWaUser(userId);
            if (lead != null) {
                cart.setLeadId(lead.getId());
                cart.setCustomerName(lead.getName());
            }
            cart = carts.save(cart);
        } else if (CustomerCart.ABANDONED.equals(cart.getStatus())) {
            // Customer came back: revive the same cart, never a duplicate.
            cart.setStatus(CustomerCart.OPEN);
            cart.setRecoveryHookAt(null);
        }
        if (existing == null) {
            existing = new CustomerCartItem();
            existing.setTenantId(tenant.getId());
            existing.setCartId(cart.getId());
            existing.setProductId(product.getId());
            existing.setQuantity(qty);
        } else {
            existing.setQuantity(already + qty);
        }
        existing.setNameSnapshot(product.getName());
        existing.setSkuSnapshot(product.getSku());
        existing.setPriceSenSnapshot(product.getPriceSen());
        cartItems.save(existing);
        cart.setUpdatedAt(Instant.now());
        carts.save(cart);
        return pick(locale, "Added " + product.getName() + " x" + qty + ".\n",
                "Ditambah " + product.getName() + " x" + qty + ".\n",
                "已加入 " + product.getName() + " x" + qty + "。\n")
                + cartText(tenant, cart, locale, true);
    }

    private String removeFromCart(Tenant tenant, String userId, int index, String locale) {
        CustomerCart cart = openCart(tenant, userId);
        if (cart == null) {
            return emptyCartText(locale);
        }
        List<CustomerCartItem> items = cartItems.findByCartIdOrderByIdAsc(cart.getId());
        if (index < 1 || index > items.size()) {
            return pick(locale, "Reply \"cart\" to see item numbers, then \"remove 1\".",
                    "Balas \"cart\" untuk lihat nombor item, kemudian \"remove 1\".",
                    "回复「购物车」查看编号，再回复「删除 1」。");
        }
        CustomerCartItem item = items.get(index - 1);
        cartItems.delete(item);
        cart.setUpdatedAt(Instant.now());
        carts.save(cart);
        if (cartItems.findByCartIdOrderByIdAsc(cart.getId()).isEmpty()) {
            return pick(locale, "Removed " + item.getNameSnapshot() + ". Your cart is empty.",
                    "Dibuang " + item.getNameSnapshot() + ". Troli anda kosong.",
                    "已删除 " + item.getNameSnapshot() + "。购物车是空的。");
        }
        return cartText(tenant, cart, locale, true);
    }

    private long subtotalSen(CustomerCart cart) {
        long total = 0L;
        for (CustomerCartItem item : cartItems.findByCartIdOrderByIdAsc(cart.getId())) {
            total += item.lineTotalSen();
        }
        return total;
    }

    private String cartText(Tenant tenant, CustomerCart cart, String locale, boolean withHelp) {
        StringBuilder out = new StringBuilder();
        out.append(pick(locale, "Your cart:", "Troli anda:", "您的购物车："));
        int index = 1;
        for (CustomerCartItem item : cartItems.findByCartIdOrderByIdAsc(cart.getId())) {
            out.append("\n").append(index++).append(". ").append(item.getNameSnapshot())
                    .append(" x").append(item.getQuantity())
                    .append(" — ").append(rm(item.lineTotalSen()));
        }
        out.append("\n").append(pick(locale, "Subtotal: ", "Subjumlah: ", "小计："))
                .append(rm(subtotalSen(cart)));
        if (deliveryFeeSen(tenant) > 0) {
            out.append("\n").append(pick(locale,
                    "Delivery fee " + rm(deliveryFeeSen(tenant)) + " applies for delivery; pickup is free.",
                    "Caj penghantaran " + rm(deliveryFeeSen(tenant)) + " untuk penghantaran; ambil sendiri percuma.",
                    "配送费 " + rm(deliveryFeeSen(tenant)) + "；自取免费。"));
        }
        if (withHelp) {
            out.append("\n").append(pick(locale,
                    "Reply \"checkout pickup\" or \"checkout delivery <your address>\". "
                            + "Our team confirms first, then sends the payment link.",
                    "Balas \"checkout pickup\" atau \"checkout delivery <alamat anda>\". "
                            + "Pasukan kami sahkan dahulu, kemudian hantar pautan pembayaran.",
                    "回复「结账 自取」或「结账 配送 <您的地址>」。我们的团队先确认，再发送付款链接。"));
        }
        return out.toString();
    }

    private String emptyCartText(String locale) {
        return pick(locale, "Your cart is empty. Reply \"shop\" to see products.",
                "Troli anda kosong. Balas \"shop\" untuk lihat produk.",
                "购物车是空的。回复「产品」查看产品。");
    }

    private String checkout(Tenant tenant, Lead lead, String userId, String raw, String lower,
                            String locale) {
        CustomerCart pending = pendingCart(tenant, userId);
        if (pending != null) {
            // Duplicate checkout never creates a second order.
            return orderStatusText(tenant, pending, locale);
        }
        CustomerCart cart = openCart(tenant, userId);
        if (cart == null || cartItems.findByCartIdOrderByIdAsc(cart.getId()).isEmpty()) {
            return emptyCartText(locale);
        }
        boolean delivery = containsAny(lower, "delivery", "hantar", "penghantaran", "配送", "送货");
        boolean pickup = containsAny(lower, "pickup", "pick up", "ambil sendiri", "自取", "取货");
        if (delivery == pickup) {
            return pick(locale,
                    "Choose one: \"checkout pickup\" or \"checkout delivery <your address>\".",
                    "Pilih satu: \"checkout pickup\" atau \"checkout delivery <alamat anda>\".",
                    "请选择：「结账 自取」或「结账 配送 <您的地址>」。");
        }
        String address = null;
        if (delivery) {
            address = deliveryAddress(raw, lower);
            if (address == null || address.length() < 8) {
                return pick(locale,
                        "Please add your delivery address, for example: checkout delivery 12 Jalan ABC, Kuala Lumpur",
                        "Sila tambah alamat penghantaran, contoh: checkout delivery 12 Jalan ABC, Kuala Lumpur",
                        "请加上配送地址，例如：结账 配送 12 Jalan ABC, Kuala Lumpur");
            }
        }
        List<CustomerCartItem> items = cartItems.findByCartIdOrderByIdAsc(cart.getId());
        for (CustomerCartItem item : items) {
            CatalogProduct product = products.findByIdAndTenantId(item.getProductId(), tenant.getId())
                    .orElse(null);
            if (product == null || !product.isActive()) {
                return pick(locale,
                        item.getNameSnapshot() + " is no longer available. Reply \"cart\" and remove it, or talk to our team.",
                        item.getNameSnapshot() + " tidak lagi tersedia. Balas \"cart\" dan buang item itu, atau cakap dengan pasukan kami.",
                        item.getNameSnapshot() + " 已下架。请回复「购物车」删除它，或联系我们的团队。");
            }
            if (delivery && !product.isDeliveryAvailable()) {
                return pick(locale, product.getName() + " is pickup only.",
                        product.getName() + " hanya untuk ambil sendiri.",
                        product.getName() + " 仅支持自取。");
            }
            if (pickup && !product.isPickupAvailable()) {
                return pick(locale, product.getName() + " is delivery only.",
                        product.getName() + " hanya untuk penghantaran.",
                        product.getName() + " 仅支持配送。");
            }
            if (!product.canCover(item.getQuantity())) {
                return pick(locale,
                        "Sorry, only " + product.getStockQty() + " left for " + product.getName() + ".",
                        "Maaf, hanya " + product.getStockQty() + " lagi untuk " + product.getName() + ".",
                        "抱歉，" + product.getName() + " 只剩 " + product.getStockQty() + " 件。");
            }
        }
        if (HYBRID.equals(typeOf(tenant))) {
            // Hybrid: booking first, products are the add-on.
            BookingRequest booking = latestUsableBooking(tenant, userId);
            if (booking == null) {
                return pick(locale,
                        "Please book your treatment first, then we add the products to your booking. "
                                + "Reply \"book\" with the service, date and time — your cart is kept.",
                        "Sila tempah rawatan dahulu, kemudian kami tambah produk pada tempahan anda. "
                                + "Balas \"tempah\" dengan servis, tarikh dan masa — troli anda disimpan.",
                        "请先预约护理，我们再把产品加到您的预约上。回复「预约」并告诉我们服务、日期和时间——购物车会保留。");
            }
            cart.setBookingId(booking.getId());
        }
        long subtotal = subtotalSen(cart);
        long fee = delivery ? deliveryFeeSen(tenant) : 0L;
        cart.setFulfilment(delivery ? CustomerCart.DELIVERY : CustomerCart.PICKUP);
        cart.setDeliveryAddress(address);
        cart.setSubtotalSen(Long.valueOf(subtotal));
        cart.setDeliveryFeeSen(Long.valueOf(fee));
        cart.setTotalSen(Long.valueOf(subtotal + fee));
        cart.setStatus(CustomerCart.PENDING_OWNER_CONFIRM);
        cart.setCheckedOutAt(Instant.now());
        cart.setUpdatedAt(Instant.now());
        if (lead != null && cart.getLeadId() == null) {
            cart.setLeadId(lead.getId());
            cart.setCustomerName(lead.getName());
        }
        carts.save(cart);
        return pick(locale,
                "Order received: " + rm(subtotal + fee) + " (" + (delivery ? "delivery" : "pickup")
                        + "). Our team confirms stock first, then sends your payment link here. "
                        + "Nothing is paid yet.",
                "Pesanan diterima: " + rm(subtotal + fee) + " (" + (delivery ? "penghantaran" : "ambil sendiri")
                        + "). Pasukan kami sahkan stok dahulu, kemudian hantar pautan pembayaran di sini. "
                        + "Belum ada bayaran dibuat.",
                "已收到订单：" + rm(subtotal + fee) + "（" + (delivery ? "配送" : "自取")
                        + "）。我们的团队先确认库存，再在这里发送付款链接。尚未付款。");
    }

    private BookingRequest latestUsableBooking(Tenant tenant, String userId) {
        BookingRequest booking = bookings
                .findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(tenant.getId(), userId)
                .orElse(null);
        if (booking == null) {
            return null;
        }
        String status = booking.getStatus() == null ? "" : booking.getStatus();
        if (BookingRequest.REJECTED.equals(status) || BookingRequest.CANCELLED.equals(status)
                || BookingRequest.EXPIRED.equals(status) || BookingRequest.SUPERSEDED.equals(status)
                || BookingRequest.NO_SHOW.equals(status)) {
            return null;
        }
        return booking;
    }

    private String orderStatusText(Tenant tenant, CustomerCart cart, String locale) {
        long total = cart.getTotalSen() == null ? subtotalSen(cart) : cart.getTotalSen().longValue();
        if (CustomerCart.PAYMENT_LINK_SENT.equals(cart.getStatus())) {
            CustomerPayment payment = cart.getPaymentId() == null ? null
                    : payments.findByIdAndTenantId(cart.getPaymentId(), tenant.getId()).orElse(null);
            if (payment != null && CustomerPayment.PAID.equals(payment.getStatus())) {
                return pick(locale, "Your order " + rm(total) + " is paid. Thank you!",
                        "Pesanan anda " + rm(total) + " telah dibayar. Terima kasih!",
                        "您的订单 " + rm(total) + " 已付款。谢谢！");
            }
            return pick(locale,
                    "Your order " + rm(total) + " is confirmed. Reply \"pay\" and we will send the payment link.",
                    "Pesanan anda " + rm(total) + " telah disahkan. Balas \"bayar\" dan kami hantar pautan pembayaran.",
                    "您的订单 " + rm(total) + " 已确认。回复「付款」，我们会发送付款链接。");
        }
        return pick(locale,
                "Your order " + rm(total) + " is with our team for confirmation. "
                        + "We will send the payment link here once confirmed — nothing is paid yet.",
                "Pesanan anda " + rm(total) + " sedang disemak pasukan kami. "
                        + "Kami akan hantar pautan pembayaran di sini sebaik disahkan — belum ada bayaran dibuat.",
                "您的订单 " + rm(total) + " 正在由团队确认。确认后会在这里发送付款链接——尚未付款。");
    }

    private static String deliveryAddress(String raw, String lower) {
        String[] markers = {"delivery", "penghantaran", "hantar ke", "hantar", "配送", "送货"};
        for (String marker : markers) {
            int at = lower.indexOf(marker);
            if (at >= 0) {
                String rest = raw.substring(at + marker.length()).trim();
                rest = rest.replaceFirst("^[:：,-]\\s*", "").trim();
                return rest.isEmpty() ? null : rest;
            }
        }
        return null;
    }

    static boolean isMenuAsk(String lower) {
        return lower.equals("menu") || lower.equals("main menu") || lower.equals("options")
                || lower.equals("senarai") || lower.equals("菜单") || lower.equals("选项")
                || lower.contains("what can i do") || lower.contains("apa boleh buat");
    }

    static boolean isPriceListAsk(String lower) {
        return containsAny(lower, "price list", "senarai harga", "价格表", "价目表", "service menu",
                "senarai servis", "服务菜单");
    }

    static boolean isShopAsk(String lower) {
        return lower.equals("shop") || lower.equals("products") || lower.equals("product")
                || lower.equals("catalog") || lower.equals("catalogue") || lower.equals("produk")
                || lower.equals("beli") || lower.equals("产品") || lower.equals("购物")
                || lower.contains("shop products") || lower.contains("beli produk")
                || lower.contains("购买产品") || lower.contains("see products")
                || lower.contains("lihat produk");
    }

    static boolean isCartAsk(String lower) {
        return lower.equals("cart") || lower.equals("my cart") || lower.equals("troli")
                || lower.equals("bakul") || lower.equals("购物车") || lower.contains("view cart")
                || lower.contains("lihat troli");
    }

    static boolean isCheckoutAsk(String lower) {
        return lower.startsWith("checkout") || lower.startsWith("check out")
                || lower.startsWith("结账") || lower.startsWith("结算")
                || lower.startsWith("bayar troli");
    }

    static boolean isAddByName(String lower) {
        return (lower.startsWith("add ") || lower.startsWith("tambah ")
                || lower.startsWith("加入 ") || lower.startsWith("加 "))
                && !ADD_NUMBER.matcher(lower).matches();
    }

    // ---------- owner confirm / cancel / recovery ----------

    /**
     * Owner/admin confirm: creates the existing Stripe payment link for the
     * exact snapshot total (or a deposit percent of it). Duplicate confirm
     * returns the same order without a second link. If Stripe is not set
     * up, the error surfaces and the order stays pending — no fake success,
     * no stock deducted.
     */
    @Transactional
    public Map<String, Object> confirmCart(Tenant tenant, String actor, Long cartId,
                                           Map<String, Object> body) {
        CustomerCart cart = carts.findByIdAndTenantId(cartId, tenant.getId()).orElse(null);
        if (cart == null) {
            throw new IllegalArgumentException("That order does not belong to this company.");
        }
        if (CustomerCart.PAYMENT_LINK_SENT.equals(cart.getStatus())) {
            return cartView(tenant, cart);
        }
        if (!CustomerCart.PENDING_OWNER_CONFIRM.equals(cart.getStatus())) {
            throw new IllegalArgumentException(
                    "Only an order waiting for owner confirmation can be confirmed. This one is "
                            + cart.getStatus() + ".");
        }
        if (customerPaymentService == null) {
            throw new IllegalStateException("Payments are not available on this server yet.");
        }
        List<CustomerCartItem> items = cartItems.findByCartIdOrderByIdAsc(cart.getId());
        if (items.isEmpty() || cart.getTotalSen() == null || cart.getTotalSen().longValue() < 100L) {
            throw new IllegalArgumentException(
                    "This order total is below the RM1.00 Stripe minimum, so no payment link can be created.");
        }
        for (CustomerCartItem item : items) {
            CatalogProduct product = products.findByIdAndTenantId(item.getProductId(), tenant.getId())
                    .orElse(null);
            if (product == null || !product.canCover(item.getQuantity())) {
                throw new IllegalArgumentException("Not enough stock for " + item.getNameSnapshot()
                        + ". Restock or cancel this order — no payment link was created.");
            }
        }
        boolean deposit = body != null && CustomerPayment.DEPOSIT.equalsIgnoreCase(str(body.get("kind")));
        long totalSen = cart.getTotalSen().longValue();
        long amountSen = deposit
                ? Math.max(100L, Math.round(totalSen * depositPercent(tenant) / 100.0d))
                : totalSen;
        Map<String, Object> paymentBody = new LinkedHashMap<String, Object>();
        paymentBody.put("amountRm", Double.valueOf(amountSen / 100.0d));
        paymentBody.put("kind", deposit ? CustomerPayment.DEPOSIT : CustomerPayment.FULL);
        if (deposit) {
            paymentBody.put("totalRm", Double.valueOf(totalSen / 100.0d));
        }
        paymentBody.put("title", "Product order #" + cart.getId() + " - " + itemsSummary(items));
        paymentBody.put("waUser", cart.getWaUser());
        paymentBody.put("customerName", cart.getCustomerName());
        if (cart.getLeadId() != null) {
            paymentBody.put("leadId", cart.getLeadId());
        }
        if (cart.getBookingId() != null && !deposit) {
            // Hybrid add-on attached to the booking. A deposit-kind link is
            // kept booking-free because booking deposits require a confirmed
            // slot; the order deposit must not bypass that rule.
            paymentBody.put("bookingId", cart.getBookingId());
        }
        Map<String, Object> payment = customerPaymentService.create(tenant, actor, paymentBody);
        Object paymentId = payment.get("id");
        cart.setPaymentId(paymentId instanceof Number
                ? Long.valueOf(((Number) paymentId).longValue()) : null);
        for (CustomerCartItem item : items) {
            CatalogProduct product = products.findByIdAndTenantId(item.getProductId(), tenant.getId())
                    .orElse(null);
            if (product != null && product.getStockQty() != null) {
                product.setStockQty(Integer.valueOf(
                        Math.max(0, product.getStockQty().intValue() - item.getQuantity())));
                product.setUpdatedAt(Instant.now());
                products.save(product);
            }
        }
        cart.setStatus(CustomerCart.PAYMENT_LINK_SENT);
        cart.setOwnerConfirmedBy(actor);
        cart.setOwnerConfirmedAt(Instant.now());
        cart.setUpdatedAt(Instant.now());
        carts.save(cart);
        Map<String, Object> out = cartView(tenant, cart);
        out.put("payment", payment);
        return out;
    }

    @Transactional
    public Map<String, Object> cancelCart(Tenant tenant, Long cartId) {
        CustomerCart cart = carts.findByIdAndTenantId(cartId, tenant.getId()).orElse(null);
        if (cart == null) {
            throw new IllegalArgumentException("That order does not belong to this company.");
        }
        if (CustomerCart.PAYMENT_LINK_SENT.equals(cart.getStatus())) {
            throw new IllegalArgumentException(
                    "A payment link was already created for this order. Cancel or refund it in Payments first.");
        }
        cart.setStatus(CustomerCart.CANCELLED);
        cart.setUpdatedAt(Instant.now());
        carts.save(cart);
        return cartView(tenant, cart);
    }

    /**
     * Abandoned-cart recovery hook: idle open carts are marked ABANDONED
     * and surfaced in Catalog with a ready message draft. Nothing is
     * auto-sent — outside WhatsApp's 24-hour window a template is required,
     * so the owner sends it through the existing campaign/template flow.
     */
    @Scheduled(fixedDelay = 1800000L, initialDelay = 300000L)
    public void markAbandonedScheduled() {
        try {
            markAbandoned(Instant.now());
        } catch (RuntimeException ex) {
            log.warn("abandoned cart sweep failed: {}", ex.getMessage());
        }
    }

    @Transactional
    public int markAbandoned(Instant now) {
        int marked = 0;
        List<CustomerCart> stale = carts.findByStatusAndUpdatedAtBefore(
                CustomerCart.OPEN, now.minus(1, ChronoUnit.HOURS));
        for (CustomerCart cart : stale) {
            Tenant tenant = tenants.findById(cart.getTenantId()).orElse(null);
            int hours = tenant == null ? DEFAULT_RECOVERY_HOURS : recoveryHours(tenant);
            if (cart.getUpdatedAt() != null
                    && cart.getUpdatedAt().isBefore(now.minus(hours, ChronoUnit.HOURS))
                    && !cartItems.findByCartIdOrderByIdAsc(cart.getId()).isEmpty()) {
                cart.setStatus(CustomerCart.ABANDONED);
                cart.setRecoveryHookAt(now);
                cart.setUpdatedAt(now);
                carts.save(cart);
                marked++;
            }
        }
        return marked;
    }

    Map<String, Object> cartView(Tenant tenant, CustomerCart cart) {
        List<CustomerCartItem> items = cartItems.findByCartIdOrderByIdAsc(cart.getId());
        List<Map<String, Object>> itemRows = new ArrayList<Map<String, Object>>();
        for (CustomerCartItem item : items) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", item.getId());
            row.put("productId", item.getProductId());
            row.put("name", item.getNameSnapshot());
            row.put("sku", item.getSkuSnapshot());
            row.put("quantity", Integer.valueOf(item.getQuantity()));
            row.put("priceRm", Double.valueOf(item.getPriceSenSnapshot() / 100.0d));
            row.put("lineTotalRm", Double.valueOf(item.lineTotalSen() / 100.0d));
            itemRows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", cart.getId());
        out.put("status", cart.getStatus());
        out.put("waUser", cart.getWaUser());
        out.put("customerName", cart.getCustomerName());
        out.put("bookingId", cart.getBookingId());
        out.put("fulfilment", cart.getFulfilment());
        out.put("deliveryAddress", cart.getDeliveryAddress());
        out.put("items", itemRows);
        out.put("subtotalRm", Double.valueOf(
                (cart.getSubtotalSen() == null ? subtotalSen(cart) : cart.getSubtotalSen().longValue())
                        / 100.0d));
        out.put("deliveryFeeRm", Double.valueOf(
                (cart.getDeliveryFeeSen() == null ? 0L : cart.getDeliveryFeeSen().longValue()) / 100.0d));
        out.put("totalRm", cart.getTotalSen() == null ? null
                : Double.valueOf(cart.getTotalSen().longValue() / 100.0d));
        out.put("paymentId", cart.getPaymentId());
        out.put("ownerConfirmedBy", cart.getOwnerConfirmedBy());
        out.put("ownerConfirmedAt", instant(cart.getOwnerConfirmedAt()));
        out.put("recoveryHookAt", instant(cart.getRecoveryHookAt()));
        out.put("checkedOutAt", instant(cart.getCheckedOutAt()));
        out.put("createdAt", instant(cart.getCreatedAt()));
        out.put("updatedAt", instant(cart.getUpdatedAt()));
        if (cart.getPaymentId() != null) {
            CustomerPayment payment = payments.findByIdAndTenantId(cart.getPaymentId(), tenant.getId())
                    .orElse(null);
            if (payment != null) {
                out.put("paymentStatus", payment.getStatus());
                out.put("checkoutUrl", payment.getCheckoutUrl());
                out.put("paymentMethodType", payment.getPaymentMethodType());
                out.put("methodsOffered", payment.getMethodsOffered());
                out.put("methodFallbackNote", payment.getMethodFallbackNote());
            }
        }
        if (CustomerCart.ABANDONED.equals(cart.getStatus())) {
            out.put("recoveryMessage", recoveryMessage(tenant, cart, items));
            out.put("recoveryNoteCode", "sendViaTemplateOutside24h");
        }
        return out;
    }

    private String recoveryMessage(Tenant tenant, CustomerCart cart, List<CustomerCartItem> items) {
        String locale = tenant.getLocale();
        String name = notBlank(cart.getCustomerName()) ? cart.getCustomerName().trim() : "";
        String summary = itemsSummary(items);
        String total = rm(subtotalSen(cart));
        return pick(locale,
                "Hi" + (name.isEmpty() ? "" : " " + name) + ", your cart (" + summary + ", " + total
                        + ") is still saved. Reply \"cart\" to continue checkout.",
                "Hai" + (name.isEmpty() ? "" : " " + name) + ", troli anda (" + summary + ", " + total
                        + ") masih disimpan. Balas \"cart\" untuk teruskan pembayaran.",
                "您好" + (name.isEmpty() ? "" : " " + name) + "，您的购物车（" + summary + "，" + total
                        + "）还保留着。回复「购物车」继续结账。");
    }

    private static String itemsSummary(List<CustomerCartItem> items) {
        StringBuilder out = new StringBuilder();
        for (CustomerCartItem item : items) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(item.getNameSnapshot()).append(" x").append(item.getQuantity());
        }
        String summary = out.toString();
        return summary.length() > 160 ? summary.substring(0, 160) : summary;
    }

    // ---------- helpers ----------

    static String rm(long sen) {
        return "RM" + BigDecimal.valueOf(sen).movePointLeft(2)
                .setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static long senFromRm(Object raw, boolean allowZero) {
        if (raw == null || String.valueOf(raw).trim().isEmpty()) {
            throw new IllegalArgumentException("Add a price in RM.");
        }
        BigDecimal value;
        try {
            value = new BigDecimal(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Price must be a number in RM, for example 49.90.");
        }
        long sen = value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValue();
        if (sen < 0 || (!allowZero && sen == 0)) {
            throw new IllegalArgumentException("Price cannot be negative.");
        }
        return sen;
    }

    private static int parseInt(Object raw, String label) {
        try {
            return Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(label + " must be a whole number.");
        }
    }

    static boolean boolVal(Object raw) {
        return raw instanceof Boolean ? ((Boolean) raw).booleanValue()
                : "true".equalsIgnoreCase(str(raw));
    }

    static String str(Object raw) {
        return raw == null ? null : String.valueOf(raw);
    }

    static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    static boolean containsAny(String text, String... needles) {
        for (String needle : needles) {
            if (needle != null && !needle.isEmpty() && text.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    static String pick(String locale, String en, String ms, String zh) {
        String code = locale == null ? "" : locale.toLowerCase(Locale.ROOT);
        if (code.startsWith("ms") || code.startsWith("my") || code.startsWith("bm")) {
            return ms;
        }
        if (code.startsWith("zh") || code.startsWith("yue")) {
            return zh;
        }
        return en;
    }

    private static String instant(Instant value) {
        return value == null ? null : value.toString();
    }
}
