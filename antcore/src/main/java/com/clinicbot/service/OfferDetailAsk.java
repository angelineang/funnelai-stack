package com.clinicbot.service;

import java.util.Locale;

/**
 * "What is this offer about?" / "What service and product are included?" asks.
 *
 * <p>These questions name no topic, so searching knowledge with the raw
 * question retrieves generic chunks and the bot answers with a vague service
 * list. The topic lives in the conversation rules instead: the verified
 * promotion just mentioned, or the treatment already discussed. This helper
 * detects the ask and turns that topic into the retrieval query, so chunks
 * naming the actual products (e.g. Rejuran / Juvelook under a skin-booster
 * offer) reach the prompt. It never invents a topic: with no known topic the
 * original question is searched unchanged.
 */
public final class OfferDetailAsk {

    private OfferDetailAsk() {
    }

    /** True when the customer asks what an offer/treatment includes or is about. */
    public static boolean isDetailAsk(String question) {
        if (question == null || question.trim().isEmpty()) {
            return false;
        }
        String t = " " + question.toLowerCase(Locale.ROOT).trim() + " ";
        boolean aboutOffer = containsAny(t,
                "this offer", "the offer", "offer about", "offer include", "offer includes",
                "this promo", "the promo", "promo about", "promotion about", "this promotion",
                "this package", "package include", "package includes", "package about",
                "tawaran ini", "promosi ini", "pakej ini",
                "这个优惠", "优惠包括", "优惠包含", "这个套餐", "套餐包括", "套餐包含");
        boolean included = containsAny(t,
                "what is included", "what's included", "whats included", "what include",
                "what includes", "product include", "products include", "service include",
                "services include", "treatment include", "treatment includes",
                "kind of service", "kind of product", "what product", "which product",
                "what service", "which service", "apa yang termasuk", "termasuk apa",
                "produk apa", "rawatan apa", "包括什么", "包含什么", "什么产品", "哪些产品",
                "什么服务", "哪些服务");
        boolean treatmentAbout = containsAny(t,
                "treatment about", "this treatment", "the treatment is about",
                "rawatan ini", "这个疗程", "这个治疗", "疗程包括", "治疗包括");
        return aboutOffer || included || treatmentAbout;
    }

    /**
     * Topic for a detail ask, from the conversation rules: the first verified
     * promotion title, else the discussed treatment. Generic placeholders
     * ("General") are not a topic. Empty when nothing is known.
     */
    public static String topicFrom(String extraInstructions) {
        if (extraInstructions == null || extraInstructions.isEmpty()) {
            return "";
        }
        String promo = verifiedPromoTitle(extraInstructions);
        if (!promo.isEmpty()) {
            return promo;
        }
        String discussed = lineValue(extraInstructions, "Discussed treatment:");
        return isGenericTopic(discussed) ? "" : discussed;
    }

    static String verifiedPromoTitle(String extra) {
        String marker = "Verified promotions active today";
        int at = extra.indexOf(marker);
        if (at < 0) {
            return "";
        }
        String[] lines = extra.substring(at).split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("- ")) {
                String title = trimmed.substring(2).trim();
                int colon = title.indexOf(':');
                if (colon > 0) {
                    title = title.substring(0, colon).trim();
                }
                return isGenericTopic(title) ? "" : title;
            }
        }
        return "";
    }

    public static boolean isGenericTopic(String topic) {
        if (topic == null) {
            return true;
        }
        String t = topic.trim().toLowerCase(Locale.ROOT);
        return t.isEmpty() || "general".equals(t) || "other".equals(t) || "none".equals(t)
                || "treatment".equals(t) || "service".equals(t);
    }

    /**
     * Retrieval query for a detail ask: topic first (so product/service chunks
     * for that offer rank), then the customer's own words. Unchanged question
     * when this is not a detail ask or no topic is known.
     */
    public static String searchQuestion(String question, String extraInstructions) {
        String asked = question == null ? "" : question.trim();
        if (!isDetailAsk(asked)) {
            return asked;
        }
        String topic = topicFrom(extraInstructions);
        if (topic.isEmpty()) {
            return asked;
        }
        if (asked.toLowerCase(Locale.ROOT).contains(topic.toLowerCase(Locale.ROOT))) {
            return asked + " product service included details";
        }
        return topic + " product service included details " + asked;
    }

    /** Prompt rule: answer the specific products/services in CONTEXT, never generic filler. */
    public static String promptRule() {
        return "The customer is asking what this offer/treatment includes. Answer with the specific "
                + "details stated in CONTEXT and the verified promotion list: name the exact product, "
                + "service, or treatment options stated there (for example the named product brands), "
                + "what is included, and any sessions or terms stated. Do not reply with a generic list "
                + "of unrelated services, and do not say you will check with the team for details CONTEXT "
                + "already states. If CONTEXT and the promotion list do not name the product or service "
                + "included, say that specific product is not stated in our notes and the team will "
                + "confirm which product it is — do not invent product names. Quote a price only if "
                + "CONTEXT or the promotion list states one; never invent a price.";
    }

    private static String lineValue(String extra, String marker) {
        int at = extra.indexOf(marker);
        if (at < 0) {
            return "";
        }
        String rest = extra.substring(at + marker.length()).trim();
        int end = rest.indexOf('\n');
        return (end >= 0 ? rest.substring(0, end) : rest).trim();
    }

    private static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) {
                return true;
            }
        }
        return false;
    }
}
