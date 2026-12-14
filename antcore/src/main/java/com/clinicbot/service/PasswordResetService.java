package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Forgot-password on the sign-in page.
 * The link is stored as a hash, then emailed. An unknown login gets the same reply as a known one.
 */
@Service
public class PasswordResetService {

    public static final int MINUTES = 30;

    private final PortalAuthService portalAuthService;
    private final PasswordResetMailer mailer;
    private final AppProperties appProperties;

    public PasswordResetService(PortalAuthService portalAuthService,
                                PasswordResetMailer mailer,
                                AppProperties appProperties) {
        this.portalAuthService = portalAuthService;
        this.mailer = mailer;
        this.appProperties = appProperties;
    }

    public void request(String login) {
        if (!mailer.configured()) {
            throw new IllegalStateException("Password reset email is not set up on this server yet.");
        }
        String key = login == null ? "" : login.trim();
        if (key.isEmpty()) {
            throw new IllegalArgumentException("Enter the email or username for this account.");
        }
        PasswordResetAddresses.Target target = portalAuthService.matchForReset(key);
        if (target == null) {
            return;
        }
        String token = PasswordResetAddresses.newToken();
        portalAuthService.saveResetToken(target.id, PasswordResetAddresses.hash(token),
                Instant.now().plus(Duration.ofMinutes(MINUTES)));
        try {
            mailer.send(target.to, resetLink(token));
        } catch (RuntimeException ex) {
            throw new IllegalStateException("The reset email could not be sent. Try again in a moment.");
        }
    }

    public void reset(String token, String password, String confirm) {
        portalAuthService.completeReset(token, password, confirm);
    }

    String resetLink(String token) {
        String base = appProperties.getPublicBaseUrl();
        if (base == null || base.trim().isEmpty()) {
            base = "https://antcore.ai";
        }
        base = base.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/login?reset=" + token;
    }
}
