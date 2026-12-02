package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PromoScheduleMode;
import com.clinicbot.domain.Promotion;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromoPushPlannerTest {

    @Test
    void dueThisMonth() {
        LocalDate today = LocalDate.of(2026, 12, 15);
        assertTrue(PromoPushPlanner.calendarDue(
                PromoScheduleMode.MONTHLY, 15, null, null, today, null));
        assertTrue(PromoPushPlanner.dayMatches(31, LocalDate.of(2026, 2, 28)));

        Promotion promo = running(today);
        Lead lead = lead("60123456789", "hydrafacial", null, false);
        assertTrue(PromoPushPlanner.shouldSend(
                promo, PromoScheduleMode.MONTHLY, 15, null, null, true, lead, null, today));

        Instant sentToday = today.atStartOfDay(ZoneId.systemDefault()).toInstant();
        assertFalse(PromoPushPlanner.shouldSend(
                promo, PromoScheduleMode.MONTHLY, 15, null, null, true, lead, sentToday, today));
    }

    @Test
    void notDueYet() {
        LocalDate today = LocalDate.of(2026, 12, 2);
        assertFalse(PromoPushPlanner.calendarDue(
                PromoScheduleMode.MONTHLY, 15, null, null, today, null));

        Instant sentTwoDaysAgo = today.minusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant();
        assertFalse(PromoPushPlanner.calendarDue(
                PromoScheduleMode.EVERY_N_DAYS, null, 7, null, today, sentTwoDaysAgo));
        assertTrue(PromoPushPlanner.alreadySentThisPeriod(
                PromoScheduleMode.EVERY_N_DAYS, 7, today, sentTwoDaysAgo));

        Instant sentSevenDaysAgo = today.minusDays(7).atStartOfDay(ZoneId.systemDefault()).toInstant();
        assertTrue(PromoPushPlanner.calendarDue(
                PromoScheduleMode.EVERY_N_DAYS, null, 7, null, today, sentSevenDaysAgo));

        assertFalse(PromoPushPlanner.calendarDue(
                PromoScheduleMode.ONCE, null, null, LocalDate.of(2026, 12, 20), today, null));
    }

    @Test
    void interestKeywordMatches() {
        assertTrue(PromoPushPlanner.interestMatches(
                "Hydrafacial glow", "Limited slots this month", "hydrafacial", null));
        assertFalse(PromoPushPlanner.interestMatches(
                "Botox", "Forehead lines", "hydrafacial", null));
        assertTrue(PromoPushPlanner.interestMatches(
                "Winter care", "Laser facial notes", null, "laser,new"));
        assertFalse(PromoPushPlanner.interestMatches(
                "Winter care", "Quiet month", "filler", "botox"));

        LocalDate today = LocalDate.of(2026, 12, 2);
        Promotion promo = running(today);
        promo.setTitle("Hydrafacial glow");
        Lead match = lead("60111", "HydraFacial please", null, false);
        Lead other = lead("60222", "botox", "filler", false);
        assertTrue(PromoPushPlanner.shouldSend(
                promo, PromoScheduleMode.INTEREST, null, null, null, true, match, null, today));
        assertFalse(PromoPushPlanner.shouldSend(
                promo, PromoScheduleMode.INTEREST, null, null, null, true, other, null, today));

        Lead paused = lead("60333", "hydrafacial", null, true);
        assertFalse(PromoPushPlanner.shouldSend(
                promo, PromoScheduleMode.INTEREST, null, null, null, true, paused, null, today));
    }

    @Test
    void inactiveOrOutOfDatePromoIsNotSent() {
        LocalDate today = LocalDate.of(2026, 12, 15);
        Lead lead = lead("60123456789", "hydrafacial", "laser", false);

        Promotion inactive = running(today);
        inactive.setActive(false);
        assertFalse(PromoPushPlanner.shouldSend(
                inactive, PromoScheduleMode.MONTHLY, 15, null, null, true, lead, null, today));
        assertFalse(PromoPushPlanner.shouldSend(
                inactive, PromoScheduleMode.INTEREST, null, null, null, true, lead, null, today));

        Promotion expired = new Promotion();
        expired.setActive(true);
        expired.setTitle("Hydrafacial");
        expired.setDetails("Laser add-on");
        expired.setStartsOn(LocalDate.of(2026, 1, 1));
        expired.setEndsOn(LocalDate.of(2026, 11, 30));
        assertFalse(expired.runsOn(today));
        assertFalse(PromoPushPlanner.shouldSend(
                expired, PromoScheduleMode.MONTHLY, 15, null, null, true, lead, null, today));
        assertFalse(PromoPushPlanner.shouldSend(
                expired, PromoScheduleMode.INTEREST, null, null, null, true, lead, null, today));

        Promotion notStarted = new Promotion();
        notStarted.setActive(true);
        notStarted.setTitle("Hydrafacial");
        notStarted.setStartsOn(LocalDate.of(2026, 12, 20));
        notStarted.setEndsOn(LocalDate.of(2026, 12, 31));
        assertFalse(PromoPushPlanner.shouldSend(
                notStarted, PromoScheduleMode.MONTHLY, 15, null, null, true, lead, null, today));
    }

    private static Promotion running(LocalDate today) {
        Promotion promo = new Promotion();
        promo.setActive(true);
        promo.setTitle("Hydrafacial");
        promo.setDetails("Clinic package");
        promo.setStartsOn(today.withDayOfMonth(1));
        promo.setEndsOn(today.withDayOfMonth(today.lengthOfMonth()));
        return promo;
    }

    private static Lead lead(String waUser, String interest, String tags, boolean handover) {
        Lead lead = new Lead();
        lead.setWaUser(waUser);
        lead.setInterestTreatment(interest);
        lead.setCrmTags(tags);
        lead.setHandover(handover);
        return lead;
    }
}
