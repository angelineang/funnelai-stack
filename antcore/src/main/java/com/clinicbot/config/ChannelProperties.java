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
    private String linkedinClientId = "";
    private String linkedinClientSecret = "";
    private String xClientId = "";
    private String xClientSecret = "";
    private String googleClientId = "";
    private String googleClientSecret = "";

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
    public String getLinkedinClientId() { return linkedinClientId; }
    public void setLinkedinClientId(String linkedinClientId) { this.linkedinClientId = linkedinClientId; }
    public String getLinkedinClientSecret() { return linkedinClientSecret; }
    public void setLinkedinClientSecret(String linkedinClientSecret) { this.linkedinClientSecret = linkedinClientSecret; }
    public String getXClientId() { return xClientId; }
    public void setXClientId(String xClientId) { this.xClientId = xClientId; }
    public String getXClientSecret() { return xClientSecret; }
    public void setXClientSecret(String xClientSecret) { this.xClientSecret = xClientSecret; }
    public String getGoogleClientId() { return googleClientId; }
    public void setGoogleClientId(String googleClientId) { this.googleClientId = googleClientId; }
    public String getGoogleClientSecret() { return googleClientSecret; }
    public void setGoogleClientSecret(String googleClientSecret) { this.googleClientSecret = googleClientSecret; }
}
