package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Rag rag = new Rag();
    private final MockAi mockAi = new MockAi();
    private final MockMeta mockMeta = new MockMeta();
    private final MockPayment mockPayment = new MockPayment();
    private final MockSocial mockSocial = new MockSocial();
    private String publicBaseUrl = "http://localhost:8080";
    private String defaultLocale = "en";
    private String supportedLocales = "en,ms,zh";

    public Rag getRag() { return rag; }
    public MockAi getMockAi() { return mockAi; }
    public MockMeta getMockMeta() { return mockMeta; }
    public MockPayment getMockPayment() { return mockPayment; }
    public MockSocial getMockSocial() { return mockSocial; }
    public String getPublicBaseUrl() { return publicBaseUrl; }
    public void setPublicBaseUrl(String publicBaseUrl) { this.publicBaseUrl = publicBaseUrl; }
    public String getDefaultLocale() { return defaultLocale; }
    public void setDefaultLocale(String defaultLocale) { this.defaultLocale = defaultLocale; }
    public String getSupportedLocales() { return supportedLocales; }
    public void setSupportedLocales(String supportedLocales) { this.supportedLocales = supportedLocales; }

    public static class Rag {
        private int topK = 5;
        private double cacheMinScore = 0.92d;
        private boolean hybrid = true;
        private boolean keywordRetrieval = true;
        public boolean isKeywordRetrieval() { return keywordRetrieval; }
        public void setKeywordRetrieval(boolean keywordRetrieval) { this.keywordRetrieval = keywordRetrieval; }
        private boolean multiQuery = false;
        private double multiQueryWeakCosine = 0.35d;
        private int multiQueryVariants = 3;
        public boolean isMultiQuery() { return multiQuery; }
        public void setMultiQuery(boolean multiQuery) { this.multiQuery = multiQuery; }
        public double getMultiQueryWeakCosine() { return multiQueryWeakCosine; }
        public void setMultiQueryWeakCosine(double multiQueryWeakCosine) { this.multiQueryWeakCosine = multiQueryWeakCosine; }
        public int getMultiQueryVariants() { return multiQueryVariants; }
        public void setMultiQueryVariants(int multiQueryVariants) { this.multiQueryVariants = multiQueryVariants; }
        public int getTopK() { return topK; }
        public void setTopK(int topK) { this.topK = topK; }
        public double getCacheMinScore() { return cacheMinScore; }
        public void setCacheMinScore(double cacheMinScore) { this.cacheMinScore = cacheMinScore; }
        public boolean isHybrid() { return hybrid; }
        public void setHybrid(boolean hybrid) { this.hybrid = hybrid; }
    }

    public static class MockAi {
        private boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class MockMeta {
        private boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class MockPayment {
        private boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class MockSocial {
        private boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }
}
