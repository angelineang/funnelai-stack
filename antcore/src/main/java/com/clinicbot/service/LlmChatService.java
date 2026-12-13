package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Customer-answer chat. Embeddings stay on the platform OpenAI key.
 * Claude, Gemini, DeepSeek, Qwen, or Llama on the chat role wins, then the brain role.
 * openai or empty uses OpenAI. A company key for that provider is used when one is saved.
 * If the first model does not answer, the next model on that same route is tried.
 */
@Service
public class LlmChatService {

    private static final Logger log = LoggerFactory.getLogger(LlmChatService.class);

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
    private final RouteScoreService routeScoreService;
    private final LlmModelConfigService llmModelConfigService;

    public LlmChatService(EngineStackService engineStackService,
                          OpenAiClientService openAiClientService,
                          AnthropicClientService anthropicClientService,
                          GeminiClientService geminiClientService,
                          DeepSeekClientService deepSeekClientService,
                          LlamaClientService llamaClientService,
                          QwenClientService qwenClientService) {
        this(engineStackService, openAiClientService, anthropicClientService, geminiClientService,
                deepSeekClientService, llamaClientService, qwenClientService, null, null, null, null, null);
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
                deepSeekClientService, llamaClientService, qwenClientService, null, companyModelKeyService,
                null, null, null);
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
                companyModelKeyService, null, null, null);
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
                          RoutingRuleService routingRuleService,
                          RouteScoreService routeScoreService,
                          LlmModelConfigService llmModelConfigService) {
        this.routeScoreService = routeScoreService;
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
        this.llmModelConfigService = llmModelConfigService;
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
     *
     * @param question The customer's own message. The rules read this and not userPrompt,
     *                 because userPrompt also carries the retrieved knowledge text, which
     *                 would hide an [image] prefix and make every message look long.
     * @param questionVector Embedding of that message, used to find similar rated past questions.
     *                       Null skips that step.
     */
    public OpenAiClientService.LlmResult chatRouted(Tenant tenant, String systemPrompt, String userPrompt,
                                                    String pinned, String question, float[] questionVector) {
        List<String> enabled = companyModelKeyService == null || tenant == null
                ? java.util.Collections.<String>emptyList()
                : companyModelKeyService.enabled(tenant.getId());
        String industry = tenant != null ? tenant.getIndustryTemplate() : null;
        ModelRuleEngine ruleEngine = routingRuleService != null ? routingRuleService.engine() : ModelRuleEngine.DEFAULT;
        RouteScoreBook scores = routeScoreService != null
                ? routeScoreService.bookFor(industry, questionVector)
                : RouteScoreBook.EMPTY;
        ModelRuleEngine.Choice choice = ruleEngine.choose(question, enabled, industry, scores);
        List<String> engines = new ArrayList<String>(choice.getModels());
        if (!enabled.isEmpty()) {
            String named = providerEngine(pinned);
            if (enabled.contains(named)) {
                engines.remove(named);
                engines.add(0, named);
            }
        }
        OpenAiClientService.LlmResult last = null;
        for (int i = 0; i < engines.size(); i++) {
            String engine = engines.get(i);
            last = chat(tenant, systemPrompt, userPrompt, engine).withRoute(engine, choice.getStage());
            if (last == null || !last.isError()) {
                return last;
            }
            if (i + 1 < engines.size()) {
                log.warn("Route {} did not answer ({}); trying {}", engine, last.getContent(), engines.get(i + 1));
            }
        }
        return last;
    }

    public OpenAiClientService.LlmResult chat(Tenant tenant, String systemPrompt, String userPrompt) {
        return chat(tenant, systemPrompt, userPrompt, engineStackService.completionEngine(tenant));
    }

    /**
     * Chat with the agent's stored provider. A leftover azure-openai value is ChatGPT.
     * A named provider is not replaced with the company engine stack.
     */
    public OpenAiClientService.LlmResult chat(Tenant tenant, String systemPrompt, String userPrompt, String provider) {
        String engine = providerEngine(provider);
        if ("claude".equals(engine) || "gemini".equals(engine) || "deepseek".equals(engine)
                || "qwen".equals(engine) || "llama".equals(engine) || "openai".equals(engine) || "grok".equals(engine)) {
            return dispatch(tenant, systemPrompt, userPrompt, engine);
        }
        String name = engine.isEmpty() ? "that model" : engine;
        return new OpenAiClientService.LlmResult(
                name + " chat failed: that engine is not available.", 0, true);
    }

    private OpenAiClientService.LlmResult dispatch(Tenant tenant, String systemPrompt, String userPrompt,
                                                   String engine) {
        String companyKey = companyKey(tenant, engine);
        String model = modelFor(tenant, engine);
        boolean hasKey = !companyKey.isEmpty();
        boolean hasModel = !model.isEmpty();
        // When no DB model is configured, keep the older overloads so callers and tests
        // that stub chat(system, user) / chat(system, user, key) still match.
        if (!hasModel) {
            if ("claude".equals(engine)) {
                return hasKey
                        ? anthropicClientService.chat(systemPrompt, userPrompt, companyKey)
                        : anthropicClientService.chat(systemPrompt, userPrompt);
            }
            if ("gemini".equals(engine)) {
                return hasKey
                        ? geminiClientService.chat(systemPrompt, userPrompt, companyKey)
                        : geminiClientService.chat(systemPrompt, userPrompt);
            }
            if ("deepseek".equals(engine)) {
                return hasKey
                        ? deepSeekClientService.chat(systemPrompt, userPrompt, companyKey)
                        : deepSeekClientService.chat(systemPrompt, userPrompt);
            }
            if ("qwen".equals(engine)) {
                return hasKey
                        ? qwenClientService.chat(systemPrompt, userPrompt, companyKey)
                        : qwenClientService.chat(systemPrompt, userPrompt);
            }
            if ("llama".equals(engine)) {
                return hasKey
                        ? llamaClientService.chat(systemPrompt, userPrompt, companyKey)
                        : llamaClientService.chat(systemPrompt, userPrompt);
            }
            if ("grok".equals(engine)) {
                if (grokClientService == null) {
                    return new OpenAiClientService.LlmResult("grok chat failed: that engine is not available.", 0, true);
                }
                return hasKey
                        ? grokClientService.chat(systemPrompt, userPrompt, companyKey)
                        : grokClientService.chat(systemPrompt, userPrompt);
            }
            return hasKey
                    ? openAiClientService.chat(systemPrompt, userPrompt, companyKey)
                    : openAiClientService.chat(systemPrompt, userPrompt);
        }
        String key = hasKey ? companyKey : null;
        if ("claude".equals(engine)) {
            return anthropicClientService.chat(systemPrompt, userPrompt, key, model);
        }
        if ("gemini".equals(engine)) {
            return geminiClientService.chat(systemPrompt, userPrompt, key, model);
        }
        if ("deepseek".equals(engine)) {
            return deepSeekClientService.chat(systemPrompt, userPrompt, key, model);
        }
        if ("qwen".equals(engine)) {
            return qwenClientService.chat(systemPrompt, userPrompt, key, model);
        }
        if ("llama".equals(engine)) {
            return llamaClientService.chat(systemPrompt, userPrompt, key, model);
        }
        if ("grok".equals(engine)) {
            if (grokClientService == null) {
                return new OpenAiClientService.LlmResult("grok chat failed: that engine is not available.", 0, true);
            }
            return grokClientService.chat(systemPrompt, userPrompt, key, model);
        }
        return openAiClientService.chat(systemPrompt, userPrompt, key, model);
    }

    private String modelFor(Tenant tenant, String engine) {
        if (llmModelConfigService == null || !CompanyModelKeyService.isProvider(engine)) {
            return "";
        }
        String resolved = llmModelConfigService.resolve(engine, tenant);
        return resolved == null ? "" : resolved.trim();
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
