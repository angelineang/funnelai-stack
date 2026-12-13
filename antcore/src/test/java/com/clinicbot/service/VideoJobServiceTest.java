package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.VideoJob;
import com.clinicbot.domain.VideoJobStatus;
import com.clinicbot.repository.VideoJobRepository;
import com.clinicbot.service.RunwayClientService.TaskStart;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VideoJobServiceTest {

    @Test
    void runwayHostsSeedanceAndKlingModels() {
        assertEquals("seedance2_5", VideoJobService.modelForEngine("seedance"));
        assertEquals("kling_4", VideoJobService.modelForEngine("kling"));
        assertEquals("gen4.5", VideoJobService.modelForEngine("runway"));
        assertEquals("gemini_omni_flash_1.2", VideoJobService.modelForEngine("gemini-omni"));
        assertTrue(VideoJobService.isRunwayHosted("seedance"));
        assertTrue(VideoJobService.isRunwayHosted("kling"));
        assertTrue(VideoJobService.isRunwayHosted("veo"));
        assertTrue(VideoJobService.isRunwayHosted("runway"));
    }

    @Test
    void createSubmitsSeedanceWhenAssigned() {
        Map<String, Object> out = createWithEngine("seedance", "seedance2_5", "task-1");
        assertEquals("QUEUED", out.get("status"));
        assertEquals("seedance", out.get("provider"));
        assertEquals("task-1", out.get("providerTaskId"));
    }

    @Test
    void createSubmitsKlingWhenAssigned() {
        Map<String, Object> out = createWithEngine("kling", "kling_4", "task-k");
        assertEquals("QUEUED", out.get("status"));
        assertEquals("kling", out.get("provider"));
        assertEquals("task-k", out.get("providerTaskId"));
    }

    @Test
    void withoutKeyStaysNotConnected() {
        VideoJobRepository repo = mock(VideoJobRepository.class);
        RunwayClientService runway = mock(RunwayClientService.class);
        EngineStackService stack = mock(EngineStackService.class);
        VideoModelConfigService models = mock(VideoModelConfigService.class);
        when(runway.isConfigured()).thenReturn(false);
        when(stack.videoEngine(any(Tenant.class))).thenReturn("runway");
        when(repo.save(any(VideoJob.class))).thenAnswer(inv -> {
            VideoJob job = inv.getArgument(0);
            job.setId(3L);
            return job;
        });
        when(repo.findByTenantIdOrderByCreatedAtDesc(1L)).thenReturn(Collections.<VideoJob>emptyList());

        VideoJobService service = new VideoJobService(repo, runway, stack, models);
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        Map<String, Object> out = service.create(tenant, "Promo", "hello");
        assertEquals("NOT_CONNECTED", out.get("status"));
        assertEquals(Boolean.FALSE, out.get("providerConnected"));
    }

    private Map<String, Object> createWithEngine(String engine, String model, String taskId) {
        VideoJobRepository repo = mock(VideoJobRepository.class);
        RunwayClientService runway = mock(RunwayClientService.class);
        EngineStackService stack = mock(EngineStackService.class);
        VideoModelConfigService models = mock(VideoModelConfigService.class);
        when(runway.isConfigured()).thenReturn(true);
        when(stack.videoEngine(any(Tenant.class))).thenReturn(engine);
        when(models.resolve(engine)).thenReturn(model);
        when(runway.startTextToVideo(eq("a clinic promo"), eq(model)))
                .thenReturn(TaskStart.ok(taskId, model));
        when(repo.save(any(VideoJob.class))).thenAnswer(inv -> {
            VideoJob job = inv.getArgument(0);
            job.setId(9L);
            return job;
        });

        VideoJobService service = new VideoJobService(repo, runway, stack, models);
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        Map<String, Object> out = service.create(tenant, "Promo", "a clinic promo");
        ArgumentCaptor<VideoJob> captor = ArgumentCaptor.forClass(VideoJob.class);
        verify(repo).save(captor.capture());
        assertEquals(VideoJobStatus.QUEUED, captor.getValue().getStatus());
        return out;
    }
}
