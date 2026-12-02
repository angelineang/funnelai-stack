package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.springframework.stereotype.Service;

/**
 * Customer-answer chat. Embeddings stay on OpenAI.
 * Claude, Gemini, DeepSeek, Qwen, or Llama on the chat role wins, then the brain role.
 * openai or empty uses OpenAI. Failures do not fall back.
 */
@Service
public class LlmChatService {

    private final EngineStackService engineStackService;
    private final OpenAiClientService openAiClientService;
    private final AnthropicClientService anthropicClientService;
    private final GeminiClientService geminiClientService;
    private final DeepSeekClientService deepSeekClientService;
    private final LlamaClientService llamaClientService;
    private final QwenClientService qwenClientService;

    public LlmChatService(EngineStackService engineStackService,
                          OpenAiClientService openAiClientService,
                          AnthropicClientService anthropicClientService,
                          GeminiClientService geminiClientService,
                          DeepSeekClientService deepSeekClientService,
                          LlamaClientService llamaClientService,
                          QwenClientService qwenClientService) {
        this.engineStackService = engineStackService;
        this.openAiClientService = openAiClientService;
        this.anthropicClientService = anthropicClientService;
        this.geminiClientService = geminiClientService;
        this.deepSeekClientService = deepSeekClientService;
        this.llamaClientService = llamaClientService;
        this.qwenClientService = qwenClientService;
    }

    public OpenAiClientService.LlmResult chat(Tenant tenant, String systemPrompt, String userPrompt) {
        String engine = engineStackService.completionEngine(tenant);
        if ("claude".equals(engine)) {
            return anthropicClientService.chat(systemPrompt, userPrompt);
        }
        if ("gemini".equals(engine)) {
            return geminiClientService.chat(systemPrompt, userPrompt);
        }
        if ("deepseek".equals(engine)) {
            return deepSeekClientService.chat(systemPrompt, userPrompt);
        }
        if ("qwen".equals(engine)) {
            return qwenClientService.chat(systemPrompt, userPrompt);
        }
        if ("llama".equals(engine)) {
            return llamaClientService.chat(systemPrompt, userPrompt);
        }
        if ("openai".equals(engine)) {
            return openAiClientService.chat(systemPrompt, userPrompt);
        }
        return new OpenAiClientService.LlmResult(
                engine + " chat failed: that engine is not available.", 0, true);
    }
}
