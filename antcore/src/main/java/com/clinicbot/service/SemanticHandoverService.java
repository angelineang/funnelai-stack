package com.clinicbot.service;

import com.clinicbot.service.OpenAiClientService.LlmResult;
import com.clinicbot.util.Keywords;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * After keyword handover misses, asks the cheapest chat model (platform OpenAI gpt-4o-mini)
 * whether the bot should keep talking (BOT) or a person should take over (HUMAN).
 * Failures and unclear answers leave the chat with the bot.
 * Treatment / product info questions stay with the bot (RAG + LLM) — never auto-handover.
 */
@Service
public class SemanticHandoverService {

    private static final Logger log = LoggerFactory.getLogger(SemanticHandoverService.class);

    private static final String SYSTEM = "You route one clinic customer message. "
            + "Reply with exactly one word: BOT or HUMAN. "
            + "BOT when the chatbot should answer: prices, treatments, products, variants "
            + "(e.g. Rejuran HB vs S vs i), how a treatment works, differences, effects, downtime, "
            + "booking, hours, ordinary FAQs. Use BOT even if the question is detailed or comparative — "
            + "the bot will use knowledge and the LLM to explain. "
            + "HUMAN only when the customer explicitly asks for a person/staff, is furious, "
            + "describes medical harm/emergency the bot must not handle, legal/refund fights, "
            + "or the case is clearly too sensitive for automation. "
            + "Never choose HUMAN only because you are unsure of the answer or the product details. "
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
        String trimmed = text.trim();
        // Product / treatment education stays on RAG+LLM — do not ask the classifier.
        if (looksLikeTreatmentInfoQuestion(trimmed)) {
            return null;
        }
        String user = "emotion=" + (emotion == null || emotion.trim().isEmpty() ? "neutral" : emotion.trim())
                + "\nmessage=" + trimmed;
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

    /**
     * True for questions about what a treatment is, how variants differ, or how it works.
     * These must not trigger SEMANTIC handover.
     */
    static boolean looksLikeTreatmentInfoQuestion(String text) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        String t = text.toLowerCase();
        return Keywords.any(t,
                "difference", "differences", "different", "differ", "vs", "versus", "compare", "comparison",
                "what is the difference", "what's the difference", "whats the difference",
                "how does", "how do", "how it works", "what does", "what is", "what's", "whats",
                "which type", "which one", "types of", "variants", "variant",
                "hb", "rejuran s", "rejuran i", "rejuran hb",
                "berbeza", "beza", "perbezaan", "macam mana", "apa beza",
                "区别", "分別", "分别", "差别", "功效", "作用", "有什么不同", "有什麼不同",
                "downtime", "side effect", "before after", "suitable for");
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
