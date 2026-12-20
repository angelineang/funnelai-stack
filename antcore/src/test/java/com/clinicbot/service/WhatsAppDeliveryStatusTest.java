package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WhatsAppDeliveryStatusTest {

    @Test
    void failedStatusIsRecordedInTelemetryWithMetaError() {
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(1L));
        tenant.setCode("antcore");
        TenantService tenants = mock(TenantService.class);
        when(tenants.requireByWhatsappTo("pnid")).thenReturn(tenant);
        TelemetryService telemetry = mock(TelemetryService.class);
        WhatsAppInboundService inbound = new WhatsAppInboundService(
                tenants, mock(MetaWhatsAppService.class), mock(CustomerMessageService.class),
                telemetry, mock(WhatsAppVoiceService.class));

        inbound.handleWebhookPayload("{\"object\":\"whatsapp_business_account\",\"entry\":[{\"changes\":[{\"value\":{"
                + "\"metadata\":{\"phone_number_id\":\"pnid\"},"
                + "\"statuses\":[{\"id\":\"wamid.1\",\"status\":\"failed\",\"recipient_id\":\"601234\","
                + "\"errors\":[{\"code\":131031,\"title\":\"Business Account locked\","
                + "\"error_data\":{\"details\":\"Business account has been locked.\"}}]}]"
                + "},\"field\":\"messages\"}]}]}");

        ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
        verify(telemetry).recordOutbound(eq(TelemetryService.MODULE_WHATSAPP),
                eq("whatsapp.deliveryFailed"), eq("pnid"), detail.capture(),
                eq(Long.valueOf(1L)), eq("antcore"), eq(502));
        assertTrue(detail.getValue().contains("131031"));
        assertTrue(detail.getValue().contains("Business Account locked"));
        assertTrue(detail.getValue().contains("wamid.1"));
    }

    @Test
    void deliveredStatusDoesNotRecordTelemetry() {
        TelemetryService telemetry = mock(TelemetryService.class);
        WhatsAppInboundService inbound = new WhatsAppInboundService(
                mock(TenantService.class), mock(MetaWhatsAppService.class),
                mock(CustomerMessageService.class), telemetry, mock(WhatsAppVoiceService.class));

        inbound.handleWebhookPayload("{\"entry\":[{\"changes\":[{\"value\":{"
                + "\"metadata\":{\"phone_number_id\":\"pnid\"},"
                + "\"statuses\":[{\"id\":\"wamid.2\",\"status\":\"delivered\",\"recipient_id\":\"601234\"}]"
                + "}}]}]}");

        verify(telemetry, never()).recordOutbound(any(), any(), any(), any(), any(), any(), anyInt());
    }
}
