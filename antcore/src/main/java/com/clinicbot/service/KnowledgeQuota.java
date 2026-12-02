package com.clinicbot.service;

/**
 * Included knowledge is 20 stored chunks per company.
 * A chunk is one stored row. A long note that splits into several rows counts each row.
 * The check runs before any row is written, so a save that would pass the allowance stores nothing.
 */
public final class KnowledgeQuota {

    public static final int INCLUDED = 20;

    public static final String UPGRADE_MESSAGE =
            "Included knowledge is 20 items. This save would go past that. More knowledge requires a paid upgrade on the Billing tab.";

    private KnowledgeQuota() {
    }

    /**
     * @param stored chunks already stored for this company
     * @param adding chunks this save would store
     * @param paidMore true when an active paid plan may store more than the included allowance
     */
    public static void requireRoom(long stored, int adding, boolean paidMore) {
        if (paidMore || adding <= 0) {
            return;
        }
        if (stored < 0) {
            stored = 0;
        }
        if (stored + (long) adding > INCLUDED) {
            throw new KnowledgeQuotaException(UPGRADE_MESSAGE);
        }
    }
}
