package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.Lead;
import com.clinicbot.service.AgentCardStats.Card;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unanswered means the conversation's latest customer chat row has a blank answer
 * and no later staff reply. [promo] does not answer the customer.
 * The conversation belongs to lead.chatbotAgentId when that is set.
 */
class AgentCardStatsTest {

    private static final Instant NOW = Instant.parse("2026-12-06T00:00:00Z");
    private static final String CLINIC_NUMBER = "60123456789";
    private static final String FACEBOOK = "Demo Clinic Page 100000000000001";

    @Test
    void sampleFlowDiffersBetweenTheWhatsappAgentAndTheFacebookAgent() {
        ChatbotAgent aina = agent(1L, "Aina");
        ChatbotAgent mei = agent(2L, "Mei");
        ChatbotAgent nuvo = agent(3L, "Nuvo Clinic");
        Lead waiting = lead(1L, "60111000011", "whatsapp");
        Lead answered = lead(1L, "60111000022", "whatsapp");
        Lead facebook = lead(2L, "fb-user-mei-1001", "facebook");
        Map<Long, Card> cards = AgentCardStats.summarize(
                Arrays.asList(aina, mei, nuvo),
                Arrays.asList(waiting, answered, facebook),
                Arrays.asList(
                        log(10L, "60111000011", "Can I book a hydrafacial tomorrow?", "", false, NOW, null),
                        log(11L, "60111000022", "How long is a hydrafacial?", "About 45 minutes.", true,
                                NOW.minus(2, ChronoUnit.MINUTES), Long.valueOf(1L)),
                        log(12L, "60111000022", "Do you have a slot on Friday?", "Friday at 2pm is open.", false,
                                NOW.minus(1, ChronoUnit.MINUTES), Long.valueOf(1L)),
                        log(13L, "fb-user-mei-1001", "Do you treat acne scars?", "Sample consultation reply.", false,
                                NOW.minus(30, ChronoUnit.SECONDS), Long.valueOf(2L))),
                4L, null, CLINIC_NUMBER, FACEBOOK, NOW);

        Card ainaCard = cards.get(Long.valueOf(1L));
        assertEquals(1L, ainaCard.getUnanswered());
        assertEquals(3L, ainaCard.getMessages());
        assertEquals(3L, ainaCard.getMessages30d());
        assertEquals(1L, ainaCard.getCacheHits());
        assertEquals(1L, ainaCard.getCacheHits30d());
        assertEquals(33, ainaCard.getCacheHitRate());
        assertEquals(4L, ainaCard.getKnowledge());
        assertEquals(1, ainaCard.getChannelCount());
        assertEquals(CLINIC_NUMBER, ainaCard.getChannelNumber());
        assertEquals("WhatsApp " + CLINIC_NUMBER, ainaCard.getChannelLabel());
        assertTrue(ainaCard.isChannelShared());
        assertTrue(ainaCard.isLive());

        Card meiCard = cards.get(Long.valueOf(2L));
        assertEquals(0L, meiCard.getUnanswered());
        assertEquals(1L, meiCard.getMessages());
        assertEquals(0L, meiCard.getCacheHits());
        assertEquals(0, meiCard.getCacheHitRate());
        assertEquals(4L, meiCard.getKnowledge());
        assertEquals(2, meiCard.getChannelCount());
        assertEquals("WhatsApp " + CLINIC_NUMBER + " · Facebook " + FACEBOOK, meiCard.getChannelLabel());
        assertTrue(meiCard.isChannelShared());

        Card nuvoCard = cards.get(Long.valueOf(3L));
        assertEquals(0L, nuvoCard.getMessages());
        assertEquals(0L, nuvoCard.getUnanswered());
        assertEquals(4L, nuvoCard.getKnowledge());
        assertEquals("WhatsApp " + CLINIC_NUMBER, nuvoCard.getChannelLabel());
        assertFalse(nuvoCard.isLive());
    }

    @Test
    void staffReplyClearsUnansweredAndAPromoDoesNot() {
        ChatbotAgent aina = agent(1L, "Aina");
        Lead waiting = lead(1L, "60111000011", "whatsapp");
        Map<Long, Card> stillWaiting = AgentCardStats.summarize(
                Collections.singletonList(aina),
                Collections.singletonList(waiting),
                Arrays.asList(
                        log(1L, "60111000011", "Are you open?", "", false, NOW.minus(2, ChronoUnit.MINUTES), Long.valueOf(1L)),
                        log(2L, "60111000011", "[promo]", "Friday offer", false, NOW, null)),
                1L, null, CLINIC_NUMBER, "", NOW);
        assertEquals(1L, stillWaiting.get(Long.valueOf(1L)).getUnanswered());

        Map<Long, Card> answered = AgentCardStats.summarize(
                Collections.singletonList(aina),
                Collections.singletonList(waiting),
                Arrays.asList(
                        log(1L, "60111000011", "Are you open?", "", false, NOW.minus(2, ChronoUnit.MINUTES), Long.valueOf(1L)),
                        log(2L, "60111000011", "[staff]", "[staff] Yes, from 10am.", false, NOW, null)),
                1L, null, CLINIC_NUMBER, "", NOW);
        assertEquals(0L, answered.get(Long.valueOf(1L)).getUnanswered());
        assertEquals(2L, answered.get(Long.valueOf(1L)).getMessages());
    }

