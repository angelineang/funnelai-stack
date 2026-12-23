package com.clinicbot.service;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    public static final List<String> PLATFORM_MODELS = Arrays.asList(
            "gemini", "openai", "claude", "muse-spark", "muse-ember");

    /**
     * Stages are tried from top to bottom. Photo and Chinese sit above industry
     * unless a superuser drags them. Technical and general stay last: they are
     * the fallback after the draggable stages.
     */
    public static final List<String> DEFAULT_STAGE_ORDER = Arrays.asList(
            "PHOTO", "CHINESE", "INDUSTRY", "TECHNICAL", "GENERAL");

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
            "gemini", "grok", "muse-spark", "claude", "openai", "deepseek", "qwen", "llama", "muse-ember"),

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
            "qwen", "openai", "muse-spark", "grok", "gemini", "claude", "llama", "deepseek", "muse-ember"),

        // Rule 3: TECHNICAL
        // Source: "Claude — Technical and complex writing — A long or careful question"
        //         "DeepSeek — Hard reasoning at a low price" (BYOK companies)
        new RoutingRule(
            "TECHNICAL",
            "Fires for messages longer than 12 words or containing clinic or procedure terms. " +
                "Claude leads for technical and complex writing. " +
                "DeepSeek is the low-price hard-reasoning option when the company has saved a DeepSeek key.",
            fact -> fact.wordsExceed(12) || containsTechnicalTerm(fact),
            "claude", "muse-spark", "deepseek", "openai", "grok", "gemini", "qwen", "llama", "muse-ember"),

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
            "muse-ember", "openai", "gemini", "grok", "llama", "qwen", "claude", "deepseek", "muse-spark")
    );

    // -------------------------------------------------------------------------
    // Per-industry preference overrides: industryId → (ruleName → preference list).
    // Only rules that differ from the global default need an entry.
    // Key insight:
    //   TECHNICAL  → Claude leads for precision industries (healthcare, education, law, professional, automotive)
    //              → ChatGPT leads for transactional industries (fnb, ecommerce, realestate, beauty)
    //   GENERAL    → Claude leads where accuracy matters (healthcare, law, professional, education)
    //              → ChatGPT leads for casual/service industries (fnb, ecommerce, realestate, beauty, automotive)
    // -------------------------------------------------------------------------
    public static final Map<String, Map<String, List<String>>> INDUSTRY_PREFERENCES;

    /**
     * Shared singleton that every chat call uses unless overridden via RoutingRuleService.
     * Built after INDUSTRY_PREFERENCES so the default engine actually has the industry lists.
     */
    public static final ModelRuleEngine DEFAULT;

    static {
        INDUSTRY_PREFERENCES = new HashMap<String, Map<String, List<String>>>();

        // Healthcare / Dental — clinical accuracy; Claude leads technical + general
        Map<String, List<String>> healthcare = new HashMap<String, List<String>>();
        healthcare.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "deepseek", "openai", "grok", "gemini", "qwen", "llama"));
        healthcare.put("GENERAL",   Arrays.asList("claude", "muse-ember", "openai", "grok", "gemini", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("healthcare", healthcare);

        // Education / Tuition — explanations and reasoning; Claude leads
        Map<String, List<String>> education = new HashMap<String, List<String>>();
        education.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "deepseek", "openai", "grok", "gemini", "qwen", "llama"));
        education.put("GENERAL",   Arrays.asList("claude", "muse-ember", "openai", "grok", "gemini", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("education", education);

        // Law / Legal — precision and nuance; Claude leads both
        Map<String, List<String>> law = new HashMap<String, List<String>>();
        law.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "deepseek", "openai", "grok", "gemini", "qwen", "llama"));
        law.put("GENERAL",   Arrays.asList("claude", "muse-ember", "openai", "grok", "gemini", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("law", law);

        // Professional Services — consulting, finance, advisory; Claude leads
        Map<String, List<String>> professional = new HashMap<String, List<String>>();
        professional.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "deepseek", "openai", "grok", "gemini", "qwen", "llama"));
        professional.put("GENERAL",   Arrays.asList("claude", "muse-ember", "openai", "grok", "gemini", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("professional", professional);

        // Automotive — technical specs dominate; Claude leads technical, ChatGPT leads general
        Map<String, List<String>> automotive = new HashMap<String, List<String>>();
        automotive.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "deepseek", "openai", "grok", "gemini", "qwen", "llama"));
        automotive.put("GENERAL",   Arrays.asList("muse-ember", "openai", "claude", "grok", "gemini", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("automotive", automotive);

        // F&B / Restaurant — menu, hours, pricing; ChatGPT leads both
        Map<String, List<String>> fnb = new HashMap<String, List<String>>();
        fnb.put("TECHNICAL", Arrays.asList("openai", "muse-spark", "claude", "grok", "gemini", "deepseek", "qwen", "llama"));
        fnb.put("GENERAL",   Arrays.asList("muse-ember", "openai", "gemini", "grok", "llama", "qwen", "claude", "deepseek"));
        INDUSTRY_PREFERENCES.put("fnb", fnb);

        // E-commerce — product queries, order tracking; ChatGPT leads
        Map<String, List<String>> ecommerce = new HashMap<String, List<String>>();
        ecommerce.put("TECHNICAL", Arrays.asList("openai", "muse-spark", "claude", "grok", "gemini", "deepseek", "qwen", "llama"));
        ecommerce.put("GENERAL",   Arrays.asList("muse-ember", "openai", "gemini", "grok", "llama", "qwen", "claude", "deepseek"));
        INDUSTRY_PREFERENCES.put("ecommerce", ecommerce);

        // Real Estate — listings, prices, availability; ChatGPT leads
        Map<String, List<String>> realestate = new HashMap<String, List<String>>();
        realestate.put("TECHNICAL", Arrays.asList("openai", "muse-spark", "claude", "grok", "gemini", "deepseek", "qwen", "llama"));
        realestate.put("GENERAL",   Arrays.asList("muse-ember", "openai", "gemini", "grok", "llama", "qwen", "claude", "deepseek"));
        INDUSTRY_PREFERENCES.put("realestate", realestate);

        // Beauty & Wellness — product photos + ingredient questions; Claude leads technical
        Map<String, List<String>> beauty = new HashMap<String, List<String>>();
        beauty.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "gemini", "openai", "grok", "deepseek", "qwen", "llama"));
        beauty.put("GENERAL",   Arrays.asList("muse-ember", "openai", "gemini", "grok", "llama", "qwen", "claude", "deepseek"));
        INDUSTRY_PREFERENCES.put("beauty", beauty);

        // Technology — code, APIs, architecture; Claude leads both
        Map<String, List<String>> technology = new HashMap<String, List<String>>();
        technology.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "deepseek", "openai", "grok", "gemini", "qwen", "llama"));
        technology.put("GENERAL",   Arrays.asList("claude", "muse-ember", "openai", "grok", "gemini", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("technology", technology);

        // Advertising / Marketing — creative copy + campaign ideas; ChatGPT leads general
        Map<String, List<String>> advertising = new HashMap<String, List<String>>();
        advertising.put("TECHNICAL", Arrays.asList("claude", "muse-spark", "openai", "grok", "gemini", "deepseek", "qwen", "llama"));
        advertising.put("GENERAL",   Arrays.asList("muse-ember", "openai", "claude", "grok", "gemini", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("advertising", advertising);

        // Other / unclassified — neutral fallback; Gemini leads (balanced cost + quality)
        Map<String, List<String>> other = new HashMap<String, List<String>>();
        other.put("TECHNICAL", Arrays.asList("gemini", "muse-spark", "claude", "openai", "grok", "deepseek", "qwen", "llama"));
        other.put("GENERAL",   Arrays.asList("muse-ember", "gemini", "openai", "claude", "grok", "llama", "qwen", "deepseek"));
        INDUSTRY_PREFERENCES.put("other", other);

        DEFAULT = new ModelRuleEngine(DEFAULT_RULES);
    }

    private final List<RoutingRule> rules;
    private final Map<String, Map<String, List<String>>> activeIndustryPreferences;
    private final List<String> stageOrder;

    public ModelRuleEngine(List<RoutingRule> rules) {
        this(rules, null, null);
    }

    public ModelRuleEngine(List<RoutingRule> rules, Map<String, Map<String, List<String>>> industryOverrides) {
        this(rules, industryOverrides, null);
    }

    public ModelRuleEngine(List<RoutingRule> rules, Map<String, Map<String, List<String>>> industryOverrides,
                           List<String> stageOrder) {
        this.rules = rules;
        this.stageOrder = normalizeStageOrder(stageOrder);
        if (industryOverrides == null || industryOverrides.isEmpty()) {
            this.activeIndustryPreferences = INDUSTRY_PREFERENCES;
        } else {
            // Merge: use override where present, fall back to static default
            Map<String, Map<String, List<String>>> merged = new HashMap<String, Map<String, List<String>>>(INDUSTRY_PREFERENCES);
            for (Map.Entry<String, Map<String, List<String>>> entry : industryOverrides.entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                    merged.put(entry.getKey(), entry.getValue());
                }
            }
            this.activeIndustryPreferences = merged;
        }
    }

    /**
     * Keeps Photo, Chinese, and Industry in the requested order.
     * Any of those three that was left out is appended in the default order.
     * Technical and general are always last.
     */
    public static List<String> normalizeStageOrder(List<String> requested) {
        List<String> head = new java.util.ArrayList<String>();
        if (requested != null) {
            for (int i = 0; i < requested.size(); i++) {
                String raw = requested.get(i);
                if (raw == null) {
                    continue;
                }
                String name = raw.trim().toUpperCase();
                if (("PHOTO".equals(name) || "CHINESE".equals(name) || "INDUSTRY".equals(name))
                        && !head.contains(name)) {
                    head.add(name);
                }
            }
        }
        if (!head.contains("PHOTO")) {
            head.add("PHOTO");
        }
        if (!head.contains("CHINESE")) {
            head.add("CHINESE");
        }
        if (!head.contains("INDUSTRY")) {
            head.add("INDUSTRY");
        }
        head.add("TECHNICAL");
        head.add("GENERAL");
        return head;
    }

    public List<String> getStageOrder() {
        return stageOrder;
    }

    public Map<String, Map<String, List<String>>> getIndustryPreferences() {
        return activeIndustryPreferences;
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
        return decide(question, enabledModels, null);
    }

    /**
     * Industry-aware routing. Checks per-industry preference overrides before
     * falling back to the rule's default preference list.
     *
     * @param question      The customer's message text.
     * @param enabledModels The providers the company has saved a key for.
     * @param industry      The company's industry template id (e.g. "healthcare").
     * @return The provider id to use.
     */
    public String decide(String question, List<String> enabledModels, String industry) {
        return choose(question, enabledModels, industry, RouteScoreBook.EMPTY).getModel();
    }

    /** The rule one message fell under and the model picked for it. */
    public static final class Choice {
        private final String stage;
        private final List<String> models;

        Choice(String stage, String model) {
            this.stage = stage;
            this.models = java.util.Collections.singletonList(model);
        }

        Choice(String stage, List<String> models) {
            this.stage = stage;
            this.models = models;
        }

        /** PHOTO, CHINESE, TECHNICAL, or GENERAL. The industry stage reports TECHNICAL or GENERAL. */
        public String getStage() {
            return stage;
        }

        public String getModel() {
            return models.isEmpty() ? "" : models.get(0);
        }

        /** Route order for this question. The first entry is the live pick. */
        public List<String> getModels() {
            return models;
        }
    }

    /**
     * Same rules as decide. The learned scores only reorder the models that the
     * matching rule lists and the pool allows, so a company is never given a model
     * it has no key for. An empty score book gives exactly the written order.
     *
     * @param scores Learned scores per industry and rule. Null means none.
     */
    public Choice choose(String question, List<String> enabledModels, String industry, RouteScoreBook scores) {
        List<String> pool = (enabledModels == null || enabledModels.isEmpty())
                ? PLATFORM_MODELS
                : enabledModels;
        RouteScoreBook book = scores == null ? RouteScoreBook.EMPTY : scores;
        RoutingFact fact = new RoutingFact(question, pool, industry);
        String industryKey = RouteScoreBook.industryKey(industry);
        Map<String, List<String>> industryPref = activeIndustryPreferences.get(industryKey);
        boolean technical = fact.wordsExceed(12) || containsTechnicalTerm(fact);
        for (int i = 0; i < stageOrder.size(); i++) {
            String stage = stageOrder.get(i);
            if ("PHOTO".equals(stage)) {
                if (fact.startsWith("[image]") || fact.startsWith("[photo]")) {
                    return pick("PHOTO", preferenceOf("PHOTO"), pool, industry, book);
                }
            } else if ("CHINESE".equals(stage)) {
                if (fact.hasChinese()) {
                    return pick("CHINESE", preferenceOf("CHINESE"), pool, industry, book);
                }
            } else if ("INDUSTRY".equals(stage)) {
                List<String> pref = industryPreference(technical, industryPref);
                if (pref != null) {
                    return pick(technical ? "TECHNICAL" : "GENERAL", pref, pool, industry, book);
                }
            } else if ("TECHNICAL".equals(stage)) {
                if (technical) {
                    return pick("TECHNICAL", preferenceOf("TECHNICAL"), pool, industry, book);
                }
            } else if ("GENERAL".equals(stage)) {
                return pick("GENERAL", preferenceOf("GENERAL"), pool, industry, book);
            }
        }
        return new Choice("GENERAL", pool.get(0));
    }

    /** Industry stage: the industry's own technical or general list, when one is saved. */
    private static List<String> industryPreference(boolean technical, Map<String, List<String>> industryPref) {
        if (industryPref == null || industryPref.isEmpty()) {
            return null;
        }
        List<String> pref = industryPref.get(technical ? "TECHNICAL" : "GENERAL");
        if (pref == null || pref.isEmpty()) {
            pref = industryPref.get(technical ? "GENERAL" : "TECHNICAL");
        }
        return pref == null || pref.isEmpty() ? null : pref;
    }

    private List<String> preferenceOf(String name) {
        for (int i = 0; i < rules.size(); i++) {
            RoutingRule rule = rules.get(i);
            if (name.equals(rule.getName())) {
                return rule.getPreference();
            }
        }
        return java.util.Collections.<String>emptyList();
    }

    /**
     * Preference order limited to the pool, then any pool model the list left out.
     * Thompson sampling reorders that list from the learned scores; the first entry wins.
     * With no scores yet, the written preference order is kept.
     */
    private static Choice pick(String stage, List<String> preference, List<String> pool, String industry,
                               RouteScoreBook book) {
        List<String> candidates = new java.util.ArrayList<String>();
        for (String model : preference) {
            if (pool.contains(model) && !candidates.contains(model)) {
                candidates.add(model);
            }
        }
        for (String model : pool) {
            if (!candidates.contains(model)) {
                candidates.add(model);
            }
        }
        return new Choice(stage,
                book.thompsonOrder(RouteScoreBook.industryKey(industry), stage, candidates));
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
