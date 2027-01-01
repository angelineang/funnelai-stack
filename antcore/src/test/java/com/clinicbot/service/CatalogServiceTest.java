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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** P1d catalog: business type, menu, cart, checkout, owner confirm, recovery. */
class CatalogServiceTest {

    private final List<CatalogProduct> productStore = new ArrayList<CatalogProduct>();
    private final List<CustomerCart> cartStore = new ArrayList<CustomerCart>();
    private final List<CustomerCartItem> itemStore = new ArrayList<CustomerCartItem>();
    private final List<BookingServiceItem> serviceStore = new ArrayList<BookingServiceItem>();
    private final AtomicLong ids = new AtomicLong(1L);

    private Tenant tenant;
    private CatalogService catalog;
    private CustomerPaymentService paymentService;
    private BookingRequest booking;
    private List<String> knowledge = new ArrayList<String>();

    @BeforeEach
    void setUp() {
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        tenant.setName("Demo");
        tenant.setLocale("en");

        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tenants.findById(7L)).thenReturn(Optional.of(tenant));

        BookingServiceItemRepository services = mock(BookingServiceItemRepository.class);
        when(services.findByTenantIdOrderByNameAsc(anyLong())).thenAnswer(inv -> {
            List<BookingServiceItem> out = new ArrayList<BookingServiceItem>();
            for (BookingServiceItem row : serviceStore) {
                if (row.getTenantId().equals(inv.getArgument(0))) out.add(row);
            }
            return out;
        });

