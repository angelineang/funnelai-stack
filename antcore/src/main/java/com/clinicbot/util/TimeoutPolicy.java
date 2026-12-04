package com.clinicbot.util;

/**
 * Both limits are stored on the company.
 * Chat timeout defaults to 5 minutes. Login kick-out defaults to 10 minutes, at least 5, at most 7 days.
 * A signed-in user with no company keeps the 10-minute kick-out.
 */
public final class TimeoutPolicy {

    public static final int DEFAULT_CHAT_MINUTES = 5;
    public static final int MIN_CHAT_MINUTES = 1;
    public static final int DEFAULT_IDLE_MINUTES = 10;
    public static final int MIN_IDLE_MINUTES = 5;
    /** One week. Longer values are refused so a typo cannot pin a session open. */
    public static final int MAX_MINUTES = 10080;

    private TimeoutPolicy() {
    }

    /** Null or a value below 1 minute keeps the 5-minute chat default. */
    public static int chatMinutes(Integer stored) {
        if (stored == null || stored.intValue() < MIN_CHAT_MINUTES) {
            return DEFAULT_CHAT_MINUTES;
        }
        if (stored.intValue() > MAX_MINUTES) {
            return MAX_MINUTES;
        }
        return stored.intValue();
    }

    public static int requireChatMinutes(int minutes) {
        if (minutes < MIN_CHAT_MINUTES) {
            throw new IllegalArgumentException("Chat timeout must be at least 1 minute.");
        }
        if (minutes > MAX_MINUTES) {
            throw new IllegalArgumentException("Chat timeout must be 10080 minutes or fewer.");
        }
        return minutes;
    }

    /** A stored kick-out below 5 minutes is raised to 5. It is never turned off. */
    public static int idleMinutes(int stored) {
        if (stored < MIN_IDLE_MINUTES) {
            return MIN_IDLE_MINUTES;
        }
        if (stored > MAX_MINUTES) {
            return MAX_MINUTES;
        }
        return stored;
    }

    public static int requireIdleMinutes(int minutes) {
        if (minutes < MIN_IDLE_MINUTES) {
            throw new IllegalArgumentException("Login kick-out must be at least 5 minutes.");
        }
        if (minutes > MAX_MINUTES) {
            throw new IllegalArgumentException("Login kick-out must be 10080 minutes or fewer.");
        }
        return minutes;
    }

    public static int wholeNumber(Object value) {
        if (value instanceof Number) {
            double raw = ((Number) value).doubleValue();
            if (Double.isNaN(raw) || Double.isInfinite(raw) || raw != Math.rint(raw)) {
                throw new IllegalArgumentException("Enter a whole number of minutes.");
            }
            if (raw > Integer.MAX_VALUE || raw < Integer.MIN_VALUE) {
                throw new IllegalArgumentException("Enter a whole number of minutes.");
            }
            return (int) raw;
        }
        String text = value == null ? "" : String.valueOf(value).trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Enter a whole number of minutes.");
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Enter a whole number of minutes.");
        }
    }
}
