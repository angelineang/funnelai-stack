package com.clinicbot.service;

import com.clinicbot.config.SpeechmaticsProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpeechmaticsTranscriptionTest {

    private SpeechmaticsTranscriptionService service(SpeechmaticsProperties props) {
        return new SpeechmaticsTranscriptionService(mock(RestTemplate.class), props);
    }

    @Test
    void offByDefaultAndHonestNotConfigured() {
        SpeechmaticsProperties props = new SpeechmaticsProperties();
        SpeechmaticsTranscriptionService svc = service(props);
        assertFalse(svc.configured());
        assertTrue(String.valueOf(svc.status().get("note")).contains("SPEECHMATICS_API_KEY"));
        // Key alone is not enough: the flag must also be on.
        props.setApiKey("test-key");
        assertFalse(svc.configured());
        props.setEnabled(true);
        assertTrue(svc.configured());
    }

    @Test
    void meliaConfigUsesMultiWithMalaysianHints() {
        String config = SpeechmaticsTranscriptionService.jobConfigJson("melia-1");
        assertTrue(config.contains("\"model\":\"melia-1\""));
        assertTrue(config.contains("\"language\":\"multi\""));
        assertFalse(config.contains("\"language\":\"auto\""));
        assertTrue(config.contains("\"ms\"") && config.contains("\"en\"") && config.contains("\"zh\""));
    }

    @Test
    void transcriptParsingDoneRejectedAndRunning() {
        assertEquals("saya nak tempah", SpeechmaticsTranscriptionService.transcriptOf(
                "{\"status\":\"done\",\"txt\":\"saya nak tempah\"}"));
        assertEquals("", SpeechmaticsTranscriptionService.transcriptOf(
                "{\"status\":\"created\"}"));
        assertEquals("", SpeechmaticsTranscriptionService.transcriptOf("not-json"));
        assertThrows(IllegalArgumentException.class, () -> SpeechmaticsTranscriptionService.transcriptOf(
                "{\"status\":\"rejected\"}"));
    }

    @Test
    void emptyAudioRejectedPlainly() {
        SpeechmaticsProperties props = new SpeechmaticsProperties();
        props.setApiKey("test-key");
        props.setEnabled(true);
        assertThrows(IllegalArgumentException.class, () -> service(props).transcribe(new byte[0], "voice.ogg"));
    }

    @Test
    void meteringIsTenantScopedPerProvider() {
        SpeechmaticsTranscriptionService svc = service(new SpeechmaticsProperties());
        svc.recordUsage(7L, "speechmatics", true, 1000, 2000);
        svc.recordUsage(7L, "speechmatics", false, 500, 3000);
        svc.recordUsage(7L, "openai", true, 800, 1000);
        svc.recordUsage(8L, "openai", true, 800, 1000);
        Map<String, Object> usage = svc.usageFor(7L);
        @SuppressWarnings("unchecked")
        Map<String, Object> sm = (Map<String, Object>) usage.get("speechmatics");
        assertEquals(2L, sm.get("calls"));
        assertEquals(1L, sm.get("failures"));
        assertEquals(2500L, sm.get("avgLatencyMs"));
        assertTrue(usage.containsKey("openai"));
        assertEquals(1, svc.usageFor(8L).size());
        assertTrue(svc.usageFor(99L).isEmpty());
    }

    @Test
    void speechmaticsFailureFallsBackToOpenAi() {
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(openAi.voiceConfigured()).thenReturn(true);
        when(openAi.transcribe(any(byte[].class), anyString())).thenReturn("saya nak tempah");
        SpeechmaticsTranscriptionService speechmatics = mock(SpeechmaticsTranscriptionService.class);
        when(speechmatics.configured()).thenReturn(true);
        when(speechmatics.transcribe(any(byte[].class), anyString()))
                .thenThrow(new IllegalArgumentException("could not be heard"));
        VoiceNoteService voice = new VoiceNoteService(mock(TenantRepository.class),
                mock(ChatLogRepository.class), mock(LeadRepository.class), openAi,
                mock(MetaWhatsAppService.class), mock(FacebookMessengerService.class),
                mock(ConversationService.class));
        voice.setSpeechmatics(speechmatics);
        assertEquals("saya nak tempah", voice.transcribe(tenant, new byte[] {1, 2}, "audio/ogg"));
    }
}
