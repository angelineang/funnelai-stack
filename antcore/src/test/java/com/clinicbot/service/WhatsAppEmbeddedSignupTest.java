package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.ChannelProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaTemplateRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WhatsAppEmbeddedSignupTest {

    private Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(7L));
        tenant.setCode("nuvo-test");
        tenant.setName("Test Co");
        return tenant;
    }

    private WabaSetupService waba(ChannelProperties channels, RestTemplate rest,
                                  MetaWhatsAppService meta, TenantRepository tenants) {
        WaTemplateRepository templates = mock(WaTemplateRepository.class);
        when(templates.findByTenantIdOrderByNameAsc(any())).thenReturn(Collections.<WaTemplate>emptyList());
        return new WabaSetupService(tenants, templates, meta, mock(CampaignService.class),
                mock(ModelKeyCrypto.class), channels, new MetaProperties(),
                new AppProperties(), rest);
    }

    @Test
    void legacyGeneralConfigNeverUsedForWhatsApp() {
        assertEquals("1531097815793089", WabaSetupService.resolveConfigId("4587906488092529"));
        assertEquals("1531097815793089", WabaSetupService.resolveConfigId(""));
        assertEquals("1531097815793089", WabaSetupService.resolveConfigId(null));
        assertEquals("1531097815793089", new ChannelProperties().getWhatsappEmbeddedSignupConfigId());
    }

    @Test
    void statusShowsWhatsappWebhookUrlFieldsAndIncompleteSteps() {
        ChannelProperties channels = new ChannelProperties();
        channels.setFacebookAppId("app");
        channels.setFacebookAppSecret("secret");
        channels.setWhatsappEmbeddedSignupConfigId("4587906488092529");
        Tenant tenant = tenant();
        tenant.setMetaWabaId("3366927996836733");
        tenant.setMetaWabaSource("embedded_signup");
        Map<String, Object> out = waba(channels, mock(RestTemplate.class),
                mock(MetaWhatsAppService.class), mock(TenantRepository.class)).status(tenant);
        assertEquals("https://antcore.ai/webhooks/meta/whatsapp", out.get("webhookUrl"));
        assertEquals(Boolean.TRUE, out.get("incomplete"));
        assertTrue(((List<?>) out.get("incompleteSteps")).contains("phone"));
        assertTrue(((List<?>) out.get("incompleteSteps")).contains("webhook"));
        assertTrue(((List<?>) out.get("webhookFields")).contains("message_template_status_update"));
        assertTrue(((List<?>) out.get("webhookFields")).contains("phone_number_quality_update"));
        assertTrue(((List<?>) out.get("webhookFields")).contains("smb_message_echoes"));
        Map<?, ?> embedded = (Map<?, ?>) out.get("embeddedSignup");
        assertEquals("1531097815793089", embedded.get("configId"));
        assertEquals("https://antcore.ai/", embedded.get("allowedDomain"));
        assertEquals("in_progress", embedded.get("appReviewStatus"));
        assertEquals(Boolean.TRUE, embedded.get("ready"));
    }

    @Test
    void emptyTenantIsNotIncompleteAndNotConnected() {
        Map<String, Object> out = waba(new ChannelProperties(), mock(RestTemplate.class),
                mock(MetaWhatsAppService.class), mock(TenantRepository.class)).status(tenant());
        assertEquals(Boolean.FALSE, out.get("incomplete"));
        assertEquals("not_connected", out.get("honestStatus"));
    }

    @Test
    void subscribeSendsAllWebhookFields() {
        RestTemplate rest = mock(RestTemplate.class);
        when(rest.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{}"));
        MetaWhatsAppService meta = mock(MetaWhatsAppService.class);
        when(meta.tokenFor(any(Tenant.class))).thenReturn("tok");
        Tenant tenant = tenant();
        tenant.setMetaWabaId("3366927996836733");
        tenant.setMetaPhoneNumberId("1598069186715604");
        waba(new ChannelProperties(), rest, meta, mock(TenantRepository.class)).subscribeWebhook(tenant);
        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<HttpEntity> entity = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rest).exchange(url.capture(), eq(HttpMethod.POST), entity.capture(), eq(String.class));
        assertTrue(url.getValue().endsWith("/3366927996836733/subscribed_apps"));
        String body = String.valueOf(entity.getValue().getBody());
        for (String field : WabaSetupService.SUBSCRIBED_FIELDS) {
            assertTrue(body.contains(field), field);
        }
        assertTrue(tenant.getMetaWebhookSubscribedAt() != null);
    }

    private WhatsAppInboundService inbound(Tenant tenant, TenantRepository tenants,
                                           WaTemplateRepository templates) {
        TenantService tenantService = mock(TenantService.class);
        when(tenantService.requireByWhatsappTo("1598069186715604")).thenReturn(tenant);
        WhatsAppInboundService inbound = new WhatsAppInboundService(tenantService,
                mock(MetaWhatsAppService.class), mock(CustomerMessageService.class),
                mock(TelemetryService.class), mock(WhatsAppVoiceService.class));
        inbound.setTenantRepository(tenants);
        inbound.setWaTemplateRepository(templates);
        return inbound;
    }

    @Test
    void templateStatusAndQualityAndAccountWebhooksHandled() {
        Tenant tenant = tenant();
        tenant.setMetaWabaId("3366927996836733");
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.findByMetaWabaId("3366927996836733")).thenReturn(Optional.of(tenant));
        WaTemplate template = new WaTemplate();
        template.setTenantId(Long.valueOf(7L));
        template.setName("appointment_reminder");
        template.setLanguage("en");
        template.setStatus("PENDING");
        WaTemplateRepository templates = mock(WaTemplateRepository.class);
        when(templates.findByTenantIdAndNameAndLanguage(Long.valueOf(7L), "appointment_reminder", "en"))
                .thenReturn(Optional.of(template));
        WhatsAppInboundService inbound = inbound(tenant, tenants, templates);

        inbound.handleWebhookPayload("{\"entry\":[{\"id\":\"3366927996836733\",\"changes\":[{\"field\":"
                + "\"message_template_status_update\",\"value\":{\"event\":\"APPROVED\","
                + "\"message_template_name\":\"appointment_reminder\",\"message_template_language\":\"en\"}}]}]}");
        assertEquals("APPROVED", template.getStatus());
        verify(templates).save(template);

        inbound.handleWebhookPayload("{\"entry\":[{\"id\":\"3366927996836733\",\"changes\":[{\"field\":"
                + "\"phone_number_quality_update\",\"value\":{\"event\":\"FLAGGED\","
                + "\"display_phone_number\":\"+601174172562\",\"current_limit\":\"TIER_250\"}}]}]}");
        assertTrue(tenant.getMetaLastError().contains("quality"));

        inbound.handleWebhookPayload("{\"entry\":[{\"id\":\"3366927996836733\",\"changes\":[{\"field\":"
                + "\"account_update\",\"value\":{\"event\":\"ACCOUNT_RESTRICTION\"}}]}]}");
        assertTrue(tenant.getMetaLastError().contains("restricted"));
    }

    @Test
    void duplicateHistoryAndEchoAreDedupedAndEchoPausesBot() {
        Tenant tenant = tenant();
        TenantRepository tenants = mock(TenantRepository.class);
        WhatsAppInboundService inbound = inbound(tenant, tenants, mock(WaTemplateRepository.class));
        ChatLogRepository chatLogs = mock(ChatLogRepository.class);
        when(chatLogs.existsByTenantIdAndExternalId(any(), anyString())).thenReturn(true);
        when(chatLogs.findFirstByOutboundExternalId(anyString())).thenReturn(Optional.empty());
        inbound.setChatLogRepository(chatLogs);
        LeadRepository leads = mock(LeadRepository.class);
        when(leads.findByTenantIdAndWaUser(any(), anyString())).thenReturn(Optional.empty());
        when(leads.save(any())).thenAnswer(inv -> inv.getArgument(0));
        inbound.setLeadRepository(leads);

        String history = "{\"entry\":[{\"changes\":[{\"field\":\"history\",\"value\":{"
                + "\"metadata\":{\"phone_number_id\":\"1598069186715604\",\"display_phone_number\":\"601174172562\"},"
                + "\"history\":[{\"id\":\"60123456789\",\"messages\":[{\"id\":\"wamid.dup\",\"from\":\"60123456789\","
                + "\"type\":\"text\",\"text\":{\"body\":\"hi\"},\"timestamp\":\"1700000000\"}]}]}}]}]}";
        inbound.handleWebhookPayload(history);
        verify(chatLogs, org.mockito.Mockito.never()).save(any());

        String echo = "{\"entry\":[{\"changes\":[{\"field\":\"smb_message_echoes\",\"value\":{"
                + "\"metadata\":{\"phone_number_id\":\"1598069186715604\"},"
                + "\"message_echoes\":[{\"id\":\"wamid.echo\",\"to\":\"60123456789\",\"type\":\"text\","
                + "\"text\":{\"body\":\"staff reply\"},\"timestamp\":\"1700000001\"}]}}]}]}";
        inbound.handleWebhookPayload(echo);
        ArgumentCaptor<com.clinicbot.domain.Lead> lead = ArgumentCaptor.forClass(com.clinicbot.domain.Lead.class);
        verify(leads, org.mockito.Mockito.atLeastOnce()).save(lead.capture());
        assertTrue(lead.getValue().isHandover());
        assertEquals("whatsapp_app", lead.getValue().getHandoverReason());
        assertFalse(lead.getValue().getHandoverReason().isEmpty());
    }
}
