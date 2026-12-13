package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.VoiceJob;
import com.clinicbot.domain.VoiceJobStatus;
import com.clinicbot.repository.VoiceJobRepository;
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
public class VoiceJobService {

    static final String NOT_CONNECTED_NOTE =
            "No voice provider key is stored. Set RUNWAY_API_KEY to use Eleven, Seed Audio, or Gemini TTS.";

    static final String CONNECTED_NOTE =
            "Runway Dev key is connected. Assign Voice & audio to an engine, then create a speech job. "
                    + "Jobs are async — refresh the list to update status.";

    private final VoiceJobRepository voiceJobRepository;
    private final RunwayClientService runwayClientService;
    private final EngineStackService engineStackService;
    private final VoiceModelConfigService voiceModelConfigService;

    public VoiceJobService(VoiceJobRepository voiceJobRepository,
                           RunwayClientService runwayClientService,
                           EngineStackService engineStackService,
                           VoiceModelConfigService voiceModelConfigService) {
        this.voiceJobRepository = voiceJobRepository;
        this.runwayClientService = runwayClientService;
        this.engineStackService = engineStackService;
        this.voiceModelConfigService = voiceModelConfigService;
    }

    @Transactional
    public Map<String, Object> list(Tenant tenant) {
        List<VoiceJob> jobs = voiceJobRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        for (VoiceJob job : jobs) {
            refreshIfNeeded(job);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean connected = runwayClientService.isConfigured();
        out.put("providerConnected", Boolean.valueOf(connected));
        out.put("note", connected ? CONNECTED_NOTE : NOT_CONNECTED_NOTE);
        out.put("voiceEngine", engineStackService.voiceEngine(tenant));
        out.put("jobs", toRows(jobs));
        return out;
    }

    @Transactional
    public Map<String, Object> create(Tenant tenant, String title, String prompt, String engineOverride) {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("A title is required.");
        }
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new IllegalArgumentException("A script is required.");
        }
        boolean connected = runwayClientService.isConfigured();
        String engine = resolveEngine(tenant, engineOverride);

        VoiceJob job = new VoiceJob();
        job.setTenantId(tenant.getId());
        job.setTitle(title.trim());
        job.setPrompt(prompt.trim());
        job.setProvider(engine);

        if (!connected || !VoiceModelCatalog.isRunwayHosted(engine)) {
            job.setStatus(VoiceJobStatus.NOT_CONNECTED);
            job.setFailureMessage(NOT_CONNECTED_NOTE);
            VoiceJob saved = voiceJobRepository.save(job);
            Map<String, Object> out = toRow(saved);
            out.put("providerConnected", Boolean.FALSE);
            out.put("note", NOT_CONNECTED_NOTE);
            return out;
        }

        String model = resolveModel(engine);
        TaskStart start = runwayClientService.startTextToSpeech(prompt.trim(), model);
        if (start.isFailed()) {
            job.setStatus(VoiceJobStatus.FAILED);
            job.setFailureMessage(start.getError());
            VoiceJob saved = voiceJobRepository.save(job);
            Map<String, Object> out = toRow(saved);
            out.put("providerConnected", Boolean.TRUE);
            out.put("note", start.getError());
            return out;
        }

        job.setProviderTaskId(start.getTaskId());
        job.setStatus(VoiceJobStatus.QUEUED);
        VoiceJob saved = voiceJobRepository.save(job);
        Map<String, Object> out = toRow(saved);
        out.put("providerConnected", Boolean.TRUE);
        out.put("note", "Submitted to " + engine + " (" + model + "). Refresh to see progress.");
        return out;
    }

    private void refreshIfNeeded(VoiceJob job) {
        if (job == null || job.getProviderTaskId() == null || job.getProviderTaskId().trim().isEmpty()) {
            return;
        }
        if (job.getStatus() != VoiceJobStatus.QUEUED && job.getStatus() != VoiceJobStatus.RUNNING) {
            return;
        }
        if (!runwayClientService.isConfigured()) {
            return;
        }
        TaskStatus task = runwayClientService.getTask(job.getProviderTaskId());
        if (task.isSucceeded()) {
            job.setStatus(VoiceJobStatus.SUCCEEDED);
            job.setOutputUrl(task.getOutputUrl());
            job.setFailureMessage(null);
            voiceJobRepository.save(job);
            return;
        }
        if (task.isFailed()) {
            job.setStatus(VoiceJobStatus.FAILED);
            job.setFailureMessage(hasText(task.getFailure()) ? task.getFailure() : "Speech generation failed.");
            voiceJobRepository.save(job);
            return;
        }
        if (task.isRunning() && job.getStatus() != VoiceJobStatus.RUNNING) {
            job.setStatus(VoiceJobStatus.RUNNING);
            voiceJobRepository.save(job);
        }
    }

    private String resolveEngine(Tenant tenant, String engineOverride) {
        if (hasText(engineOverride)) {
            return engineOverride.trim().toLowerCase(Locale.ROOT);
        }
        String assigned = engineStackService.voiceEngine(tenant);
        if (hasText(assigned)) {
            return assigned.trim().toLowerCase(Locale.ROOT);
        }
        return "eleven";
    }

    String resolveModel(String engine) {
        if (voiceModelConfigService != null) {
            String configured = voiceModelConfigService.resolve(engine);
            if (hasText(configured)) {
                return configured;
            }
        }
        String def = VoiceModelCatalog.defaultModel(engine);
        return hasText(def) ? def : RunwayClientService.MODEL_ELEVEN;
    }

    private static List<Map<String, Object>> toRows(List<VoiceJob> jobs) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (VoiceJob job : jobs) {
            rows.add(toRow(job));
        }
        return rows;
    }

    private static Map<String, Object> toRow(VoiceJob job) {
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