        CatalogProductRepository products = mock(CatalogProductRepository.class);
        when(products.save(any(CatalogProduct.class))).thenAnswer(inv -> {
            CatalogProduct row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(ids.getAndIncrement());
                productStore.add(row);
            }
            return row;
        });
        when(products.findByTenantIdOrderByNameAsc(anyLong())).thenAnswer(inv -> {
            List<CatalogProduct> out = new ArrayList<CatalogProduct>();
            for (CatalogProduct row : productStore) {
                if (row.getTenantId().equals(inv.getArgument(0))) out.add(row);
            }
            out.sort(Comparator.comparing(CatalogProduct::getName));
            return out;
        });
        when(products.findByIdAndTenantId(anyLong(), anyLong())).thenAnswer(inv -> {
            for (CatalogProduct row : productStore) {
                if (row.getId().equals(inv.getArgument(0))
                        && row.getTenantId().equals(inv.getArgument(1))) {
                    return Optional.of(row);
                }
            }
            return Optional.empty();
        });
        when(products.findFirstByTenantIdAndSkuIgnoreCase(anyLong(), anyString())).thenAnswer(inv -> {
            for (CatalogProduct row : productStore) {
                if (row.getTenantId().equals(inv.getArgument(0)) && row.getSku() != null
                        && row.getSku().equalsIgnoreCase(String.valueOf((Object) inv.getArgument(1)))) {
                    return Optional.of(row);
                }
            }
            return Optional.empty();
        });

        CustomerCartRepository carts = mock(CustomerCartRepository.class);
        when(carts.save(any(CustomerCart.class))).thenAnswer(inv -> {
            CustomerCart row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(ids.getAndIncrement());
                cartStore.add(row);
            }
            return row;
        });
        when(carts.findByTenantIdOrderByUpdatedAtDesc(anyLong())).thenAnswer(inv -> {
            List<CustomerCart> out = new ArrayList<CustomerCart>();
            for (CustomerCart row : cartStore) {
                if (row.getTenantId().equals(inv.getArgument(0))) out.add(row);
            }
            return out;
        });
        when(carts.findByIdAndTenantId(anyLong(), anyLong())).thenAnswer(inv -> {
            for (CustomerCart row : cartStore) {
                if (row.getId().equals(inv.getArgument(0))
                        && row.getTenantId().equals(inv.getArgument(1))) {
                    return Optional.of(row);
                }
            }
            return Optional.empty();
        });
        when(carts.findFirstByTenantIdAndWaUserAndStatusOrderByUpdatedAtDesc(
                anyLong(), anyString(), anyString())).thenAnswer(inv -> {
            for (CustomerCart row : cartStore) {
                if (row.getTenantId().equals(inv.getArgument(0))
                        && String.valueOf((Object) inv.getArgument(1)).equals(row.getWaUser())
                        && String.valueOf((Object) inv.getArgument(2)).equals(row.getStatus())) {
                    return Optional.of(row);
                }
            }
            return Optional.empty();
        });
        when(carts.findByStatusAndUpdatedAtBefore(anyString(), any(Instant.class)))
                .thenAnswer(inv -> {
                    List<CustomerCart> out = new ArrayList<CustomerCart>();
                    for (CustomerCart row : cartStore) {
                        if (String.valueOf((Object) inv.getArgument(0)).equals(row.getStatus())
                                && row.getUpdatedAt() != null
                                && row.getUpdatedAt().isBefore((Instant) inv.getArgument(1))) {
                            out.add(row);
                        }
                    }
                    return out;
                });

        CustomerCartItemRepository items = mock(CustomerCartItemRepository.class);
        when(items.save(any(CustomerCartItem.class))).thenAnswer(inv -> {
            CustomerCartItem row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(ids.getAndIncrement());
                itemStore.add(row);
            }
            return row;
        });
        when(items.findByCartIdOrderByIdAsc(anyLong())).thenAnswer(inv -> {
            List<CustomerCartItem> out = new ArrayList<CustomerCartItem>();
            for (CustomerCartItem row : itemStore) {
                if (row.getCartId().equals(inv.getArgument(0))) out.add(row);
            }
            return out;
        });
        org.mockito.Mockito.doAnswer(inv -> {
            itemStore.remove(inv.getArgument(0));
            return null;
        }).when(items).delete(any(CustomerCartItem.class));

        BookingRequestRepository bookings = mock(BookingRequestRepository.class);
        when(bookings.findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(anyLong(), anyString()))
                .thenAnswer(inv -> Optional.ofNullable(booking));

        CustomerPaymentRepository payments = mock(CustomerPaymentRepository.class);
        when(payments.findByIdAndTenantId(anyLong(), anyLong())).thenReturn(Optional.empty());

        KnowledgeChunkRepository chunks = mock(KnowledgeChunkRepository.class);
        when(chunks.findContentsByTenantId(anyLong())).thenAnswer(inv -> knowledge);

        catalog = new CatalogService(tenants, services, products, carts, items, bookings,
                payments, chunks);
        paymentService = mock(CustomerPaymentService.class);
        catalog.setCustomerPaymentService(paymentService);
    }

    private BookingServiceItem addService(String name, int minutes, Long priceSen) {
        BookingServiceItem row = new BookingServiceItem();
        row.setId(ids.getAndIncrement());
        row.setTenantId(7L);
        row.setName(name);
        row.setDurationMinutes(minutes);
        row.setPriceSen(priceSen);
        row.setActive(true);
        serviceStore.add(row);
        return row;
    }

    private CatalogProduct addProduct(String name, long priceSen, Integer stock) {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("name", name);
        body.put("priceRm", Double.valueOf(priceSen / 100.0d));
        body.put("stockQty", stock);
        body.put("deliveryAvailable", Boolean.TRUE);
        body.put("pickupAvailable", Boolean.TRUE);
        catalog.saveProduct(tenant, null, body);
        return productStore.get(productStore.size() - 1);
    }

    private void setType(String type) {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("businessType", type);
        catalog.setBusinessType(tenant, "owner@example.com", body);
    }

    private Lead lead() {
        Lead lead = new Lead();
        lead.setId(3L);
        lead.setTenantId(7L);
        lead.setWaUser("60123456789");
        lead.setName("Aina");
        return lead;
    }

    @Test
    void oldRowUnsetKeepsBookingMenuAndNeverCreatesCart() {
        assertNull(CatalogService.typeOf(tenant));
        assertEquals(Arrays.asList("book", "team"), CatalogService.menuOptions(null));
        String reply = catalog.chatReply(tenant, lead(), "60123456789", "shop", "en");
        assertTrue(reply.contains("Book treatment"));
        assertTrue(cartStore.isEmpty());
        assertNull(catalog.chatReply(tenant, lead(), "60123456789", "what are your hours", "en"));
    }

    @Test
    void suggestionFromServicesProductsAndKnowledge() {
        assertNull(catalog.suggestion(tenant).get("suggestedType"));
        addService("Facial", 60, 19900L);
        Map<String, Object> service = catalog.suggestion(tenant);
        assertEquals("SERVICE", service.get("suggestedType"));
        assertEquals("high", service.get("confidence"));
        addProduct("Serum", 8990L, 10);
        assertEquals("HYBRID", catalog.suggestion(tenant).get("suggestedType"));
        serviceStore.clear();
        assertEquals("RETAIL", catalog.suggestion(tenant).get("suggestedType"));
        productStore.clear();
        knowledge = Arrays.asList("Delivery by courier, stock ready. Serum RM89.90");
        Map<String, Object> fromKnowledge = catalog.suggestion(tenant);
        assertEquals("RETAIL", fromKnowledge.get("suggestedType"));
        assertEquals("low", fromKnowledge.get("confidence"));
        // Suggestion never writes the tenant.
        assertNull(tenant.getBusinessType());
    }

    @Test
    void menuByTypeInThreeLanguages() {
        setType("SERVICE");
        assertTrue(catalog.menuText(tenant, "en").contains("Book treatment"));
        assertFalse(catalog.menuText(tenant, "en").contains("Shop products"));
        setType("RETAIL");
        assertTrue(catalog.menuText(tenant, "ms").contains("Beli produk"));
        assertFalse(catalog.menuText(tenant, "ms").contains("Tempah rawatan"));
        setType("HYBRID");
        String zh = catalog.menuText(tenant, "zh");
        assertTrue(zh.indexOf("预约护理") < zh.indexOf("购买产品"));
        assertTrue(zh.contains("联系团队"));
    }

    @Test
    void serviceBusinessRefusesRetailCart() {
        setType("SERVICE");
        addService("Facial", 60, 19900L);
        String reply = catalog.chatReply(tenant, lead(), "60123456789", "add 1 x2", "en");
        assertTrue(reply.contains("bookings"));
        assertTrue(cartStore.isEmpty());
        String prices = catalog.chatReply(tenant, lead(), "60123456789", "price list", "en");
        assertTrue(prices.contains("Facial"));
        assertTrue(prices.contains("RM199.00"));
    }

    @Test
    void retailCartMergesDuplicatesAndCheckoutDelivery() {
        setType("RETAIL");
        tenant.setCatalogDeliveryFeeSen(800L);
        addProduct("Serum", 8990L, 5);
        String user = "60123456789";
        assertTrue(catalog.chatReply(tenant, lead(), user, "shop", "en").contains("Serum"));
        catalog.chatReply(tenant, lead(), user, "add 1", "en");
        String merged = catalog.chatReply(tenant, lead(), user, "add 1 x1", "en");
        assertEquals(1, cartStore.size());
        assertEquals(1, itemStore.size());
        assertEquals(2, itemStore.get(0).getQuantity());
        assertTrue(merged.contains("RM179.80"));
        // Delivery needs an address; cart stays open.
        String noAddress = catalog.chatReply(tenant, lead(), user, "checkout delivery", "en");
        assertTrue(noAddress.contains("address"));
        assertEquals(CustomerCart.OPEN, cartStore.get(0).getStatus());
        String done = catalog.chatReply(tenant, lead(), user,
                "checkout delivery 12 Jalan ABC, Kuala Lumpur", "en");
        assertTrue(done.contains("Nothing is paid yet"));
        CustomerCart cart = cartStore.get(0);
        assertEquals(CustomerCart.PENDING_OWNER_CONFIRM, cart.getStatus());
        assertEquals(Long.valueOf(18780L), cart.getTotalSen());
        // Duplicate checkout: same order, no second cart.
        String again = catalog.chatReply(tenant, lead(), user, "checkout pickup", "en");
        assertTrue(again.contains("confirmation"));
        assertEquals(1, cartStore.size());
    }

    @Test
    void retailPickupStockLimitAndEmptyStates() {
        setType("RETAIL");
        String user = "60123456789";
        assertTrue(catalog.chatReply(tenant, lead(), user, "shop", "en")
                .contains("No products"));
        assertTrue(catalog.chatReply(tenant, lead(), user, "checkout pickup", "en")
                .contains("empty"));
        addProduct("Cream", 5000L, 1);
        String tooMany = catalog.chatReply(tenant, lead(), user, "add 1 x2", "en");
        assertTrue(tooMany.contains("only 1 left"));
        assertTrue(cartStore.isEmpty());
        catalog.chatReply(tenant, lead(), user, "add 1", "en");
        String done = catalog.chatReply(tenant, lead(), user, "checkout pickup", "en");
        assertTrue(done.contains("RM50.00"));
        assertEquals(Long.valueOf(0L), cartStore.get(0).getDeliveryFeeSen());
    }

    @Test
    void ownerConfirmCreatesOnePaymentLinkAndDeductsStock() {
        setType("RETAIL");
        CatalogProduct serum = addProduct("Serum", 8990L, 5);
        String user = "60123456789";
        catalog.chatReply(tenant, lead(), user, "add 1 x2", "en");
        catalog.chatReply(tenant, lead(), user, "checkout pickup", "en");
        CustomerCart cart = cartStore.get(0);

        Map<String, Object> payment = new HashMap<String, Object>();
        payment.put("id", 99L);
        payment.put("checkoutUrl", "https://checkout.stripe.com/example");
        when(paymentService.create(any(Tenant.class), anyString(), any(Map.class)))
                .thenReturn(payment);

        Map<String, Object> out = catalog.confirmCart(tenant, "owner@example.com",
                cart.getId(), Collections.<String, Object>emptyMap());
        assertEquals(CustomerCart.PAYMENT_LINK_SENT, cart.getStatus());
        assertEquals(Long.valueOf(99L), cart.getPaymentId());
        assertEquals(Integer.valueOf(3), serum.getStockQty());
        assertEquals("owner@example.com", cart.getOwnerConfirmedBy());
        assertNotNull(out.get("payment"));

        // Duplicate confirm is idempotent: no second link, no double stock cut.
        catalog.confirmCart(tenant, "owner@example.com", cart.getId(),
                Collections.<String, Object>emptyMap());
        verify(paymentService, times(1)).create(any(Tenant.class), anyString(), any(Map.class));
        assertEquals(Integer.valueOf(3), serum.getStockQty());
    }

    @Test
    void confirmFailureKeepsOrderPendingAndStock() {
        setType("RETAIL");
        CatalogProduct serum = addProduct("Serum", 8990L, 5);
        String user = "60123456789";
        catalog.chatReply(tenant, lead(), user, "add 1", "en");
        catalog.chatReply(tenant, lead(), user, "checkout pickup", "en");
        when(paymentService.create(any(Tenant.class), anyString(), any(Map.class)))
                .thenThrow(new IllegalStateException("Stripe is not set up for this company yet."));
        assertThrows(IllegalStateException.class, () -> catalog.confirmCart(
                tenant, "owner@example.com", cartStore.get(0).getId(),
                Collections.<String, Object>emptyMap()));
        assertEquals(CustomerCart.PENDING_OWNER_CONFIRM, cartStore.get(0).getStatus());
        assertEquals(Integer.valueOf(5), serum.getStockQty());
        assertNull(cartStore.get(0).getPaymentId());
    }

    @Test
    void depositConfirmUsesTenantPercentOfTotal() {
        setType("RETAIL");
        tenant.setPaymentsDepositPercent(30);
        addProduct("Serum", 10000L, 5);
        String user = "60123456789";
        catalog.chatReply(tenant, lead(), user, "add 1", "en");
        catalog.chatReply(tenant, lead(), user, "checkout pickup", "en");
        final Map<String, Object> captured = new HashMap<String, Object>();
        when(paymentService.create(any(Tenant.class), anyString(), any(Map.class)))
                .thenAnswer(inv -> {
                    captured.putAll((Map<String, Object>) inv.getArgument(2));
                    Map<String, Object> payment = new HashMap<String, Object>();
                    payment.put("id", 5L);
                    return payment;
                });
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("kind", CustomerPayment.DEPOSIT);
        catalog.confirmCart(tenant, "owner@example.com", cartStore.get(0).getId(), body);
        assertEquals(CustomerPayment.DEPOSIT, captured.get("kind"));
        assertEquals(Double.valueOf(30.0d), captured.get("amountRm"));
        assertEquals(Double.valueOf(100.0d), captured.get("totalRm"));
    }

    @Test
    void hybridRequiresBookingFirstThenAddon() {
        setType("HYBRID");
        addService("Facial", 60, 19900L);
        addProduct("Serum", 8990L, 5);
        String user = "60123456789";
        catalog.chatReply(tenant, lead(), user, "add 1", "en");
        String blocked = catalog.chatReply(tenant, lead(), user, "checkout pickup", "en");
        assertTrue(blocked.contains("book your treatment first"));
        assertEquals(CustomerCart.OPEN, cartStore.get(0).getStatus());

        booking = new BookingRequest();
        booking.setId(42L);
        booking.setTenantId(7L);
        booking.setWaUser(user);
        booking.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        String done = catalog.chatReply(tenant, lead(), user, "checkout pickup", "en");
        assertTrue(done.contains("Order received"));
        assertEquals(Long.valueOf(42L), cartStore.get(0).getBookingId());
    }

    @Test
    void typeSwitchingKeepsHistoryAndWarns() {
        setType("RETAIL");
        addProduct("Serum", 8990L, 5);
        catalog.chatReply(tenant, lead(), "60123456789", "add 1", "en");
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("businessType", "SERVICE");
        Map<String, Object> out = catalog.setBusinessType(tenant, "owner@example.com", body);
        assertEquals(1, cartStore.size());
        assertEquals(1, productStore.size());
        assertTrue(((List<?>) out.get("warnings")).contains("openCartsKept"));
        assertTrue(((List<?>) out.get("warnings")).contains("productsHiddenFromMenu"));
        assertThrows(IllegalArgumentException.class, () -> {
            Map<String, Object> bad = new HashMap<String, Object>();
            bad.put("businessType", "SHOP");
            catalog.setBusinessType(tenant, "owner@example.com", bad);
        });
    }

    @Test
    void abandonedHookMarksAndCustomerRevivesSameCart() {
        setType("RETAIL");
        addProduct("Serum", 8990L, 5);
        String user = "60123456789";
        catalog.chatReply(tenant, lead(), user, "add 1", "en");
        CustomerCart cart = cartStore.get(0);
        cart.setUpdatedAt(Instant.now().minus(5, ChronoUnit.HOURS));
        assertEquals(1, catalog.markAbandoned(Instant.now()));
        assertEquals(CustomerCart.ABANDONED, cart.getStatus());
        assertNotNull(cart.getRecoveryHookAt());
        Map<String, Object> view = catalog.view(tenant, true);
        Map<?, ?> row = (Map<?, ?>) ((List<?>) view.get("carts")).get(0);
        assertTrue(String.valueOf(row.get("recoveryMessage")).contains("Serum"));
        // Customer returns: same cart revived, no duplicate.
        catalog.chatReply(tenant, lead(), user, "add 1", "en");
        assertEquals(1, cartStore.size());
        assertEquals(CustomerCart.OPEN, cart.getStatus());
        assertEquals(2, itemStore.get(0).getQuantity());
    }

    @Test
    void skuDuplicateAndTenantScoping() {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("name", "Serum");
        body.put("sku", "SRM-1");
        body.put("priceRm", Double.valueOf(89.90d));
        catalog.saveProduct(tenant, null, body);
        assertThrows(IllegalArgumentException.class, () -> catalog.saveProduct(tenant, null, body));

        Tenant other = new Tenant();
        other.setId(8L);
        other.setCode("other");
        other.setName("Other");
        Long productId = productStore.get(0).getId();
        assertThrows(IllegalArgumentException.class,
                () -> catalog.saveProduct(other, productId, body));
        assertThrows(IllegalArgumentException.class,
                () -> catalog.confirmCart(other, "owner@example.com", 12345L,
                        Collections.<String, Object>emptyMap()));
        assertTrue(catalog.view(other, true).get("products") instanceof List);
        assertEquals(0, ((List<?>) catalog.view(other, true).get("products")).size());
    }

    @Test
    void paymentMethodStateIsHonestAboutFpxAndDuitNow() {
        Map<String, Object> state = catalog.paymentMethodState(tenant);
        assertEquals(Boolean.FALSE, state.get("stripeConfigured"));
        assertEquals(Boolean.TRUE, state.get("fpxOfferedOnLink"));
        assertEquals(Boolean.FALSE, state.get("duitNowSupported"));
        assertEquals("duitNowNotOnStripeCheckout", state.get("duitNowNoteCode"));
        tenant.setStripePaymentsSecretEnc("enc");
        tenant.setStripePaymentsWebhookSecretEnc("enc");
        assertEquals(Boolean.TRUE, catalog.paymentMethodState(tenant).get("stripeConfigured"));
    }

    @Test
    void knowledgePriceLinesAreReferenceOnly() {
        knowledge = Arrays.asList(
                "Facial treatment RM199 per session\nSerum RM89.90 with delivery\nOpening hours 10am-7pm");
        List<String> lines = catalog.knowledgePriceLines(tenant);
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("RM199"));
    }
}