    @Test
    void assignmentWinsAndAClosedSessionFallsBackToTheLastTaggedAgent() {
        ChatbotAgent aina = agent(1L, "Aina");
        ChatbotAgent mei = agent(2L, "Mei");
        Lead assignedToMei = lead(2L, "60111000011", "whatsapp");
        Map<Long, Card> assigned = AgentCardStats.summarize(
                Arrays.asList(aina, mei),
                Collections.singletonList(assignedToMei),
                Collections.singletonList(
                        log(1L, "60111000011", "Still waiting", "", false, NOW, Long.valueOf(1L))),
                1L, null, CLINIC_NUMBER, "", NOW);
        assertEquals(0L, assigned.get(Long.valueOf(1L)).getUnanswered());
        assertEquals(1L, assigned.get(Long.valueOf(2L)).getUnanswered());
        assertEquals(1L, assigned.get(Long.valueOf(2L)).getMessages());

        Lead unassigned = lead(null, "60111000011", "whatsapp");
        Map<Long, Card> handled = AgentCardStats.summarize(
                Arrays.asList(aina, mei),
                Collections.singletonList(unassigned),
                Arrays.asList(
                        log(1L, "60111000011", "Earlier answer", "Done", false, NOW.minus(5, ChronoUnit.MINUTES), Long.valueOf(2L)),
                        log(2L, "60111000011", "New question", "", false, NOW, Long.valueOf(1L))),
                1L, null, CLINIC_NUMBER, "", NOW);
        assertEquals(1L, handled.get(Long.valueOf(1L)).getUnanswered());
        assertEquals(0L, handled.get(Long.valueOf(2L)).getMessages());
    }

    @Test
    void cacheHitsOlderThanThirtyDaysStayOutOfTheWindow() {
        ChatbotAgent aina = agent(1L, "Aina");
        Lead farid = lead(1L, "60111000022", "");
        Map<Long, Card> cards = AgentCardStats.summarize(
                Collections.singletonList(aina),
                Collections.singletonList(farid),
                Arrays.asList(
                        log(1L, "60111000022", "Old question", "Old answer", true,
                                NOW.minus(40, ChronoUnit.DAYS), Long.valueOf(1L)),
                        log(2L, "60111000022", "New question", "New answer", false, NOW, Long.valueOf(1L))),
                2L, "15550001111", CLINIC_NUMBER, "", NOW);
        Card card = cards.get(Long.valueOf(1L));
        assertEquals(2L, card.getMessages());
        assertEquals(1L, card.getMessages30d());
        assertEquals(1L, card.getCacheHits());
        assertEquals(0L, card.getCacheHits30d());
        assertEquals(50, card.getCacheHitRate());
        assertEquals(CLINIC_NUMBER + " · 15550001111", card.getChannelNumber());
        assertTrue(card.getChannelLabel().startsWith("WhatsApp " + CLINIC_NUMBER));
    }

    @Test
    void noCompanyNumberLeavesTheSharedFlagOff() {
        ChatbotAgent mei = agent(2L, "Mei");
        Map<Long, Card> cards = AgentCardStats.summarize(
                Collections.singletonList(mei),
                Collections.singletonList(lead(2L, "fb-user-mei-1001", "facebook")),
                Collections.singletonList(log(1L, "fb-user-mei-1001", "Hi", "Hello", false, NOW, Long.valueOf(2L))),
                0L, "  ", null, "100000000000001", NOW);
        Card card = cards.get(Long.valueOf(2L));
        assertFalse(card.isChannelShared());
        assertEquals("", card.getChannelNumber());
        assertEquals(1, card.getChannelCount());
        assertEquals("Facebook 100000000000001", card.getChannelLabel());
        assertEquals(0L, card.getKnowledge());
    }

    private static ChatbotAgent agent(Long id, String name) {
        ChatbotAgent agent = new ChatbotAgent();
        agent.setId(id);
        agent.setTenantId(Long.valueOf(9L));
        agent.setName(name);
        return agent;
    }

    private static Lead lead(Long agentId, String waUser, String channel) {
        Lead lead = new Lead();
        lead.setTenantId(Long.valueOf(9L));
        lead.setWaUser(waUser);
        lead.setChannel(channel);
        lead.setChatbotAgentId(agentId);
        return lead;
    }

    private static ChatLog log(Long id, String waUser, String question, String answer, boolean cacheHit,
                               Instant at, Long agentId) {
        ChatLog row = new ChatLog();
        row.setId(id);
        row.setTenantId(Long.valueOf(9L));
        row.setWaUser(waUser);
        row.setQuestion(question);
        row.setAnswer(answer);
        row.setCacheHit(cacheHit);
        row.setCreatedAt(at);
        row.setChatbotAgentId(agentId);
        return row;
    }
}
