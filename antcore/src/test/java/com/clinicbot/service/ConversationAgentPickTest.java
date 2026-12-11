package com.clinicbot.service;

import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.service.ConversationService.AgentSession;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationAgentPickTest {

    @Test
    void savedCompanyAgentWinsOverTheOthers() {
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        ChatbotAgent other = agent(8L, 9L, "Night Desk");
        assertEquals(nuvo, ConversationService.pickAgent(Long.valueOf(4L), Arrays.asList(other, nuvo)));
    }

    @Test
    void idFromOutsideTheCompanyFallsBackToDefault() {
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        ChatbotAgent other = agent(8L, 9L, "Night Desk");
        assertEquals(other, ConversationService.pickAgent(Long.valueOf(99L), Arrays.asList(other, nuvo)));
    }

    @Test
    void singleCompanyAgentIsUsedWhenNothingIsSaved() {
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        assertEquals(nuvo, ConversationService.pickAgent(null, Collections.singletonList(nuvo)));
    }

    @Test
    void severalAgentsWithoutASavedChoiceUseTheNewest() {
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        ChatbotAgent night = agent(8L, 9L, "Night Desk");
        assertEquals(night, ConversationService.pickAgent(null, Arrays.asList(night, nuvo)));
    }

    @Test
    void noAgentsMeansNoReplyAgent() {
        assertNull(ConversationService.pickAgent(null, Collections.<ChatbotAgent>emptyList()));
        assertNull(ConversationService.pickAgent(Long.valueOf(4L), null));
    }

    @Test
    void personaUsesTheStoredVoice() {
        ChatbotAgent agent = agent(4L, 9L, "Nuvo Clinic");
        agent.setPersonality("gentle");
        agent.setLanguage("ms");
        agent.setGreeting("Hai, saya Nuvo.");
        agent.setIndustry("beauty");
        agent.setBusinessContext("Open Tuesday to Sunday.");
        String prompt = ChatbotAgentService.personaPrompt(agent);
        assertTrue(prompt.contains("Nuvo Clinic"));
        assertTrue(prompt.contains("Gentle & Empathetic"));
        assertTrue(prompt.contains("Bahasa Malaysia"));
        assertTrue(prompt.contains("Hai, saya Nuvo."));
        assertTrue(prompt.contains("beauty"));
        assertTrue(prompt.contains("Open Tuesday to Sunday."));
        assertEquals("ms", ChatbotAgentService.agentLocale(agent, "en"));
    }

    @Test
    void customerMessageInsideFiveMinutesKeepsTheAgentAndResetsTheDeadline() {
        Instant now = Instant.parse("2026-12-04T03:00:00Z");
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        ChatbotAgent other = agent(8L, 9L, "Night Desk");
        AgentSession next = ConversationService.onCustomerMessage(
                Long.valueOf(4L), now.plus(1, ChronoUnit.MINUTES), null, Arrays.asList(other, nuvo), now, 5);
        assertEquals(Long.valueOf(4L), next.agentId);
        assertEquals(now.plus(5, ChronoUnit.MINUTES), next.until);
        assertTrue(next.changed);
    }

    @Test
    void messageAtFiveMinutesReopensWithTheCompanyAgent() {
        Instant start = Instant.parse("2026-12-04T03:00:00Z");
        Instant now = start.plus(5, ChronoUnit.MINUTES);
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        AgentSession next = ConversationService.onCustomerMessage(
                Long.valueOf(4L), now, null, Collections.singletonList(nuvo), now, 5);
        assertEquals(Long.valueOf(4L), next.agentId);
        assertEquals(now.plus(5, ChronoUnit.MINUTES), next.until);
        assertTrue(next.changed);
    }

    @Test
    void closedSessionReusesTheCompanyAgent() {
        Instant closedAt = Instant.parse("2026-12-04T03:05:00Z");
        Instant now = closedAt.plus(1, ChronoUnit.MINUTES);
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        AgentSession next = ConversationService.onCustomerMessage(
                null, closedAt, null, Collections.singletonList(nuvo), now, 5);
        assertEquals(Long.valueOf(4L), next.agentId);
        assertEquals(now.plus(5, ChronoUnit.MINUTES), next.until);
        assertTrue(next.changed);
    }

    @Test
    void silenceLongerThanFiveMinutesReopensWithTheSameAgent() {
        Instant previous = Instant.parse("2026-12-04T03:00:00Z");
        Instant now = previous.plus(6, ChronoUnit.MINUTES);
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        AgentSession next = ConversationService.onCustomerMessage(
                Long.valueOf(4L), null, previous, Collections.singletonList(nuvo), now, 5);
        assertEquals(Long.valueOf(4L), next.agentId);
        assertEquals(now.plus(5, ChronoUnit.MINUTES), next.until);
        assertTrue(next.changed);
    }

    @Test
    void firstReplyNamesTheAgentOnce() {
        assertEquals("I'm agent Nuvo Clinic.\nThe facial is available this week.",
                ConversationService.withAgentIntroduction("Nuvo Clinic", "The facial is available this week."));
        assertEquals("I'm agent Nuvo Clinic.",
                ConversationService.withAgentIntroduction(" Nuvo Clinic ", ""));
        assertEquals("The facial is available this week.",
                ConversationService.withAgentIntroduction("  ", "The facial is available this week."));
        assertEquals("I'm agent Nuvo Clinic.\nHello",
                ConversationService.withAgentIntroduction("Nuvo Clinic", "I'm agent Nuvo Clinic.\nHello"));
    }

    @Test
    void firstSessionStillUsesTheOnlyAgent() {
        Instant now = Instant.parse("2026-12-04T03:00:00Z");
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        AgentSession next = ConversationService.onCustomerMessage(
                null, null, null, Collections.singletonList(nuvo), now, 5);
        assertEquals(Long.valueOf(4L), next.agentId);
        assertEquals(now.plus(5, ChronoUnit.MINUTES), next.until);
    }

    @Test
    void companyChatTimeoutMovesTheDeadline() {
        Instant now = Instant.parse("2026-12-04T03:00:00Z");
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        AgentSession open = ConversationService.onCustomerMessage(
                Long.valueOf(4L), now.plus(1, ChronoUnit.MINUTES), null, Collections.singletonList(nuvo), now, 12);
        assertEquals(Long.valueOf(4L), open.agentId);
        assertEquals(now.plus(12, ChronoUnit.MINUTES), open.until);

        Instant previous = Instant.parse("2026-12-04T03:00:00Z");
        Instant later = previous.plus(13, ChronoUnit.MINUTES);
        AgentSession closed = ConversationService.onCustomerMessage(
                Long.valueOf(4L), null, previous, Collections.singletonList(nuvo), later, 12);
        assertEquals(Long.valueOf(4L), closed.agentId);
        assertEquals(later.plus(12, ChronoUnit.MINUTES), closed.until);
    }

    private static ChatbotAgent agent(Long id, Long tenantId, String name) {
        ChatbotAgent agent = new ChatbotAgent();
        agent.setId(id);
        agent.setTenantId(tenantId);
        agent.setName(name);
        return agent;
    }
}
