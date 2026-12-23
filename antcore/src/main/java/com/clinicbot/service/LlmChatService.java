package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.LlmMode;
import com.clinicbot.domain.Tenant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Customer-answer chat. Embeddings stay on the platform OpenAI key.
 *
 * AI Engine mode is explicit (Tenant.llmMode), never inferred from key presence:
 * PLATFORM = Smart Routing on Antcore keys/credits (saved company keys inactive);
 * BYOK = only the tenant's saved, non-invalid keys, with NO platform fallback.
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
    private AppProperties appProperties;
    private MuseClientService museClientService;

    @Autowired(required = false)
    public void setMuseClientService(MuseClientService museClientService) {
        this.museClientService = museClientService;
    }

    public static final String DIFFICULTY_SIMPLE = "simple";
    public static final String DIFFICULTY_COMPLEX = "complex";

    @Autowired(required = false)
    public void setAppProperties(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /** True when the tenant explicitly chose BYOK. Null/PLATFORM = Smart Routing. */
    public static boolean isByok(Tenant tenant) {
        return tenant != null && tenant.getLlmMode() == LlmMode.BYOK;
    }

    /** chat_log key_source for this tenant's mode. */
    public static String keySourceOf(Tenant tenant) {
        return isByok(tenant) ? "BYOK" : "PLATFORM";
    }

    public boolean isCheapProvider(String provider) {
        if (provider == null || provider.trim().isEmpty()) {
            return false;
        }
        java.util.List<String> cheap = providerOrder(true);
        java.util.List<String> strong = providerOrder(false);
        String p = providerEngine(provider);
        return cheap.contains(p) && cheap.indexOf(p) < 3
                && (!strong.contains(p) || strong.indexOf(p) >= 2);
    }

    private java.util.List<String> providerOrder(boolean cheap) {
        String configured = null;
        if (appProperties != null && appProperties.getTokenUsage() != null) {
            configured = cheap ? appProperties.getTokenUsage().getCheapProviders()
                    : appProperties.getTokenUsage().getStrongProviders();
        }
        if (configured == null || configured.trim().isEmpty()) {
            configured = cheap ? "muse-ember,gemini,deepseek,qwen,llama,openai,grok,claude,muse-spark"
                    : "muse-spark,claude,openai,gemini,grok,deepseek,qwen,llama,muse-ember";
        }
        java.util.List<String> out = new ArrayList<String>();
        for (String part : configured.split(",")) {
            String engine = providerEngine(part);
            if (!engine.isEmpty() && !out.contains(engine)) {
                out.add(engine);
            }
        }
        return out;
    }

    /**
     * Difficulty-aware routing: reorder the rule engine's candidate engines so
     * simple questions try cheaper providers first and complex ones strong
     * providers first. Pinned BYO provider stays first; single-engine pools
     * are a safe no-op. Fallback order otherwise preserved.
     */
    public OpenAiClientService.LlmResult chatRoutedDifficulty(Tenant tenant, String systemPrompt,
            String userPrompt, String pinned, String question, float[] questionVector, String difficulty) {
        return chatRoutedInternal(tenant, systemPrompt, userPrompt, pinned, question, questionVector, difficulty);
    }

    static java.util.List<String> orderByDifficulty(java.util.List<String> engines, String difficulty,
                                                    java.util.List<String> cheap, java.util.List<String> strong,
                                                    String pinnedFirst) {
        if (engines == null || engines.size() < 2 || difficulty == null) {
            return engines;
        }
        java.util.List<String> preference = DIFFICULTY_COMPLEX.equals(difficulty) ? strong : cheap;
        java.util.List<String> out = new ArrayList<String>(engines);
        out.sort((a, b) -> {
            int ia = preference.indexOf(a);
            int ib = preference.indexOf(b);
            if (ia < 0) ia = 99;
            if (ib < 0) ib = 99;
            return Integer.compare(ia, ib);
        });
        if (pinnedFirst != null && out.contains(pinnedFirst)) {
            out.remove(pinnedFirst);
            out.add(0, pinnedFirst);
        }
        return out;
    }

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
     * Smart Routing (PLATFORM) → platform models gemini/openai/claude on plan
     * credits; saved company keys are inactive and the pinned agent provider
     * is ignored.
     *
     * BYOK → only saved non-invalid company keys are in the pool; the pinned
     * agent provider (else the per-task preference) is used if in the pool.
     * No platform fallback when every BYOK provider fails.
     *
     * @param question The customer's own message. The rules read this and not userPrompt,
     *                 because userPrompt also carries the retrieved knowledge text, which
     *                 would hide an [image] prefix and make every message look long.
     * @param questionVector Embedding of that message, used to find similar rated past questions.
     *                       Null skips that step.
     */
    public OpenAiClientService.LlmResult chatRouted(Tenant tenant, String systemPrompt, String userPrompt,
                                                    String pinned, String question, float[] questionVector) {
        return chatRoutedInternal(tenant, systemPrompt, userPrompt, pinned, question, questionVector, null);
    }

    private OpenAiClientService.LlmResult chatRoutedInternal(Tenant tenant, String systemPrompt, String userPrompt,
                                                    String pinned, String question, float[] questionVector,
                                                    String difficulty) {
        boolean byok = isByok(tenant);
        List<String> enabled = !byok || companyModelKeyService == null || tenant == null
                ? java.util.Collections.<String>emptyList()
                : companyModelKeyService.enabled(tenant.getId());
        if (byok && enabled.isEmpty()) {
            // No silent platform spend in BYOK: clear error, owner fixes key/mode.
            return new OpenAiClientService.LlmResult(
                    "BYOK mode: no valid company API key is available. Add or test a key in AI Engine Hub, "
                            + "or switch to Smart Routing. (No platform fallback in BYOK mode.)",
                    0, true).withKeySource("BYOK");
        }
        String industry = tenant != null ? tenant.getIndustryTemplate() : null;
        ModelRuleEngine ruleEngine = routingRuleService != null ? routingRuleService.engine() : ModelRuleEngine.DEFAULT;
        RouteScoreBook scores = routeScoreService != null
                ? routeScoreService.bookFor(industry, questionVector)
                : RouteScoreBook.EMPTY;
        // Smart Routing: empty pool makes the rule engine use the platform pool.
        ModelRuleEngine.Choice choice = ruleEngine.choose(question, enabled, industry, scores);
        List<String> engines = new ArrayList<String>(choice.getModels());
        if (!byok && (museClientService == null || !museClientService.hasPlatformKey())) {
            // No MODEL_API_KEY on the server yet: Muse tiers stay out of Smart
            // Routing instead of failing first on every message.
            engines.remove(MuseClientService.SPARK);
            engines.remove(MuseClientService.EMBER);
        }
        String pinnedFirst = null;
        if (byok) {
            String named = providerEngine(pinned);
            if (enabled.contains(named)) {
                pinnedFirst = named;
                engines.remove(named);
                engines.add(0, named);
            } else {
                // Tenant's per-task routing preference, when that key is in the pool.
                String pref = routingPreference(tenant, choice.getStage());
                if (enabled.contains(pref) && engines.contains(pref)) {
                    engines.remove(pref);
                    engines.add(0, pref);
                }
            }
        }
        if (difficulty != null) {
            engines = orderByDifficulty(engines, difficulty, providerOrder(true), providerOrder(false), pinnedFirst);
        }
        OpenAiClientService.LlmResult last = null;
        for (int i = 0; i < engines.size(); i++) {
            String engine = engines.get(i);
            last = chat(tenant, systemPrompt, userPrompt, engine)
                    .withRoute(engine, choice.getStage())
                    .withKeySource(keySourceOf(tenant));
            if (last == null || !last.isError()) {
                return last;
            }
            if (byok && companyModelKeyService != null && tenant != null) {
                companyModelKeyService.recordRuntimeFailure(tenant.getId(), engine,
                        CompanyModelKeyService.sanitiseError(last.getContent(), engine));
            }
            if (i + 1 < engines.size()) {
                log.warn("Route {} did not answer ({}); trying {}", engine, last.getContent(), engines.get(i + 1));
            }
        }
        if (byok && last != null && last.isError()) {
            log.warn("BYOK routing failed for tenant {} stage {}: no platform fallback by design. "
                    + "Owner alert is the key status chip in AI Engine Hub.",
                    tenant == null ? null : tenant.getId(), choice.getStage());
        }
        return last;
    }

    /** BYOK per-task primary-provider preference from Tenant.routingPrefs JSON. */
    static String routingPreference(Tenant tenant, String stage) {
        if (tenant == null || tenant.getRoutingPrefs() == null || stage == null) {
            return "";
        }
        String json = tenant.getRoutingPrefs();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"" + stage + "\"\\s*:\\s*\"([a-z-]+)\"").matcher(json);
        return m.find() ? m.group(1) : "";
    }

    /**
     * Tests the tenant's saved key for one provider with a tiny ping, whatever
     * the current mode (so a key can be verified before switching to BYOK).
     * Records VALID/INVALID/QUOTA status; returns a sanitised summary map.
     */
    public java.util.Map<String, Object> testCompanyKey(Tenant tenant, String provider) {
        String engine = providerEngine(provider);
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<String, Object>();
        out.put("provider", engine);
        String key = companyKey(tenant, engine);
        if (key.isEmpty()) {
            out.put("status", CompanyModelKeyService.STATUS_UNTESTED);
            out.put("message", "No saved key for this provider yet.");
            return out;
        }
        OpenAiClientService.LlmResult result = dispatchWithKey(tenant,
                "Reply with exactly: OK", "ping", engine, key);
        String status;
        String message;
        if (result != null && !result.isError()) {
            status = CompanyModelKeyService.STATUS_VALID;
            message = "Key works.";
        } else {
            String raw = result == null ? "" : result.getContent();
            String classified = CompanyModelKeyService.classifyError(raw);
            status = classified == null ? CompanyModelKeyService.STATUS_INVALID : classified;
            message = CompanyModelKeyService.sanitiseError(raw, engine);
            if (classified == null) {
                message = "Key test failed: " + message;
            }
        }
        if (companyModelKeyService != null && tenant != null) {
            companyModelKeyService.recordTest(tenant.getId(), engine, status,
                    CompanyModelKeyService.STATUS_VALID.equals(status) ? null : message);
        }
        out.put("status", status);
        out.put("message", message);
        return out;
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
                || "qwen".equals(engine) || "llama".equals(engine) || "openai".equals(engine) || "grok".equals(engine)
                || MuseClientService.isMuseProvider(engine)) {
            return dispatch(tenant, systemPrompt, userPrompt, engine).withKeySource(keySourceOf(tenant));
        }
        String name = engine.isEmpty() ? "that model" : engine;
        return new OpenAiClientService.LlmResult(
                name + " chat failed: that engine is not available.", 0, true);
    }

    private OpenAiClientService.LlmResult dispatch(Tenant tenant, String systemPrompt, String userPrompt,
                                                   String engine) {
        if (isByok(tenant)) {
            String key = companyKey(tenant, engine);
            if (key.isEmpty()) {
                return new OpenAiClientService.LlmResult(
                        "BYOK mode: no saved " + engine + " key. Add one in AI Engine Hub or switch to Smart Routing. "
                                + "(No platform fallback in BYOK mode.)", 0, true);
            }
            return dispatchWithKey(tenant, systemPrompt, userPrompt, engine, key);
        }
        // Smart Routing: saved company keys are inactive; platform key only.
        return dispatchWithKey(tenant, systemPrompt, userPrompt, engine, "");
    }

    private OpenAiClientService.LlmResult dispatchWithKey(Tenant tenant, String systemPrompt, String userPrompt,
                                                   String engine, String companyKey) {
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
            if (MuseClientService.isMuseProvider(engine)) {
                if (museClientService == null) {
                    return new OpenAiClientService.LlmResult(engine + " chat failed: that engine is not available.", 0, true);
                }
                return museClientService.chat(engine, systemPrompt, userPrompt, hasKey ? companyKey : "", "");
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
        if (MuseClientService.isMuseProvider(engine)) {
            if (museClientService == null) {
                return new OpenAiClientService.LlmResult(engine + " chat failed: that engine is not available.", 0, true);
            }
            return museClientService.chat(engine, systemPrompt, userPrompt, key, model);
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
        if ("spark".equals(key) || "muse-spark-1.3".equals(key) || "meta-spark".equals(key)) {
            return MuseClientService.SPARK;
        }
        if ("ember".equals(key) || "muse-ember-1.1".equals(key) || "meta-ember".equals(key)) {
            return MuseClientService.EMBER;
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
