package com.clinicbot.service;

import java.util.Arrays;
import java.util.List;

/**
 * One rule in the model routing engine.
 * A rule has a name, a condition, and a preference list of models in the order
 * they should be tried when the condition fires.
 *
 * Evaluation: the engine tests rules in declaration order. The first rule whose
 * condition returns true wins. The winning rule walks its preference list and
 * returns the first model that is in the allowed pool (the company's enabled set,
 * or the platform models when the company has no keys). If nothing in the
 * preference list is available, the first model in the pool is used as a fallback.
 */
public final class RoutingRule {

    @FunctionalInterface
    public interface Condition {
        boolean test(RoutingFact fact);
    }

    private final String name;
    private final String description;
    private final Condition condition;
    private final List<String> preference;

    public RoutingRule(String name, String description, Condition condition, String... preference) {
        this.name = name;
        this.description = description;
        this.condition = condition;
        this.preference = Arrays.asList(preference);
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean matches(RoutingFact fact) {
        try {
            return condition.test(fact);
        } catch (Exception ignored) {
            return false;
        }
    }

    public List<String> getPreference() {
        return preference;
    }

    public Condition getCondition() {
        return condition;
    }

    /**
     * Resolve this rule against the pool of allowed models.
     * Returns the first preference that is in the pool, or pool.get(0) as a fallback.
     */
    public String resolve(List<String> pool) {
        for (String model : preference) {
            if (pool.contains(model)) {
                return model;
            }
        }
        return pool.isEmpty() ? preference.isEmpty() ? "openai" : preference.get(0) : pool.get(0);
    }
}
