package com.clinicbot.service;

import com.clinicbot.domain.ChatbotAgent;
import org.junit.jupiter.api.Test;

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
    void idFromOutsideTheCompanyIsNotUsed() {
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        ChatbotAgent other = agent(8L, 9L, "Night Desk");
        assertNull(ConversationService.pickAgent(Long.valueOf(99L), Arrays.asList(nuvo, other)));
    }

    @Test
    void singleCompanyAgentIsUsedWhenNothingIsSaved() {
        ChatbotAgent nuvo = agent(4L, 9L, "Nuvo Clinic");
        assertEquals(nuvo, ConversationService.pickAgent(null, Collections.singletonList(nuvo)));
    }

    @Test
    void severalAgentsWithoutASavedChoiceAreNotGuessed() {
        assertNull(ConversationService.pickAgent(null, Arrays.asList(
                agent(4L, 9L, "Nuvo Clinic"),
                agent(8L, 9L, "Night Desk"))));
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

    private static ChatbotAgent agent(Long id, Long tenantId, String name) {
        ChatbotAgent agent = new ChatbotAgent();
        agent.setId(id);
        agent.setTenantId(tenantId);
        agent.setName(name);
        return agent;
    }
}
