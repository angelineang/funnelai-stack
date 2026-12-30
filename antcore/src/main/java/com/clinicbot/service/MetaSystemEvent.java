package com.clinicbot.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Meta-generated conversation events (missed calls, call prompts and the
 * "you can call … within the next N days" notice). These are not customer
 * words: they must never trigger a bot reply or profile extraction, and the
 * inbox shows them as centred system lines instead of customer bubbles.
 */
public final class MetaSystemEvent {

    public static final String QUESTION_MARKER = "[system]";
    public static final String OUTCOME = "system";

    private static final Pattern MISSED_CALL = Pattern.compile(
            "(?i)\\b(missed\\s+(audio\\s+|video\\s+)?call|you missed a call|missed call from)\\b");
    private static final Pattern CALL_WINDOW = Pattern.compile(
            "(?i)\\byou can call\\b.+\\bwithin the next\\s+\\d+\\s+days?\\b");
    private static final Pattern CALL_PROMPT = Pattern.compile(
            "(?i)\\b(audio|video)?\\s*call prompt was sent\\b|\\bcall prompt\\b");
    private static final Pattern CALL_STATE = Pattern.compile(
            "(?i)^(incoming|outgoing|answered|ended|declined)\\s+(audio\\s+|video\\s+)?call\\b"
                    + "|\\bcall (ended|duration)\\b");

    private MetaSystemEvent() {
    }

    public static boolean isSystemText(String text) {
        if (text == null) {
            return false;
        }
        String t = text.trim();
        if (t.isEmpty()) {
            return false;
        }
        return MISSED_CALL.matcher(t).find()
                || CALL_WINDOW.matcher(t).find()
                || CALL_PROMPT.matcher(t).find()
                || CALL_STATE.matcher(t).find();
    }

    public static boolean isMissedCall(String text) {
        return text != null && MISSED_CALL.matcher(text.trim()).find();
    }

    /**
     * System label for a Graph/webhook message node, or null when the node is
     * an ordinary customer/business message. Inspects message text plus
     * attachment/tag/share metadata (call prompts arrive as template/call
     * attachments with no message text).
     */
    public static String systemBody(JsonNode message) {
        if (message == null || message.isMissingNode() || message.isNull()) {
            return null;
        }
        String text = firstText(message, "message", "text");
        if (isSystemText(text)) {
            return text.trim();
        }
        String meta = metadataText(message);
        if (meta.isEmpty()) {
            return null;
        }
        String lower = meta.toLowerCase(Locale.ROOT);
        if (lower.contains("call prompt") || lower.contains("phone_number")
                || lower.contains("\"call\"") || lower.contains("messenger_call")
                || lower.contains("audio_call") || lower.contains("video_call")) {
            String title = attachmentTitle(message);
            if (!title.isEmpty() && !isSystemText(title)) {
                return title + " — An audio call prompt was sent.";
            }
            return "An audio call prompt was sent.";
        }
        if (isSystemText(meta)) {
            return meta.trim();
        }
        return null;
    }

    /** True for a stored row that is (or was imported as) a system event. */
    public static boolean isSystemRow(String question, String answer, String outcome) {
        if (OUTCOME.equals(outcome) || QUESTION_MARKER.equals(question == null ? "" : question.trim())) {
            return true;
        }
        // Legacy rows imported before classification: system text stored as
        // the customer question (possibly with a bot answer attached).
        return isSystemText(question);
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode v = node.path(field);
            if (v.isTextual() && !v.asText("").trim().isEmpty()) {
                return v.asText("").trim();
            }
        }
        return "";
    }

    private static String metadataText(JsonNode message) {
        StringBuilder sb = new StringBuilder();
        appendNode(sb, message.path("attachments"));
        appendNode(sb, message.path("tags"));
        appendNode(sb, message.path("shares"));
        appendNode(sb, message.path("call"));
        return sb.toString();
    }

    private static void appendNode(StringBuilder sb, JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append(node.toString());
    }

    private static String attachmentTitle(JsonNode message) {
        JsonNode attachments = message.path("attachments");
        JsonNode list = attachments.isArray() ? attachments : attachments.path("data");
        if (list.isArray()) {
            for (JsonNode a : list) {
                String title = firstText(a, "title", "name");
                if (!title.isEmpty() && title.length() <= 80
                        && !title.toLowerCase(Locale.ROOT).contains("attachment")) {
                    return title;
                }
                String payloadTitle = firstText(a.path("payload"), "title", "text");
                if (!payloadTitle.isEmpty() && payloadTitle.length() <= 80) {
                    return payloadTitle;
                }
            }
        }
        return "";
    }
}
