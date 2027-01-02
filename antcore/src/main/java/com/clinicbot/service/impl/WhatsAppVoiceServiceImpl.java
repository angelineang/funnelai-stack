package com.clinicbot.service.impl;

import com.clinicbot.service.OpenAiClientService;
import com.clinicbot.service.WhatsAppMedia;
import com.clinicbot.service.WhatsAppVoiceService;
import com.clinicbot.service.MetaWhatsAppService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class WhatsAppVoiceServiceImpl implements WhatsAppVoiceService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppVoiceServiceImpl.class);

    private final MetaWhatsAppService metaWhatsAppService;
    private final OpenAiClientService openAiClientService;

    public WhatsAppVoiceServiceImpl(MetaWhatsAppService metaWhatsAppService,
                                    OpenAiClientService openAiClientService) {
        this.metaWhatsAppService = metaWhatsAppService;
        this.openAiClientService = openAiClientService;
    }

    @Override
    public String transcript(String mediaId) {
        if (mediaId == null || mediaId.trim().isEmpty()) {
            return "";
        }
        try {
            WhatsAppMedia media = metaWhatsAppService.downloadMedia(mediaId.trim());
            if (media == null || media.getBytes() == null || media.getBytes().length == 0) {
                return "";
            }
            String heard = openAiClientService.transcribe(media.getBytes(), filename(media.getMimeType()));
            return heard == null ? "" : heard.trim();
        } catch (RuntimeException ex) {
            log.warn("WhatsApp voice was not transcribed: {}", ex.getMessage());
            return "";
        }
    }

    @Override
    public WhatsAppMedia media(String mediaId) {
        if (mediaId == null || mediaId.trim().isEmpty()) return null;
        try { return metaWhatsAppService.downloadMedia(mediaId.trim()); }
        catch (RuntimeException ex) { log.warn("WhatsApp voice media download failed: {}", ex.getMessage()); return null; }
    }

    /** Transcription needs a filename. WhatsApp voice notes are usually ogg/opus. */
    public static String filename(String mime) {
        String value = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (value.contains("mpeg") || value.contains("mp3")) {
            return "voice.mp3";
        }
        if (value.contains("mp4") || value.contains("m4a")) {
            return "voice.m4a";
        }
        if (value.contains("wav")) {
            return "voice.wav";
        }
        if (value.contains("webm")) {
            return "voice.webm";
        }
        return "voice.ogg";
    }
}
