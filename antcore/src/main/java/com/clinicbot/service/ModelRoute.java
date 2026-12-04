package com.clinicbot.service;

import java.util.List;

/**
 * Thin compatibility wrapper. All logic is in ModelRuleEngine.
 */
public final class ModelRoute {

    public static final List<String> PLATFORM = ModelRuleEngine.PLATFORM_MODELS;

    private ModelRoute() {
    }

    /** Delegate to the default rule engine. */
    public static String choose(String question, List<String> enabled) {
        return ModelRuleEngine.DEFAULT.decide(question, enabled);
    }

    public static boolean image(String text) {
        if (text == null) return false;
        String v = text.trim().toLowerCase();
        return v.startsWith("[image]") || v.startsWith("[photo]");
    }

    public static boolean technical(String text) {
        RoutingFact fact = new RoutingFact(text, null);
        return fact.wordsExceed(12) || ModelRuleEngine.containsTechnicalTerm(fact);
    }
}
