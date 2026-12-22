package com.clinicbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Message ids inside one Meta webhook body, used so a retry does not answer twice. */
public final class InboundMessageIds {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private InboundMessageIds() {
    }

    public static List<String> fromPayload(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            JsonNode root = MAPPER.readTree(rawJson);
            List<String> ids = new ArrayList<String>();
            JsonNode entries = root.path("entry");
            if (!entries.isArray()) {
                return ids;
            }
            for (JsonNode entry : entries) {
                JsonNode changes = entry.path("changes");
                if (changes.isArray()) {
                    for (JsonNode change : changes) {
                        collect(change.path("value").path("messages"), "id", ids);
                    }
                }
                collect(entry.path("messaging"), "mid", ids);
            }
            return ids;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private static void collect(JsonNode nodes, String field, List<String> ids) {
        if (!nodes.isArray()) {
            return;
        }
        for (JsonNode node : nodes) {
            if ("mid".equals(field) && node.path("message").path("is_echo").asBoolean(false)) {
                continue;
            }
            String id = "mid".equals(field)
                    ? node.path("message").path("mid").asText("")
                    : node.path(field).asText("");
            if (id != null && !id.trim().isEmpty()) {
                ids.add(id.trim());
            }
        }
    }
}
