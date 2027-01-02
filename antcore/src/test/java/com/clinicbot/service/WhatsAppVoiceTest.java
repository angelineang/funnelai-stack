package com.clinicbot.service;

import com.clinicbot.config.TelemetryRestInterceptor;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.impl.WhatsAppVoiceServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WhatsAppVoiceTest {

    @Test
    void voiceNoteIsAnsweredAsTheSpokenWords() throws Exception {
        Tenant tenant = company();
        TenantService tenants = mock(TenantService.class);
        when(tenants.requireByWhatsappTo("pnid")).thenReturn(tenant);
        WhatsAppVoiceService voice = mock(WhatsAppVoiceService.class);
        when(voice.transcript("media-1")).thenReturn("Do you have a table tomorrow");
        CustomerMessageService messages = mock(CustomerMessageService.class);
        WhatsAppInboundService inbound = new WhatsAppInboundService(
                tenants, mock(MetaWhatsAppService.class), messages, mock(TelemetryService.class), voice);

        inbound.handleWebhookPayload(audioPayload("media-1"));

        verify(messages).handle(eq(tenant), eq("601234"), eq("Do you have a table tomorrow"),
                any(CustomerMessageService.ReplySender.class), eq("whatsapp"), isNull());
        verify(messages, never()).replyUnheardVoice(any(Tenant.class), any(String.class),
                any(CustomerMessageService.ReplySender.class), any(String.class), any(String.class));
    }

    @Test
    void aVoiceNoteWithNoWordsAsksThemToType() throws Exception {
        Tenant tenant = company();
        TenantService tenants = mock(TenantService.class);
        when(tenants.requireByWhatsappTo("pnid")).thenReturn(tenant);
        WhatsAppVoiceService voice = mock(WhatsAppVoiceService.class);
        when(voice.transcript("media-1")).thenReturn("");
        CustomerMessageService messages = mock(CustomerMessageService.class);
        WhatsAppInboundService inbound = new WhatsAppInboundService(
                tenants, mock(MetaWhatsAppService.class), messages, mock(TelemetryService.class), voice);

        inbound.handleWebhookPayload(audioPayload("media-1"));

        verify(messages).replyUnheardVoice(eq(tenant), eq("601234"),
                any(CustomerMessageService.ReplySender.class), eq("whatsapp"), isNull());
        verify(messages, never()).handle(any(Tenant.class), any(String.class), any(String.class),
                any(CustomerMessageService.ReplySender.class), any(String.class), any(String.class));
    }

    @Test
    void filenameFollowsTheAudioType() {
        assertEquals("voice.ogg", WhatsAppVoiceServiceImpl.filename("audio/ogg; codecs=opus"));
        assertEquals("voice.mp3", WhatsAppVoiceServiceImpl.filename("audio/mpeg"));
        assertEquals("voice.ogg", WhatsAppVoiceServiceImpl.filename(null));
    }

    @Test
    void transcriptJsonIsWordsOnly() {
        assertEquals("book a table", OpenAiClientService.transcriptOf("{\"text\":\"book a table\"}"));
        assertEquals("", OpenAiClientService.transcriptOf(""));
        assertEquals("", OpenAiClientService.transcriptOf("not-json"));
    }

    @Test
    void deprecatedTranscriptionModelsMigrateToGptTranscribe() {
        assertEquals("gpt-transcribe", OpenAiClientService.resolveTranscribeModel(null));
        assertEquals("gpt-transcribe", OpenAiClientService.resolveTranscribeModel(""));
        assertEquals("gpt-transcribe", OpenAiClientService.resolveTranscribeModel("whisper-1"));
        assertEquals("gpt-transcribe", OpenAiClientService.resolveTranscribeModel("gpt-4o-mini-transcribe"));
        assertEquals("gpt-transcribe", OpenAiClientService.resolveTranscribeModel("gpt-transcribe"));
    }

    @Test
    void gptTranscribeBodyHintsMalaysianLanguagesAsJson() {
        org.springframework.util.MultiValueMap<String, Object> body =
                OpenAiClientService.transcriptionBody(new byte[] {1}, "voice.ogg", "gpt-transcribe");
        assertEquals("gpt-transcribe", body.getFirst("model"));
        assertEquals("json", body.getFirst("response_format"));
        assertEquals(java.util.Arrays.asList("ms", "en", "zh"), body.get("languages[]"));
        assertEquals(null, body.getFirst("language"));
    }

    @Test
    void unsupportedAudioFormatIsRejectedPlainly() {
        assertTrue(OpenAiClientService.supportedAudioFilename("voice.ogg"));
        assertTrue(OpenAiClientService.supportedAudioFilename("voice.m4a"));
        assertEquals(false, OpenAiClientService.supportedAudioFilename("voice.amr"));
        assertEquals(false, OpenAiClientService.supportedAudioFilename("notes.txt"));
        assertEquals(false, OpenAiClientService.supportedAudioFilename(null));
    }

    @Test
    void mediaLookupReadsTheUrlAndRejectsALongFile() {
        String[] located = MetaWhatsAppService.mediaLocator(
                "{\"url\":\"https://lookaside.fbsbx.com/whatsapp_business/attachments/?mid=1\",\"mime_type\":\"audio/ogg\",\"file_size\":1200}");
        assertEquals("https://lookaside.fbsbx.com/whatsapp_business/attachments/?mid=1", located[0]);
        assertEquals("audio/ogg", located[1]);
        assertThrows(IllegalArgumentException.class, () -> MetaWhatsAppService.mediaLocator(
                "{\"url\":\"https://lookaside.fbsbx.com/a\",\"mime_type\":\"audio/ogg\",\"file_size\":" + (17L * 1024 * 1024) + "}"));
    }

    @Test
    void audioBytesStayOutOfTelemetry() {
        byte[] audio = new byte[] {0, 1, 2, 3};
        assertEquals("bytes=4", TelemetryRestInterceptor.logBody(MediaType.parseMediaType("audio/ogg"), audio));
        assertEquals("bytes=4", TelemetryRestInterceptor.logBody(MediaType.MULTIPART_FORM_DATA, audio));
        assertEquals("{\"text\":\"hi\"}", TelemetryRestInterceptor.logBody(
                MediaType.APPLICATION_JSON, "{\"text\":\"hi\"}".getBytes(StandardCharsets.UTF_8)));
        String redacted = TelemetryService.redact("{\"url\":\"https://lookaside.fbsbx.com/whatsapp_business/attachments/?mid=secret\"}");
        assertTrue(redacted.contains("[media]"));
        assertTrue(!redacted.contains("mid=secret"));
    }

    @Test
    void downloadStopsWhenTheVoiceNoteIsTooLong() {
        byte[] big = new byte[8];
        assertThrows(IllegalArgumentException.class, () -> MetaWhatsAppService.readLimited(new ByteArrayInputStream(big), 4));
    }

    private static Tenant company() {
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(1L));
        tenant.setCode("nuvo");
        tenant.setLocale("en");
        return tenant;
    }

    private static String audioPayload(String mediaId) throws Exception {
        return new ObjectMapper().writeValueAsString(new ObjectMapper().readTree(
                "{\"entry\":[{\"changes\":[{\"value\":{\"metadata\":{\"phone_number_id\":\"pnid\"},"
                        + "\"messages\":[{\"from\":\"601234\",\"type\":\"audio\",\"audio\":{\"id\":\""
                        + mediaId + "\",\"voice\":true}}]}}]}]}"));
    }
}
