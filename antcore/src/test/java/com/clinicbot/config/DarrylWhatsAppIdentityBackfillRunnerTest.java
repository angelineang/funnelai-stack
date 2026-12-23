package com.clinicbot.config;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.RecoveredChatMergeService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DarrylWhatsAppIdentityBackfillRunnerTest {

    private static final String PHONE_ID = "1462026270330045";
    private static final String USERNAME = "darryldrazen";
    private static final String BSUID = "MY.1234567890";

    private Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        tenant.setMetaPhoneNumberId(PHONE_ID);
        return tenant;
    }

    private Lead darryl() {
        Lead lead = new Lead();
        lead.setId(3L);
        lead.setTenantId(1L);
        lead.setWaUser("orphan:darryl");
        lead.setName("Darryl");
        lead.setChannel("whatsapp");
        return lead;
    }

    private DarrylWhatsAppIdentityBackfillRunner runner(TenantRepository tenants,
                                                        LeadRepository leads,
                                                        ChatLogRepository chats,
                                                        RecoveredChatMergeService merge,
                                                        ConversationService conversation) {
        return new DarrylWhatsAppIdentityBackfillRunner(tenants, leads, chats, merge,
                conversation, null, PHONE_ID, USERNAME, BSUID, "Darryl");
    }

    @Test
    void linksIdentityToExistingLeadMergesAndRetriesFailedBubbleOnce() {
        TenantRepository tenants = mock(TenantRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        RecoveredChatMergeService merge = mock(RecoveredChatMergeService.class);
        ConversationService conversation = mock(ConversationService.class);
        Tenant tenant = tenant();
        Lead darryl = darryl();
        darryl.setWaUser("60122");

        ChatLog failed = new ChatLog();
        failed.setId(77L);
        failed.setTenantId(1L);
        failed.setWaUser("60122");
        failed.setQuestion("Hi");
        failed.setAnswer("Hello there!");
        failed.setDeliveryStatus("failed");
        failed.setDeliveryError("WhatsApp send failed: (#100) The parameter to is required.");

        when(tenants.findByMetaPhoneNumberId(PHONE_ID)).thenReturn(Optional.of(tenant));
        when(leads.findByTenantIdAndWaBsuid(1L, BSUID))
                .thenReturn(Optional.empty(), Optional.of(darryl));
        when(leads.findByTenantIdAndWaUsernameIgnoreCase(1L, USERNAME))
                .thenReturn(Optional.empty());
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Collections.singletonList(darryl));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "60122"))
                .thenReturn(Collections.singletonList(failed));

        DarrylWhatsAppIdentityBackfillRunner runner =
                runner(tenants, leads, chats, merge, conversation);
        assertTrue(runner.backfill());

        assertEquals(BSUID, darryl.getWaBsuid());
        assertEquals(USERNAME, darryl.getWaUsername());
        verify(merge).mergeRecoveredInto(darryl);
        verify(conversation, times(1)).retryDelivery(tenant, 77L);
        // No duplicate lead created: the existing lead was saved, not a new one.
        verify(leads, times(1)).save(darryl);
    }

    @Test
    void secondRunIsNoOpNoDuplicateLeadNoResend() {
        TenantRepository tenants = mock(TenantRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        RecoveredChatMergeService merge = mock(RecoveredChatMergeService.class);
        ConversationService conversation = mock(ConversationService.class);
        Tenant tenant = tenant();
        Lead darryl = darryl();
        darryl.setWaUser("60122");
        darryl.setWaBsuid(BSUID);
        darryl.setWaUsername(USERNAME);

        when(tenants.findByMetaPhoneNumberId(PHONE_ID)).thenReturn(Optional.of(tenant));
        when(leads.findByTenantIdAndWaBsuid(1L, BSUID)).thenReturn(Optional.of(darryl));
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Collections.singletonList(darryl));

        DarrylWhatsAppIdentityBackfillRunner runner =
                runner(tenants, leads, chats, merge, conversation);
        assertFalse(runner.backfill());

        verify(leads, never()).save(any(Lead.class));
        verify(conversation, never()).retryDelivery(any(Tenant.class), any(Long.class));
    }

    @Test
    void createsLeadOnlyWhenNoneExists() {
        TenantRepository tenants = mock(TenantRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        RecoveredChatMergeService merge = mock(RecoveredChatMergeService.class);
        ConversationService conversation = mock(ConversationService.class);
        Tenant tenant = tenant();

        when(tenants.findByMetaPhoneNumberId(PHONE_ID)).thenReturn(Optional.of(tenant));
        when(leads.findByTenantIdAndWaBsuid(eq(1L), eq(BSUID)))
                .thenReturn(Optional.empty());
        when(leads.findByTenantIdAndWaUsernameIgnoreCase(1L, USERNAME))
                .thenReturn(Optional.empty());
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Collections.<Lead>emptyList());
        when(leads.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(eq(1L), eq(BSUID)))
                .thenReturn(Collections.<ChatLog>emptyList());

        DarrylWhatsAppIdentityBackfillRunner runner =
                runner(tenants, leads, chats, merge, conversation);
        assertTrue(runner.backfill());

        org.mockito.ArgumentCaptor<Lead> captor =
                org.mockito.ArgumentCaptor.forClass(Lead.class);
        verify(leads, times(1)).save(captor.capture());
        Lead created = captor.getValue();
        assertEquals("Darryl", created.getName());
        assertEquals(USERNAME, created.getWaUsername());
        assertNotNull(created.getWaBsuid());
        verify(conversation, never()).retryDelivery(any(Tenant.class), any(Long.class));
    }

    @Test
    void unknownCustomerDuplicateMergesIntoEmptyDarrylThread() {
        TenantRepository tenants = mock(TenantRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        RecoveredChatMergeService merge = mock(RecoveredChatMergeService.class);
        ConversationService conversation = mock(ConversationService.class);
        Tenant tenant = tenant();

        Lead darryl = darryl();
        darryl.setWaUser("60122"); // named WhatsApp lead, thread still empty
        Lead unknown = new Lead();
        unknown.setId(9L);
        unknown.setTenantId(1L);
        unknown.setWaUser("orphan:unknown");
        unknown.setName("Unknown customer");
        unknown.setChannel("whatsapp");

        ChatLog stated = new ChatLog();
        stated.setId(76L);
        stated.setTenantId(1L);
        stated.setWaUser("orphan:unknown");
        stated.setQuestion("I m Darryl");
        stated.setAnswer("Hi Darryl!");
        ChatLog failed = new ChatLog();
        failed.setId(77L);
        failed.setTenantId(1L);
        failed.setWaUser("60122"); // after merge the bubble sits in Darryl's thread
        failed.setQuestion("Hi");
        failed.setAnswer("Hello there!");
        failed.setDeliveryStatus("failed");
        failed.setDeliveryError("WhatsApp send failed: (#100) The parameter to is required.");

        when(tenants.findByMetaPhoneNumberId(PHONE_ID)).thenReturn(Optional.of(tenant));
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Arrays.asList(unknown, darryl));
        when(leads.findByTenantIdAndWaBsuid(1L, BSUID))
                .thenReturn(Optional.of(darryl));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "orphan:unknown"))
                .thenReturn(Collections.singletonList(stated));
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "60122"))
                .thenReturn(Collections.singletonList(failed));
        when(chats.existsByTenantIdAndWaUser(1L, "orphan:unknown")).thenReturn(true);
        when(merge.mergeThreadInto(unknown, darryl)).thenReturn(true);

        DarrylWhatsAppIdentityBackfillRunner runner =
                runner(tenants, leads, chats, merge, conversation);
        assertTrue(runner.backfill());

        assertEquals(BSUID, darryl.getWaBsuid());
        assertEquals(USERNAME, darryl.getWaUsername());
        assertEquals("Darryl", darryl.getName());
        verify(merge, times(1)).mergeThreadInto(unknown, darryl);
        verify(conversation, times(1)).retryDelivery(tenant, 77L);
    }

    @Test
    void emptyDuplicateDarrylLeadIsMergedAway() {
        TenantRepository tenants = mock(TenantRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        RecoveredChatMergeService merge = mock(RecoveredChatMergeService.class);
        ConversationService conversation = mock(ConversationService.class);
        Tenant tenant = tenant();

        Lead withChat = darryl();
        withChat.setWaUser("60122");
        withChat.setWaBsuid(BSUID);
        withChat.setWaUsername(USERNAME);
        Lead empty = darryl();
        empty.setId(8L);
        empty.setWaUser("60133");

        when(tenants.findByMetaPhoneNumberId(PHONE_ID)).thenReturn(Optional.of(tenant));
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Arrays.asList(empty, withChat));
        when(leads.findByTenantIdAndWaBsuid(1L, BSUID))
                .thenReturn(Optional.of(withChat));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chats.existsByTenantIdAndWaUser(1L, "60122")).thenReturn(true);
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "60122"))
                .thenReturn(Collections.<ChatLog>emptyList());
        when(merge.mergeThreadInto(empty, withChat)).thenReturn(true);

        DarrylWhatsAppIdentityBackfillRunner runner =
                runner(tenants, leads, chats, merge, conversation);
        assertTrue(runner.backfill());
        verify(merge, times(1)).mergeThreadInto(empty, withChat);
        verify(conversation, never()).retryDelivery(any(Tenant.class), any(Long.class));
    }

    @Test
    void identityFailedFilterOnlyMatchesIdentityErrors() {
        ChatLog identity = new ChatLog();
        identity.setDeliveryStatus("failed");
        identity.setDeliveryError("@darryldrazen uses a WhatsApp username and no "
                + "number/identity is linked yet. Ask them to send one more WhatsApp "
                + "message, then retry — the reply will go to their username.");
        assertTrue(DarrylWhatsAppIdentityBackfillRunner.isIdentityFailed(identity));

        ChatLog other = new ChatLog();
        other.setDeliveryStatus("failed");
        other.setDeliveryError("WhatsApp send failed: (#131047) Re-engagement message");
        assertFalse(DarrylWhatsAppIdentityBackfillRunner.isIdentityFailed(other));

        ChatLog sent = new ChatLog();
        sent.setDeliveryStatus("sent");
        sent.setDeliveryError("parameter to is required");
        assertFalse(DarrylWhatsAppIdentityBackfillRunner.isIdentityFailed(sent));
    }

    @Test
    void reclaimsWhatsAppRowsStrandedUnderFacebookLead() {
        TenantRepository tenants = mock(TenantRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        RecoveredChatMergeService merge = mock(RecoveredChatMergeService.class);
        ConversationService conversation = mock(ConversationService.class);
        Tenant tenant = tenant();

        // Empty WhatsApp session (identity linked, no rows under its key).
        Lead darryl = darryl();
        darryl.setWaUser(BSUID);
        darryl.setWaBsuid(BSUID);
        darryl.setWaUsername(USERNAME);
        // Same person on Facebook, carrying the WhatsApp identity + rows.
        Lead facebook = new Lead();
        facebook.setId(4L);
        facebook.setTenantId(1L);
        facebook.setWaUser("psid-darryl");
        facebook.setName("Darryl Lim");
        facebook.setChannel("facebook");
        facebook.setWaUsername(USERNAME);

        ChatLog waRow = new ChatLog();
        waRow.setId(80L);
        waRow.setTenantId(1L);
        waRow.setWaUser("psid-darryl");
        waRow.setQuestion("I m Darryl");
        waRow.setAnswer("Hi Darryl!");
        ChatLog messengerRow = new ChatLog();
        messengerRow.setId(81L);
        messengerRow.setTenantId(1L);
        messengerRow.setWaUser("psid-darryl");
        messengerRow.setQuestion("price?");
        messengerRow.setAnswer("RM299");
        messengerRow.setExternalId("mid.123");

        when(tenants.findByMetaPhoneNumberId(PHONE_ID)).thenReturn(Optional.of(tenant));
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Arrays.asList(darryl, facebook));
        when(leads.findByTenantIdAndWaBsuid(1L, BSUID)).thenReturn(Optional.of(darryl));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "psid-darryl"))
                .thenReturn(Arrays.asList(waRow, messengerRow));
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, BSUID))
                .thenReturn(Collections.singletonList(waRow));

        DarrylWhatsAppIdentityBackfillRunner runner =
                runner(tenants, leads, chats, merge, conversation);
        assertTrue(runner.backfill());

        assertEquals(BSUID, waRow.getWaUser(), "WhatsApp row back in WhatsApp thread");
        assertEquals("psid-darryl", messengerRow.getWaUser(), "Messenger row stays");
        assertEquals(null, facebook.getWaUsername(), "@username cleared off Facebook lead");
    }
}
