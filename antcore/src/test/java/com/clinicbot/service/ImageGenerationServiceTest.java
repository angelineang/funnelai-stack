package com.clinicbot.service;

import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.RunwareProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GeneratedImageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ImageGenerationServiceTest {

    private ImageGenerationService service(RunwareProperties props) {
        return service(new GeminiProperties(), props);
    }

    private ImageGenerationService service(GeminiProperties gemini, RunwareProperties props) {
        GeneratedImageRepository repo = mock(GeneratedImageRepository.class);
        when(repo.countByTenantIdAndCreatedAtGreaterThanEqual(any(), any())).thenReturn(0L);
        return new ImageGenerationService(mock(RestTemplate.class), gemini, props, repo,
                mock(KnowledgeFileStore.class));
    }

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(7L);
        return t;
    }

    @Test
    void offByDefaultAndAllowlistRequired() {
        RunwareProperties props = new RunwareProperties();
        ImageGenerationService svc = service(props);
        assertFalse(props.configuredFor("generate"));
        assertTrue(String.valueOf(svc.status(tenant()).get("note")).contains("not set up"));
        // Key + flag alone are not enough: model must be allowlisted.
        props.setApiKey("test-key");
        props.setEnabled(true);
        props.setModelGenerate("runware:101@1");
        assertFalse(props.configuredFor("generate"));
        props.setModels("runware:101@1");
        assertTrue(props.configuredFor("generate"));
        assertFalse(props.configuredFor("upscale"));
    }

    @Test
    void geminiIsDefaultWhenExistingKeyPresent() {
        GeminiProperties gemini = new GeminiProperties();
        gemini.setApiKey("existing-key");
        ImageGenerationService svc = service(gemini, new RunwareProperties());
        assertEquals("gemini", svc.status(tenant()).get("provider"));
        assertEquals(Boolean.TRUE, svc.status(tenant()).get("configured"));
        java.util.Map ops = (java.util.Map) svc.status(tenant()).get("operations");
        assertEquals(Boolean.TRUE, ops.get("generate"));
        assertEquals(Boolean.TRUE, ops.get("edit"));
        assertEquals(Boolean.TRUE, ops.get("resize"));
        // No Runware: remove-background/upscale stay honestly off.
        assertEquals(Boolean.FALSE, ops.get("removeBackground"));
        assertEquals(Boolean.FALSE, ops.get("upscale"));
        assertEquals("gemini-2.5-flash-image", gemini.getImageModel());
    }

    @Test
    void geminiResponseParsingAndAspect() {
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G'};
        String b64 = java.util.Base64.getEncoder().encodeToString(png);
        byte[] out = ImageGenerationService.geminiImageBytes(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"ok\"},{\"inlineData\":{\"mimeType\":\"image/png\",\"data\":\""
                        + b64 + "\"}}]}}]}");
        assertEquals(4, out.length);
        assertEquals(".png", ImageGenerationService.extensionOf(out));
        assertEquals(null, ImageGenerationService.geminiImageBytes("{\"candidates\":[]}"));
        assertEquals(null, ImageGenerationService.geminiImageBytes("not-json"));
        assertEquals("4:5", ImageGenerationService.aspectFor("4:5"));
        assertEquals("1:1", ImageGenerationService.aspectFor("bogus"));
    }

    @Test
    void generateWhenNotConfiguredIsPlainAndFree() {
        ImageGenerationService svc = service(new RunwareProperties());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> svc.generate(tenant(), "SOCIAL", "generate", "a clinic promo", "1:1", null));
        assertTrue(ex.getMessage().contains("not set up"));
        assertTrue(ex.getMessage().contains("Nothing was generated or charged"));
    }

    @Test
    void operationAndSizeMapping() {
        assertEquals("generate", ImageGenerationService.cleanOperation(null));
        assertEquals("edit", ImageGenerationService.cleanOperation("edit"));
        assertEquals("resize", ImageGenerationService.cleanOperation("resize"));
        assertEquals("removeBackground", ImageGenerationService.cleanOperation("removeBackground"));
        assertThrows(IllegalArgumentException.class,
                () -> ImageGenerationService.cleanOperation("video"));
        assertEquals(1024, ImageGenerationService.sizeFor("1:1")[0]);
        assertEquals(1280, ImageGenerationService.sizeFor("4:5")[1]);
        assertEquals(1920, ImageGenerationService.sizeFor("9:16")[1]);
    }

    @Test
    void responseParsing() {
        assertEquals("https://img.example/a.jpg", ImageGenerationService.imageUrlOf(
                "{\"data\":[{\"taskType\":\"imageInference\",\"imageURL\":\"https://img.example/a.jpg\"}]}"));
        assertEquals("", ImageGenerationService.imageUrlOf("{\"errors\":[{\"message\":\"no\"}],\"data\":[]}"));
        assertEquals("", ImageGenerationService.imageUrlOf("not-json"));
        assertEquals("", ImageGenerationService.imageUrlOf(null));
    }
}
