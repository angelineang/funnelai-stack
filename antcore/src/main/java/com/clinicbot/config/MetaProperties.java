package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "meta")
@Getter
@Setter
public class MetaProperties {

    private final Whatsapp whatsapp = new Whatsapp();
    private final Graph graph = new Graph();

    @Getter
    @Setter
    public static class Whatsapp {
        private String apiBase = "https://graph.facebook.com/v21.0";
        private String verifyToken;
        private String accessToken;
        private String appSecret;
        private String phoneNumberId;
    }

    @Getter
    @Setter
    public static class Graph {
        private String pageAccessToken;
        private String pageId;
        private String instagramBusinessId;
    }
}
