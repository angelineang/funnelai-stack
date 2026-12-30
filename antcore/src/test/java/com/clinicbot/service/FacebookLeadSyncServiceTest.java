package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FacebookLeadSyncServiceTest {

    private LeadRepository leads;
    private ChatLogRepository chatLogs;
    private FacebookLeadSyncService service;
    private FacebookMessengerService messenger;
    private Tenant tenant;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        leads = mock(LeadRepository.class);
        chatLogs = mock(ChatLogRepository.class);
        service = new FacebookLeadSyncService(
                mock(CompanyChannelRepository.class), leads, chatLogs,
                mock(SocialCommentRepository.class), mock(TenantRepository.class),
                mock(SocialCommentService.class), messenger = mock(FacebookMessengerService.class),
                new AppProperties(), new RestTemplate());
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        when(leads.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void importConversationCreatesFacebookLeadAndDedupesMessages() throws Exception {
        AtomicReference<Lead> stored = new AtomicReference<Lead>();
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("psid-1")))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(chatLogs.existsByTenantIdAndExternalId(7L, "m1")).thenReturn(false, true);
        String json = "{\"id\":\"c1\",\"updated_time\":\"2026-12-22T01:00:00+0000\","
                + "\"participants\":{\"data\":[{\"id\":\"page-9\",\"name\":\"Nuvo\"},{\"id\":\"psid-1\",\"name\":\"Mei\"}]},"
                + "\"messages\":{\"data\":[{\"id\":\"m1\",\"message\":\"Hi price?\",\"created_time\":\"2026-12-22T01:00:00+0000\",\"from\":{\"id\":\"psid-1\"}}]}}";
        int[] first = service.importConversation(tenant, "page-9", mapper.readTree(json));
        int[] second = service.importConversation(tenant, "page-9", mapper.readTree(json));
        assertEquals(1, first[0]);
        assertEquals(1, first[1]);
        assertEquals(0, second[1]);
        assertEquals("facebook", stored.get().getChannel());
        assertEquals("Mei", stored.get().getName());
        assertEquals("Facebook Messenger", stored.get().getReferralSource());
    }

    @Test
    void missedCallThreadTalliesWithBusinessSuite() throws Exception {
        // Md Badul Hassai 25 Nov: missed call + call-window notice + business
        // "Call now" x3 + call prompt x3. Graph returns newest first.
        java.util.List<ChatLog> saved = new java.util.ArrayList<ChatLog>();
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> {
            saved.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
        AtomicReference<Lead> stored = new AtomicReference<Lead>();
        Lead existingLead = new Lead();
        existingLead.setTenantId(7L);
        existingLead.setWaUser("psid-1");
        existingLead.setPreferredDay("within the next 7 days (2026-12-28)");
        stored.set(existingLead);
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("psid-1")))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        StringBuilder msgs = new StringBuilder();
        for (int i = 3; i >= 1; i--) {
            msgs.append("{\"id\":\"cp").append(i)
                    .append("\",\"message\":\"An audio call prompt was sent.\",\"created_time\":\"2026-11-25T04:55:00+0000\",\"from\":{\"id\":\"page-9\"}},");
        }
        for (int i = 3; i >= 1; i--) {
            msgs.append("{\"id\":\"cn").append(i)
                    .append("\",\"message\":\"Call now to get faster service.\",\"created_time\":\"2026-11-25T04:55:00+0000\",\"from\":{\"id\":\"page-9\"}},");
        }
        msgs.append("{\"id\":\"sys2\",\"message\":\"You can call Md Badul Hassai within the next 7 days.\",\"created_time\":\"2026-11-25T04:55:00+0000\",\"from\":{\"id\":\"psid-1\"}},");
        msgs.append("{\"id\":\"sys1\",\"message\":\"You missed a call from Md Badul.\",\"created_time\":\"2026-11-25T04:55:00+0000\",\"from\":{\"id\":\"psid-1\"}}");
        String json = "{\"id\":\"c1\",\"updated_time\":\"2026-11-25T04:55:00+0000\","
                + "\"participants\":{\"data\":[{\"id\":\"page-9\",\"name\":\"Nuvo\"},"
                + "{\"id\":\"psid-1\",\"name\":\"Md Badul Hassai\"}]},"
                + "\"messages\":{\"data\":[" + msgs + "]}}";
        int[] r = service.importConversation(tenant, "page-9", mapper.readTree(json));
        assertEquals(8, r[1]);
        long system = saved.stream().filter(x -> "system".equals(x.getOutcome())).count();
        long callNow = saved.stream()
                .filter(x -> "Call now to get faster service.".equals(x.getAnswer())).count();
        assertEquals(5, system);
        assertEquals(3, callNow);
        assertTrue(saved.stream().noneMatch(x -> x.getQuestion() != null
                && x.getQuestion().contains("missed a call")));
        assertNull(stored.get().getPreferredDay());
    }

    @Test
    void resyncReclassifiesLegacySystemRowAndDropsBotAnswer() throws Exception {
        ChatLog legacy = new ChatLog();
        legacy.setTenantId(7L);
        legacy.setWaUser("psid-1");
        legacy.setExternalId("sys1");
        legacy.setQuestion("You missed a call from Md Badul.");
        legacy.setAnswer("I'm not sure about that yet. Would you like me to connect you with our team?");
        legacy.setOutcome("deterministic");
        when(chatLogs.findFirstByTenantIdAndExternalId(7L, "sys1"))
                .thenReturn(Optional.of(legacy));
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("psid-1")))
                .thenReturn(Optional.of(new Lead()));
        String json = "{\"id\":\"c1\",\"updated_time\":\"2026-11-25T04:55:00+0000\","
                + "\"participants\":{\"data\":[{\"id\":\"page-9\"},{\"id\":\"psid-1\",\"name\":\"Md Badul\"}]},"
                + "\"messages\":{\"data\":[{\"id\":\"sys1\",\"message\":\"You missed a call from Md Badul.\","
                + "\"created_time\":\"2026-11-25T04:55:00+0000\",\"from\":{\"id\":\"psid-1\"}}]}}";
        service.importConversation(tenant, "page-9", mapper.readTree(json));
        assertEquals("[system]", legacy.getQuestion());
        assertEquals("You missed a call from Md Badul.", legacy.getAnswer());
        assertEquals("system", legacy.getOutcome());
    }

    @Test
    void leadgenNodeStoresFormLeadOnce() throws Exception {
        AtomicReference<Lead> stored = new AtomicReference<Lead>();
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("fb-lead:123")))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "{\"id\":\"123\",\"created_time\":\"2026-12-22T01:00:00+0000\",\"field_data\":["
                + "{\"name\":\"full_name\",\"values\":[\"Aina\"]},"
                + "{\"name\":\"phone_number\",\"values\":[\"60123456789\"]}]}";
        assertTrue(service.storeLeadgenNode(tenant, mapper.readTree(json), "Hydrafacial form"));
        assertEquals("Aina", stored.get().getName());
        assertEquals("60123456789", stored.get().getPhone());
        assertEquals("Facebook Lead Ads", stored.get().getReferralSource());
    }

    @Test
    void graphTemplateHasShortTimeouts() throws Exception {
        RestTemplate graph = FacebookLeadSyncService.graphTemplate(new RestTemplate());
        java.lang.reflect.Field f = org.springframework.http.client.SimpleClientHttpRequestFactory.class
                .getDeclaredField("readTimeout");
        f.setAccessible(true);
        assertEquals(15000, f.getInt(graph.getRequestFactory()));
    }

    @Test
    void gatedMessageGivesTestStepsNotAdvancedAccessOnly() {
        String m = FacebookLeadSyncService.LEAD_ADS_GATED_MESSAGE;
        assertTrue(m.contains("reconnect Facebook"));
        assertTrue(m.contains("Lead Access"));
        assertTrue(m.contains("Lead Ads Testing Tool"));
        assertTrue(m.contains("before Advanced Access"));
    }

    @Test
    void leadgenDetection() {
        assertTrue(FacebookLeadSyncService.isLeadgen(
                "{\"object\":\"page\",\"entry\":[{\"changes\":[{\"field\":\"leadgen\"}]}]}"));
    }

    @Test
    void statusIsGrantedOnceLeadAdsLeadsStored() {
        CompanyChannel row = new CompanyChannel();
        row.setPlatform("facebook");
        row.setPageId("page-9");
        row.setPageAccessToken("token");
        when(messenger.channelFor(tenant)).thenReturn(row);
        when(leads.countByTenantIdAndWaUserStartingWith(7L, "fb-lead:")).thenReturn(1L);
        java.util.Map<String, Object> status = service.statusFor(tenant);
        assertEquals("granted", status.get("leadAdsAccess"));
        assertEquals(1L, ((Number) status.get("leadAdsLeadCount")).longValue());
    }
}
