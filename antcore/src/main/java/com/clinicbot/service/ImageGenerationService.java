package com.clinicbot.service;

import com.clinicbot.config.GeminiProperties;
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
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI image studio for Social Publisher + Manage ads. Default provider
 * is Gemini image generation on the existing GEMINI_API_KEY (generate /
 * edit / resize); Runware stays an optional disabled fallback for
 * remove-background / upscale only when explicitly configured.
 * Every result is a PENDING preview in tenant storage; the owner must
 * Approve or Discard before anything attaches to a post/ad. Ads stay
 * paused — attaching an approved image never spends. No key / not
 * configured = honest not-configured, never a fake image.
 */
@Service
public class ImageGenerationService {

    private static final Logger log = LoggerFactory.getLogger(ImageGenerationService.class);
    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    private final RestTemplate restTemplate;
    private final GeminiProperties gemini;
    private final RunwareProperties properties;
    private final GeneratedImageRepository repository;
    private final KnowledgeFileStore fileStore;
    private final ObjectMapper mapper = new ObjectMapper();
    /** Duplicate-click guard: one in-flight generation per tenant+request. */
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    public ImageGenerationService(RestTemplate restTemplate, GeminiProperties gemini,
                                  RunwareProperties properties,
                                  GeneratedImageRepository repository, KnowledgeFileStore fileStore) {
        this.restTemplate = restTemplate;
        this.gemini = gemini;
        this.properties = properties;
        this.repository = repository;
        this.fileStore = fileStore;
    }

    /** Gemini first (existing key); Runware only if Gemini is off/absent. */
    String provider() {
        if (gemini.imageConfigured()) return "gemini";
        if (properties.configuredFor("generate") || properties.configuredFor("removeBackground")
                || properties.configuredFor("upscale")) return "runware";
        return "none";
    }

    boolean configuredFor(String op) {
        if ("generate".equals(op) || "edit".equals(op) || "resize".equals(op)) {
            return gemini.imageConfigured() || ("generate".equals(op) && properties.configuredFor(op));
        }
        return properties.configuredFor(op);
    }

    private int dailyQuota() {
        return "gemini".equals(provider()) ? gemini.getImageDailyQuota() : properties.getDailyQuota();
    }

    private double costRm() {
        return "gemini".equals(provider()) ? gemini.getImageCostRmPerImage()
                : properties.getCostRmPerImage();
    }

    public Map<String, Object> status(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean gen = configuredFor("generate");
        out.put("provider", provider());
        out.put("enabled", gen);
        out.put("configured", gen);
        out.put("operations", operations());
        out.put("costRmPerImage", costRm());
        out.put("dailyQuota", dailyQuota());
        out.put("usedToday", usedToday(tenant));
        out.put("note", gen
                ? "AI image studio is on (Gemini). Every image needs your approval before it is used."
                : "AI image studio is not set up yet. It turns on once the Gemini key is added on the server.");
        return out;
    }

    private Map<String, Object> operations() {
        Map<String, Object> ops = new LinkedHashMap<String, Object>();
        ops.put("generate", configuredFor("generate"));
        ops.put("edit", configuredFor("edit"));
        ops.put("resize", configuredFor("resize"));
        ops.put("removeBackground", configuredFor("removeBackground"));
        ops.put("upscale", configuredFor("upscale"));
        return ops;
    }

    long usedToday(Tenant tenant) {
        Instant start = LocalDate.now(KL).atStartOfDay(KL).toInstant();
        return repository.countByTenantIdAndCreatedAtGreaterThanEqual(tenant.getId(), start);
    }

    static String cleanOperation(String op) {
        if (op == null) return "generate";
        String v = op.trim();
        if ("generate".equals(v) || "edit".equals(v) || "resize".equals(v)
                || "removeBackground".equals(v) || "upscale".equals(v)) return v;
        throw new IllegalArgumentException("Choose generate, edit, or resize.");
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
        if (!configuredFor(op)) {
            throw new IllegalArgumentException(
                    "AI image studio is not set up yet for this. Nothing was generated or charged.");
        }
        String text = prompt == null ? "" : prompt.trim();
        if (("generate".equals(op) || "edit".equals(op)) && text.isEmpty()) {
            throw new IllegalArgumentException("Describe the image you want first.");
        }
        if (!"generate".equals(op) && (sourceUrl == null || !sourceUrl.trim().startsWith("http"))) {
            throw new IllegalArgumentException("Add the image link to work on first.");
        }
        if (usedToday(tenant) >= Math.max(1, dailyQuota())) {
            throw new IllegalArgumentException("Today's image limit for your company is reached. Try again tomorrow.");
        }
        String guard = tenant.getId() + "|" + surf + "|" + op + "|" + text + "|" + size + "|" + sourceUrl;
        if (!inFlight.add(guard)) {
            throw new IllegalArgumentException("That image is already being made. Wait for the preview.");
        }
        try {
            int[] wh = sizeFor(size);
            GeneratedImage img = new GeneratedImage();
            img.setTenantId(tenant.getId());
            img.setSurface(surf);
            img.setOperation(op);
            img.setPrompt(text.isEmpty() ? null : text);
            img.setWidth(wh[0]);
            img.setHeight(wh[1]);
            img.setStatus("PENDING");
            img.setCostRm(costRm());
            img.setCreatedAt(Instant.now());
            boolean useGemini = gemini.imageConfigured()
                    && ("generate".equals(op) || "edit".equals(op) || "resize".equals(op));
            if (useGemini) {
                byte[] bytes = callGemini(op, text, aspectFor(size),
                        sourceUrl == null ? null : sourceUrl.trim());
                String token = UUID.randomUUID().toString().replace("-", "");
                img.setModel(gemini.getImageModel().trim());
                img.setStorageKey(fileStore.save(tenant.getId(), "generated-images",
                        token + extensionOf(bytes), bytes));
                img.setPublicToken(token);
            } else {
                img.setModel(properties.modelFor(op));
                img.setProviderUrl(callRunware(op, text, wh[0], wh[1],
                        sourceUrl == null ? null : sourceUrl.trim()));
            }
            return view(repository.save(img));
        } finally {
            inFlight.remove(guard);
        }
    }

