package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentModelChatTest {

    @Test
    void agentProviderIsUsedInsteadOfTheCompanyEngine() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        QwenClientService qwen = mock(QwenClientService.class);
        when(openai.chat("system", "user")).thenReturn(new OpenAiClientService.LlmResult("from azure", 3));

        LlmChatService chat = new LlmChatService(stack, openai, mock(AnthropicClientService.class),
                mock(GeminiClientService.class), mock(DeepSeekClientService.class),
                mock(LlamaClientService.class), qwen);
        OpenAiClientService.LlmResult result = chat.chat(new Tenant(), "system", "user", "azure-openai");

        assertEquals("from azure", result.getContent());
        verify(openai).chat("system", "user");
        verify(qwen, never()).chat(anyString(), anyString());
        verify(stack, never()).completionEngine(any(Tenant.class));
    }
}
