package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "azure")
public class AzureProperties {

    private final Openai openai = new Openai();

    public Openai getOpenai() {
        return openai;
    }

    public boolean isOpenAiConfigured() {
        return hasText(openai.getEndpoint()) && hasText(openai.getApiKey());
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public static class Openai {
        private String endpoint;
        private String apiKey;
        private String apiVersion = "2024-06-01";
        private String chatDeployment = "gpt-4o-mini";
        private String embedDeployment = "text-embedding-3-small";

        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getApiVersion() { return apiVersion; }
        public void setApiVersion(String apiVersion) { this.apiVersion = apiVersion; }
        public String getChatDeployment() { return chatDeployment; }
        public void setChatDeployment(String chatDeployment) { this.chatDeployment = chatDeployment; }
        public String getEmbedDeployment() { return embedDeployment; }
        public void setEmbedDeployment(String embedDeployment) { this.embedDeployment = embedDeployment; }
    }
}
