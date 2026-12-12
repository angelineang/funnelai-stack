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
            + "BOT when the chatbot should answer: prices, treatments, products, variants, "
            + "how a treatment works, differences, booking, hours, ordinary FAQs, "
            + "AND when the customer is sad, upset, or insecure about skin/rashes/acne/appearance — "
            + "the bot will reply with warm comfort and confidence (figurative phrases like "
            + "\"like dying\" or \"so sad\" are BOT, not emergencies). "
            + "HUMAN only when they explicitly ask for a person/staff, are furious, "
            + "describe a real emergency (can't breathe, unconscious, severe acute harm), "
            + "clear self-harm intent, legal/refund fights, or after-treatment medical complications "
            + "the bot must not handle. "
            + "Never choose HUMAN only because they sound emotional, sad, or use dramatic wording. "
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
        // Real crisis → staff. Emotional skin distress → warm bot (skip classifier).
        if (looksLikeSelfHarmCrisis(trimmed)) {
            return HandoverRules.SEMANTIC;
        }
        if (looksLikeTreatmentInfoQuestion(trimmed) || looksLikeEmotionalSupportNeed(trimmed)) {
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

    /** Clear self-harm / suicide intent — staff, not the bot. */
    static boolean looksLikeSelfHarmCrisis(String text) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        String t = text.toLowerCase();
        return Keywords.any(t,
                "kill myself", "killing myself", "suicide", "suicidal", "end my life",
                "want to die", "wanna die", "want to kill myself");
    }

    /**
     * Sad / upset about skin or appearance — bot answers with comfort, not SEMANTIC handover.
     * Figurative "like dying" alone is support, not a crisis.
     */
    static boolean looksLikeEmotionalSupportNeed(String text) {
        if (text == null || text.trim().isEmpty() || looksLikeSelfHarmCrisis(text)) {
            return false;
        }
        String t = text.toLowerCase();
        boolean emotional = Keywords.any(t,
                "sad", "so sad", "cry", "crying", "upset", "depressed", "heartbroken",
                "miserable", "like dying", "feel ugly", "hate my skin", "insecure",
                "embarrass", "embarrassed", "sedih", "malu", "menangis",
                "伤心", "难过", "难受", "想哭", "哭");
        if (!emotional) {
            return false;
        }
        boolean skinOrAppearance = Keywords.any(t,
                "skin", "rash", "rashes", "acne", "pimple", "pimples", "pore", "pores",
                "dull", "scar", "scars", "face", "breakout", "eczema",
                "斑", "痘", "皮疹", "皮肤", "皮膚");
        // Emotional wording alone in a clinic chat still gets a warm bot reply.
        return skinOrAppearance || emotional;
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
