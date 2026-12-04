package com.clinicbot.service;

import com.clinicbot.domain.SubscriptionStatus;

import java.time.Instant;

/** Decides whether a company's monthly subscription should start or expire. */
public final class SubscriptionClock {

    public enum Action {
        NONE,
        START,
        EXPIRE
    }

    private SubscriptionClock() {
    }

    public static Action decide(SubscriptionStatus status, Instant endsAt, Instant now) {
        if (status == null || now == null) {
            return Action.NONE;
        }
        if (endsAt == null) {
            if (status == SubscriptionStatus.ACTIVE || status == SubscriptionStatus.TRIALING) {
                return Action.START;
            }
            return Action.NONE;
        }
        if (!endsAt.isBefore(now)) {
            return Action.NONE;
        }
        if (status == SubscriptionStatus.EXPIRED || status == SubscriptionStatus.CANCELED) {
            return Action.NONE;
        }
        return Action.EXPIRE;
    }
}
