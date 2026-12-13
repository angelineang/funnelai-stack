package com.clinicbot.service;

import com.clinicbot.config.AnthropicProperties;
import com.clinicbot.config.DeepSeekProperties;
import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.GrokProperties;
import com.clinicbot.config.LlamaProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.QwenProperties;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.repository.CompanyModelKeyRepository;
import com.clinicbot.repository.PlatformSettingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmModelConfigServiceTest {

    private PlatformSettingRepository platformSettingRepository;
    private LlmModelConfigService service;
    private AnthropicProperties anthropicProperties;

    @BeforeEach
    void setUp() {
        platformSettingRepository = mock(PlatformSettingRepository.class);
        CompanyModelKeyRepository companyModelKeyRepository = mock(CompanyModelKeyRepository.class);
        anthropicProperties = new AnthropicProperties();
        anthropicProperties.setModel("claude-env-default");
        OpenAiProperties openAi = new OpenAiProperties();
        openAi.setChatModel("gpt-env");
        service = new LlmModelConfigService(
                platformSettingRepository,
                companyModelKeyRepository,
                new ObjectMapper(),
                openAi,
                anthropicProperties,
                new GeminiProperties(),
                new DeepSeekProperties(),
                new QwenProperties(),
                new LlamaProperties(),
                new GrokProperties());
    }

    @Test
    void resolveUsesEnvWhenDatabaseEmpty() {
        when(platformSettingRepository.findById(Long.valueOf(PlatformSetting.ROW_ID)))
                .thenReturn(Optional.empty());
        assertEquals("claude-env-default", service.resolve("claude", null));
    }

    @Test
    void saveAndResolvePlatformOverride() {
        when(platformSettingRepository.findById(Long.valueOf(PlatformSetting.ROW_ID)))
                .thenReturn(Optional.empty());
        when(platformSettingRepository.save(any(PlatformSetting.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, String> updates = new HashMap<String, String>();
        updates.put("claude", "claude-haiku-4-5");
        service.savePlatformModels(updates);

        PlatformSetting stored = new PlatformSetting();
        stored.setId(Long.valueOf(PlatformSetting.ROW_ID));
        stored.setLlmModels("{\"claude\":\"claude-haiku-4-5\"}");
        when(platformSettingRepository.findById(Long.valueOf(PlatformSetting.ROW_ID)))
                .thenReturn(Optional.of(stored));

        assertEquals("claude-haiku-4-5", service.resolve("claude", null));
        assertEquals("database", service.platformModelsView().stream()
                .filter(row -> "claude".equals(row.get("provider")))
                .findFirst().get().get("source"));
        verify(platformSettingRepository).save(any(PlatformSetting.class));
    }

    @Test
    void blankClearsOverride() {
        PlatformSetting existing = new PlatformSetting();
        existing.setId(Long.valueOf(PlatformSetting.ROW_ID));
        existing.setLlmModels("{\"claude\":\"claude-haiku-4-5\"}");
        when(platformSettingRepository.findById(Long.valueOf(PlatformSetting.ROW_ID)))
                .thenReturn(Optional.of(existing));
        when(platformSettingRepository.save(any(PlatformSetting.class))).thenAnswer(inv -> inv.getArgument(0));

        service.savePlatformModels(Collections.singletonMap("claude", ""));
        assertEquals(null, existing.getLlmModels());
    }
}
