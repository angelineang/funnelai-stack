package com.clinicbot.service;

import com.clinicbot.config.RunwareProperties;
import com.clinicbot.domain.GeneratedImage;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GeneratedImageRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runware Phase 1 image studio for Social Publisher + Manage ads.
 * Generate / remove background / upscale produce a PENDING preview; the
 * owner must Approve (copies into tenant storage, public token URL) or
 * Discard before anything attaches to a post/ad. Ads stay paused —
 * attaching an approved image never spends. Disabled / no key / model
 * not allowlisted = honest not-configured, never a fake image.
 */
@Service
public class ImageGenerationService {

    private static final Logger log = LoggerFactory.getLogger(ImageGenerationService.class);
    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    private final RestTemplate restTemplate;
    private final RunwareProperties properties;
    private final GeneratedImageRepository repository;
    private final KnowledgeFileStore fileStore;
    private final ObjectMapper mapper = new ObjectMapper();
    /** Duplicate-click guard: one in-flight generation per tenant+request. */
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    public ImageGenerationService(RestTemplate restTemplate, RunwareProperties properties,
                                  GeneratedImageRepository repository, KnowledgeFileStore fileStore) {
        this.restTemplate = restTemplate;
        this.properties = properties;
        this.repository = repository;
        this.fileStore = fileStore;
    }

    public Map<String, Object> status(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean gen = properties.configuredFor("generate");
        out.put("provider", "runware");
        out.put("enabled", properties.isEnabled());
        out.put("configured", gen);
        out.put("operations", operations());
        out.put("costRmPerImage", properties.getCostRmPerImage());
        out.put("dailyQuota", properties.getDailyQuota());
        out.put("usedToday", usedToday(tenant));
        out.put("note", gen
                ? "AI image studio is on. Every image needs your approval before it is used."
                : "AI image studio is not set up yet. It turns on once the image provider key and an approved model are added on the server.");
        return out;
    }

    private Map<String, Object> operations() {
        Map<String, Object> ops = new LinkedHashMap<String, Object>();
        ops.put("generate", properties.configuredFor("generate"));
        ops.put("removeBackground", properties.configuredFor("removeBackground"));
        ops.put("upscale", properties.configuredFor("upscale"));
        return ops;
    }

    long usedToday(Tenant tenant) {
        Instant start = LocalDate.now(KL).atStartOfDay(KL).toInstant();
        return repository.countByTenantIdAndCreatedAtGreaterThanEqual(tenant.getId(), start);
    }

    static String cleanOperation(String op) {
        if (op == null) return "generate";
        String v = op.trim();
        if ("generate".equals(v) || "removeBackground".equals(v) || "upscale".equals(v)) return v;
        throw new IllegalArgumentException("Choose generate, remove background, or upscale.");
    }

    static int[] sizeFor(String size) {
        if ("4:5".equals(size)) return new int[]{1024, 1280};
        if ("9:16".equals(size)) return new int[]{1080, 1920};
        if ("16:9".equals(size)) return new int[]{1920, 1080};
        return new int[]{1024, 1024};
    }

    public Map<String, Object> generate(Tenant tenant, String surface, String operation,
                                        String prompt, String size, String sourceUrl) {
        String op = cleanOperation(operation);
        String surf = "ADS".equalsIgnoreCase(surface == null ? "" : surface.trim()) ? "ADS" : "SOCIAL";
        if (!properties.configuredFor(op)) {
            throw new IllegalArgumentException(
                    "AI image studio is not set up yet for this. Nothing was generated or charged.");
        }
        String text = prompt == null ? "" : prompt.trim();
        if ("generate".equals(op) && text.isEmpty()) {
            throw new IllegalArgumentException("Describe the image you want first.");
        }
        if (!"generate".equals(op) && (sourceUrl == null || !sourceUrl.trim().startsWith("http"))) {
            throw new IllegalArgumentException("Add the image link to work on first.");
        }
        if (usedToday(tenant) >= Math.max(1, properties.getDailyQuota())) {
            throw new IllegalArgumentException("Today's image limit for your company is reached. Try again tomorrow.");
        }
        String guard = tenant.getId() + "|" + surf + "|" + op + "|" + text + "|" + size + "|" + sourceUrl;
        if (!inFlight.add(guard)) {
            throw new IllegalArgumentException("That image is already being made. Wait for the preview.");
        }
        try {
            int[] wh = sizeFor(size);
            String url = callRunware(op, text, wh[0], wh[1], sourceUrl == null ? null : sourceUrl.trim());
            GeneratedImage img = new GeneratedImage();
            img.setTenantId(tenant.getId());
            img.setSurface(surf);
            img.setOperation(op);
            img.setPrompt(text.isEmpty() ? null : text);
            img.setModel(properties.modelFor(op));
            img.setWidth(wh[0]);
            img.setHeight(wh[1]);
            img.setProviderUrl(url);
            img.setStatus("PENDING");
            img.setCostRm(properties.getCostRmPerImage());
            img.setCreatedAt(Instant.now());
            return view(repository.save(img));
        } finally {
            inFlight.remove(guard);
        }
    }

