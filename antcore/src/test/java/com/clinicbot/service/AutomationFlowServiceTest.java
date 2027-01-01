package com.clinicbot.service;

import com.clinicbot.domain.AutomationFlow;
import com.clinicbot.domain.AutomationFlowRun;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.AutomationFlowRepository;
import com.clinicbot.repository.AutomationFlowRunRepository;
import com.clinicbot.repository.LeadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class AutomationFlowServiceTest {

    private final AutomationFlowRepository flowRepo = mock(AutomationFlowRepository.class);
    private final AutomationFlowRunRepository runRepo = mock(AutomationFlowRunRepository.class);
    private final LeadRepository leadRepo = mock(LeadRepository.class);
    private final ConversationService conversation = mock(ConversationService.class);
    private final AutomationFlowService service =
            new AutomationFlowService(flowRepo, runRepo, leadRepo, conversation);

    private Tenant tenant;
    private Lead lead;

    @BeforeEach
    void setUp() {
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        lead = new Lead();
        lead.setId(11L);
        lead.setTenantId(7L);
        lead.setName("Aina Tan");
        when(flowRepo.save(any(AutomationFlow.class))).thenAnswer(inv -> inv.getArgument(0));
        when(runRepo.save(any(AutomationFlowRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(leadRepo.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private AutomationFlow flow(String keyword, String channel, String stepsJson) {
        AutomationFlow flow = new AutomationFlow();
        flow.setId(3L);
        flow.setTenantId(7L);
        flow.setName("Price flow");
        flow.setKeyword(keyword);
        flow.setChannel(channel);
        flow.setMatchType(AutomationFlow.MATCH_CONTAINS);
        flow.setStepsJson(stepsJson);
        flow.setEnabled(Boolean.TRUE);
        return flow;
    }

    private void enabledFlows(AutomationFlow... flows) {
        when(flowRepo.findByTenantIdAndEnabledTrueOrderByCreatedAtAsc(7L))
                .thenReturn(new ArrayList<AutomationFlow>(Arrays.asList(flows)));
    }

    @Test
    void keywordMatchRunsReplyAndTagAndRecordsRun() {
        enabledFlows(flow("PRICE", "ANY",
                "[{\"type\":\"REPLY\",\"text\":\"Hi {name}, here is the price list.\"},"
                        + "{\"type\":\"TAG\",\"tag\":\"price-lead\"}]"));
        AutomationFlowService.Outcome out = service.tryRun(
                tenant, lead, "60123", "hi, price please", "whatsapp", "en", "mid.1");
        assertNotNull(out);
        assertEquals("Hi Aina, here is the price list.", out.reply);
        assertFalse(out.handover);
        assertEquals("price-lead", lead.getCrmTags());
        ArgumentCaptor<AutomationFlowRun> captor = ArgumentCaptor.forClass(AutomationFlowRun.class);
        verify(runRepo).save(captor.capture());
        assertEquals(AutomationFlowRun.COMPLETED, captor.getValue().getStatus());
        assertEquals("REPLY, TAG:price-lead", captor.getValue().getActionsSummary());
        assertEquals(7L, captor.getValue().getTenantId());
    }

    @Test
    void noMatchReturnsNullAndSavesNoRun() {
        enabledFlows(flow("PRICE", "ANY", "[{\"type\":\"REPLY\",\"text\":\"x\"}]"));
        assertNull(service.tryRun(tenant, lead, "60123", "hello there", "whatsapp", "en", null));
        verify(runRepo, never()).save(any(AutomationFlowRun.class));
    }

    @Test
    void channelScopedFlowDoesNotFireOnOtherChannel() {
        enabledFlows(flow("PRICE", "WHATSAPP", "[{\"type\":\"REPLY\",\"text\":\"x\"}]"));
        assertNull(service.tryRun(tenant, lead, "psid1", "price", "facebook", "en", null));
        assertNotNull(service.tryRun(tenant, lead, "60123", "price", "whatsapp", "en", null));
    }

    @Test
    void duplicateProviderMessageNeverRunsTwice() {
        enabledFlows(flow("PRICE", "ANY", "[{\"type\":\"REPLY\",\"text\":\"x\"}]"));
        when(runRepo.existsByTenantIdAndExternalMessageId(7L, "mid.9")).thenReturn(true);
        assertNull(service.tryRun(tenant, lead, "60123", "price", "whatsapp", "en", "mid.9"));
        verify(runRepo, never()).save(any(AutomationFlowRun.class));
    }

    @Test
    void cooldownStopsSameFlowLoopingForSameCustomer() {
        enabledFlows(flow("PRICE", "ANY", "[{\"type\":\"REPLY\",\"text\":\"x\"}]"));
        when(runRepo.existsByFlowIdAndUserIdAndCreatedAtAfter(eq(3L), eq("60123"), any()))
                .thenReturn(true);
        assertNull(service.tryRun(tenant, lead, "60123", "price again", "whatsapp", "en", null));
    }

    @Test
    void handoverIsStopConditionLaterStepsDoNotRun() {
        enabledFlows(flow("HUMAN", "ANY",
                "[{\"type\":\"REPLY\",\"text\":\"One moment.\"},{\"type\":\"HANDOVER\"},"
                        + "{\"type\":\"TAG\",\"tag\":\"should-not-apply\"}]"));
        AutomationFlowService.Outcome out = service.tryRun(
                tenant, lead, "60123", "human please", "whatsapp", "en", null);
        assertNotNull(out);
        assertTrue(out.handover);
        assertEquals("One moment.", out.reply);
        assertNull(lead.getCrmTags());
        verify(conversation).markHandover(eq(tenant), eq(lead), anyString());
        verify(conversation).notifyStaff(eq(tenant), anyString());
        ArgumentCaptor<AutomationFlowRun> captor = ArgumentCaptor.forClass(AutomationFlowRun.class);
        verify(runRepo).save(captor.capture());
        assertEquals(AutomationFlowRun.STOPPED_HANDOVER, captor.getValue().getStatus());
    }

    @Test
    void askBookingNeverConfirmsTeamConfirmsFirst() {
        enabledFlows(flow("BOOK", "ANY", "[{\"type\":\"ASK_BOOKING\",\"text\":\"\"}]"));
        AutomationFlowService.Outcome out = service.tryRun(
                tenant, lead, "60123", "book please", "whatsapp", "en", null);
        assertNotNull(out);
        assertTrue(out.reply.contains("our team will confirm"));
        assertFalse(out.reply.toLowerCase().contains("confirmed"));
        assertFalse(out.handover);
    }

    @Test
    void exactAndStartsWithMatching() {
        assertTrue(AutomationFlowService.keywordMatches("EXACT", "price", " Price! "));
        assertFalse(AutomationFlowService.keywordMatches("EXACT", "price", "price please"));
        assertTrue(AutomationFlowService.keywordMatches("STARTS_WITH", "promo", "Promo code?"));
        assertFalse(AutomationFlowService.keywordMatches("STARTS_WITH", "promo", "any promo"));
        assertFalse(AutomationFlowService.keywordMatches("CONTAINS", "", "anything"));
        assertFalse(AutomationFlowService.keywordMatches("CONTAINS", "price", null));
    }

    @Test
    void createLeadStepNotesSourceAndKeepsExisting() {
        lead.setReferralSource("facebook-ad");
        enabledFlows(flow("JOIN", "ANY", "[{\"type\":\"CREATE_LEAD\"}]"));
        AutomationFlowService.Outcome out = service.tryRun(
                tenant, lead, "60123", "join", "whatsapp", "en", null);
        assertNotNull(out);
        assertEquals("", out.reply);
        assertEquals("facebook-ad", lead.getReferralSource());
    }

    @Test
    void createFlowValidatesNameKeywordAndSteps() {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("name", "Promo");
        body.put("keyword", "PROMO");
        body.put("channel", "WHATSAPP");
        body.put("steps", Collections.singletonList(step("REPLY", "text", "Hi {name}")));
        Map<String, Object> view = service.createFlow(tenant, body);
        assertEquals("Promo", view.get("name"));
        assertEquals(Boolean.TRUE, view.get("enabled"));

        body.put("keyword", "  ");
        assertThrows(IllegalArgumentException.class, () -> service.createFlow(tenant, body));

        body.put("keyword", "PROMO");
        body.put("steps", Collections.emptyList());
        assertThrows(IllegalArgumentException.class, () -> service.createFlow(tenant, body));

        body.put("steps", Collections.singletonList(step("REPLY", "text", "")));
        assertThrows(IllegalArgumentException.class, () -> service.createFlow(tenant, body));

        body.put("steps", Collections.singletonList(step("DELETE_EVERYTHING", "text", "x")));
        assertThrows(IllegalArgumentException.class, () -> service.createFlow(tenant, body));
    }

    @Test
    void tenantIsolationOtherTenantFlowNotFound() {
        when(flowRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.deleteFlow(tenant, 3L));
        assertThrows(IllegalArgumentException.class, () -> service.setEnabled(tenant, 3L, false));
    }

    @Test
    void simulateIsSampleOnlyAndFirstEnabledMatchWins() {
        AutomationFlow first = flow("PRICE", "ANY", "[{\"type\":\"REPLY\",\"text\":\"Hi {name}\"}]");
        AutomationFlow second = flow("PRICE", "ANY", "[{\"type\":\"REPLY\",\"text\":\"second\"}]");
        second.setId(4L);
        AutomationFlow off = flow("PRICE", "ANY", "[{\"type\":\"REPLY\",\"text\":\"off\"}]");
        off.setId(5L);
        off.setEnabled(Boolean.FALSE);
        when(flowRepo.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Arrays.asList(first, second, off));
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("text", "price?");
        body.put("channel", "whatsapp");
        Map<String, Object> out = service.simulate(tenant, body);
        assertEquals(Boolean.TRUE, out.get("sample"));
        assertEquals(Boolean.TRUE, out.get("wouldFire"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> results = (List<Map<String, Object>>) out.get("results");
        assertEquals(Boolean.TRUE, results.get(0).get("wouldFire"));
        assertEquals(Boolean.FALSE, results.get(1).get("wouldFire"));
        assertEquals(Boolean.FALSE, results.get(2).get("wouldFire"));
        verify(runRepo, never()).save(any(AutomationFlowRun.class));
        verify(leadRepo, never()).save(any(Lead.class));
    }

    @Test
    void overviewEmptyState() {
        when(flowRepo.findByTenantIdOrderByCreatedAtDesc(anyLong()))
                .thenReturn(Collections.<AutomationFlow>emptyList());
        when(runRepo.findTop50ByTenantIdOrderByCreatedAtDesc(anyLong()))
                .thenReturn(Collections.<AutomationFlowRun>emptyList());
        Map<String, Object> out = service.overview(tenant);
        assertTrue(((List<?>) out.get("flows")).isEmpty());
        assertTrue(((List<?>) out.get("flowRuns")).isEmpty());
    }

    private Map<String, Object> step(String type, String key, String value) {
        Map<String, Object> step = new HashMap<String, Object>();
        step.put("type", type);
        step.put(key, value);
        return step;
    }
}
