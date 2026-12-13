package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.VideoJob;
import com.clinicbot.domain.VideoJobStatus;
import com.clinicbot.repository.VideoJobRepository;
import com.clinicbot.service.RunwayClientService.TaskStart;
import com.clinicbot.service.RunwayClientService.TaskStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class VideoJobService {

    static final String NOT_CONNECTED_NOTE =
            "No video provider key is stored. Set RUNWAY_API_KEY to use Runway, Seedance, or Kling. "
                    + "Other providers outside Runway Dev are not connected yet.";

    static final String CONNECTED_NOTE =
            "Runway Dev key is connected. Assign Video generation to Runway, Seedance, or Kling, then create a job. "
                    + "Jobs are async — refresh the list to update status.";

    private final VideoJobRepository videoJobRepository;
    private final RunwayClientService runwayClientService;
    private final EngineStackService engineStackService;
    private final VideoModelConfigService videoModelConfigService;

    public VideoJobService(VideoJobRepository videoJobRepository,
                           RunwayClientService runwayClientService,
                           EngineStackService engineStackService,
                           VideoModelConfigService videoModelConfigService) {
        this.videoJobRepository = videoJobRepository;
        this.runwayClientService = runwayClientService;
        this.engineStackService = engineStackService;
        this.videoModelConfigService = videoModelConfigService;
    }

    @Transactional
    public Map<String, Object> list(Tenant tenant) {
        List<VideoJob> jobs = videoJobRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        for (VideoJob job : jobs) {
            refreshIfNeeded(job);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean connected = runwayClientService.isConfigured();
        out.put("providerConnected", Boolean.valueOf(connected));
        out.put("note", connected ? CONNECTED_NOTE : NOT_CONNECTED_NOTE);
        out.put("videoEngine", engineStackService.videoEngine(tenant));
        out.put("jobs", toRows(jobs));
        return out;
    }

    @Transactional
    public Map<String, Object> create(Tenant tenant, String title, String prompt) {
        return create(tenant, title, prompt, null);
    }

    @Transactional
    public Map<String, Object> create(Tenant tenant, String title, String prompt, String engineOverride) {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("A title is required.");
        }
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new IllegalArgumentException("A prompt is required.");
        }
        boolean connected = runwayClientService.isConfigured();
        String engine = resolveEngine(tenant, engineOverride);

        VideoJob job = new VideoJob();
        job.setTenantId(tenant.getId());
        job.setTitle(title.trim());
        job.setPrompt(prompt.trim());
        job.setProvider(engine);

        if (!connected || !isRunwayHosted(engine)) {
            job.setStatus(VideoJobStatus.NOT_CONNECTED);
            job.setFailureMessage(NOT_CONNECTED_NOTE);
            VideoJob saved = videoJobRepository.save(job);
            Map<String, Object> out = toRow(saved);
            out.put("providerConnected", Boolean.FALSE);
            out.put("note", NOT_CONNECTED_NOTE);
            return out;
        }

        String model = resolveModel(engine);
        TaskStart start = runwayClientService.startTextToVideo(prompt.trim(), model);
        if (start.isFailed()) {
            job.setStatus(VideoJobStatus.FAILED);
            job.setFailureMessage(start.getError());
            VideoJob saved = videoJobRepository.save(job);
            Map<String, Object> out = toRow(saved);
            out.put("providerConnected", Boolean.TRUE);
            out.put("note", start.getError());
            return out;
        }

        job.setProviderTaskId(start.getTaskId());
        job.setStatus(VideoJobStatus.QUEUED);
        VideoJob saved = videoJobRepository.save(job);
        Map<String, Object> out = toRow(saved);
        out.put("providerConnected", Boolean.TRUE);
        out.put("note", "Submitted to " + engine + " (" + model + "). Refresh to see progress.");
        return out;
    }

    private void refreshIfNeeded(VideoJob job) {
        if (job == null || job.getProviderTaskId() == null || job.getProviderTaskId().trim().isEmpty()) {
            return;
        }
        if (job.getStatus() != VideoJobStatus.QUEUED && job.getStatus() != VideoJobStatus.RUNNING) {
            return;
        }
        if (!runwayClientService.isConfigured()) {
            return;
        }
        TaskStatus task = runwayClientService.getTask(job.getProviderTaskId());
        if (task.isError() && !task.isFailed()) {
            return;
        }
        if (task.isSucceeded()) {
            job.setStatus(VideoJobStatus.SUCCEEDED);
            job.setOutputUrl(task.getOutputUrl());
            job.setFailureMessage(null);
            videoJobRepository.save(job);
            return;
        }
        if (task.isFailed()) {
            job.setStatus(VideoJobStatus.FAILED);
            job.setFailureMessage(hasText(task.getFailure()) ? task.getFailure() : "Generation failed.");
            videoJobRepository.save(job);
            return;
        }
        if (task.isRunning() && job.getStatus() != VideoJobStatus.RUNNING) {
            job.setStatus(VideoJobStatus.RUNNING);
            videoJobRepository.save(job);
        }
    }

    private String resolveEngine(Tenant tenant, String engineOverride) {
        if (hasText(engineOverride)) {
            return engineOverride.trim().toLowerCase(Locale.ROOT);
        }
        String assigned = engineStackService.videoEngine(tenant);
        if (hasText(assigned)) {
            return assigned.trim().toLowerCase(Locale.ROOT);
        }
        return "runway";
    }

    static boolean isRunwayHosted(String engine) {
        return VideoModelCatalog.isRunwayHosted(engine);
    }

    String resolveModel(String engine) {
        if (videoModelConfigService != null) {
            String configured = videoModelConfigService.resolve(engine);
            if (hasText(configured)) {
                return configured;
            }
        }
        return modelForEngine(engine);
    }

    static String modelForEngine(String engine) {
        String def = VideoModelCatalog.defaultModel(engine);
        return hasText(def) ? def : RunwayClientService.MODEL_RUNWAY;
    }

    private static List<Map<String, Object>> toRows(List<VideoJob> jobs) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (VideoJob job : jobs) {
            rows.add(toRow(job));
        }
        return rows;
    }

    private static Map<String, Object> toRow(VideoJob job) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", job.getId());
        row.put("title", job.getTitle());
        row.put("prompt", job.getPrompt());
        row.put("status", job.getStatus().name());
        row.put("provider", job.getProvider() == null ? "" : job.getProvider());
        row.put("providerTaskId", job.getProviderTaskId() == null ? "" : job.getProviderTaskId());
        row.put("outputUrl", job.getOutputUrl() == null ? "" : job.getOutputUrl());
        row.put("failureMessage", job.getFailureMessage() == null ? "" : job.getFailureMessage());
        row.put("createdAt", job.getCreatedAt());
        return row;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
