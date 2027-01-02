package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LoyaltyCard;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyCardRepository;
import com.clinicbot.repository.LoyaltyStampRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoyaltyRedeemTest {

    private LeadRepository leadRepository;
    private LoyaltyStampRepository stampRepository;
    private LoyaltyCardRepository cardRepository;
    private LoyaltyService service;
    private Tenant tenant;
    private Lead lead;
    private LoyaltyCard card;

    @BeforeEach
    void setUp() {
        leadRepository = mock(LeadRepository.class);
        stampRepository = mock(LoyaltyStampRepository.class);
        cardRepository = mock(LoyaltyCardRepository.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        service = new LoyaltyService(leadRepository, stampRepository, cardRepository,
                mock(TenantRepository.class), mock(PromotionRepository.class),
                mock(ConversationService.class), txManager);

        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setLoyaltyPrograms("[{\"id\":\"kopi\",\"name\":\"Kopi Card\",\"event\":\"Kopi Card\","
                + "\"promotionId\":\"\",\"goal\":3,\"reward\":\"a free drink\",\"month\":\"\"}]");
        lead = new Lead();
        lead.setTenantId(7L);
        lead.setWaUser("60123456789");
        card = new LoyaltyCard();
        card.setTenantId(7L);
        card.setWaUser("60123456789");
        card.setProgramId("kopi");
        card.setYearMonth(LoyaltyPrograms.thisMonth(Instant.now()));
        card.setStamps(3);

        when(leadRepository.findByTenantIdAndWaUser(7L, "60123456789")).thenReturn(Optional.of(lead));
        when(cardRepository.findByTenantIdAndWaUserOrderByIdAsc(7L, "60123456789"))
                .thenReturn(Collections.singletonList(card));
        when(cardRepository.findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                anyLong(), anyString(), anyString(), anyString())).thenReturn(Optional.of(card));
        when(stampRepository.findByTenantIdAndWaUserOrderByCreatedAtDesc(anyLong(), anyString()))
                .thenReturn(new ArrayList<com.clinicbot.domain.LoyaltyStamp>());
    }

    @Test
    void customerRedeemMovesFullCardToRedeemedHistory() {
        String reply = service.customerRedeem(tenant, lead, "en");
        assertTrue(reply.contains("redeemed"), reply);
        assertEquals("redeemed", card.getStatus());
        assertNotNull(card.getRedeemedAt());
        assertEquals("customer_message", card.getRedeemedSource());
        List<Map<String, Object>> cards = service.cards(tenant, lead);
        assertEquals(1, cards.size());
        assertEquals("redeemed", cards.get(0).get("status"));
        assertNotNull(cards.get(0).get("redeemedAt"));
    }

    @Test
    void repeatedRedeemIsIdempotent() {
        service.customerRedeem(tenant, lead, "ms");
        Instant first = card.getRedeemedAt();
        String reply = service.customerRedeem(tenant, lead, "ms");
        assertTrue(reply.contains("telah ditebus"), reply);
        assertEquals(first, card.getRedeemedAt());
        verify(stampRepository, times(1)).save(any());
    }

    @Test
    void notFullCardIsNotRedeemed() {
        card.setStamps(2);
        String reply = service.customerRedeem(tenant, lead, "zh");
        assertTrue(reply.contains("还差 1"), reply);
        assertEquals(null, card.getStatus());
        verify(stampRepository, never()).save(any());
    }

    @Test
    void noCardChangesNothing() {
        when(cardRepository.findByTenantIdAndWaUserOrderByIdAsc(7L, "60123456789"))
                .thenReturn(new ArrayList<LoyaltyCard>());
        String reply = service.customerRedeem(tenant, lead, "en");
        assertTrue(reply.contains("do not have a stamp card"), reply);
        verify(cardRepository, never()).save(any());
        verify(stampRepository, never()).save(any());
    }

    @Test
    void otherTenantSeesNoCard() {
        Tenant other = new Tenant();
        other.setId(99L);
        other.setLoyaltyPrograms(tenant.getLoyaltyPrograms());
        when(cardRepository.findByTenantIdAndWaUserOrderByIdAsc(99L, "60123456789"))
                .thenReturn(new ArrayList<LoyaltyCard>());
        String reply = service.customerRedeem(other, lead, "en");
        assertTrue(reply.contains("do not have a stamp card"), reply);
        assertEquals(null, card.getStatus());
    }

    @Test
    void applyReusesTheOneActiveCardInsteadOfCreatingAnother() {
        card.setStamps(1);
        Map<String, Object> out = service.apply(tenant, "60123456789", "kopi");
        assertEquals(Boolean.TRUE, out.get("alreadyActive"));
        verify(cardRepository, never()).save(any());
    }

    @Test
    void applyReusesAnActiveCardFromAnEarlierMonth() {
        card.setStamps(1);
        card.setYearMonth("2020-01");
        when(cardRepository.findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(java.util.Optional.empty());
        Map<String, Object> out = service.apply(tenant, "60123456789", "kopi");
        assertEquals(Boolean.TRUE, out.get("alreadyActive"));
        verify(cardRepository, never()).save(any());
        List<Map<String, Object>> cards = service.cards(tenant, lead);
        assertEquals(1, cards.size());
        assertEquals("active", cards.get(0).get("status"));
    }

    @Test
    void legacyClaimedReadsAsRedeemed() {
        card.setStatus("claimed");
        List<Map<String, Object>> cards = service.cards(tenant, lead);
        assertEquals("redeemed", cards.get(0).get("status"));
        String reply = service.customerRedeem(tenant, lead, "en");
        assertTrue(reply.contains("already redeemed"), reply);
    }

    @Test
    void stampCardTriggerShowsProgressAndWalletUnavailable() {
        card.setStamps(1);
        String reply = service.customerStampReply(tenant, lead, "Stamp card", "en");
        assertTrue(reply.contains("Kopi Card"), reply);
        assertTrue(reply.contains("1 of 3"), reply);
        assertTrue(reply.contains("2 more stamps"), reply);
        assertTrue(reply.contains("Wallet pass is not available yet"), reply);
        String reward = service.customerStampReply(tenant, lead, "my reward", "en");
        assertTrue(reward.contains("1 of 3"), reward);
    }

    @Test
    void promoNameTriggerAndJoinInstructionWhenNotEnrolled() {
        when(cardRepository.findByTenantIdAndWaUserOrderByIdAsc(7L, "60123456789"))
                .thenReturn(new ArrayList<LoyaltyCard>());
        String reply = service.customerStampReply(tenant, lead, "Kopi promo", "en");
        assertTrue(reply.contains("Collect 3 stamps"), reply);
        assertTrue(reply.contains("join Kopi Card"), reply);
    }

    @Test
    void joinStampCardReusesActiveCard() {
        card.setStamps(1);
        String reply = service.customerStampReply(tenant, lead, "join Kopi Card", "en");
        assertTrue(reply.contains("already on this stamp card"), reply);
        assertTrue(reply.contains("1 of 3"), reply);
        verify(cardRepository, never()).save(any());
    }

    @Test
    void stampTriggerWithNoActivePromoIsPlainUnavailable() {
        tenant.setLoyaltyPrograms("[]");
        String reply = service.customerStampReply(tenant, lead, "stamp card", "en");
        assertTrue(reply.contains("No stamp card promotion is available"), reply);
        assertEquals(null, service.customerStampReply(tenant, lead, "hello there", "en"));
    }

    @Test
    void multilingualStampPromoTriggersShowProgress() {
        card.setStamps(1);
        String[] asks = {"loyalty card", "reward", "my points", "voucher", "promo",
                "promotion", "offer", "B2F1", "buy2free1", "kad cop", "mata ganjaran",
                "promosi", "tawaran", "印章卡", "集点卡", "积分", "优惠", "促销", "买二送一"};
        for (String ask : asks) {
            String reply = service.customerStampReply(tenant, lead, ask, "en");
            assertTrue(reply != null && reply.contains("Kopi Card"), ask + " -> " + reply);
            assertTrue(reply.contains("1 of 3"), ask + " -> " + reply);
        }
    }

    @Test
    void fuzzyPromoNameTypoMatches() {
        card.setStamps(1);
        String reply = service.customerStampReply(tenant, lead, "kopii promo", "en");
        assertTrue(reply.contains("Kopi Card"), reply);
        assertTrue(reply.contains("1 of 3"), reply);
    }

    @Test
    void llmIntentFallbackRunsDeterministicAction() {
        card.setStamps(1);
        StampPromoIntentService intent = mock(StampPromoIntentService.class);
        when(intent.detect(anyString(), any())).thenReturn(
                new StampPromoIntentService.Result("stamp_promo", "view", "Kopi Card", 0.9));
        service.setStampPromoIntentService(intent);
        String reply = service.customerStampReply(
                tenant, lead, "member benefit thing still got ah", "en");
        assertTrue(reply.contains("Kopi Card"), reply);
        assertTrue(reply.contains("1 of 3"), reply);
    }

    @Test
    void bookingAndComplaintWinOverPromoWording() {
        assertEquals(null, service.customerStampReply(
                tenant, lead, "book Kopi promo tomorrow 2pm", "en"));
        assertEquals(null, service.customerStampReply(
                tenant, lead, "promo refund complaint", "en"));
    }

    /** In-memory card store so apply() creating a new cycle row is visible to cards(). */
    private List<LoyaltyCard> useInMemoryCards() {
        final List<LoyaltyCard> rows = new ArrayList<LoyaltyCard>();
        rows.add(card);
        when(cardRepository.findByTenantIdAndWaUserOrderByIdAsc(7L, "60123456789"))
                .thenAnswer(invocation -> new ArrayList<LoyaltyCard>(rows));
        when(cardRepository.findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                anyLong(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    String programId = invocation.getArgument(2);
                    String month = invocation.getArgument(3);
                    for (LoyaltyCard row : rows) {
                        if (row.getProgramId().equals(programId) && row.getYearMonth().equals(month)) {
                            return Optional.of(row);
                        }
                    }
                    return Optional.empty();
                });
        when(cardRepository.save(any(LoyaltyCard.class))).thenAnswer(invocation -> {
            LoyaltyCard row = invocation.getArgument(0);
            if (!rows.contains(row)) {
                rows.add(row);
            }
            return row;
        });
        return rows;
    }

    @Test
    void applyAfterRedeemCreatesNewActiveCardAndKeepsHistory() {
        card.setStatus("redeemed");
        card.setRedeemedAt(Instant.now());
        List<LoyaltyCard> rows = useInMemoryCards();
        Map<String, Object> out = service.apply(tenant, "60123456789", "kopi");
        assertEquals(Boolean.FALSE, out.get("alreadyActive"));
        assertEquals(2, rows.size());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cards = (List<Map<String, Object>>) out.get("cards");
        assertEquals(2, cards.size());
        assertEquals("active", cards.get(0).get("status"));
        assertEquals(Integer.valueOf(0), cards.get(0).get("stamps"));
        assertEquals("redeemed", cards.get(1).get("status"));
        assertNotNull(cards.get(1).get("redeemedAt"));
        // Stamping goes to the new active card, not the redeemed history row.
        service.stamp(tenant, "60123456789", "kopi", false);
        assertEquals(1, rows.get(1).getStamps());
        assertEquals(3, card.getStamps());
        assertEquals("redeemed", card.getStatus());
    }

    @Test
    void applyAfterExpireCreatesNewActiveCardAndKeepsHistory() {
        card.setStatus("expired");
        card.setStamps(1);
        List<LoyaltyCard> rows = useInMemoryCards();
        Map<String, Object> out = service.apply(tenant, "60123456789", "kopi");
        assertEquals(Boolean.FALSE, out.get("alreadyActive"));
        assertEquals(2, rows.size());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cards = (List<Map<String, Object>>) out.get("cards");
        assertEquals(2, cards.size());
        assertEquals("active", cards.get(0).get("status"));
        assertEquals("expired", cards.get(1).get("status"));
        assertNotNull(cards.get(1).get("expiredAt"));
    }

    @Test
    void removeActiveCardSoftDeletesAndHidesIt() {
        card.setId(11L);
        card.setStamps(1);
        useInMemoryCards();
        Map<String, Object> out = service.removeCard(tenant, "60123456789", 11L, "kopi", card.getYearMonth());
        assertEquals(Boolean.TRUE, out.get("removed"));
        assertEquals("removed", card.getStatus());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cards = (List<Map<String, Object>>) out.get("cards");
        assertEquals(0, cards.size());
        // Idempotent: removing again changes nothing.
        Map<String, Object> again = service.removeCard(tenant, "60123456789", 11L, "kopi", card.getYearMonth());
        assertEquals(Boolean.TRUE, again.get("alreadyRemoved"));
    }

    @Test
    void removeHistoryCardIsRejected() {
        card.setId(12L);
        card.setStatus("redeemed");
        card.setRedeemedAt(Instant.now());
        useInMemoryCards();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.removeCard(tenant, "60123456789", 12L, "kopi", card.getYearMonth()));
        assertEquals("Stamp card history cannot be deleted. Only active stamp cards can be removed.",
                ex.getMessage());
        assertEquals("redeemed", card.getStatus());
        // History stays visible and read-only.
        List<Map<String, Object>> cards = service.cards(tenant, lead);
        assertEquals(1, cards.size());
        assertEquals("redeemed", cards.get(0).get("status"));
        // Expired history is protected the same way.
        card.setStatus("expired");
        assertThrows(IllegalArgumentException.class,
                () -> service.removeCard(tenant, "60123456789", 12L, "kopi", card.getYearMonth()));
        assertEquals("expired", card.getStatus());
    }

    @Test
    void removeIsTenantAndCustomerScoped() {
        card.setId(13L);
        useInMemoryCards();
        Tenant other = new Tenant();
        other.setId(99L);
        other.setLoyaltyPrograms(tenant.getLoyaltyPrograms());
        when(leadRepository.findByTenantIdAndWaUser(99L, "60123456789")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class,
                () -> service.removeCard(other, "60123456789", 13L, "kopi", card.getYearMonth()));
        assertThrows(IllegalArgumentException.class,
                () -> service.removeCard(tenant, "60123456789", 999L, "nope", card.getYearMonth()));
        assertEquals(null, card.getStatus());
    }

    @Test
    void reAddAfterRemoveCreatesFreshActiveCard() {
        card.setId(14L);
        card.setStamps(1);
        List<LoyaltyCard> rows = useInMemoryCards();
        service.removeCard(tenant, "60123456789", 14L, "kopi", card.getYearMonth());
        Map<String, Object> out = service.apply(tenant, "60123456789", "kopi");
        assertEquals(Boolean.FALSE, out.get("alreadyActive"));
        assertEquals(2, rows.size());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cards = (List<Map<String, Object>>) out.get("cards");
        assertEquals(1, cards.size());
        assertEquals("active", cards.get(0).get("status"));
        assertEquals(Integer.valueOf(0), cards.get(0).get("stamps"));
        // One-active rule still holds for the fresh card.
        Map<String, Object> again = service.apply(tenant, "60123456789", "kopi");
        assertEquals(Boolean.TRUE, again.get("alreadyActive"));
        assertEquals(2, rows.size());
    }

    @Test
    void legacyDefaultCardHiddenWhenRealProgramsExist() {
        card.setStamps(2);
        LoyaltyCard legacy = new LoyaltyCard();
        legacy.setId(15L);
        legacy.setTenantId(7L);
        legacy.setWaUser("60123456789");
        legacy.setProgramId("default");
        legacy.setYearMonth(card.getYearMonth());
        legacy.setStamps(1);
        List<LoyaltyCard> rows = useInMemoryCards();
        rows.add(legacy);
        List<Map<String, Object>> cards = service.cards(tenant, lead);
        assertEquals(1, cards.size());
        assertEquals("Kopi Card", cards.get(0).get("event"));
    }
}
