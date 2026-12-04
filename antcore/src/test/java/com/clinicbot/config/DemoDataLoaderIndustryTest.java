package com.clinicbot.config;

import com.clinicbot.service.IndustryCatalog;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class DemoDataLoaderIndustryTest {

    @Test
    void nuvoClinicIsBeautyNotRealEstate() {
        String industry = DemoDataLoader.industryForNuvoClinic();
        assertEquals("beauty", industry);
        assertEquals("Beauty & Wellness", IndustryCatalog.name(industry));
        assertNotEquals("realestate", industry);
        assertEquals("Real Estate", IndustryCatalog.name("realestate"));
        assertEquals("chatty", DemoDataLoader.personalityForNuvoChatbot());
        assertEquals("openai", DemoDataLoader.providerForNuvoChatbot());
        assertEquals(true, DemoDataLoader.isAzureOpenAi("azure-openai"));
        assertEquals(true, DemoDataLoader.isAzureOpenAi("AZURE_OPENAI"));
        assertEquals(false, DemoDataLoader.isAzureOpenAi("openai"));
        assertEquals("canopy", DemoDataLoader.colonyForNuvoClinic());
        assertEquals(50000000, DemoDataLoader.tokenQuotaForNuvoClinic());
    }
}
