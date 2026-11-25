package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "meta")
public class MetaProperties {

    private final Whatsapp whatsapp = new Whatsapp();
    private final Graph graph = new Graph();

    public Whatsapp getWhatsapp() { return whatsapp; }
    public Graph getGraph() { return graph; }

    public static class Whatsapp {
        private String apiBase = "https://graph.facebook.com/v21.0";
        private String verifyToken;
        private String accessToken;
        private String appSecret;
        private String phoneNumberId;
        public String getApiBase() { return apiBase; }
        public void setApiBase(String apiBase) { this.apiBase = apiBase; }
        public String getVerifyToken() { return verifyToken; }
        public void setVerifyToken(String verifyToken) { this.verifyToken = verifyToken; }
        public String getAccessToken() { return accessToken; }
        public void setAccessToken(String accessToken) { this.accessToken = accessToken; }
        public String getAppSecret() { return appSecret; }
        public void setAppSecret(String appSecret) { this.appSecret = appSecret; }
        public String getPhoneNumberId() { return phoneNumberId; }
        public void setPhoneNumberId(String phoneNumberId) { this.phoneNumberId = phoneNumberId; }
    }

    public static class Graph {
        private String pageAccessToken;
        private String pageId;
        private String instagramBusinessId;
        public String getPageAccessToken() { return pageAccessToken; }
        public void setPageAccessToken(String pageAccessToken) { this.pageAccessToken = pageAccessToken; }
        public String getPageId() { return pageId; }
        public void setPageId(String pageId) { this.pageId = pageId; }
        public String getInstagramBusinessId() { return instagramBusinessId; }
        public void setInstagramBusinessId(String instagramBusinessId) { this.instagramBusinessId = instagramBusinessId; }
    }
}