    String callRunware(String op, String prompt, int width, int height, String sourceUrl) {
        ObjectNode task = mapper.createObjectNode();
        task.put("taskType", "generate".equals(op) ? "imageInference" : op);
        task.put("taskUUID", UUID.randomUUID().toString());
        task.put("model", properties.modelFor(op));
        if ("generate".equals(op)) {
            task.put("positivePrompt", prompt);
            task.put("width", width);
            task.put("height", height);
            task.put("numberResults", 1);
        } else {
            task.put("inputImage", sourceUrl);
        }
        task.put("outputType", "URL");
        task.put("outputFormat", "JPG");
        ArrayNode body = mapper.createArrayNode();
        body.add(task);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(properties.getApiKey().trim());
        String base = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        try {
            ResponseEntity<String> response = restTemplate.exchange(base, HttpMethod.POST,
                    new HttpEntity<String>(mapper.writeValueAsString(body), headers), String.class);
            String url = imageUrlOf(response.getBody());
            if (url.isEmpty()) {
                throw new IllegalArgumentException("The image could not be made. Please try again.");
            }
            return url;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("runware {} failed: {}", op, ex.getClass().getSimpleName());
            throw new IllegalArgumentException("The image could not be made. Please try again.");
        }
    }

    /** First image URL in a Runware response; empty when none/error. */
    static String imageUrlOf(String json) {
        if (json == null || json.trim().isEmpty()) return "";
        try {
            JsonNode data = new ObjectMapper().readTree(json).path("data");
            if (!data.isArray()) return "";
            for (JsonNode row : data) {
                for (String field : new String[]{"imageURL", "imageUrl", "url"}) {
                    String v = row.path(field).asText("");
                    if (v.startsWith("http")) return v;
                }
            }
            return "";
        } catch (Exception ex) {
            return "";
        }
    }

    public Map<String, Object> approve(Tenant tenant, Long id) {
        GeneratedImage img = owned(tenant, id);
        if ("APPROVED".equals(img.getStatus())) return view(img);
        if (!"PENDING".equals(img.getStatus())) {
            throw new IllegalArgumentException("That image was discarded. Generate a new one.");
        }
        byte[] bytes;
        try {
            bytes = restTemplate.getForObject(img.getProviderUrl(), byte[].class);
        } catch (Exception ex) {
            throw new IllegalArgumentException("That preview expired. Generate it again.");
        }
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("That preview expired. Generate it again.");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        String key = fileStore.save(tenant.getId(), "generated-images", token + ".jpg", bytes);
        img.setStorageKey(key);
        img.setPublicToken(token);
        img.setStatus("APPROVED");
        img.setDecidedAt(Instant.now());
        return view(repository.save(img));
    }

    public Map<String, Object> discard(Tenant tenant, Long id) {
        GeneratedImage img = owned(tenant, id);
        if ("PENDING".equals(img.getStatus())) {
            img.setStatus("DISCARDED");
            img.setDecidedAt(Instant.now());
            repository.save(img);
        }
        return view(img);
    }

    public List<Map<String, Object>> history(Tenant tenant) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (GeneratedImage img : repository.findTop50ByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            out.add(view(img));
        }
        return out;
    }

    /** Approved image bytes by public token, or null. */
    public byte[] publicBytes(String token) {
        if (token == null || token.trim().isEmpty()) return null;
        GeneratedImage img = repository.findByPublicToken(token.trim());
        if (img == null || !"APPROVED".equals(img.getStatus()) || img.getStorageKey() == null) return null;
        try {
            return fileStore.read(img.getStorageKey());
        } catch (Exception ex) {
            return null;
        }
    }

    private GeneratedImage owned(Tenant tenant, Long id) {
        GeneratedImage img = id == null ? null : repository.findById(id).orElse(null);
        if (img == null || !tenant.getId().equals(img.getTenantId())) {
            throw new IllegalArgumentException("That image was not found for your company.");
        }
        return img;
    }

    static Map<String, Object> view(GeneratedImage img) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", img.getId());
        out.put("surface", img.getSurface());
        out.put("operation", img.getOperation());
        out.put("prompt", img.getPrompt());
        out.put("status", img.getStatus());
        out.put("width", img.getWidth());
        out.put("height", img.getHeight());
        out.put("costRm", img.getCostRm());
        out.put("createdAt", img.getCreatedAt() == null ? null : img.getCreatedAt().toString());
        out.put("previewUrl", "APPROVED".equals(img.getStatus()) && img.getPublicToken() != null
                ? "/api/images/public/" + img.getPublicToken() : img.getProviderUrl());
        out.put("approvedUrl", "APPROVED".equals(img.getStatus()) && img.getPublicToken() != null
                ? "/api/images/public/" + img.getPublicToken() : null);
        return out;
    }
}
