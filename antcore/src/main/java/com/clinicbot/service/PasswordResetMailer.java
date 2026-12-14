package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Properties;

/** Sends the forgot-password link. A blank MAIL_HOST leaves this off. */
@Component
public class PasswordResetMailer {

    private final AppProperties appProperties;

    public PasswordResetMailer(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public boolean configured() {
        AppProperties.Mail mail = appProperties.getMail();
        return mail != null && mail.getHost() != null && !mail.getHost().trim().isEmpty();
    }

    public void send(String to, String link) {
        AppProperties.Mail mail = appProperties.getMail();
        if (!configured()) {
            throw new IllegalStateException("Password reset email is not set up on this server yet.");
        }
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
        message.setFrom(fromAddress(mail));
        message.setTo(to);
        message.setSubject("Reset your Antcore password");
        message.setText("Someone asked to reset the Antcore password for this email.\n\n"
                + "Open this link to choose a new password. It works for 30 minutes:\n"
                + link + "\n\n"
                + "If you did not ask for this, you can ignore this email. The current password stays as it is.");
        sender.send(message);
    }

    static String fromAddress(AppProperties.Mail mail) {
        String from = mail == null || mail.getFrom() == null ? "" : mail.getFrom().trim();
        if (PasswordResetAddresses.mailbox(from) == null) {
            return "admin@antcore.ai";
        }
        return from;
    }
}
