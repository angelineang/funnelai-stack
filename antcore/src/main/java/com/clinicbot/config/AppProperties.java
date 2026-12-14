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

    @Getter
    @Setter
    public static class Rag {
        private int topK = 5;
        private double cacheMinScore = 0.92d;
        private boolean hybrid = true;
        private boolean keywordRetrieval = true;
        private boolean multiQuery = false;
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
