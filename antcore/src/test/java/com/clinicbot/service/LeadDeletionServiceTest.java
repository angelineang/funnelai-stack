package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PlatformAuditLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PlatformAuditLogRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeadDeletionServiceTest {

    private Tenant tenant(long id, String code) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setCode(code);
        return tenant;
    }

    private Lead lead(long id, long tenantId, String waUser, Long customerId) {
        Lead lead = new Lead();
        lead.setId(id);
        lead.setTenantId(tenantId);
        lead.setWaUser(waUser);
        lead.setChannel("whatsapp");
        lead.setCustomerId(customerId);
        return lead;
    }

    @Test
    void soleLeadDeletionWipesLinkedRowsAndAudits() {
        LeadRepository leads = mock(LeadRepository.class);
        PlatformAuditLogRepository audits = mock(PlatformAuditLogRepository.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(leads.findById(7L)).thenReturn(Optional.of(lead(7L, 1L, "60110001111", 9L)));
        when(leads.findByTenantIdAndCustomerId(1L, 9L))
                .thenReturn(Collections.singletonList(lead(7L, 1L, "60110001111", 9L)));
        when(jdbc.queryForList(anyString(), eq(1L)))
                .thenReturn(Collections.<Map<String, Object>>emptyList());

        Map<String, Object> out = new LeadDeletionService(leads, audits, jdbc)
                .deleteLead(tenant(1L, "demo-clinic"), 7L, "owner@example.com");

        assertEquals(Boolean.TRUE, out.get("ok"));
        assertEquals(0, out.get("remainingChannelLeads"));
        verify(jdbc).update(contains("delete from chat_log"), eq(1L), eq("60110001111"));
        verify(jdbc).update(contains("delete from loyalty_card"), eq(1L), eq("60110001111"), eq(9L));
        verify(jdbc).update(contains("delete from customer_memory"), eq(1L), eq("60110001111"), eq(9L));
        verify(jdbc).update(contains("delete from customer_identity"), eq(1L), eq(9L));
        verify(jdbc).update(contains("delete from lead"), eq(1L), eq(7L));
        ArgumentCaptor<PlatformAuditLog> audit = ArgumentCaptor.forClass(PlatformAuditLog.class);
        verify(audits).save(audit.capture());
        assertEquals("lead.deleted", audit.getValue().getAction());
        assertEquals("lead:7", audit.getValue().getTarget());
        assertTrue(audit.getValue().getDetail().indexOf("60110001111") < 0);
    }

    @Test
    void crossTenantLeadIsRejectedWithoutDeleting() {
        LeadRepository leads = mock(LeadRepository.class);
        PlatformAuditLogRepository audits = mock(PlatformAuditLogRepository.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(leads.findById(7L)).thenReturn(Optional.of(lead(7L, 2L, "60110001111", null)));

        LeadDeletionService service = new LeadDeletionService(leads, audits, jdbc);
        assertThrows(IllegalArgumentException.class,
                () -> service.deleteLead(tenant(1L, "demo-clinic"), 7L, "owner@example.com"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(audits, never()).save(any(PlatformAuditLog.class));
    }

    @Test
    void mergeAuditScrubHelpersDropOnlyTheDeletedLead() {
        assertEquals("3,9", LeadDeletionService.scrubIdList("3,7,9", 7L));
        assertEquals("", LeadDeletionService.scrubIdList("7", 7L));
        assertEquals("5|6012|promo|2026-12|2|active",
                LeadDeletionService.scrubLines(
                        "4|60110001111|promo|2026-12|1|merged\n5|6012|promo|2026-12|2|active",
                        "60110001111", 1));
        assertEquals("8|3", LeadDeletionService.scrubLines("7|2\n8|3", "7", 0));
    }
}
