package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.LeadType;
import com.clinicbot.domain.Promotion;
import com.clinicbot.util.Keywords;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ConversationRulesTest {

    private final HandoverRules handover = new HandoverRules();
    private final LeadQualifier qualifier = new LeadQualifier();
    private final CrmTagger tagger = new CrmTagger();
    private final CustomerProfileExtractor extractor = new CustomerProfileExtractor(null);

    @Test
    void handoverTriggersFromClientBrief() {
        assertEquals(HandoverRules.PRICE_NEGOTIATION, handover.detect("Can less? Other clinic cheaper", "neutral"));
        assertEquals(HandoverRules.COMPLICATION, handover.detect("After treatment my face still swollen and painful", "neutral"));
        assertEquals(HandoverRules.COMPLAINT, handover.detect("I want to make a complaint", "neutral"));
        assertEquals(HandoverRules.REFUND, handover.detect("I want a refund", "neutral"));
        assertEquals(HandoverRules.EMERGENCY, handover.detect("cannot breathe after the injection", "neutral"));
        assertEquals(HandoverRules.PREGNANCY, handover.detect("Saya mengandung, boleh buat botox?", "neutral"));
        assertEquals(HandoverRules.PRESCRIPTION, handover.detect("Can I get Ozempic from you?", "neutral"));
        assertEquals(HandoverRules.LEGAL, handover.detect("I will call my lawyer", "neutral"));
        assertEquals(HandoverRules.COMPLEX_HISTORY, handover.detect("I have diabetes and lupus, can I do laser?", "neutral"));
        assertEquals(HandoverRules.COMPLAINT, handover.detect("wat the fuck", "angry"));
    }

    @Test
    void chineseSafetyPhrasesHandover() {
        assertEquals(HandoverRules.EMERGENCY, handover.detect("我呼吸困难", "neutral"));
        assertEquals(HandoverRules.PREGNANCY, handover.detect("我怀孕了可以做激光吗", "neutral"));
        assertEquals(HandoverRules.COMPLAINT, handover.detect("我要投诉", "neutral"));
        assertNull(handover.detect("玻尿酸多少钱", "neutral"));
    }

    @Test
    void ordinaryQuestionsStayWithTheBot() {
        assertNull(handover.detect("What is Rejuran?", "neutral"));
        assertNull(handover.detect("Is consultation free?", "neutral"));
        assertNull(handover.detect("I have an issue choosing between filler and booster", "neutral"));
    }

    @Test
    void semanticReasonIsNotAMedicalKeywordRule() {
        assertFalse(handover.isMedical(HandoverRules.SEMANTIC));
        assertNull(handover.detect("Please let me speak with someone from your team", "neutral"));
    }

    @Test
    void customerTypeFollowsReadiness() {
        assertEquals(LeadType.COLD, qualifier.classify("What is Profhilo?", false));
        assertEquals(LeadType.WARM, qualifier.classify("How much is the chemical peel?", false));
        assertEquals(LeadType.HOT, qualifier.classify("I want an appointment on Saturday", false));
        assertEquals(LeadType.URGENT, qualifier.classify("my face is bleeding", true));
    }

    @Test
    void bookingPhrasesMatchChineseAndAppointmentWording() {
        LeadConversionService conversion = new LeadConversionService(null, null, null, qualifier);
        String[] yes = {
                "预约",
                "我想预约明天",
                "預約下週",
                "帮我挂号",
                "我想约个时间",
                "看医生",
                "I want to make an appointment",
                "can I schedule a visit",
                "can we set up a time",
                "make a booking for Friday",
                "reserve a slot",
                "I want to come in for a treatment",
                "nak buat appointment",
                "nak booking",
                "boleh book",
                "nak jumpa doktor",
                "boleh tempah temujanji",
                "book",
                "I want a consultation",
                "interested in a consultation",
                "nak consult",
                "我想咨询"
        };
        for (String text : yes) {
            assertTrue(qualifier.wantsBooking(text), text);
            assertTrue(conversion.looksBooking(text), text);
            assertEquals(LeadType.HOT, qualifier.classify(text, false), text);
        }
        String[] no = {
                "bookmark this",
                "facebook",
                "I saw your facebook page",
                "How much is the chemical peel?",
                "berapa harga botox?",
                "玻尿酸多少钱",
                "is hydrafacial available today",
                "bila boleh nampak result",
                "Is consultation free?"
        };
        for (String text : no) {
            assertFalse(qualifier.wantsBooking(text), text);
            assertFalse(conversion.looksBooking(text), text);
            assertNotEquals(LeadType.HOT, qualifier.classify(text, false), text);
        }
    }

    @Test
    void tagsComeOnlyFromTheClientList() {
        Set<String> tags = tagger.tags("I have melasma and acne, my BNI friend referred me", tagger.resolve(null));
        assertTrue(tags.contains("Melasma"));
        assertTrue(tags.contains("Acne"));
        assertTrue(tags.contains("BNI"));
        assertTrue(tags.contains("Referral"));
        assertFalse(tags.contains("VIP"));
        assertTrue(CrmTagger.ALLOWED.containsAll(tags));
    }

    @Test
    void profileFallbackOnlyKeepsWhatWasSaid() {
        Map<String, String> found = extractor.fallback("Hi, my name is Aina, 32 years old, first time here");
        assertEquals("Aina", found.get("name"));
        assertEquals("32", found.get("age"));
        assertEquals("first", found.get("visitType"));
        assertNull(found.get("budget"));
    }

    @Test
    void modelJsonIsReadWithNullsDropped() {
        Map<String, String> out = new java.util.LinkedHashMap<String, String>();
        assertTrue(extractor.parseInto("{\"name\":\"Mei\",\"budget\":null,\"treatment\":\"Rejuran\"}", out));
        assertEquals("Mei", out.get("name"));
        assertEquals("Rejuran", out.get("treatment"));
        assertFalse(out.containsKey("budget"));
    }

    @Test
    void bookingNeedsAllSixFields() {
        BookingRequest b = new BookingRequest();
        b.setName("Aina");
        b.setPhone("60123456789");
        assertEquals(4, ConversationService.missingBookingFields(b).size());
        b.setTreatment("Rejuran");
        b.setPreferredDate("Saturday");
        b.setPreferredTime("3pm");
        b.setVisitType("first");
        assertTrue(ConversationService.missingBookingFields(b).isEmpty());
        b.setIc("901231-14-5678");
        assertTrue(ConversationService.missingBookingFields(b).isEmpty());
        assertFalse(ConversationService.missingBookingFields(b).contains("ic"));
    }

    @Test
    void bookingNeedsARealNameAndPhone() {
        BookingRequest b = new BookingRequest();
        b.setTreatment("Rejuran");
        b.setPreferredDate("Saturday");
        b.setPreferredTime("3pm");
        b.setVisitType("first");
        b.setName("7");
        b.setPhone("12345");
        assertEquals(java.util.Arrays.asList("name", "phone"), ConversationService.missingBookingFields(b));
        b.setName("李明");
        b.setPhone("012-345 6789");
        assertTrue(ConversationService.missingBookingFields(b).isEmpty());
    }

    @Test
    void bookingPhoneIsTheStatedNumberOrTheWhatsAppSender() {
        com.clinicbot.domain.Lead whatsapp = new com.clinicbot.domain.Lead();
        whatsapp.setWaUser("60123456789");
        whatsapp.setPhone("60123456789");
        assertEquals("60123456789", ConversationService.bookingPhone(whatsapp));
        whatsapp.setPhone("019-888 7777");
        assertEquals("60198887777", ConversationService.bookingPhone(whatsapp));
        whatsapp.setPhone("later");
        assertEquals("60123456789", ConversationService.bookingPhone(whatsapp));

        com.clinicbot.domain.Lead facebook = new com.clinicbot.domain.Lead();
        facebook.setChannel("facebook");
        facebook.setWaUser("724810465123987");
        assertNull(ConversationService.bookingPhone(facebook));
        facebook.setPhone("724810465123987");
        assertNull(ConversationService.bookingPhone(facebook));
        facebook.setPhone("0123456789");
        assertEquals("60123456789", ConversationService.bookingPhone(facebook));
    }

    @Test
    void keywordsMatchWholeWordsOnly() {
        assertTrue(Keywords.any("can i sue the clinic", "sue"));
        assertFalse(Keywords.any("I have an issue choosing filler", "sue"));
        assertTrue(Keywords.any("there is pus near the site", "pus"));
        assertFalse(Keywords.any("campus tour tomorrow", "pus"));
    }

    @Test
    void promotionRunsOnlyWhenActiveAndInDate() {
        Promotion p = new Promotion();
        p.setActive(true);
        p.setStartsOn(LocalDate.of(2026, 11, 1));
        p.setEndsOn(LocalDate.of(2026, 11, 30));
        assertTrue(p.runsOn(LocalDate.of(2026, 11, 15)));
        assertFalse(p.runsOn(LocalDate.of(2026, 10, 31)));
        assertFalse(p.runsOn(LocalDate.of(2026, 12, 1)));
        p.setActive(false);
        assertFalse(p.runsOn(LocalDate.of(2026, 11, 15)));
    }
}
