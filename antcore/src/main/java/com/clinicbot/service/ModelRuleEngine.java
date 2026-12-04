package com.clinicbot.service;

import java.util.Arrays;
import java.util.List;

/**
 * Orchestrates chat model selection using a priority-ordered list of routing rules.
 *
 * Concept: rule engine with named conditions and preference fallback chains.
 * Rules are evaluated top-down. First match wins. Each rule carries its own
 * ordered preference list (best-to-worst model for that intent), constrained to
 * the pool of allowed models for the company.
 *
 * Pool:
 *   - Platform models (gemini, openai, claude) when the company has no own keys.
 *   - Company's own enabled models when at least one key is saved.
 *
 * Adding a rule: insert a new RoutingRule before the GENERAL catch-all.
 * Reordering: change position in the list.
 * Overriding preferences at runtime: inject a custom engine via ModelRuleEngineHolder.
 */
public final class ModelRuleEngine {

    /** Platform models used when the company has no own keys. */
    public static final List<String> PLATFORM_MODELS = Arrays.asList("gemini", "openai", "claude");

    // -------------------------------------------------------------------------
    // Named technical terms. Extend here to refine the TECHNICAL rule.
    // -------------------------------------------------------------------------
    static final String[] TECHNICAL_TERMS = {
            "peel", "retinol", "ingredient", "aftercare", "procedure",
            "compare", "comparison", "contraindication", "dosage",
            "how does", "why ", "versus", " vs ", "treatment", "protocol",
            "reaction", "side effect", "sensitivity", "laser", "injection",
            "botox", "filler", "serum", "acid", "clinical"
    };

    // -------------------------------------------------------------------------
    // Built-in rules — evaluated in this order, first match wins.
    // -------------------------------------------------------------------------
    public static final List<RoutingRule> DEFAULT_RULES = Arrays.asList(

        new RoutingRule(
            "IMAGE",
            "Fires when the message starts with [image] or [photo]. Routes to vision-capable models first.",
            fact -> fact.startsWith("[image]") || fact.startsWith("[photo]"),
            "gemini", "openai", "grok", "claude", "deepseek", "qwen", "llama"),

        new RoutingRule(
            "TECHNICAL",
            "Fires for messages longer than 12 words or containing clinic/procedure terms. Routes to strong reasoning models.",
            fact -> fact.wordsExceed(12) || containsTechnicalTerm(fact),
            "claude", "deepseek", "grok", "openai", "qwen", "gemini", "llama"),

        new RoutingRule(
            "GENERAL",
            "Catch-all for short, everyday questions such as opening hours, prices, and greetings.",
            fact -> true,
            "openai", "grok", "qwen", "llama", "gemini", "deepseek", "claude")
    );

    /** Shared singleton that every new chat call uses unless overridden at runtime. */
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
     * @return The provider id (e.g. "gemini", "openai", "claude").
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
