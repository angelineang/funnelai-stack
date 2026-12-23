package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecoveredChatMergeServiceTest {

    @Test
    void statedNameHandlesMissingApostrophe() {
        assertEquals("Darryl", RecoveredChatMergeService.statedName("I m Darryl"));
        assertEquals("Darryl", RecoveredChatMergeService.statedName("im Darryl"));
        assertEquals("Darryl", RecoveredChatMergeService.statedName("I'm Darryl"));
    }

    @Test
    void unknownRecoveredThreadMergesIntoDarrylLead() {
        ChatLogRepository chats = mock(ChatLogRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        RecoveredChatMergeService service = new RecoveredChatMergeService(chats, leads);

        Lead orphan = new Lead();
        orphan.setId(9L);
        orphan.setTenantId(1L);
        orphan.setWaUser("orphan:unknown");
        orphan.setName("Unknown customer");
        orphan.setChannel("whatsapp");

        Lead darryl = new Lead();
        darryl.setId(3L);
        darryl.setTenantId(1L);
        darryl.setWaUser("60122");
        darryl.setName("Darryl");
        darryl.setChannel("whatsapp");
        darryl.setWaUsername("darryldrazen");
        darryl.setWaBsuid("MY.123");

        ChatLog hi = new ChatLog();
        hi.setTenantId(1L);
        hi.setWaUser("orphan:unknown");
        hi.setQuestion("Hi");
        ChatLog stated = new ChatLog();
        stated.setTenantId(1L);
        stated.setWaUser("orphan:unknown");
        stated.setQuestion("I m Darryl");

        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "orphan:unknown"))
                .thenReturn(Arrays.asList(hi, stated));
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Arrays.asList(orphan, darryl));

        assertTrue(service.mergeRecovered(orphan));
        assertEquals("60122", hi.getWaUser());
        assertEquals("60122", stated.getWaUser());
        verify(leads).delete(orphan);
        verify(leads).save(darryl);
    }

    @Test
    void ambiguousNameDoesNotMerge() {
        ChatLogRepository chats = mock(ChatLogRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        RecoveredChatMergeService service = new RecoveredChatMergeService(chats, leads);

        Lead orphan = new Lead();
        orphan.setId(9L);
        orphan.setTenantId(1L);
        orphan.setWaUser("orphan:unknown");
        orphan.setName("Unknown customer");

        Lead a = new Lead();
        a.setId(3L); a.setTenantId(1L); a.setWaUser("6011"); a.setName("Darryl");
        Lead b = new Lead();
        b.setId(4L); b.setTenantId(1L); b.setWaUser("6022"); b.setName("Darryl");

        ChatLog stated = new ChatLog();
        stated.setTenantId(1L);
        stated.setWaUser("orphan:unknown");
        stated.setQuestion("I m Darryl");

        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "orphan:unknown"))
                .thenReturn(Collections.singletonList(stated));
        when(leads.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Arrays.asList(orphan, a, b));

        assertEquals(false, service.mergeRecovered(orphan));
        assertEquals("orphan:unknown", stated.getWaUser());
    }
}
