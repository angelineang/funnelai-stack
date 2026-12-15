package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.impl.CompanyVoiceServiceImpl;
import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagGeneralKnowledgeTest {

    @Test
    void whatIsAndDifferenceAllowGeneralLlmWhenKbEmpty() {
        assertTrue(RagServiceImpl.allowsGeneralKnowledgeAnswer("What is Rejuran HB?"));
        assertTrue(RagServiceImpl.allowsGeneralKnowledgeAnswer("Can u tell me the difference?"));
        assertTrue(RagServiceImpl.allowsGeneralKnowledgeAnswer("How does Halo laser work?"));
    }

    @Test
    void priceAsksDoNotAllowInventedGeneralAnswers() {
        assertFalse(RagServiceImpl.allowsGeneralKnowledgeAnswer("How much is Rejuran?"));
        assertFalse(RagServiceImpl.allowsGeneralKnowledgeAnswer("Rejuran price?"));
        assertFalse(RagServiceImpl.allowsGeneralKnowledgeAnswer("How much is the set lunch?"));
    }

    @Test
    void aNeedIsAnsweredForAClinicOrARestaurant() {
        assertTrue(RagServiceImpl.allowsGeneralKnowledgeAnswer("I have dark spot"));
        assertTrue(RagServiceImpl.allowsGeneralKnowledgeAnswer("Do you have vegetarian options?"));
        assertFalse(RagServiceImpl.allowsGeneralKnowledgeAnswer("Can I book a table tomorrow?"));
    }

    @Test
    void theReceptionistUsesTheIndustrySavedOnTheCompany() {
        CompanyVoiceService voice = new CompanyVoiceServiceImpl();
        Tenant law = new Tenant();
        law.setName("Tan & Co");
        law.setIndustryTemplate("law");
        String lawRole = voice.role(law);
        assertTrue(lawRole.contains("Tan & Co"));
        assertTrue(lawRole.contains("Law / Legal"));

        Tenant shop = new Tenant();
        shop.setName("Ah Seng Motor");
        shop.setIndustryTemplate("car repair shop");
        String shopRole = voice.role(shop);
        assertTrue(shopRole.contains("Ah Seng Motor"));
        assertTrue(shopRole.contains("car repair shop"));
        assertFalse(shopRole.toLowerCase().contains("clinic"));
        assertFalse(voice.industryGuard().toLowerCase().contains("clinic"));
    }
}
