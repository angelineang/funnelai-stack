package com.clinicbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.security.MessageDigest;

/** Telegram update parsing and the webhook secret derived from a bot token. */
public final class TelegramBot {

    private static final ObjectMapper JSON = new ObjectMapper();

    private TelegramBot() {
    }

    /** 64 hex characters. Telegram accepts this as a webhook secret. */
    public static String secret(String botToken) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    ("antcore-telegram:" + (botToken == null ? "" : botToken)).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (int i = 0; i < hash.length; i++) {
                sb.append(String.format("%02x", Integer.valueOf(hash[i] & 0xff)));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot build the Telegram webhook secret.");
        }
    }

    /** Text or caption from a message update. Null when there is nothing to answer. */
    public static Incoming read(String body) {
        if (body == null || body.trim().isEmpty()) {
            return null;
        }
        try {
            JsonNode root = JSON.readTree(body);
            JsonNode message = root.path("message");
            if (message.isMissingNode() || message.isNull()) {
                return null;
            }
            String chatId = message.path("chat").path("id").asText("");
            if (chatId.isEmpty()) {
                return null;
            }
            String text = message.path("text").asText("");
            if (text.trim().isEmpty()) {
                String caption = message.path("caption").asText("");
                if (!caption.trim().isEmpty()) {
                    text = "[image] " + caption.trim();
                } else if (message.has("photo")) {
                    text = "[image]";
                }
            }
            if (text.trim().isEmpty()) {
                return null;
            }
            return new Incoming(chatId, text.trim());
        } catch (Exception ex) {
            return null;
        }
    }

    public static final class Incoming {
        private final String chatId;
        private final String text;

        public Incoming(String chatId, String text) {
            this.chatId = chatId;
            this.text = text;
        }

        public String getChatId() {
            return chatId;
        }

        public String getText() {
            return text;
        }
    }
}
