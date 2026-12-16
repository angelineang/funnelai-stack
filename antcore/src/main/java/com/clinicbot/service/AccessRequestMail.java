package com.clinicbot.service;

/** Delivers one access-request email. The admin address is chosen by the caller. */
public interface AccessRequestMail {

    boolean configured();

    void send(String replyTo, String subject, String text);
}
