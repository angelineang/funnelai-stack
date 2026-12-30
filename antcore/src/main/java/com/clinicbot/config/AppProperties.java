package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
@ConfigurationProperties(prefix = "app")
@Getter
@Setter
public class AppProperties {

    private final Rag rag = new Rag();
    private final MockAi mockAi = new MockAi();
    private final MockMeta mockMeta = new MockMeta();
    private final MockPayment mockPayment = new MockPayment();
    private final MockSocial mockSocial = new MockSocial();
    private String publicBaseUrl = "http://localhost:8080";
    private String defaultLocale = "en";
    private String supportedLocales = "en,ms,zh";
    private final Mail mail = new Mail();
    private final Intelligence intelligence = new Intelligence();
    private final TokenUsage tokenUsage = new TokenUsage();
    private final Eval eval = new Eval();

    /**
     * Bot-intelligence guardrails (app.intelligence.* / APP_INTELLIGENCE_* env).
     * Defaults are conservative: only very weak retrieval hands over to a human.
     */
    @Getter
    @Setter
    public static class Intelligence {
        /** Master switch for confidence gating in the customer message path. */
        private boolean confidenceGatingEnabled = true;
        /** Below this confidence the bot asks a clarifying question instead of only answering. */
        private double clarifyThreshold = 0.35d;
        /** Below this confidence the bot does not guess: it hands over to staff with a summary. */
        private double handoverThreshold = 0.18d;
        /** Minutes a proposed booking slot stays open awaiting the customer's YES. */
        private int pendingActionTtlMinutes = 30;
    }

    @Getter
    @Setter
    public static class Rag {
        private int topK = 5;
        private double cacheMinScore = 0.92d;
        /** Relaxed semantic tier for GENERAL FAQ only, guarded by token overlap + same numbers. */
        private double cacheGeneralMinScore = 0.88d;
        private boolean hybrid = true;
        private boolean keywordRetrieval = true;
        private boolean multiQuery = true;
        private double multiQueryWeakCosine = 0.35d;
        private int multiQueryVariants = 3;
        /** Passages actually placed in the prompt after rerank (context diet). */
        private int promptTopK = 3;
        /** Hard cap on characters per passage in the prompt after trimming. */
        private int maxChunkChars = 700;
        /**
         * Stage B explicit context budget (estimated tokens). Generous by
         * default so normal prompts pack unchanged; evidence is allocated
         * before rules/history so history can never crowd it out.
         * 0 disables packing (still measured and recorded).
         */
        private int contextTokenBudget = 8000;
        /** Tokens held back for the model's reply. */
        private int answerReserveTokens = 700;
        /** Cap for rules/history (extra instructions) inside the budget. */
        private int rulesHistoryCapTokens = 2000;
        /** Cap for packed evidence passages inside the budget. */
        private int evidenceCapTokens = 3000;
    }

    /**
     * Token-usage reporting + waste cuts (app.token-usage.*).
     * Prices are ESTIMATES in RM per 1,000 total tokens, blended input/output,
     * for dashboard guidance only — not billing. Override per provider in yml/env.
     */
    @Getter
    @Setter
    public static class TokenUsage {
        private Map<String, Double> pricePer1kRm = defaultPrices();
        private double defaultPricePer1kRm = 0.01d;
        /** Alert when today exceeds the prior 7-day average by this fraction. */
        private double alertThreshold = 0.30d;
        /** Providers preferred for simple/high-confidence questions, cheapest first. */
        private String cheapProviders = "muse-ember,gemini,deepseek,qwen,llama,openai,grok,claude,muse-spark";
        /** Providers preferred for complaint/booking/complex/low-confidence. */
        private String strongProviders = "muse-spark,claude,openai,gemini,grok,deepseek,qwen,llama,muse-ember";
        /** Retry once on a strong provider when confidence is in the low band. */
        private boolean escalateOnLowConfidence = true;

        private static Map<String, Double> defaultPrices() {
            Map<String, Double> m = new LinkedHashMap<String, Double>();
            m.put("openai", 0.01d);
            m.put("claude", 0.05d);
            m.put("gemini", 0.005d);
            m.put("deepseek", 0.004d);
            m.put("qwen", 0.004d);
            m.put("llama", 0.003d);
            m.put("grok", 0.02d);
            m.put("muse-spark", 0.02d);
            m.put("muse-ember", 0.002d);
            return m;
        }

        public double priceFor(String provider) {
            if (provider != null && pricePer1kRm != null) {
                Double v = pricePer1kRm.get(provider.trim().toLowerCase());
                if (v != null) {
                    return v.doubleValue();
                }
            }
            return defaultPricePer1kRm;
        }
    }

    /**
     * Stage C bot evaluation (app.eval.* / APP_EVAL_* env). Deterministic
     * metrics always run offline; the LLM judge is optional, off by default,
     * and only adds a score — it never gates the run.
     */
    @Getter
    @Setter
    public static class Eval {
        /** Optional LLM-as-judge scoring per case. Costs tokens; off by default. */
        private boolean judgeEnabled = false;
        /** Gate thresholds shown pass/fail in the portal. */
        private double recallAt20Target = 0.80d;
        private double citationPrecisionTarget = 0.90d;
        private double groundedRateTarget = 0.90d;
        private double accuracyTarget = 0.80d;
    }

    @Getter
    @Setter
    public static class MockAi {
        private boolean enabled = true;
    }

    @Getter
    @Setter
    public static class MockMeta {
        private boolean enabled = true;
    }

    @Getter
    @Setter
    public static class MockPayment {
        private boolean enabled = true;
    }

    @Getter
    @Setter
    public static class MockSocial {
        private boolean enabled = true;
    }

    /** SMTP for the sign-in forgot-password link. Blank host means reset email is off. */
    @Getter
    @Setter
    public static class Mail {
        private String host = "";
        private int port = 587;
        private String username = "";
        private String password = "";
        private String from = "admin@antcore.ai";
    }
}
