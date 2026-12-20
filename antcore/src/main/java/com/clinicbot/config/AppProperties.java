package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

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
        private boolean hybrid = true;
        private boolean keywordRetrieval = true;
        private boolean multiQuery = true;
        private double multiQueryWeakCosine = 0.35d;
        private int multiQueryVariants = 3;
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
