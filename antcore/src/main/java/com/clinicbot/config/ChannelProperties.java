package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "channels")
@Getter
@Setter
public class ChannelProperties {

    private String publicBaseUrl = "https://antcore.ai";
    private String facebookAppId = "";
    private String facebookAppSecret = "";
    private String tiktokAppId = "";
    private String tiktokAppSecret = "";
    private String xhsAppId = "";
    private String xhsAppSecret = "";
    private String linkedinClientId = "";
    private String linkedinClientSecret = "";
    private String xClientId = "";
    private String xClientSecret = "";
    private String googleClientId = "";
    private String googleClientSecret = "";

}
