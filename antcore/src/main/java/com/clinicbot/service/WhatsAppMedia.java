package com.clinicbot.service;

import lombok.Getter;
import lombok.Setter;

/** Audio bytes downloaded from a WhatsApp voice or audio message. The bytes are not stored. */
@Getter
@Setter
public class WhatsAppMedia {

    private byte[] bytes;
    private String mimeType;
}
