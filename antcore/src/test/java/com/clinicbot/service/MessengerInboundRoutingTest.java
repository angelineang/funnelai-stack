package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessengerInboundRoutingTest {

    private CompanyChannel row(long id, long tenant, String pageToken, Instant synced) {
        CompanyChannel row = new CompanyChannel();
        row.setId(id);
        row.setTenantId(tenant);
        row.setPlatform("facebook");
        row.setPageId("12345");
        row.setAccountId("12345");
        row.setAccessToken("user-token");
        row.setPageAccessToken(pageToken);
        row.setSyncedAt(synced);
        return row;
    }

    @Test
    void duplicatePageRowsRouteToRowWithPageTokenInsteadOfDroppingInbound() {
        CompanyChannel demo = row(1L, 10L, null, Instant.now());
        CompanyChannel live = row(2L, 20L, "page-token", Instant.now().minusSeconds(3600));
        CompanyChannel best = FacebookMessengerService.bestRow(Arrays.asList(demo, live), "12345");
        assertEquals(Long.valueOf(20L), best.getTenantId());
    }

    @Test
    void stickerOnlyMessageStillProducesEventWithMid() {
        String payload = "{\"object\":\"page\",\"entry\":[{\"id\":\"12345\",\"messaging\":["
                + "{\"sender\":{\"id\":\"999\"},\"recipient\":{\"id\":\"12345\"},"
                + "\"message\":{\"mid\":\"stk1\",\"sticker_id\":\"369239263222822\","
                + "\"attachments\":[{\"type\":\"image\"}]}}]}]}";
        java.util.List<FacebookMessengerPayload.Event> events = FacebookMessengerPayload.parse(payload);
        assertEquals(1, events.size());
        assertEquals("[Photo]", events.get(0).getText());
        assertEquals("stk1", events.get(0).getMessageId());
    }

    @Test
    void retryBackoffGrowsInsteadOfInstantDrop() {
        assertTrue(InboundQueue.backoffSeconds(1) >= 5L);
        assertTrue(InboundQueue.backoffSeconds(4) > InboundQueue.backoffSeconds(1));
    }

    @Test
    void importedCopyOfBotReplyHiddenButGenuineImportedHistoryKept() {
        Instant at = Instant.now();
        ChatLog turn = new ChatLog();
        turn.setQuestion("How many types of rejuran");
        turn.setAnswer("We have four types of Rejuran.");
        turn.setTokensUsed(1766);
        turn.setOutcome("answered");
        turn.setCreatedAt(at);
        ChatLog importedCopy = new ChatLog();
        importedCopy.setQuestion("");
        importedCopy.setAnswer("We have four types of Rejuran.");
        importedCopy.setOutcome("imported");
        importedCopy.setCreatedAt(at.plusSeconds(60));
        ChatLog genuine = new ChatLog();
        genuine.setQuestion("");
        genuine.setAnswer("Staff replied in Business Suite.");
        genuine.setOutcome("imported");
        genuine.setCreatedAt(at.plusSeconds(120));
        List<ChatLog> shown = ConversationService.hideImportedReplyDuplicates(
                Arrays.asList(turn, importedCopy, genuine));
        assertEquals(2, shown.size());
        assertTrue(shown.contains(turn));
        assertTrue(shown.contains(genuine));
    }

    @Test
    void genuineRepeatsSurviveImportedCopyHiding() {
        Instant at = Instant.now();
        ChatLog turn = new ChatLog();
        turn.setQuestion("call?");
        turn.setAnswer("Call now to get faster service.");
        turn.setOutcome("deterministic");
        turn.setCreatedAt(at);
        java.util.List<ChatLog> rows = new java.util.ArrayList<ChatLog>();
        rows.add(turn);
        for (int i = 0; i < 3; i++) {
            ChatLog copy = new ChatLog();
            copy.setQuestion("");
            copy.setAnswer("Call now to get faster service.");
            copy.setOutcome("imported");
            copy.setCreatedAt(at.plusSeconds(30 + i));
            rows.add(copy);
        }
        // One recorded turn hides one imported copy; the other two sends
        // are genuine repeats and stay (Business Suite showed x3).
        assertEquals(3, ConversationService.hideImportedReplyDuplicates(rows).size());
    }

    @Test
    void systemTextExtractsNoProfile() {
        CustomerProfileExtractor extractor = new CustomerProfileExtractor(null);
        assertTrue(extractor.extract(
                "You can call Md Badul Hassai within the next 7 days.").isEmpty());
    }

    @Test
    void echoIdsDoNotClaimDedupe() {
        String payload = "{\"object\":\"page\",\"entry\":[{\"id\":\"12345\",\"messaging\":["
                + "{\"sender\":{\"id\":\"12345\"},\"recipient\":{\"id\":\"999\"},"
                + "\"message\":{\"mid\":\"echo1\",\"is_echo\":true,\"text\":\"bot reply\"}},"
                + "{\"sender\":{\"id\":\"999\"},\"recipient\":{\"id\":\"12345\"},"
                + "\"message\":{\"mid\":\"in1\",\"text\":\"Hi\"}}]}]}";
        List<String> ids = InboundMessageIds.fromPayload(payload);
        assertEquals(1, ids.size());
        assertTrue(ids.contains("in1"));
    }
}
