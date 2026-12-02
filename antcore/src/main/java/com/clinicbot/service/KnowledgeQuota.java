package com.clinicbot.service;

/**
 * Regular knowledge is 10 stored chunks. Premium is 20. VIP has no cap.
 * A chunk is one stored row. A long note that splits into several rows counts each row.
 * The check runs before any row is written, so a save that would pass the allowance stores nothing.
 */
public final class KnowledgeQuota {

    public static final int REGULAR = 10;
    public static final int PREMIUM = 20;
    public static final int INCLUDED = REGULAR;

    public static final String UPGRADE_MESSAGE =
            "This save would go past the knowledge allowance. Subscribe to Premium for 20 items, or VIP for unlimited.";

    /** A negative limit means unlimited. */
    public static int limit(String plan) {
        if (plan != null && "VIP".equalsIgnoreCase(plan.trim())) {
            return -1;
        }
        if (plan != null && "PREMIUM".equalsIgnoreCase(plan.trim())) {
            return PREMIUM;
        }
        return REGULAR;
    }

    private KnowledgeQuota() {
    }

    /**
     * @param stored chunks already stored for this company
     * @param adding chunks this save would store
     * @param limit maximum stored rows, or a negative number for unlimited
     */
    public static void requireRoom(long stored, int adding, int limit) {
        if (adding <= 0 || limit < 0) {
            return;
        }
        if (stored < 0) {
            stored = 0;
        }
        if (stored + (long) adding > limit) {
            throw new KnowledgeQuotaException(UPGRADE_MESSAGE);
        }
    }
}
