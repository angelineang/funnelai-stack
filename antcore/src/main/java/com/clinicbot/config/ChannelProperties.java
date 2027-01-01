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
    /** Facebook Login for Business configuration id (Meta app dashboard). Empty = classic Facebook Login fallback. */
    private String facebookLoginConfigId = "";
    /** Optional separate Login for Business configuration for Instagram. Empty = reuse facebookLoginConfigId. */
    private String instagramLoginConfigId = "";
    /** WhatsApp Embedded Signup configuration id (Meta app dashboard). Empty = manual setup only. */
    private String whatsappEmbeddedSignupConfigId = "1531097815793089";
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
