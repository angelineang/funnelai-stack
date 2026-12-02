package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CrmTagSettingsTest {

    private final CrmTagger tagger = new CrmTagger();

    @Test
    void defaultListIncludesWomensHealth() {
        java.util.List<CrmTagger.Tag> tags = tagger.resolve(null);
        assertEquals("Women's Health", tags.get(11).label);
        assertFalse(tags.get(11).explicitOnly);
        assertTrue(tags.get(11).phrases.contains("pap smear"));
        assertTrue(tags.get(0).phrases.contains("jerawat"));
        assertFalse(label(tags, "Acne").explicitOnly);
        assertTrue(label(tags, "Repeat Customer").explicitOnly);
        assertTrue(label(tags, "VIP").explicitOnly);
        assertTrue(label(tags, "Referral").explicitOnly);
        assertTrue(label(tags, "BNI").explicitOnly);
        assertTrue(label(tags, "Corporate").explicitOnly);

        java.util.List<CrmTagger.Tag> roundTrip = tagger.resolve(tagger.write(tags));
        assertEquals("Women's Health", roundTrip.get(11).label);
    }

    @Test
    void customListAppliesOnlyItsOwnPhrase() {
        String json = "[{\"id\":\"laser\",\"label\":\"Laser\",\"phrases\":\"pico\",\"explicitOnly\":false,\"order\":0}]";
        java.util.List<CrmTagger.Tag> custom = tagger.resolve(json);
        Set<String> tags = tagger.tags("I have acne and melasma but I want pico", custom);
        assertEquals(1, tags.size());
        assertTrue(tags.contains("Laser"));
        assertFalse(tags.contains("Acne"));
        assertTrue(tagger.tags("I have acne and melasma", custom).isEmpty());
    }

    @Test
    void explicitVipDoesNotApplyFromAGenericMessage() {
        String json = "[{\"id\":\"vip\",\"label\":\"VIP\",\"phrases\":\"vip\",\"explicitOnly\":true,\"order\":0}]";
        java.util.List<CrmTagger.Tag> vipOnly = tagger.resolve(json);
        assertTrue(tagger.tags("I want special treatment and I am a very important guest", vipOnly).isEmpty());
        assertTrue(tagger.tags("Please mark me VIP", vipOnly).contains("VIP"));

        Set<String> generic = tagger.tags("I want filler for my face", tagger.resolve(null));
        assertTrue(generic.contains("Filler"));
        assertFalse(generic.contains("VIP"));
    }

    @Test
    void deletedAllListAppliesNothing() {
        assertTrue(tagger.resolve("[]").isEmpty());
        assertTrue(tagger.tags("acne vip I am a VIP and I have melasma", tagger.resolve("[]")).isEmpty());
        assertEquals("[]", tagger.write(tagger.resolve("[]")));
    }

    private static CrmTagger.Tag label(java.util.List<CrmTagger.Tag> tags, String label) {
        for (CrmTagger.Tag tag : tags) {
            if (label.equals(tag.label)) {
                return tag;
            }
        }
        fail("Missing tag " + label);
        return null;
    }
}
