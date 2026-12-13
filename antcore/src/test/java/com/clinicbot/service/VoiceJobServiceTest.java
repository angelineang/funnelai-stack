package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.VoiceJob;
import com.clinicbot.domain.VoiceJobStatus;
import com.clinicbot.repository.VoiceJobRepository;
import com.clinicbot.service.RunwayClientService.TaskStart;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VoiceJobServiceTest {

    @Test
    void catalogDefaults() {
        assertEquals("eleven_v4", VoiceModelCatalog.defaultModel("eleven"));
        assertEquals("seed_audio", VoiceModelCatalog.defaultModel("seed-audio"));
        assertEquals("gemini_3.8_flash_tts", VoiceModelCatalog.defaultModel("gemini-tts"));
        assertTrue(VoiceModelCatalog.isRunwayHosted("eleven"));
    }

    @Test
    void createSubmitsElevenWhenAssigned() {
        VoiceJobRepository repo = mock(VoiceJobRepository.class);
        RunwayClientService runway = mock(RunwayClientService.class);
        EngineStackService stack = mock(EngineStackService.class);
        VoiceModelConfigService models = mock(VoiceModelConfigService.class);
        when(runway.isConfigured()).thenReturn(true);
        when(stack.voiceEngine(any(Tenant.class))).thenReturn("eleven");
        when(models.resolve("eleven")).thenReturn("eleven_v4");
        when(runway.startTextToSpeech(eq("Hello clinic"), eq("eleven_v4")))
                .thenReturn(TaskStart.ok("speech-1", "eleven_v4"));
        when(repo.save(any(VoiceJob.class))).thenAnswer(inv -> {
            VoiceJob job = inv.getArgument(0);
            job.setId(2L);
            return job;
        });

        VoiceJobService service = new VoiceJobService(repo, runway, stack, models);
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        Map<String, Object> out = service.create(tenant, "Greeting", "Hello clinic", null);
        assertEquals("QUEUED", out.get("status"));
        assertEquals("eleven", out.get("provider"));
        assertEquals("speech-1", out.get("providerTaskId"));
        assertEquals(VoiceJobStatus.QUEUED.name(), out.get("status"));
    }
}
