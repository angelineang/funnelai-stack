package com.clinicbot.service;

import com.clinicbot.service.OpenAiClientService.LlmResult;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StampPromoIntentServiceTest {

    @Test
    void parsesStructuredIntent() {
        StampPromoIntentService.Result result = StampPromoIntentService.parse(
                "{\"intent\":\"stamp_promo\",\"action\":\"join\","
                        + "\"promoName\":\"Aqua Shine Facial Buy 2 Free 1\",\"confidence\":0.91}");
        assertNotNull(result);
        assertTrue(result.isStampPromo());
        assertTrue(result.isJoin());
        assertEquals("Aqua Shine Facial Buy 2 Free 1", result.promoName);
    }

    @Test
    void malformedOrLowConfidenceFailsOpen() {
        assertNull(StampPromoIntentService.parse("stamp promo please"));
        assertNull(StampPromoIntentService.parse(
                "{\"intent\":\"maybe\",\"action\":\"view\",\"promoName\":\"\",\"confidence\":0.9}"));
        StampPromoIntentService.Result low = StampPromoIntentService.parse(
                "{\"intent\":\"stamp_promo\",\"action\":\"view\",\"promoName\":\"\",\"confidence\":0.4}");
        assertNotNull(low);
        assertFalse(low.isStampPromo());
    }

    @Test
    void weakSignalGateSpendsNoLlmCallOnOrdinaryChat() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        StampPromoIntentService service = new StampPromoIntentService(openAi);
        assertNull(service.detect("what time do you open tomorrow",
                Collections.singletonList("Kopi Card")));
        verify(openAi, never()).classifyJson(anyString(), anyString());
    }

    @Test
    void paraphraseUsesStructuredFallback() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(openAi.classifyJson(anyString(), anyString())).thenReturn(new LlmResult(
                "{\"intent\":\"stamp_promo\",\"action\":\"view\","
                        + "\"promoName\":\"Kopi Card\",\"confidence\":0.88}", 20));
        StampPromoIntentService service = new StampPromoIntentService(openAi);
        StampPromoIntentService.Result result = service.detect(
                "member benefit thing still got ah", Collections.singletonList("Kopi Card"));
        assertNotNull(result);
        assertTrue(result.isStampPromo());
        assertEquals("Kopi Card", result.promoName);
    }
}
