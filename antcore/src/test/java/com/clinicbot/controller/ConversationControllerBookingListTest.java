package com.clinicbot.controller;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationControllerBookingListTest {

    private static Map<String, Object> row(long id, String preferredDate, String status) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("preferredDate", preferredDate);
        row.put("status", status);
        row.put("createdAt", Instant.parse("2026-12-30T00:00:00Z"));
        return row;
    }

    @Test
    void datedRowsOnlySortedByPreferredDateDescending() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(row(1L, null, "EXPIRED"));
        rows.add(row(2L, "2026-12-06 14:30", "EXPIRED"));
        rows.add(row(3L, "", "EXPIRED"));
        rows.add(row(4L, "Wednesday (2026-12-27)", "CONFIRMED"));
        rows.add(row(5L, "tomorrow (2026-12-12)", "EXPIRED"));
        rows.add(row(4L, "Wednesday (2026-12-27)", "CONFIRMED"));

        List<Map<String, Object>> out = ConversationController.bookingRequestsForCrm(rows);

        assertEquals(4, out.size());
        assertEquals("Wednesday (2026-12-27)", out.get(0).get("preferredDate"));
        assertEquals("tomorrow (2026-12-12)", out.get(2).get("preferredDate"));
        assertEquals("2026-12-06 14:30", out.get(3).get("preferredDate"));
        for (Map<String, Object> r : out) {
            assertTrue(r.get("preferredDate") != null
                    && !r.get("preferredDate").toString().trim().isEmpty());
        }
    }

    @Test
    void confirmedSlotSuppliesPreferredDate() {
        Map<String, Object> row = row(9L, null, "CONFIRMED");
        row.put("slotStart", Instant.parse("2026-12-27T06:00:00Z"));
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(row);

        List<Map<String, Object>> out = ConversationController.bookingRequestsForCrm(rows);

        assertEquals(1, out.size());
        assertEquals("2026-12-27", out.get(0).get("preferredDate"));
    }

    @Test
    void emptyAndAllDatelessStayEmpty() {
        assertTrue(ConversationController.bookingRequestsForCrm(
                new ArrayList<Map<String, Object>>()).isEmpty());
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(row(1L, null, "EXPIRED"));
        assertTrue(ConversationController.bookingRequestsForCrm(rows).isEmpty());
    }
}
