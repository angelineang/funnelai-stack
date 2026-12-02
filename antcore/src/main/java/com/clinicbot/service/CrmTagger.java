package com.clinicbot.service;

import com.clinicbot.util.Keywords;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tags come only from the company's saved list, in that order.
 * A tag applies when the message contains one of its phrases as a whole word.
 * explicitOnly tags are not inferred from a general interest or from visit type.
 */
@Component
public class CrmTagger {

    public static final List<Tag> DEFAULTS = defaults();

    public static final List<String> ALLOWED;

    static {
        List<String> labels = new ArrayList<String>();
        for (Tag tag : DEFAULTS) {
            labels.add(tag.label);
        }
        ALLOWED = Collections.unmodifiableList(labels);
    }

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Null or blank JSON means the default list. "[]" means the company deleted every tag. */
    public List<Tag> resolve(String json) {
        if (json == null || json.trim().isEmpty()) {
            return copy(DEFAULTS);
        }
        List<Tag> parsed = read(json.trim());
        if (parsed == null) {
            return copy(DEFAULTS);
        }
        Collections.sort(parsed, new Comparator<Tag>() {
            @Override
            public int compare(Tag a, Tag b) {
                return a.order - b.order;
            }
        });
        return parsed;
    }

    public Set<String> tags(String text, List<Tag> definitions) {
        Set<String> out = new LinkedHashSet<String>();
        if (text == null || definitions == null || definitions.isEmpty()) {
            return out;
        }
        String lower = text.toLowerCase();
        for (Tag tag : definitions) {
            if (tag == null || blank(tag.label) || blank(tag.phrases)) {
                continue;
            }
            String[] phrases = phrasesOf(tag.phrases);
            if (phrases.length > 0 && Keywords.any(lower, phrases)) {
                out.add(tag.label.trim());
            }
        }
        return out;
    }

