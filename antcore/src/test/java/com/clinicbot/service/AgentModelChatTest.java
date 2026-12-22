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
        when(openai.chat("system", "user")).thenReturn(new OpenAiClientService.LlmResult("from chatgpt", 3));

        LlmChatService chat = new LlmChatService(stack, openai, mock(AnthropicClientService.class),
                mock(GeminiClientService.class), mock(DeepSeekClientService.class),
                mock(LlamaClientService.class), qwen);
        OpenAiClientService.LlmResult result = chat.chat(new Tenant(), "system", "user", "azure-openai");

        assertEquals("from chatgpt", result.getContent());
        verify(openai).chat("system", "user");
        verify(qwen, never()).chat(anyString(), anyString());
        verify(stack, never()).completionEngine(any(Tenant.class));
    }

    @Test
    void storedAzureOpenAiUsesTheCompanyChatGptKey() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        CompanyModelKeyService keys = mock(CompanyModelKeyService.class);
        when(keys.secret(7L, "openai")).thenReturn("sk-company-openai");
        when(openai.chat("system", "user", "sk-company-openai"))
                .thenReturn(new OpenAiClientService.LlmResult("from chatgpt", 4));

        LlmChatService chat = new LlmChatService(stack, openai, mock(AnthropicClientService.class),
                mock(GeminiClientService.class), mock(DeepSeekClientService.class),
                mock(LlamaClientService.class), mock(QwenClientService.class), keys);
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setLlmMode(com.clinicbot.domain.LlmMode.BYOK);
        OpenAiClientService.LlmResult result = chat.chat(tenant, "system", "user", "AZURE_OPENAI");

        assertEquals("from chatgpt", result.getContent());
        verify(openai).chat("system", "user", "sk-company-openai");
        verify(stack, never()).completionEngine(any(Tenant.class));
    }

    @Test
    void nextRouteModelAnswersWhenGeminiDoesNot() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        AnthropicClientService anthropic = mock(AnthropicClientService.class);
        GeminiClientService gemini = mock(GeminiClientService.class);
        when(gemini.chat("system", "user")).thenReturn(new OpenAiClientService.LlmResult(
                "Gemini chat failed: the provider did not respond.", 0, true));
        when(anthropic.chat("system", "user")).thenReturn(new OpenAiClientService.LlmResult("from claude", 2));

        LlmChatService chat = new LlmChatService(stack, openai, anthropic, gemini,
                mock(DeepSeekClientService.class), mock(LlamaClientService.class),
                mock(QwenClientService.class));
        OpenAiClientService.LlmResult result = chat.chatRouted(
                new Tenant(), "system", "user", null, "[image] hello", null);

        assertEquals("from claude", result.getContent());
        assertEquals("claude", result.getProvider());
        verify(openai, never()).chat(anyString(), anyString());
    }
}
