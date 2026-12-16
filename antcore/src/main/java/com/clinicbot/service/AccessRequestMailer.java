package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Properties;

/** Sends a public access request to the Antcore admin mailbox. A blank MAIL_HOST leaves this off. */
@Component
public class AccessRequestMailer implements AccessRequestMail {

    private final AppProperties appProperties;

    public AccessRequestMailer(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public boolean configured() {
        AppProperties.Mail mail = appProperties.getMail();
        return mail != null && mail.getHost() != null && !mail.getHost().trim().isEmpty();
    }

    @Override
    public void send(String replyTo, String subject, String text) {
        AppProperties.Mail mail = appProperties.getMail();
        if (!configured()) {
            throw new IllegalStateException("Access requests are not set up on this server yet.");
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
        message.setFrom(PasswordResetMailer.fromAddress(mail));
        message.setTo(AccessRequestService.ADMIN);
        message.setReplyTo(replyTo);
        message.setSubject(subject);
        message.setText(text);
        sender.send(message);
    }
}
