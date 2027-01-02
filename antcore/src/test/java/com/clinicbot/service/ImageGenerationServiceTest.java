package com.clinicbot.service;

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
        GeneratedImageRepository repo = mock(GeneratedImageRepository.class);
        when(repo.countByTenantIdAndCreatedAtGreaterThanEqual(any(), any())).thenReturn(0L);
        return new ImageGenerationService(mock(RestTemplate.class), props, repo,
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
