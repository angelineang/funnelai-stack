package com.clinicbot.service;

import com.clinicbot.config.ChannelProperties;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.MetaDataDeletionRequest;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.MetaDataDeletionRequestRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MetaDataDeletionServiceTest {

    private static final String SECRET = "test-app-secret";

    private MetaDataDeletionRequestRepository requestRepository;
    private LeadRepository leadRepository;
    private TenantRepository tenantRepository;
    private LeadDeletionService leadDeletionService;
    private MetaDataDeletionService service;

    @BeforeEach
    void setUp() {
        ChannelProperties properties = new ChannelProperties();
        properties.setFacebookAppSecret(SECRET);
        requestRepository = mock(MetaDataDeletionRequestRepository.class);
        leadRepository = mock(LeadRepository.class);
        tenantRepository = mock(TenantRepository.class);
        leadDeletionService = mock(LeadDeletionService.class);
        when(requestRepository.save(any(MetaDataDeletionRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        service = new MetaDataDeletionService(properties, requestRepository, leadRepository,
                tenantRepository, leadDeletionService, new ObjectMapper());
    }

    private static String signedRequest(String secret, String userId) throws Exception {
        String payloadJson = "{\"algorithm\":\"HMAC-SHA256\",\"issued_at\":1700000000,\"user_id\":\""
                + userId + "\"}";
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        return signature + "." + payload;
    }

    @Test
    void validSignatureNoMatchStaysPendingManual() throws Exception {
        when(leadRepository.findByWaUser("12345")).thenReturn(Collections.<Lead>emptyList());

        MetaDataDeletionRequest result = service.handleCallback(signedRequest(SECRET, "12345"));

        assertEquals(MetaDataDeletionRequest.STATUS_PENDING_MANUAL, result.getStatus());
        assertEquals(0, result.getMatchedLeads());
        verify(leadDeletionService, never()).deleteLead(any(Tenant.class), any(Long.class), any(String.class));
    }

    @Test
    void validSignatureExactMetaLeadIsDeleted() throws Exception {
        Lead lead = new Lead();
        lead.setId(7L);
        lead.setTenantId(3L);
        lead.setWaUser("12345");
        lead.setChannel("messenger");
        Tenant tenant = new Tenant();
        tenant.setId(3L);
        when(leadRepository.findByWaUser("12345")).thenReturn(Collections.singletonList(lead));
        when(tenantRepository.findById(3L)).thenReturn(Optional.of(tenant));

        MetaDataDeletionRequest result = service.handleCallback(signedRequest(SECRET, "12345"));

        assertEquals(MetaDataDeletionRequest.STATUS_COMPLETED, result.getStatus());
        assertEquals(1, result.getMatchedLeads());
        verify(leadDeletionService).deleteLead(eq(tenant), eq(7L), eq("meta-data-deletion"));
    }

    @Test
    void invalidSignatureRejected() throws Exception {
        assertThrows(MetaDataDeletionService.InvalidSignedRequestException.class,
                () -> service.handleCallback(signedRequest("wrong-secret", "12345")));
        verify(requestRepository, never()).save(any(MetaDataDeletionRequest.class));
    }

    @Test
    void malformedRejected() {
        assertThrows(MetaDataDeletionService.InvalidSignedRequestException.class,
                () -> service.handleCallback("not-a-signed-request"));
        assertThrows(MetaDataDeletionService.InvalidSignedRequestException.class,
                () -> service.handleCallback(null));
        assertThrows(MetaDataDeletionService.InvalidSignedRequestException.class,
                () -> service.handleCallback("!!!.???"));
    }
}
