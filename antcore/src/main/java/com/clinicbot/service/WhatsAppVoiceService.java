package com.clinicbot.service;

/**
 * Turns one WhatsApp voice or audio message into the words the customer said.
 * Callers depend on this contract. {@link com.clinicbot.service.impl.WhatsAppVoiceServiceImpl} does the work.
 */
public interface WhatsAppVoiceService {

    /**
     * Plain transcript. Empty when the audio cannot be downloaded or no words were heard.
     * Never returns the audio itself.
     */
    String transcript(String mediaId);

    /** Downloaded audio for playback storage, or null. */
    default WhatsAppMedia media(String mediaId) { return null; }
}
