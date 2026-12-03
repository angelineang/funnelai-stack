package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "channels")
public class ChannelProperties {

    private String publicBaseUrl = "https://antcore.ai";
    private String facebookAppId = "";
    private String facebookAppSecret = "";
    private String tiktokAppId = "";
    private String tiktokAppSecret = "";
    private String xhsAppId = "";
    private String xhsAppSecret = "";

    public String getPublicBaseUrl() { return publicBaseUrl; }
    public void setPublicBaseUrl(String publicBaseUrl) { this.publicBaseUrl = publicBaseUrl; }
    public String getFacebookAppId() { return facebookAppId; }
    public void setFacebookAppId(String facebookAppId) { this.facebookAppId = facebookAppId; }
    public String getFacebookAppSecret() { return facebookAppSecret; }
    public void setFacebookAppSecret(String facebookAppSecret) { this.facebookAppSecret = facebookAppSecret; }
    public String getTiktokAppId() { return tiktokAppId; }
    public void setTiktokAppId(String tiktokAppId) { this.tiktokAppId = tiktokAppId; }
    public String getTiktokAppSecret() { return tiktokAppSecret; }
    public void setTiktokAppSecret(String tiktokAppSecret) { this.tiktokAppSecret = tiktokAppSecret; }
    public String getXhsAppId() { return xhsAppId; }
    public void setXhsAppId(String xhsAppId) { this.xhsAppId = xhsAppId; }
    public String getXhsAppSecret() { return xhsAppSecret; }
    public void setXhsAppSecret(String xhsAppSecret) { this.xhsAppSecret = xhsAppSecret; }
}
