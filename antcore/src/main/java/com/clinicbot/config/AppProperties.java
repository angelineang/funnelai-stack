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
    private final Session session = new Session();
    private String publicBaseUrl = "http://localhost:8080";
    private String defaultLocale = "en";
    private String supportedLocales = "en,ms,zh";

    public Rag getRag() { return rag; }
    public MockAi getMockAi() { return mockAi; }
    public MockMeta getMockMeta() { return mockMeta; }
    public MockPayment getMockPayment() { return mockPayment; }
    public MockSocial getMockSocial() { return mockSocial; }
    public Session getSession() { return session; }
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

    /** Portal sign-in ends after this many minutes with no use. 0 disables the limit. */
    public static class Session {
        private int idleMinutes = 10;
        public int getIdleMinutes() { return idleMinutes; }
        public void setIdleMinutes(int idleMinutes) { this.idleMinutes = idleMinutes; }
    }

    public static class MockSocial {
        private boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }
}
