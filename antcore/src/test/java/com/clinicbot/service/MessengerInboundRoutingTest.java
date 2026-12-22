package com.clinicbot.service;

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
