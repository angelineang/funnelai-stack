package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Customer-answer chat. Embeddings stay on the platform OpenAI key.
 * Claude, Gemini, DeepSeek, Qwen, or Llama on the chat role wins, then the brain role.
 * openai or empty uses OpenAI. A company key for that provider is used when one is saved.
 * Failures do not fall back to another key or provider.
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
    private final GrokClientService grokClientService;
    private final CompanyModelKeyService companyModelKeyService;
    private final RoutingRuleService routingRuleService;

    public LlmChatService(EngineStackService engineStackService,
                          OpenAiClientService openAiClientService,
                          AnthropicClientService anthropicClientService,
                          GeminiClientService geminiClientService,
                          DeepSeekClientService deepSeekClientService,
                          LlamaClientService llamaClientService,
                          QwenClientService qwenClientService) {
        this(engineStackService, openAiClientService, anthropicClientService, geminiClientService,
                deepSeekClientService, llamaClientService, qwenClientService, null, null, null);
    }

    public LlmChatService(EngineStackService engineStackService,
                          OpenAiClientService openAiClientService,
                          AnthropicClientService anthropicClientService,
                          GeminiClientService geminiClientService,
                          DeepSeekClientService deepSeekClientService,
                          LlamaClientService llamaClientService,
                          QwenClientService qwenClientService,
                          CompanyModelKeyService companyModelKeyService) {
        this(engineStackService, openAiClientService, anthropicClientService, geminiClientService,
                deepSeekClientService, llamaClientService, qwenClientService, null, companyModelKeyService, null);
    }

    public LlmChatService(EngineStackService engineStackService,
                          OpenAiClientService openAiClientService,
                          AnthropicClientService anthropicClientService,
                          GeminiClientService geminiClientService,
                          DeepSeekClientService deepSeekClientService,
                          LlamaClientService llamaClientService,
                          QwenClientService qwenClientService,
                          GrokClientService grokClientService,
                          CompanyModelKeyService companyModelKeyService) {
        this(engineStackService, openAiClientService, anthropicClientService, geminiClientService,
                deepSeekClientService, llamaClientService, qwenClientService, grokClientService,
                companyModelKeyService, null);
    }

    @Autowired
    public LlmChatService(EngineStackService engineStackService,
                          OpenAiClientService openAiClientService,
                          AnthropicClientService anthropicClientService,
                          GeminiClientService geminiClientService,
                          DeepSeekClientService deepSeekClientService,
                          LlamaClientService llamaClientService,
                          QwenClientService qwenClientService,
                          GrokClientService grokClientService,
                          CompanyModelKeyService companyModelKeyService,
                          RoutingRuleService routingRuleService) {
        this.engineStackService = engineStackService;
        this.openAiClientService = openAiClientService;
        this.anthropicClientService = anthropicClientService;
        this.geminiClientService = geminiClientService;
        this.deepSeekClientService = deepSeekClientService;
        this.llamaClientService = llamaClientService;
        this.qwenClientService = qwenClientService;
        this.grokClientService = grokClientService;
        this.companyModelKeyService = companyModelKeyService;
        this.routingRuleService = routingRuleService;
    }

    /**
     * Routes one message through the model rule engine.
     *
     * No company keys → the company uses the platform models; the pinned agent
     * provider is ignored and the rule engine chooses from gemini/openai/claude.
     *
     * Company has own keys → only those models are in the pool; the pinned agent
     * provider is used if it is in the pool, otherwise the rule engine picks
     * the best available model from the pool for this message type.
     */
    public OpenAiClientService.LlmResult chatRouted(Tenant tenant, String systemPrompt, String userPrompt, String pinned) {
        List<String> enabled = companyModelKeyService == null || tenant == null
                ? java.util.Collections.<String>emptyList()
                : companyModelKeyService.enabled(tenant.getId());
        String engine;
        String industry = tenant != null ? tenant.getIndustryTemplate() : null;
        ModelRuleEngine ruleEngine = routingRuleService != null ? routingRuleService.engine() : ModelRuleEngine.DEFAULT;
        if (enabled.isEmpty()) {
            engine = ruleEngine.decide(userPrompt, null, industry);
        } else {
            String named = providerEngine(pinned);
            engine = enabled.contains(named) ? named : ruleEngine.decide(userPrompt, enabled, industry);
        }
        return chat(tenant, systemPrompt, userPrompt, engine);
    }

    public OpenAiClientService.LlmResult chat(Tenant tenant, String systemPrompt, String userPrompt) {
        String engine = engineStackService.completionEngine(tenant);
        String companyKey = companyKey(tenant, engine);
        if ("claude".equals(engine)) {
            return companyKey.isEmpty()
                    ? anthropicClientService.chat(systemPrompt, userPrompt)
                    : anthropicClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        if ("gemini".equals(engine)) {
            return companyKey.isEmpty()
                    ? geminiClientService.chat(systemPrompt, userPrompt)
                    : geminiClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        if ("deepseek".equals(engine)) {
            return companyKey.isEmpty()
                    ? deepSeekClientService.chat(systemPrompt, userPrompt)
                    : deepSeekClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        if ("qwen".equals(engine)) {
            return companyKey.isEmpty()
                    ? qwenClientService.chat(systemPrompt, userPrompt)
                    : qwenClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        if ("llama".equals(engine)) {
            return companyKey.isEmpty()
                    ? llamaClientService.chat(systemPrompt, userPrompt)
                    : llamaClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        if ("grok".equals(engine)) {
            if (grokClientService == null) {
                return new OpenAiClientService.LlmResult("grok chat failed: that engine is not available.", 0, true);
            }
            return companyKey.isEmpty()
                    ? grokClientService.chat(systemPrompt, userPrompt)
                    : grokClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        if ("openai".equals(engine)) {
            return companyKey.isEmpty()
                    ? openAiClientService.chat(systemPrompt, userPrompt)
                    : openAiClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        return new OpenAiClientService.LlmResult(
                engine + " chat failed: that engine is not available.", 0, true);
    }

    /**
     * Chat with the agent's stored provider. A leftover azure-openai value is ChatGPT.
     * A named provider is not replaced with the company engine stack.
     */
    public OpenAiClientService.LlmResult chat(Tenant tenant, String systemPrompt, String userPrompt, String provider) {
        String engine = providerEngine(provider);
        if ("claude".equals(engine) || "gemini".equals(engine) || "deepseek".equals(engine)
                || "qwen".equals(engine) || "llama".equals(engine) || "openai".equals(engine) || "grok".equals(engine)) {
            String companyKey = companyKey(tenant, engine);
            if ("claude".equals(engine)) {
                return companyKey.isEmpty()
                        ? anthropicClientService.chat(systemPrompt, userPrompt)
                        : anthropicClientService.chat(systemPrompt, userPrompt, companyKey);
            }
            if ("gemini".equals(engine)) {
                return companyKey.isEmpty()
                        ? geminiClientService.chat(systemPrompt, userPrompt)
                        : geminiClientService.chat(systemPrompt, userPrompt, companyKey);
            }
            if ("deepseek".equals(engine)) {
                return companyKey.isEmpty()
                        ? deepSeekClientService.chat(systemPrompt, userPrompt)
                        : deepSeekClientService.chat(systemPrompt, userPrompt, companyKey);
            }
            if ("qwen".equals(engine)) {
                return companyKey.isEmpty()
                        ? qwenClientService.chat(systemPrompt, userPrompt)
                        : qwenClientService.chat(systemPrompt, userPrompt, companyKey);
            }
            if ("llama".equals(engine)) {
                return companyKey.isEmpty()
                        ? llamaClientService.chat(systemPrompt, userPrompt)
                        : llamaClientService.chat(systemPrompt, userPrompt, companyKey);
            }
            if ("grok".equals(engine)) {
                if (grokClientService == null) {
                    return new OpenAiClientService.LlmResult("grok chat failed: that engine is not available.", 0, true);
                }
                return companyKey.isEmpty()
                        ? grokClientService.chat(systemPrompt, userPrompt)
                        : grokClientService.chat(systemPrompt, userPrompt, companyKey);
            }
            return companyKey.isEmpty()
                    ? openAiClientService.chat(systemPrompt, userPrompt)
                    : openAiClientService.chat(systemPrompt, userPrompt, companyKey);
        }
        String name = engine.isEmpty() ? "that model" : engine;
        return new OpenAiClientService.LlmResult(
                name + " chat failed: that engine is not available.", 0, true);
    }

    private static String providerEngine(String provider) {
        if (provider == null) {
            return "";
        }
        String key = provider.trim().toLowerCase().replace('_', '-');
        if ("anthropic".equals(key)) {
            return "claude";
        }
        if ("azure".equals(key) || "azure-openai".equals(key)) {
            return "openai";
        }
        if ("gpt-4o".equals(key) || "chatgpt".equals(key)) {
            return "openai";
        }
        if ("xai".equals(key) || "grok-4".equals(key)) {
            return "grok";
        }
        return key;
    }

    private String companyKey(Tenant tenant, String engine) {
        if (companyModelKeyService == null || tenant == null || tenant.getId() == null || !CompanyModelKeyService.isProvider(engine)) {
            return "";
        }
        String secret = companyModelKeyService.secret(tenant.getId(), engine);
        return secret == null ? "" : secret.trim();
    }
}
