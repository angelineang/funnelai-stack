package com.clinicbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Text messages from a Facebook Page webhook. Echoes, reads, and deliveries are ignored. */
public final class FacebookMessengerPayload {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FacebookMessengerPayload() {
    }

    public static final class Event {
        private final String pageId;
        private final String senderId;
        private final String text;

        Event(String pageId, String senderId, String text) {
            this.pageId = pageId;
            this.senderId = senderId;
            this.text = text;
        }

        public String getPageId() {
            return pageId;
        }

        public String getSenderId() {
            return senderId;
        }

        public String getText() {
            return text;
        }
    }

    public static boolean isMessenger(String rawJson) {
        try {
            JsonNode root = MAPPER.readTree(rawJson == null ? "" : rawJson);
            if ("page".equals(root.path("object").asText(""))) {
                return true;
            }
            JsonNode entries = root.path("entry");
            if (!entries.isArray()) {
                return false;
            }
            for (JsonNode entry : entries) {
                if (entry.path("messaging").isArray()) {
                    return true;
                }
            }
            return false;
        } catch (Exception ex) {
            return false;
        }
    }

    public static List<Event> parse(String rawJson) {
        try {
            JsonNode root = MAPPER.readTree(rawJson == null ? "" : rawJson);
            if (!isMessenger(rawJson)) {
                return Collections.emptyList();
            }
            JsonNode entries = root.path("entry");
            if (!entries.isArray()) {
                return Collections.emptyList();
            }
            List<Event> events = new ArrayList<Event>();
            for (JsonNode entry : entries) {
                String entryPage = text(entry, "id");
                JsonNode messaging = entry.path("messaging");
                if (!messaging.isArray()) {
                    continue;
                }
                for (JsonNode item : messaging) {
                    JsonNode message = item.path("message");
                    if (!message.isObject() || message.path("is_echo").asBoolean(false)) {
                        continue;
                    }
                    String body = message.path("text").asText("");
                    if (body.trim().isEmpty()) {
                        continue;
                    }
                    String sender = text(item.path("sender"), "id");
                    String pageId = text(item.path("recipient"), "id");
                    if (pageId.isEmpty()) {
                        pageId = entryPage;
                    }
                    if (sender.isEmpty() || pageId.isEmpty() || sender.equals(pageId)) {
                        continue;
                    }
                    events.add(new Event(pageId, sender, body));
                }
            }
            return events;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.path(field).isMissingNode() || node.path(field).isNull()) {
            return "";
        }
        return node.path(field).asText("").trim();
    }
}
