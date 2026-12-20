package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.KnowledgeSuggestionRepository;
import com.clinicbot.repository.UnansweredRepository;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class CorrectionLearningServiceTest {

    @Test
    public void similarQuestionsShareCluster() {
        String a = CorrectionLearningService.clusterKey("Do you have parking near the shop?");
        String b = CorrectionLearningService.clusterKey("parking near shop available?");
        assertEquals(a, b);
    }

    @Test
    public void staffReplyCapturedAsSuggestion() {
        KnowledgeSuggestionRepository suggestions = mock(KnowledgeSuggestionRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        RagService rag = mock(RagService.class);
        ChatLog turn = new ChatLog();
        turn.setQuestion("Do you have parking?");
        turn.setAnswer("I am not sure.");
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(1L, "60123"))
                .thenReturn(Collections.singletonList(turn));
        when(suggestions.findFirstByTenantIdAndClusterKeyAndStatusOrderByIdDesc(
                eq(1L), any(String.class), eq(KnowledgeSuggestion.STATUS_PENDING)))
                .thenReturn(Optional.empty());
        when(suggestions.save(any(KnowledgeSuggestion.class))).thenAnswer(inv -> inv.getArgument(0));
        CorrectionLearningService service = new CorrectionLearningService(
                suggestions, chats, mock(UnansweredRepository.class), rag);
        Tenant tenant = new Tenant(); tenant.setId(1L); tenant.setCode("demo");
        KnowledgeSuggestion s = service.captureStaffReply(tenant, "60123", "Yes, free parking behind the shop.");
        assertNotNull(s);
        assertEquals("Do you have parking?", s.getQuestion());
        assertEquals(KnowledgeSuggestion.SOURCE_STAFF_REPLY, s.getSource());
        assertEquals(KnowledgeSuggestion.STATUS_PENDING, s.getStatus());
    }

    @Test
    public void approveIngestsAndRejectsCrossTenant() {
        KnowledgeSuggestionRepository suggestions = mock(KnowledgeSuggestionRepository.class);
        RagService rag = mock(RagService.class);
        KnowledgeSuggestion s = new KnowledgeSuggestion();
        s.setId(5L); s.setTenantId(1L); s.setQuestion("Parking?");
        s.setSuggestedAnswer("Free parking behind the shop.");
        when(suggestions.findById(5L)).thenReturn(Optional.of(s));
        when(suggestions.save(any(KnowledgeSuggestion.class))).thenAnswer(inv -> inv.getArgument(0));
        CorrectionLearningService service = new CorrectionLearningService(
                suggestions, mock(ChatLogRepository.class), mock(UnansweredRepository.class), rag);
        Tenant owner = new Tenant(); owner.setId(1L); owner.setCode("demo");
        Tenant other = new Tenant(); other.setId(2L); other.setCode("other");
        assertThrows(IllegalArgumentException.class, () -> service.approve(other, 5L, null));
        KnowledgeSuggestion approved = service.approve(owner, 5L, null);
        assertEquals(KnowledgeSuggestion.STATUS_APPROVED, approved.getStatus());
        verify(rag).ingest(eq(owner), any(String.class), any(String.class), eq("correction-learning"));
    }

    @Test
    public void noQuestionNothingLearned() {
        ChatLogRepository chats = mock(ChatLogRepository.class);
        when(chats.findByTenantIdAndWaUserOrderByCreatedAtAsc(any(), any()))
                .thenReturn(Collections.<ChatLog>emptyList());
        CorrectionLearningService service = new CorrectionLearningService(
                mock(KnowledgeSuggestionRepository.class), chats,
                mock(UnansweredRepository.class), mock(RagService.class));
        Tenant tenant = new Tenant(); tenant.setId(1L);
        assertNull(service.captureStaffReply(tenant, "60123", "Hello"));
    }
}
