package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Promotion;
import com.clinicbot.service.BookingAnswers;
import com.clinicbot.service.CustomerMessageService;
import com.clinicbot.service.RouteScoreService;
import com.clinicbot.util.LeadFieldGuard;
import com.clinicbot.util.PhoneNumbers;
import com.clinicbot.util.SensitiveIds;

import java.time.Instant;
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
        row.put("id", lead.getId());
        row.put("customerId", lead.getCustomerId());
        row.put("waUser", lead.getWaUser());
        row.put("channel", channelOf(lead));
        row.put("contact", displayContact(lead, lead.getWaUser()));
        row.put("channelIdMasked", channelIdMasked(lead, lead.getWaUser()));
        row.put("channelIdLabel", channelIdLabel(lead));
        row.put("source", lead.getReferralSource());
        row.put("name", displayName(lead));
        row.put("username", "whatsapp".equals(channelOf(lead)) ? lead.getWaUsername() : null);
        row.put("phone", lead.getPhone());
        row.put("ic", SensitiveIds.maskIc(lead.getIc()));
        row.put("status", lead.getStatus() == null ? null : lead.getStatus().name());
        row.put("leadType", lead.getLeadType() == null ? null : lead.getLeadType().name());
        row.put("tags", tags(lead.getCrmTags()));
        row.put("loyaltyStamps", Integer.valueOf(lead.getLoyaltyStamps() == null ? 0 : lead.getLoyaltyStamps().intValue()));
        row.put("handover", lead.isHandover());
        row.put("handoverReason", lead.getHandoverReason());
        row.put("handoverAt", lead.getHandoverAt());
        row.put("assignedUserId", lead.getAssignedUserId());
        row.put("assignedAt", lead.getAssignedAt());
        row.put("firstStaffResponseAt", lead.getFirstStaffResponseAt());
        row.put("interest", lead.getInterestTreatment());
        row.put("campaign", lead.getCampaign());
        row.put("preferredSlot", lead.getPreferredSlot());
        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("ic", SensitiveIds.maskIc(lead.getIc()));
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
        row.put("customAnswers", maskCustomAnswers(lead.getCustomAnswers()));
        row.put("lastMessageAt", lead.getLastMessageAt());
        row.put("chatbotAgentId", lead.getChatbotAgentId());
        row.put("chatbotAgentUntil", instant(lead.getChatbotAgentUntil()));
        return row;
    }

    static Map<String, Object> booking(BookingRequest b) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", b.getId());
        row.put("waUser", b.getWaUser());
        row.put("name", b.getName());
        row.put("phone", b.getPhone());
        row.put("ic", SensitiveIds.maskIc(b.getIc()));
        row.put("treatment", b.getTreatment());
        row.put("preferredDate", b.getPreferredDate());
        row.put("preferredTime", b.getPreferredTime());
        row.put("visitType", b.getVisitType());
        row.put("status", b.getStatus());
        row.put("slotStart", b.getSlotStart());
        row.put("booked", Boolean.valueOf(BookingRequest.CONFIRMED.equals(b.getStatus())));
        row.put("notifiedVia", b.getNotifiedVia());
        row.put("customerType", b.getCustomerType());
        row.put("leadId", b.getLeadId());
        row.put("createdAt", b.getCreatedAt());
        row.put("sentAt", b.getSentAt());
        row.put("remindedAt", b.getRemindedAt());
        row.put("answers", maskAnswers(BookingAnswers.read(b.getAnswers())));
        return row;
    }

    /** Booking list row plus the lead fields shown when a row is opened. Missing values stay null. */
    static Map<String, Object> bookingDetail(BookingRequest b, Lead lead) {
        Map<String, Object> row = booking(b);
        String name = first(b.getName(), lead == null ? null : lead.getName());
        if (blank(name)) {
            name = channelIdMasked(lead, b.getWaUser());
        }
        row.put("name", name);
        row.put("contact", realContact(first(b.getPhone(), lead == null ? null : lead.getPhone()), "whatsapp".equals(channelOf(lead)) ? b.getWaUser() : null));
        row.put("channel", channelOf(lead));
        row.put("channelIdMasked", channelIdMasked(lead, b.getWaUser()));
        row.put("channelIdLabel", channelIdLabel(lead));
        row.put("ic", SensitiveIds.maskIc(emptyToNull(first(b.getIc(), lead == null ? null : lead.getIc()))));
        if (blank(b.getPreferredDate()) && lead != null && !blank(lead.getPreferredDay())) {
            row.put("preferredDate", lead.getPreferredDay());
        }
        String visit = first(b.getVisitType(), lead == null ? null : lead.getVisitType());
        row.put("visitType", emptyToNull(visit));
        row.put("mainConcern", lead == null ? null : emptyToNull(lead.getMainConcern()));
        row.put("occupation", lead == null ? null : emptyToNull(lead.getOccupation()));
        row.put("budget", lead == null ? null : emptyToNull(lead.getBudget()));
        row.put("referralSource", lead == null ? null : emptyToNull(lead.getReferralSource()));
        row.put("previousTreatments", lead == null ? null : emptyToNull(lead.getPreviousTreatments()));
        return row;
    }

    /** One dashboard activity row: chat answer joined to that tenant's lead. */
    static Map<String, Object> chatActivity(ChatLog chat, Lead lead) {
        // Name is WhatsApp profile / stated name only — never fall back to the phone number.
        String name = lead != null && LeadFieldGuard.validPersonName(lead.getName())
                && !"Unknown customer".equalsIgnoreCase(lead.getName().trim())
                ? lead.getName().trim() : usernameHandle(lead);
        String contact = displayContact(lead, chat.getWaUser());
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("type", "chat");
        row.put("id", chat.getId());
        row.put("name", name);
        row.put("contact", contact);
        row.put("username", lead == null || !"whatsapp".equals(channelOf(lead)) ? null : lead.getWaUsername());
        row.put("leadId", lead == null ? null : lead.getId());
        row.put("customerId", lead == null ? null : lead.getCustomerId());
        row.put("waUser", chat.getWaUser());
        row.put("answer", chat.getAnswer());
        row.put("question", chat.getQuestion());
        String answer = chat.getAnswer() == null ? "" : chat.getAnswer().trim();
        boolean system = com.clinicbot.service.MetaSystemEvent.isSystemRow(
                chat.getQuestion(), chat.getAnswer(), chat.getOutcome());
        row.put("system", Boolean.valueOf(system));
        row.put("outcome", chat.getOutcome());
        // Empty = bot still thinking. [held] was parked for staff — not a typing spinner.
        boolean pending = !system && answer.isEmpty();
        row.put("pending", Boolean.valueOf(pending));
        // Staff must still answer this customer line (handover park or empty while handed over).
        boolean unanswered = !system && (CustomerMessageService.HELD_ANSWER.equals(answer)
                || (pending && lead != null && lead.isHandover()));
        row.put("unanswered", Boolean.valueOf(unanswered));
        boolean staff = (chat.getAnswer() != null && chat.getAnswer().startsWith("[staff]"))
                || "[staff]".equals(chat.getQuestion())
                || "staff".equals(chat.getEmotion());
        row.put("staff", Boolean.valueOf(staff));
        row.put("cacheHit", Boolean.valueOf(chat.isCacheHit()));
        row.put("tokens", Integer.valueOf(chat.getTokensUsed()));
        row.put("deliveryStatus", chat.getDeliveryStatus());
        row.put("deliveryError", com.clinicbot.service.MetaWhatsAppService.ownerDeliveryError(chat.getDeliveryError()));
        row.put("status", lead == null || lead.getStatus() == null ? "NEW" : lead.getStatus().name());
        row.put("handover", Boolean.valueOf(lead != null && lead.isHandover()));
        row.put("handoverReason", lead == null ? null : emptyToNull(lead.getHandoverReason()));
        row.put("chatbotAgentId", lead == null ? null : lead.getChatbotAgentId());
        row.put("chatbotAgentUntil", lead == null ? null : instant(lead.getChatbotAgentUntil()));
        row.put("assignedUserId", lead == null ? null : lead.getAssignedUserId());
        row.put("assignedAt", lead == null ? null : lead.getAssignedAt());
        row.put("handoverAt", lead == null ? null : lead.getHandoverAt());
        row.put("firstStaffResponseAt", lead == null ? null : lead.getFirstStaffResponseAt());
        row.put("interest", lead == null ? null : emptyToNull(lead.getInterestTreatment()));
        row.put("preferredTime", lead == null ? null : emptyToNull(lead.getPreferredTime()));
        row.put("preferredDate", lead == null ? null : emptyToNull(lead.getPreferredDay()));
        row.put("ic", lead == null ? null : SensitiveIds.maskIc(emptyToNull(lead.getIc())));
        row.put("mainConcern", lead == null ? null : (
                LeadFieldGuard.validMainConcern(lead.getMainConcern()) ? emptyToNull(lead.getMainConcern()) : null));
        row.put("occupation", lead == null ? null : (
                LeadFieldGuard.validOccupation(lead.getOccupation()) ? emptyToNull(lead.getOccupation()) : null));
        row.put("budget", lead == null ? null : emptyToNull(lead.getBudget()));
        row.put("referralSource", lead == null ? null : emptyToNull(lead.getReferralSource()));
        row.put("visitType", lead == null ? null : emptyToNull(lead.getVisitType()));
        row.put("previousTreatments", lead == null ? null : emptyToNull(lead.getPreviousTreatments()));
        String createdAt = chat.getCreatedAt() == null ? null : chat.getCreatedAt().toString();
        row.put("createdAt", createdAt);
        row.put("time", createdAt);
        row.put("at", createdAt);
        row.put("who", name != null ? name : channelIdMasked(lead, chat.getWaUser()));
        row.put("text", chat.getAnswer());
        row.put("channel", channelOf(lead));
        row.put("channelIdMasked", channelIdMasked(lead, chat.getWaUser()));
        row.put("channelIdLabel", channelIdLabel(lead));
        row.put("agentName", chat.getChatbotAgentName());
        ratingFields(row, chat);
        return row;
    }

    /** @username handle when the customer hides their number, else null. */
    static String usernameHandle(Lead lead) {
        // @username is a WhatsApp identity; never show it on Messenger/IG.
        return lead != null && "whatsapp".equals(channelOf(lead))
                && lead.getWaUsername() != null
                && !lead.getWaUsername().trim().isEmpty()
                ? "@" + lead.getWaUsername().trim() : null;
    }

    /** Person name, else @username, else the stored name. */
    static String displayName(Lead lead) {
        if (lead == null) return null;
        String name = lead.getName() == null ? null : lead.getName().trim();
        if (name != null && !name.isEmpty() && !"Unknown customer".equalsIgnoreCase(name)) {
            return name;
        }
        String handle = usernameHandle(lead);
        return handle != null ? handle : lead.getName();
    }

    /** Real phone/email only — a Messenger PSID / Instagram IGSID is a channel ID, never a contact. */
    static String displayContact(Lead lead, String waUser) {
        String contact = realContact(lead == null ? null : lead.getPhone(),
                "whatsapp".equals(channelOf(lead)) ? waUser : null);
        if (contact == null && lead != null && "whatsapp".equals(channelOf(lead))
                && lead.getWaUsername() != null
                && !lead.getWaUsername().trim().isEmpty()) {
            return "@" + lead.getWaUsername().trim();
        }
        return contact;
    }

    static String realContact(String phone, String waUser) {
        if (phone != null && phone.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            return phone.trim();
        }
        if (LeadFieldGuard.validContactPhone(phone)) {
            String canonical = PhoneNumbers.canonical(phone);
            return canonical != null ? canonical : phone.trim();
        }
        if (waUser != null && PhoneNumbers.valid(waUser)) {
            String canonical = PhoneNumbers.canonical(waUser);
            return canonical != null ? canonical : waUser.trim();
        }
        return null;
    }

    static String channelOf(Lead lead) {
        String key = lead == null || lead.getWaUser() == null ? "" : lead.getWaUser();
        if (key.startsWith("fb-comment:") || key.startsWith("fb-lead:")) return "facebook";
        if (key.startsWith("ig-comment:")) return "instagram";
        String ch = lead == null || lead.getChannel() == null ? "" : lead.getChannel().trim().toLowerCase();
        if ("facebook".equals(ch) || "messenger".equals(ch)) return "facebook";
        if ("instagram".equals(ch)) return "instagram";
        if ("website".equals(ch) || "web".equals(ch) || "widget".equals(ch)) return "website";
        if (lead != null && lead.getWaUser() != null && lead.getWaUser().startsWith("web:")) return "website";
        return "whatsapp";
    }

    static String channelIdLabel(Lead lead) {
        String ch = channelOf(lead);
        if ("facebook".equals(ch)) return "Messenger ID";
        if ("instagram".equals(ch)) return "Instagram ID";
        if ("website".equals(ch)) return "Website session";
        return "WhatsApp";
    }

    /** Channel ID masked to last 4; null when the ID is itself the real phone contact. */
    static String channelIdMasked(Lead lead, String waUser) {
        if (waUser == null || waUser.trim().isEmpty()) return null;
        String id = waUser.trim();
        if ("whatsapp".equals(channelOf(lead)) && PhoneNumbers.valid(id)) return null;
        if (com.clinicbot.util.WhatsAppIdentity.isBsuid(id) || id.startsWith("orphan:")) {
            String handle = usernameHandle(lead);
            return handle != null ? handle : "WhatsApp username";
        }
        String tail = id.length() <= 4 ? id : id.substring(id.length() - 4);
        return "\u2022\u2022\u2022\u2022" + tail;
    }

    /** Which model wrote the reply, the staff thumb on it, and whether staff may rate it. */
    static void ratingFields(Map<String, Object> row, ChatLog chat) {
        row.put("replyModel", chat.getReplyModel());
        row.put("rating", chat.getRating());
        row.put("ratingReason", chat.getRatingReason());
        row.put("lowConfidence", Boolean.valueOf(chat.isLowConfidence()));
        row.put("rateable", Boolean.valueOf(RouteScoreService.scorable(chat)));
    }


    /** Booking Q&A rows with IC/passport answers masked before they leave the API. */
    static List<Map<String, String>> maskAnswers(List<Map<String, String>> answers) {
        if (answers == null) {
            return answers;
        }
        List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        for (Map<String, String> answer : answers) {
            if (answer == null) {
                continue;
            }
            Map<String, String> copy = new LinkedHashMap<String, String>(answer);
            String field = copy.get("field");
            String question = copy.get("question");
            if (SensitiveIds.sensitiveLabel(field) || SensitiveIds.sensitiveLabel(question)) {
                copy.put("answer", SensitiveIds.maskIc(copy.get("answer")));
            }
            out.add(copy);
        }
        return out;
    }

    /** Lead customAnswers JSON with IC/passport values masked; non-JSON passes through masked by pattern. */
    static String maskCustomAnswers(String json) {
        if (json == null || json.trim().isEmpty()) {
            return json;
        }
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper =
                    new com.fasterxml.jackson.databind.ObjectMapper();
            com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(json);
            if (root != null && root.isObject()) {
                com.fasterxml.jackson.databind.node.ObjectNode copy =
                        (com.fasterxml.jackson.databind.node.ObjectNode) root.deepCopy();
                java.util.Iterator<Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> it =
                        copy.fields();
                while (it.hasNext()) {
                    Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> entry = it.next();
                    if (SensitiveIds.sensitiveLabel(entry.getKey())
                            && entry.getValue() != null && entry.getValue().isTextual()) {
                        copy.put(entry.getKey(), SensitiveIds.maskIc(entry.getValue().asText()));
                    }
                }
                return mapper.writeValueAsString(copy);
            }
        } catch (Exception ignored) {
            // fall through to pattern masking below
        }
        return json.replaceAll("\\b(\\d{6})[- ]?\\d{2}[- ]?\\d{4}\\b", "$1-**-****");
    }

    private static boolean facebook(Lead lead) {
        return lead != null && lead.getChannel() != null && "facebook".equalsIgnoreCase(lead.getChannel().trim());
    }

    private static String first(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (!blank(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private static String instant(Instant value) {
        return value == null ? null : value.toString();
    }

    private static String emptyToNull(String value) {
        return blank(value) ? null : value.trim();
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    static Map<String, Object> promotion(Promotion p) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", p.getId());
        row.put("title", p.getTitle());
        row.put("details", p.getDetails());
        row.put("remarks", p.getRemarks());
        row.put("category", p.getCategory());
        row.put("stampGoal", p.getStampGoal());
        row.put("stampReward", p.getStampReward() == null ? "" : p.getStampReward());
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
