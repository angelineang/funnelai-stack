package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Properties;

/** Expert-portal email (verification + job notices). Blank MAIL_HOST leaves this off. */
@Component
public class MarketplaceMailer {

    private final AppProperties appProperties;

    public MarketplaceMailer(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public boolean configured() {
        AppProperties.Mail mail = appProperties.getMail();
        return mail != null && mail.getHost() != null && !mail.getHost().trim().isEmpty();
    }

    public void send(String to, String subject, String text) {
        if (!configured() || to == null || !to.contains("@")) {
            return;
        }
        AppProperties.Mail mail = appProperties.getMail();
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(mail.getHost().trim());
        sender.setPort(mail.getPort() > 0 ? mail.getPort() : 587);
        String username = mail.getUsername() == null ? "" : mail.getUsername().trim();
        if (!username.isEmpty()) {
            sender.setUsername(username);
            sender.setPassword(mail.getPassword() == null ? "" : mail.getPassword());
        }
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", username.isEmpty() ? "false" : "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(PasswordResetMailer.fromAddress(mail));
        message.setTo(to.trim());
        message.setSubject(subject);
        message.setText(text);
        sender.send(message);
    }
}
