package com.clinicbot.service;

/** A booking written in the customer's own message waits for the team. It does not reserve a slot. */
final class DirectBooking {

    private DirectBooking() {
    }

    static boolean reserveSlot(boolean awaitTeam, boolean ready, boolean autoConfirm) {
        return !awaitTeam && ready && autoConfirm;
    }

    static boolean confirmNow(boolean awaitTeam, boolean slotFound) {
        return !awaitTeam && slotFound;
    }
}
