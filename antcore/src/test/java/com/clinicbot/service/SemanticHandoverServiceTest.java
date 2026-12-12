package com.clinicbot.service;

import com.clinicbot.service.OpenAiClientService.LlmResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SemanticHandoverServiceTest {

    @Test
    void humanHandsOverWithSemanticReason() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(openAi.classifyShort(anyString(), anyString())).thenReturn(new LlmResult("HUMAN", 3));
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertEquals(HandoverRules.SEMANTIC, service.detect("Can I talk to a real person please?", "neutral"));
    }

    @Test
    void botStaysWithTheBot() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(openAi.classifyShort(anyString(), anyString())).thenReturn(new LlmResult("BOT", 2));
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertNull(service.detect("How much is Rejuran?", "neutral"));
    }

    @Test
    void failuresFailOpenToBot() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(openAi.classifyShort(anyString(), anyString())).thenReturn(new LlmResult("", 0, true));
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertNull(service.detect("I need help", "angry"));
    }

    @Test
    void unclearAnswersFailOpenToBot() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(openAi.classifyShort(anyString(), anyString())).thenReturn(new LlmResult("maybe a staff member", 8));
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertNull(service.detect("something odd", "neutral"));
    }

    @Test
    void blankMessageSkipsTheModel() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertNull(service.detect("  ", "neutral"));
        verify(openAi, never()).classifyShort(anyString(), anyString());
    }

    @Test
    void treatmentDifferenceQuestionsStayWithBotWithoutCallingClassifier() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertNull(service.detect("Can u tell me the difference?", "neutral"));
        assertNull(service.detect("I heard many type of rejuran, like hb, s etc, what's difference?", "neutral"));
        assertTrue(SemanticHandoverService.looksLikeTreatmentInfoQuestion(
                "Can u tell me the difference?"));
        verify(openAi, never()).classifyShort(anyString(), anyString());
    }

    @Test
    void sadRashMessageStaysWithBotForWarmComfort() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertNull(service.detect("My skin so many rashes, I so sad like dying", "sad"));
        assertTrue(SemanticHandoverService.looksLikeEmotionalSupportNeed(
                "My skin so many rashes, I so sad like dying"));
        assertFalse(SemanticHandoverService.looksLikeSelfHarmCrisis(
                "My skin so many rashes, I so sad like dying"));
        verify(openAi, never()).classifyShort(anyString(), anyString());
    }

    @Test
    void clearSelfHarmIntentHandsToHuman() {
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        SemanticHandoverService service = new SemanticHandoverService(openAi);

        assertEquals(HandoverRules.SEMANTIC, service.detect("I want to kill myself", "sad"));
        verify(openAi, never()).classifyShort(anyString(), anyString());
    }

    @Test
    void parseVerdictAcceptsTrailingPunctuation() {
        assertEquals("HUMAN", SemanticHandoverService.parseVerdict("HUMAN."));
        assertEquals("BOT", SemanticHandoverService.parseVerdict(" bot\n"));
        assertNull(SemanticHandoverService.parseVerdict("NOTSURE"));
        assertNull(SemanticHandoverService.parseVerdict(null));
    }
}
