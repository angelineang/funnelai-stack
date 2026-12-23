package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A company's stamp collections. Each one has its own goal, reward, and month. */
public final class LoyaltyPrograms {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");

    private static final ObjectMapper JSON = new ObjectMapper();

    private LoyaltyPrograms() {
    }

    public static final class Program {
        public String id;
        public String name;
        /** The promotion or visit this card belongs to, such as Rejuran or a restaurant visit. */
        public String event;
        /** Promotion row id when the event is one of the company's promotions. Blank otherwise. */
        public String promotionId;
        public int goal;
        public String reward;
        /** Wallet design colour per promo: navy, emerald, rose or charcoal. */
        public String color = "navy";
        /** YYYY-MM, or blank when the collection follows the current month. */
        public String month;
    }

    public static String thisMonth(Instant now) {
        Instant when = now == null ? Instant.now() : now;
        return YearMonth.from(when.atZone(ZONE)).toString();
    }

    public static boolean openIn(Program program, String yearMonth) {
        if (program == null) {
            return false;
        }
        if (program.month == null || program.month.trim().isEmpty()) {
            return true;
        }
        return program.month.trim().equals(yearMonth);
    }

    /** The collection staff asked for, or the one open this month. */
    public static Program select(List<Program> programs, String programId, String yearMonth) {
        if (programs == null || programs.isEmpty()) {
            return null;
        }
        if (programId != null && !programId.trim().isEmpty()) {
            for (int i = 0; i < programs.size(); i++) {
                Program program = programs.get(i);
                if (program != null && programId.trim().equals(program.id)) {
                    return program;
                }
            }
            return null;
        }
        for (int i = 0; i < programs.size(); i++) {
            if (openIn(programs.get(i), yearMonth)) {
                return programs.get(i);
            }
        }
        return programs.get(0);
    }

    /** Saved stamp events only. An empty company has none, not the legacy default card. */
    public static List<Program> saved(String json) {
        return readJson(json);
    }

    public static List<Program> read(String json, Tenant tenant) {
        List<Program> parsed = readJson(json);
        if (!parsed.isEmpty()) {
            return parsed;
        }
        Program legacy = new Program();
        legacy.id = "default";
        legacy.name = LoyaltyService.cardName(tenant);
        legacy.event = legacy.name;
        legacy.promotionId = "";
        legacy.goal = LoyaltyService.goal(tenant);
        legacy.reward = LoyaltyService.reward(tenant);
        legacy.month = "";
        return Collections.singletonList(legacy);
    }

    public static String write(List<Program> programs) {
        ArrayNode rows = JSON.createArrayNode();
        if (programs != null) {
            for (int i = 0; i < programs.size(); i++) {
                Program program = programs.get(i);
                if (program == null) {
                    continue;
                }
                ObjectNode row = rows.addObject();
                row.put("id", program.id);
                row.put("name", program.name);
                row.put("event", program.event == null ? program.name : program.event);
                row.put("promotionId", program.promotionId == null ? "" : program.promotionId);
                row.put("goal", program.goal);
                row.put("reward", program.reward);
            row.put("color", color(program.color));
                row.put("color", color(program.color));
                row.put("month", program.month == null ? "" : program.month);
            }
        }
        return rows.toString();
    }

    /** Identity of a stamp collection: its promotion, or name+month when it has no promotion. */
    public static String key(Program program) {
        if (program == null) {
            return "";
        }
        if (program.promotionId != null && !program.promotionId.trim().isEmpty()) {
            return "promo:" + program.promotionId.trim();
        }
        String name = program.event == null || program.event.trim().isEmpty() ? program.name : program.event;
        return "name:" + String.valueOf(name).trim().toLowerCase()
                + "|" + (program.month == null ? "" : program.month.trim());
    }

    /** One entry per stamp collection. Repeated adds of the same promotion collapse to the first. */
    public static List<Program> dedupe(List<Program> programs) {
        List<Program> out = new ArrayList<Program>();
        if (programs == null) {
            return out;
        }
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (int i = 0; i < programs.size(); i++) {
            Program program = programs.get(i);
            if (program == null || !seen.add(key(program))) {
                continue;
            }
            out.add(program);
        }
        return out;
    }

