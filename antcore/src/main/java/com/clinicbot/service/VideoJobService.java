package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.VideoJob;
import com.clinicbot.domain.VideoJobStatus;
import com.clinicbot.repository.VideoJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class VideoJobService {

    static final String NOT_CONNECTED_NOTE =
            "No video provider key is stored. Gemini Omni 1.2 Flash, Runway, Kling, and Sora are not connected. No video file was created.";

    private final VideoJobRepository videoJobRepository;

    public VideoJobService(VideoJobRepository videoJobRepository) {
        this.videoJobRepository = videoJobRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> list(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("providerConnected", Boolean.FALSE);
        out.put("note", NOT_CONNECTED_NOTE);
        out.put("jobs", toRows(videoJobRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())));
        return out;
    }

    @Transactional
    public Map<String, Object> create(Tenant tenant, String title, String prompt) {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("A title is required.");
        }
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new IllegalArgumentException("A prompt is required.");
        }
        VideoJob job = new VideoJob();
        job.setTenantId(tenant.getId());
        job.setTitle(title.trim());
        job.setPrompt(prompt.trim());
        job.setStatus(VideoJobStatus.NOT_CONNECTED);
        VideoJob saved = videoJobRepository.save(job);
        Map<String, Object> out = toRow(saved);
        out.put("providerConnected", Boolean.FALSE);
        out.put("note", NOT_CONNECTED_NOTE);
        return out;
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
        row.put("createdAt", job.getCreatedAt());
        return row;
    }
}
