package com.clinicbot.service;

import java.util.Arrays;
import java.util.List;

/**
 * Orchestrates chat model selection using a priority-ordered list of routing rules.
 *
 * Rules are derived from the Antcore model summary table:
 *
 *  Model      Best at                        Platform route               Photos
 *  Gemini     Looking at pictures            Photo → here                 Yes
 *  ChatGPT    Short, general questions       Hours, price, yes/no         Yes
 *  Claude     Technical and complex writing  Long or careful question     Yes (weaker)
 *  Grok       Open reasoning, direct tone    NOT in the automatic route   Yes (vision models)
 *  DeepSeek   Hard reasoning, low price      Only after company key       Text only
 *  Qwen       Chinese and mixed language     Only after company key       Text only on qwen-plus
 *  Llama      Everyday open-model replies    Only after company key       Text only
 *
 * Rules are evaluated top-down. First match wins. The winning rule walks its preference
 * list and returns the first model that is in the pool.
 *
 * Pool:
 *   - Platform models (gemini, openai, claude) when the company has no own keys.
 *     Grok, DeepSeek, Qwen, Llama are NOT in the platform pool — per the table they
 *     only appear after the company saves their key.
 *   - Company's own enabled models when at least one key is saved.
 */
public final class ModelRuleEngine {

    /**
     * Platform models: the three models Antcore provides without a company key.
     * Grok is intentionally absent — the table says it is "not in the automatic route".
     */
    public static final List<String> PLATFORM_MODELS = Arrays.asList("gemini", "openai", "claude");

    // -------------------------------------------------------------------------
    // Technical terms that classify a question as TECHNICAL even if it is short.
    // -------------------------------------------------------------------------
    static final String[] TECHNICAL_TERMS = {
            "peel", "retinol", "ingredient", "aftercare", "procedure",
            "compare", "comparison", "contraindication", "dosage",
            "how does", "why ", "versus", " vs ", "treatment", "protocol",
            "reaction", "side effect", "sensitivity", "laser", "injection",
            "botox", "filler", "serum", "acid", "clinical", "analysis",
            "mechanism", "formulation", "absorption", "efficacy", "inflammation",
            "diagnosis", "prescription", "pigmentation", "extraction", "microneedling"
    };

    // -------------------------------------------------------------------------
    // Built-in rules — evaluated in this order, first match wins.
    //
    // Preference lists are ordered so the PLATFORM_MODELS pool picks the right
    // model automatically, AND BYOK companies also get a sensible default.
    //
    //   Platform company (pool = {gemini, openai, claude}):
    //     PHOTO      → gemini  (looking at pictures)
    //     CHINESE    → openai  (best available for Chinese without Qwen)
    //     TECHNICAL  → claude  (technical and complex writing)
    //     GENERAL    → openai  (short general questions)
    //
    //   BYOK company (pool = whatever keys they saved):
    //     PHOTO      → gemini or grok (both have vision), then claude, then openai
    //     CHINESE    → qwen (Chinese specialist), then openai, then grok
    //     TECHNICAL  → claude, then deepseek (cheap hard reasoning), then grok
    //     GENERAL    → openai, then grok (direct tone), then llama (open model everyday)
    // -------------------------------------------------------------------------
    public static final List<RoutingRule> DEFAULT_RULES = Arrays.asList(

        // Rule 1: PHOTO
        // Source: "Gemini — Looking at pictures — A photo goes here"
        //         "Grok — Yes, on its vision models" (available for BYOK companies)
        //         "Claude — Yes, weaker than Gemini" (last visual fallback)
        new RoutingRule(
            "PHOTO",
            "Fires when the message starts with [image] or [photo]. " +
                "Gemini is the photo specialist on the platform route. " +
                "Grok's vision models apply when the company has saved a Grok key.",
            fact -> fact.startsWith("[image]") || fact.startsWith("[photo]"),
            "gemini", "grok", "claude", "openai", "deepseek", "qwen", "llama"),

        // Rule 2: CHINESE
        // Source: "Qwen — Chinese and mixed-language replies — only after company key"
        // Platform companies fall through to openai (best without Qwen).
        // BYOK companies with a Qwen key get Qwen.
        new RoutingRule(
            "CHINESE",
            "Fires when the message contains Chinese (CJK) characters. " +
                "Qwen is the specialist for Chinese and mixed-language replies when a company key is saved. " +
                "Platform companies receive ChatGPT, which handles Chinese reasonably well.",
            fact -> fact.hasChinese(),
            "qwen", "openai", "grok", "gemini", "claude", "llama", "deepseek"),

        // Rule 3: TECHNICAL
        // Source: "Claude — Technical and complex writing — A long or careful question"
        //         "DeepSeek — Hard reasoning at a low price" (BYOK companies)
        new RoutingRule(
            "TECHNICAL",
            "Fires for messages longer than 12 words or containing clinic or procedure terms. " +
                "Claude leads for technical and complex writing. " +
                "DeepSeek is the low-price hard-reasoning option when the company has saved a DeepSeek key.",
            fact -> fact.wordsExceed(12) || containsTechnicalTerm(fact),
            "claude", "deepseek", "openai", "grok", "gemini", "qwen", "llama"),

        // Rule 4: GENERAL (catch-all)
        // Source: "ChatGPT — Short, general questions — hours, price, address, yes or no"
        //         "Llama — Everyday replies on an open model" (BYOK companies)
        //         "Grok — Open reasoning, direct tone" (BYOK companies; not in platform route)
        new RoutingRule(
            "GENERAL",
            "Catch-all for short everyday questions: opening hours, prices, greetings, yes/no. " +
                "ChatGPT handles these best on the platform route. " +
                "Grok's direct tone makes it the preferred BYOK general model. " +
                "Llama is the open-model everyday fallback.",
            fact -> true,
            "openai", "gemini", "grok", "llama", "qwen", "claude", "deepseek")
    );

    /** Shared singleton that every chat call uses unless overridden via RoutingRuleService. */
    public static final ModelRuleEngine DEFAULT = new ModelRuleEngine(DEFAULT_RULES);

    private final List<RoutingRule> rules;

    public ModelRuleEngine(List<RoutingRule> rules) {
        this.rules = rules;
    }

    /**
     * Decide which model to use for this question given the allowed pool.
     *
     * @param question      The customer's message text.
     * @param enabledModels The providers the company has saved a key for.
     *                      Null or empty means the company uses the platform models.
     * @return The provider id to use (e.g. "gemini", "openai", "claude").
     */
    public String decide(String question, List<String> enabledModels) {
        List<String> pool = (enabledModels == null || enabledModels.isEmpty())
                ? PLATFORM_MODELS
                : enabledModels;
        RoutingFact fact = new RoutingFact(question, pool);
        for (RoutingRule rule : rules) {
            if (rule.matches(fact)) {
                return rule.resolve(pool);
            }
        }
        return pool.get(0);
    }

    public List<RoutingRule> getRules() {
        return rules;
    }

    static boolean containsTechnicalTerm(RoutingFact fact) {
        for (String term : TECHNICAL_TERMS) {
            if (fact.contains(term)) {
                return true;
            }
        }
        return false;
    }
}