    static String aspectFor(String size) {
        if ("4:5".equals(size) || "9:16".equals(size) || "16:9".equals(size)) return size;
        return "1:1";
    }

    static String extensionOf(byte[] bytes) {
        if (bytes != null && bytes.length > 4
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P') return ".png";
        if (bytes != null && bytes.length > 12
                && bytes[0] == 'R' && bytes[8] == 'W') return ".webp";
        return ".jpg";
    }

    /** Gemini generateContent image call on the existing GEMINI_API_KEY. */
    byte[] callGemini(String op, String prompt, String aspect, String sourceUrl) {
        try {
            ObjectNode body = mapper.createObjectNode();
            ArrayNode parts = body.putArray("contents").addObject()
                    .put("role", "user").putArray("parts");
            String instruction = prompt;
            if ("resize".equals(op)) {
                instruction = "Recreate this exact image in " + aspect
                        + " aspect ratio. Keep the same subject, style, colours and composition; "
                        + "extend or crop the background naturally. "
                        + (prompt == null ? "" : prompt);
            } else if ("edit".equals(op)) {
                instruction = "Edit this image: " + prompt
                        + " Keep everything else unchanged.";
            }
            parts.addObject().put("text", instruction);
            if (!"generate".equals(op)) {
                ResponseEntity<byte[]> src = restTemplate.getForEntity(sourceUrl, byte[].class);
                byte[] srcBytes = src.getBody();
                if (srcBytes == null || srcBytes.length == 0 || srcBytes.length > 7 * 1024 * 1024) {
                    throw new IllegalArgumentException(
                            "That image link could not be used. Try a smaller image under 7MB.");
                }
                String mime = src.getHeaders().getContentType() == null ? ""
                        : src.getHeaders().getContentType().toString();
                if (!mime.startsWith("image/")) mime = "image/jpeg";
                ObjectNode inline = parts.addObject().putObject("inlineData");
                inline.put("mimeType", mime.split(";")[0].trim());
                inline.put("data", Base64.getEncoder().encodeToString(srcBytes));
            }
            ObjectNode gen = body.putObject("generationConfig");
            ArrayNode modalities = gen.putArray("responseModalities");
            modalities.add("TEXT"); modalities.add("IMAGE");
            gen.putObject("imageConfig").put("aspectRatio", aspect);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-goog-api-key", gemini.getApiKey().trim());
            String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                    + gemini.getImageModel().trim() + ":generateContent";
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(mapper.writeValueAsString(body), headers), String.class);
            byte[] bytes = geminiImageBytes(response.getBody());
            if (bytes == null || bytes.length == 0) {
                throw new IllegalArgumentException(
                        "The image could not be made. Try a different description.");
            }
            return bytes;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("gemini image {} failed: {}", op, ex.getClass().getSimpleName());
            throw new IllegalArgumentException("The image could not be made. Please try again.");
        }
    }

    /** First inline image in a Gemini response; null when none/blocked. */
    static byte[] geminiImageBytes(String json) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            JsonNode parts = new ObjectMapper().readTree(json)
                    .path("candidates").path(0).path("content").path("parts");
            if (!parts.isArray()) return null;
            for (JsonNode part : parts) {
                String data = part.path("inlineData").path("data").asText("");
                if (data.isEmpty()) data = part.path("inline_data").path("data").asText("");
                if (!data.isEmpty()) return Base64.getDecoder().decode(data);
            }
            return null;
        } catch (Exception ex) {
            return null;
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
        if (img.getStorageKey() != null && img.getPublicToken() != null) {
            img.setStatus("APPROVED");
            img.setDecidedAt(Instant.now());
            return view(repository.save(img));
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
        String key = fileStore.save(tenant.getId(), "generated-images", token + extensionOf(bytes), bytes);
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

    /** Preview/approved image bytes by unguessable token, or null. */
    public byte[] publicBytes(String token) {
        if (token == null || token.trim().isEmpty()) return null;
        GeneratedImage img = repository.findByPublicToken(token.trim());
        if (img == null || "DISCARDED".equals(img.getStatus()) || img.getStorageKey() == null) return null;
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
        out.put("previewUrl", img.getPublicToken() != null && !"DISCARDED".equals(img.getStatus())
                ? "/api/images/public/" + img.getPublicToken() : img.getProviderUrl());
        out.put("approvedUrl", "APPROVED".equals(img.getStatus()) && img.getPublicToken() != null
                ? "/api/images/public/" + img.getPublicToken() : null);
        return out;
    }
}
