package com.clinicbot.service;

import com.clinicbot.service.OpenAiClientService.LlmResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * After keyword handover misses, asks the cheapest chat model (platform OpenAI gpt-4o-mini)
 * whether the bot should keep talking (BOT) or a person should take over (HUMAN).
 * Failures and unclear answers leave the chat with the bot.
 */
@Service
public class SemanticHandoverService {

    private static final Logger log = LoggerFactory.getLogger(SemanticHandoverService.class);

    private static final String SYSTEM = "You route one clinic customer message. "
            + "Reply with exactly one word: BOT or HUMAN. "
            + "BOT when the chatbot can answer (prices, treatments, booking, hours, ordinary questions). "
            + "HUMAN when the customer needs a real staff member (asks for a person, is furious, "
            + "describes harm the bot should not handle, or the case is too sensitive for automation). "
            + "No punctuation, no explanation.";

    private final OpenAiClientService openAiClientService;

    public SemanticHandoverService(OpenAiClientService openAiClientService) {
        this.openAiClientService = openAiClientService;
    }

    /**
     * @return {@link HandoverRules#SEMANTIC} when the model says HUMAN; null for BOT or any failure.
     */
    public String detect(String text, String emotion) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        String user = "emotion=" + (emotion == null || emotion.trim().isEmpty() ? "neutral" : emotion.trim())
                + "\nmessage=" + text.trim();
        try {
            LlmResult result = openAiClientService.classifyShort(SYSTEM, user);
            if (result == null || result.isError()) {
                return null;
            }
            String verdict = parseVerdict(result.getContent());
            if ("HUMAN".equals(verdict)) {
                return HandoverRules.SEMANTIC;
            }
            return null;
        } catch (RuntimeException e) {
            log.warn("Semantic handover failed open to bot: {}", e.getMessage());
            return null;
        }
    }

    /** Accepts BOT/HUMAN with optional whitespace or trailing punctuation. */
    static String parseVerdict(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
        if (t.isEmpty()) {
            return null;
        }
        int end = 0;
        while (end < t.length()) {
            char c = t.charAt(end);
            if (!Character.isLetter(c)) {
                break;
            }
            end++;
        }
        if (end == 0) {
            return null;
        }
        String word = t.substring(0, end).toUpperCase();
        if ("HUMAN".equals(word) || "BOT".equals(word)) {
            return word;
        }
        return null;
    }
}
