package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Promotion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class LeadViews {

    private LeadViews() {
    }

    static Map<String, Object> lead(Lead lead) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        if (lead == null) {
            return row;
        }
        row.put("waUser", lead.getWaUser());
        row.put("name", lead.getName());
        row.put("phone", lead.getPhone());
        row.put("status", lead.getStatus() == null ? null : lead.getStatus().name());
        row.put("leadType", lead.getLeadType() == null ? null : lead.getLeadType().name());
        row.put("tags", tags(lead.getCrmTags()));
        row.put("handover", lead.isHandover());
        row.put("handoverReason", lead.getHandoverReason());
        row.put("handoverAt", lead.getHandoverAt());
        row.put("interest", lead.getInterestTreatment());
        row.put("campaign", lead.getCampaign());
        row.put("preferredSlot", lead.getPreferredSlot());
        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("age", lead.getAge());
        profile.put("gender", lead.getGender());
        profile.put("location", lead.getLocation());
        profile.put("occupation", lead.getOccupation());
        profile.put("mainConcern", lead.getMainConcern());
        profile.put("budget", lead.getBudget());
        profile.put("preferredDay", lead.getPreferredDay());
        profile.put("preferredTime", lead.getPreferredTime());
        profile.put("referralSource", lead.getReferralSource());
        profile.put("visitType", lead.getVisitType());
        profile.put("previousTreatments", lead.getPreviousTreatments());
        row.put("profile", profile);
        row.put("lastMessageAt", lead.getLastMessageAt());
        return row;
    }

    static Map<String, Object> booking(BookingRequest b) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", b.getId());
        row.put("waUser", b.getWaUser());
        row.put("name", b.getName());
        row.put("phone", b.getPhone());
        row.put("treatment", b.getTreatment());
        row.put("preferredDate", b.getPreferredDate());
        row.put("preferredTime", b.getPreferredTime());
        row.put("visitType", b.getVisitType());
        row.put("status", b.getStatus());
        row.put("notifiedVia", b.getNotifiedVia());
        row.put("createdAt", b.getCreatedAt());
        row.put("sentAt", b.getSentAt());
        return row;
    }

    static Map<String, Object> promotion(Promotion p) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", p.getId());
        row.put("title", p.getTitle());
        row.put("details", p.getDetails());
        row.put("startsOn", p.getStartsOn());
        row.put("endsOn", p.getEndsOn());
        row.put("active", p.isActive());
        return row;
    }

    static List<String> tags(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return Collections.emptyList();
        }
        return new ArrayList<String>(Arrays.asList(csv.split(",")));
    }
}