    public static List<Map<String, Object>> view(List<Program> programs, String yearMonth) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<Program> distinct = dedupe(programs);
        for (int i = 0; i < distinct.size(); i++) {
            Program program = distinct.get(i);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", program.id);
            row.put("name", program.name);
            row.put("event", program.event == null || program.event.isEmpty() ? program.name : program.event);
            row.put("promotionId", program.promotionId == null ? "" : program.promotionId);
            row.put("goal", Integer.valueOf(program.goal));
            row.put("reward", program.reward);
            row.put("month", program.month == null ? "" : program.month);
            row.put("open", Boolean.valueOf(openIn(program, yearMonth)));
            rows.add(row);
        }
        return rows;
    }

    /** Turns a save payload into programs. Throws when a row is not usable. */
    public static List<Program> parseSave(List<?> raw) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalArgumentException("Add at least one stamp collection.");
        }
        if (raw.size() > 24) {
            throw new IllegalArgumentException("A company can keep up to 24 stamp collections.");
        }
        List<Program> programs = new ArrayList<Program>();
        for (int i = 0; i < raw.size(); i++) {
            Object item = raw.get(i);
            if (!(item instanceof Map)) {
                throw new IllegalArgumentException("Stamp collection " + (i + 1) + " is not valid.");
            }
            Map<?, ?> map = (Map<?, ?>) item;
            Program program = new Program();
            program.event = clip(text(map.get("event")), 64);
            program.name = clip(text(map.get("name")), 64);
            if (program.name.isEmpty()) {
                program.name = program.event;
            }
            if (program.event.isEmpty()) {
                program.event = program.name;
            }
            if (program.name.isEmpty()) {
                throw new IllegalArgumentException("Each stamp collection needs an event, such as Rejuran or a restaurant visit.");
            }
            program.promotionId = promotionId(map.get("promotionId"));
            // A promotion-backed card takes its goal from the promotion, not the client.
            program.goal = program.promotionId.isEmpty() ? goal(map.get("goal")) : goalOrDefault(map.get("goal"));
            program.reward = text(map.get("reward"));
            if (program.reward.isEmpty()) {
                program.reward = LoyaltyService.DEFAULT_REWARD;
            }
            if (program.reward.length() > 160) {
                program.reward = program.reward.substring(0, 160);
            }
            program.color = color(text(map.get("color")));
            program.month = month(map.get("month"));
            program.id = text(map.get("id"));
            if (program.id.isEmpty() || program.id.length() > 32 || "default".equals(program.id)) {
                program.id = "c" + (i + 1);
            }
            programs.add(program);
        }
        return dedupe(programs);
    }

    private static List<Program> readJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<Program>();
        }
        try {
            JsonNode root = JSON.readTree(json);
            if (!root.isArray()) {
                return new ArrayList<Program>();
            }
            List<Program> programs = new ArrayList<Program>();
            for (JsonNode node : root) {
                Program program = new Program();
                program.id = node.path("id").asText("").trim();
                program.name = node.path("name").asText("").trim();
                program.event = node.path("event").asText("").trim();
                if (program.event.isEmpty()) {
                    program.event = program.name;
                }
                program.promotionId = node.path("promotionId").asText("").trim();
                program.goal = node.path("goal").asInt(LoyaltyService.DEFAULT_GOAL);
                program.reward = node.path("reward").asText(LoyaltyService.DEFAULT_REWARD).trim();
                program.color = color(node.path("color").asText("navy").trim());
                program.month = node.path("month").asText("").trim();
                if (program.id.isEmpty() || program.name.isEmpty()) {
                    continue;
                }
                if (program.goal < 2 || program.goal > 24) {
                    program.goal = LoyaltyService.DEFAULT_GOAL;
                }
                programs.add(program);
            }
            return programs;
        } catch (Exception ex) {
            return new ArrayList<Program>();
        }
    }

    public static String color(String value) {
        String color = value == null ? "" : value.trim().toLowerCase();
        return "emerald".equals(color) || "rose".equals(color) || "charcoal".equals(color)
                ? color : "navy";
    }

    private static String clip(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    private static String promotionId(Object value) {
        String text = text(value);
        if (text.isEmpty()) {
            return "";
        }
        if (text.length() > 32 || !text.matches("[0-9]+")) {
            throw new IllegalArgumentException("Pick a promotion from this company.");
        }
        return text;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static int goalOrDefault(Object value) {
        try {
            int parsed = Integer.parseInt(text(value));
            return parsed < 2 || parsed > 24 ? LoyaltyService.DEFAULT_GOAL : parsed;
        } catch (NumberFormatException ex) {
            return LoyaltyService.DEFAULT_GOAL;
        }
    }

    private static int goal(Object value) {
        int parsed;
        try {
            parsed = Integer.parseInt(text(value));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Stamp goal must be from 2 to 24.");
        }
        if (parsed < 2 || parsed > 24) {
            throw new IllegalArgumentException("Stamp goal must be from 2 to 24.");
        }
        return parsed;
    }

    private static String month(Object value) {
        String text = text(value);
        if (text.isEmpty()) {
            return "";
        }
        if (text.length() >= 7) {
            text = text.substring(0, 7);
        }
        try {
            YearMonth.parse(text);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Stamp month must look like 2026-12.");
        }
        return text;
    }
}
