package com.clinicbot.service;

import com.clinicbot.service.OpenAiClientService.LlmResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * Structured LLM fallback for stamp/promo intent when keyword and fuzzy
 * matching miss a paraphrase ("that collect-chop thing still got ah?").
 * The model only labels intent/action and may pick a promo name from the
 * active list; LoyaltyService then runs the deterministic action. The
 * model's words are never sent to the customer.
 */
@Service
public class StampPromoIntentService {

    private static final Logger log = LoggerFactory.getLogger(StampPromoIntentService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String SYSTEM = "You classify one customer message for a business chatbot. "
            + "Reply with JSON only, no markdown: "
            + "{\"intent\":\"stamp_promo\" or \"other\",\"action\":\"view\" or \"join\","
            + "\"promoName\":\"exact name from the list or empty\",\"confidence\":0.0-1.0}. "
            + "stamp_promo means the customer asks about a stamp/loyalty card, rewards, points, "
            + "vouchers, promotions, offers, buy-free deals, or joining/viewing one, in English, "
            + "Bahasa Malaysia, Chinese, or Manglish. "
            + "other means booking a slot, price of a treatment with no promo ask, complaint, "
            + "medical question, greeting, or anything else. "
            + "promoName must be copied exactly from the active promo list, or empty when unsure. "
            + "Never invent a promo.";

    private final OpenAiClientService openAiClientService;

    public StampPromoIntentService(OpenAiClientService openAiClientService) {
        this.openAiClientService = openAiClientService;
    }

    public static class Result {
        public final String intent;
        public final String action;
        public final String promoName;
        public final double confidence;

        Result(String intent, String action, String promoName, double confidence) {
            this.intent = intent;
            this.action = action;
            this.promoName = promoName;
            this.confidence = confidence;
        }

        public boolean isStampPromo() {
            return "stamp_promo".equals(intent) && confidence >= 0.65;
        }

        public boolean isJoin() {
            return "join".equals(action);
        }
    }

    /**
     * Null when the message has no weak promo signal (no LLM call spent),
     * the model fails, or its answer is not valid structured JSON.
     */
    public Result detect(String text, List<String> activePromoNames) {
        if (!hasWeakSignal(text)) {
            return null;
        }
        StringBuilder user = new StringBuilder();
        user.append("active promos:\n");
        if (activePromoNames != null) {
            for (int i = 0; i < activePromoNames.size() && i < 12; i++) {
                user.append("- ").append(activePromoNames.get(i)).append("\n");
            }
        }
        user.append("message=").append(text.trim());
        try {
            LlmResult result = openAiClientService.classifyJson(SYSTEM, user.toString());
            if (result == null || result.isError()) {
                return null;
            }
            return parse(result.getContent());
        } catch (RuntimeException e) {
            log.warn("Stamp promo intent fallback failed open: {}", e.getMessage());
            return null;
        }
    }

    /** Cheap gate so ordinary chat never pays for this classifier. */
    static boolean hasWeakSignal(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty() || t.length() > 180) {
            return false;
        }
        String[] signals = new String[]{
                "free", "deal", "special", "package", "member", "membership", "collect",
                "chop", "coupon", "benefit", "percuma", "istimewa", "pakej", "ahli",
                "kumpul", "got any", "ada apa", "still got", "masih ada",
                "免费", "活动", "会员", "礼券", "收集", "盖", "还有吗", "有什么优惠"};
        for (int i = 0; i < signals.length; i++) {
            if (t.contains(signals[i])) {
                return true;
            }
        }
        return false;
    }

    /** Strict structured parse; anything malformed fails open to normal flow. */
    static Result parse(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode node = JSON.readTree(text.substring(start, end + 1));
            String intent = node.path("intent").asText("").trim().toLowerCase(Locale.ROOT);
            String action = node.path("action").asText("view").trim().toLowerCase(Locale.ROOT);
            String promoName = node.path("promoName").asText("").trim();
            double confidence = node.path("confidence").asDouble(0);
            if (!"stamp_promo".equals(intent) && !"other".equals(intent)) {
                return null;
            }
            if (!"join".equals(action)) {
                action = "view";
            }
            if (confidence < 0 || confidence > 1) {
                return null;
            }
            if (promoName.length() > 120) {
                promoName = promoName.substring(0, 120);
            }
            return new Result(intent, action, promoName, confidence);
        } catch (Exception e) {
            return null;
        }
    }
}
