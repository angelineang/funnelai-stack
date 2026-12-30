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
        private final String messageId;
        private final String attachmentType;
        private final String attachmentUrl;
        private final boolean system;

        Event(String pageId, String senderId, String text) {
            this(pageId, senderId, text, null);
        }

        Event(String pageId, String senderId, String text, String messageId) {
            this(pageId, senderId, text, messageId, null, null);
        }

        Event(String pageId, String senderId, String text, String messageId,
              String attachmentType, String attachmentUrl) {
            this(pageId, senderId, text, messageId, attachmentType, attachmentUrl, false);
        }

        Event(String pageId, String senderId, String text, String messageId,
              String attachmentType, String attachmentUrl, boolean system) {
            this.pageId = pageId;
            this.senderId = senderId;
            this.text = text;
            this.messageId = messageId;
            this.attachmentType = attachmentType;
            this.attachmentUrl = attachmentUrl;
            this.system = system;
        }

        /** Meta system/call event: store as a system line, never bot-reply. */
        public boolean isSystem() { return system; }

        public String getAttachmentType() { return attachmentType; }
        public String getAttachmentUrl() { return attachmentUrl; }

        public String getMessageId() {
            return messageId;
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
                    if (!message.isObject()) {
                        continue;
                    }
                    String systemBody = MetaSystemEvent.systemBody(message);
                    boolean system = systemBody != null;
                    // Echoes are the Page's own sends — ignored, except Meta
                    // system/call prompts, which belong in the thread as
                    // system lines (Business Suite shows them).
                    if (message.path("is_echo").asBoolean(false) && !system) {
                        continue;
                    }
                    String body = system ? systemBody : message.path("text").asText("");
                    if (body.trim().isEmpty()) {
                        // Sticker/photo/voice-only messages used to vanish:
                        // no text meant no event, so nothing showed in Chatbot.
                        body = attachmentLabel(message);
                    }
                    if (body.trim().isEmpty()) {
                        continue;
                    }
                    String sender = text(item.path("sender"), "id");
                    String pageId = text(item.path("recipient"), "id");
                    if (pageId.isEmpty()) {
                        pageId = entryPage;
                    }
                    if (system && sender.equals(entryPage)) {
                        // Page-sent system prompt: customer is the recipient.
                        String customer = pageId;
                        pageId = entryPage;
                        sender = customer;
                    }
                    if (sender.isEmpty() || pageId.isEmpty() || sender.equals(pageId)) {
                        continue;
                    }
                    String mid = message.path("mid").asText("").trim();
                    String attType = null; String attUrl = null;
                    JsonNode attachments = message.path("attachments");
                    if (attachments.isArray() && attachments.size() > 0) {
                        attType = attachments.get(0).path("type").asText("").trim().toLowerCase();
                        attUrl = attachments.get(0).path("payload").path("url").asText("").trim();
                        if (attUrl.isEmpty()) attUrl = null;
                    }
                    events.add(new Event(pageId, sender, body, mid.isEmpty() ? null : mid, attType, attUrl, system));
                }
            }
            return events;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private static String attachmentLabel(JsonNode message) {
        JsonNode attachments = message.path("attachments");
        if (attachments.isArray() && attachments.size() > 0) {
            String type = attachments.get(0).path("type").asText("").trim().toLowerCase();
            if ("image".equals(type)) return "[Photo]";
            if ("sticker".equals(type)) return "[Sticker]";
            if ("audio".equals(type)) return "[Voice message]";
            if ("video".equals(type)) return "[Video]";
            if ("file".equals(type)) return "[File]";
            if ("location".equals(type)) return "[Location]";
            if ("template".equals(type)) return "[Template attachment]";
            if ("fallback".equals(type)) return "[Shared attachment]";
            return "[Attachment]";
        }
        String stickerId = message.path("sticker_id").asText("").trim();
        return stickerId.isEmpty() ? "" : "[Sticker]";
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.path(field).isMissingNode() || node.path(field).isNull()) {
            return "";
        }
        return node.path(field).asText("").trim();
    }
}