    public List<Tag> from(List<Map<String, Object>> rows) {
        List<Tag> list = new ArrayList<Tag>();
        if (rows == null) {
            return list;
        }
        Set<String> used = new LinkedHashSet<String>();
        int i = 0;
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            String label = cleanLabel(text(row.get("label")));
            if (label.isEmpty()) {
                continue;
            }
            Tag tag = new Tag();
            tag.label = label;
            tag.phrases = text(row.get("phrases"));
            if (tag.phrases.length() > 2000) {
                tag.phrases = tag.phrases.substring(0, 2000);
            }
            tag.explicitOnly = bool(row.get("explicitOnly"));
            String id = text(row.get("id"));
            if (id.isEmpty()) {
                id = slug(label);
            }
            tag.id = uniqueId(id, used);
            tag.order = i++;
            list.add(tag);
        }
        return list;
    }

    public List<Map<String, Object>> maps(List<Tag> tags) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (tags == null) {
            return rows;
        }
        for (Tag tag : tags) {
            Map<String, Object> row = new java.util.LinkedHashMap<String, Object>();
            row.put("id", tag.id);
            row.put("label", tag.label);
            row.put("phrases", tag.phrases);
            row.put("explicitOnly", tag.explicitOnly);
            row.put("order", tag.order);
            rows.add(row);
        }
        return rows;
    }

    public String write(List<Tag> tags) {
        ArrayNode arr = objectMapper.createArrayNode();
        if (tags != null) {
            for (int i = 0; i < tags.size(); i++) {
                Tag tag = tags.get(i);
                ObjectNode node = arr.addObject();
                node.put("id", tag.id);
                node.put("label", tag.label);
                node.put("phrases", tag.phrases == null ? "" : tag.phrases);
                node.put("explicitOnly", tag.explicitOnly);
                node.put("order", i);
            }
        }
        return arr.toString();
    }

    private List<Tag> read(String json) {
        List<Tag> list = new ArrayList<Tag>();
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray()) {
                return null;
            }
            int i = 0;
            for (JsonNode node : root) {
                Tag tag = new Tag();
                tag.id = node.path("id").asText("");
                tag.label = node.path("label").asText("");
                tag.phrases = node.path("phrases").asText("");
                tag.explicitOnly = node.path("explicitOnly").asBoolean(false);
                tag.order = node.path("order").asInt(i);
                if (!blank(tag.label)) {
                    list.add(tag);
                    i++;
                }
            }
            return list;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static List<Tag> defaults() {
        List<Tag> list = new ArrayList<Tag>();
        add(list, "acne", "Acne", "acne, jerawat, pimple, pimples", false);
        add(list, "pigmentation", "Pigmentation",
                "pigmentation, pigment, freckles, jeragat, sun spots, dark spots, tompok, uneven skin tone", false);
        add(list, "melasma", "Melasma", "melasma", false);
        add(list, "rosacea", "Rosacea", "rosacea", false);
        add(list, "hair-loss", "Hair Loss",
                "hair loss, hair fall, rambut gugur, botak, bald, balding, thinning hair, hair thinning, alopecia", false);
        add(list, "weight-loss", "Weight Loss",
                "weight loss, lose weight, turun berat, kurus, obese, obesity, glp-1, glp1", false);
        add(list, "botox", "Botox", "botox, jaw slimming", false);
        add(list, "filler", "Filler", "filler, fillers, juvederm, restylane, ellanse, sculptra", false);
        add(list, "skin-booster", "Skin Booster",
                "skin booster, skin boosters, rejuran, profhilo, skinvive, nctf, plinest, cytocare, luhilo, salmon dna", false);
        add(list, "laser", "Laser", "laser, ipl, co2, pico, hair removal", false);
        add(list, "wellness", "Wellness",
                "wellness, nad, nmn, drip, iv drip, stem cell, immune booster, energy booster", false);
        add(list, "womens-health", "Women's Health",
                "pap smear, hpv, intimate, vaginal, incontinence, femitone, menopause, pelvic floor, faraj", false);
        add(list, "postpartum", "Postpartum", "postpartum, after giving birth, lepas bersalin, pantang", false);
        add(list, "repeat-customer", "Repeat Customer",
                "existing customer, came before, pernah datang, returning customer, repeat customer", true);
        add(list, "vip", "VIP", "vip", true);
        add(list, "referral", "Referral",
                "referred, referral, recommended by, my friend recommended, kawan recommend", true);
        add(list, "bni", "BNI", "bni", true);
        add(list, "corporate", "Corporate", "corporate, company package, staff package, syarikat", true);
        return Collections.unmodifiableList(list);
    }

    private static void add(List<Tag> list, String id, String label, String phrases, boolean explicitOnly) {
        Tag tag = new Tag();
        tag.id = id;
        tag.label = label;
        tag.phrases = phrases;
        tag.explicitOnly = explicitOnly;
        tag.order = list.size();
        list.add(tag);
    }

    private static List<Tag> copy(List<Tag> source) {
        List<Tag> list = new ArrayList<Tag>();
        for (Tag tag : source) {
            Tag copy = new Tag();
            copy.id = tag.id;
            copy.label = tag.label;
            copy.phrases = tag.phrases;
            copy.explicitOnly = tag.explicitOnly;
            copy.order = tag.order;
            list.add(copy);
        }
        return list;
    }

    private static String[] phrasesOf(String phrases) {
        String[] parts = phrases.split(",");
        List<String> out = new ArrayList<String>();
        for (String part : parts) {
            if (part == null) {
                continue;
            }
            String phrase = part.trim().toLowerCase();
            if (!phrase.isEmpty()) {
                out.add(phrase);
            }
        }
        return out.toArray(new String[out.size()]);
    }

    private static String cleanLabel(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replace(',', ' ').trim().replaceAll("\\s+", " ");
        if (s.length() > 80) {
            s = s.substring(0, 80).trim();
        }
        return s;
    }

    private static String slug(String label) {
        String plain = label.toLowerCase().replace("'", "").replace("\u2019", "");
        String s = plain.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+", "").replaceAll("-+$", "");
        if (s.isEmpty()) {
            s = "tag";
        }
        if (s.length() > 48) {
            s = s.substring(0, 48).replaceAll("-+$", "");
        }
        return s.isEmpty() ? "tag" : s;
    }

    private static String uniqueId(String id, Set<String> used) {
        String base = id.trim().isEmpty() ? "tag" : id.trim();
        String candidate = base;
        int n = 2;
        while (used.contains(candidate)) {
            candidate = base + "-" + n;
            n++;
        }
        used.add(candidate);
        return candidate;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static boolean bool(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        return "true".equalsIgnoreCase(text(value));
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public static class Tag {
        public String id;
        public String label;
        public String phrases;
        public boolean explicitOnly;
        public int order;
    }
}
