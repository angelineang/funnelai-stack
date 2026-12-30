package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic conflict detection between knowledge chunks (Stage B).
 *
 * <p>Two chunks conflict when they cover the same topic (same document
 * title / section, or clearly overlapping title tokens) and state different
 * values for the same kind of fact: opening-hour ranges, times on
 * open/close lines, dates, prices, percentages, number+unit facts
 * (7 days, 30 minutes, 6 sessions) and simple policy polarity
 * (refund allowed vs no refund, deposit required vs no deposit).
 *
 * <p>The newest version wins: {@code effective_at} first, then version,
 * then upload time. Older conflicting chunks are marked superseded at
 * ingest and dropped at retrieval, so the bot never silently merges two
 * versions of the truth. Conflicts are surfaced to staff with old vs new
 * values and their source/version.
 *
 * <p>Honest limits: this is heuristics, not understanding. It only fires
 * on same-topic chunks with extractable facts, so a conflict phrased in
 * free prose with no numbers/dates/policy keywords, or under a completely
 * different title, will not be caught. Price conflicts for a named item
 * are additionally handled by {@link LatestPricePicker}.
 */
public final class KnowledgeConflictDetector {

    private KnowledgeConflictDetector() {
    }

    /** One chunk/passage as the detector sees it. */
    public static final class View {
        public String title;
        public String sectionPath;
        public String source;
        public String documentKey;
        public Integer version;
        public Instant effectiveAt;
        public Instant createdAt;
        public String content;
        public boolean superseded;
        /** Back-reference for ingest marking; null for passages. */
        public KnowledgeChunk chunk;

        public Instant when() {
            return effectiveAt != null ? effectiveAt : createdAt;
        }

        public String label() {
            String name = title == null || title.trim().isEmpty() ? "Untitled" : title.trim();
            StringBuilder sb = new StringBuilder(name);
            if (version != null && version.intValue() > 0) {
                sb.append(" v").append(version);
            }
            if (source != null && !source.trim().isEmpty()) {
                sb.append(" (").append(source.trim()).append(')');
            }
            return sb.toString();
        }
    }

    public static View ofChunk(KnowledgeChunk chunk) {
        View view = new View();
        if (chunk == null) {
            return view;
        }
        String title = chunk.getDocumentTitle() == null || chunk.getDocumentTitle().trim().isEmpty()
                ? chunk.getTitle() : chunk.getDocumentTitle();
        view.title = stripPartSuffix(title);
        view.sectionPath = chunk.getSectionPath();
        view.source = chunk.getSource();
        view.documentKey = chunk.getDocumentKey();
        view.version = chunk.getVersion();
        view.effectiveAt = chunk.getEffectiveAt();
        view.createdAt = chunk.getCreatedAt();
        view.content = chunk.getContent();
        view.superseded = chunk.getSupersededAt() != null;
        view.chunk = chunk;
        return view;
    }

    public static View ofPassage(RagPassage passage) {
        View view = new View();
        if (passage == null) {
            return view;
        }
        view.title = stripPartSuffix(passage.getTitle());
        view.sectionPath = passage.getSectionPath();
        view.source = passage.getSource();
        view.documentKey = passage.getDocumentKey();
        view.version = passage.getVersion();
        view.effectiveAt = passage.getEffectiveAt();
        view.createdAt = passage.getUploadedAt();
        view.content = passage.getContent();
        view.superseded = passage.isSuperseded();
        return view;
    }

    public static View ofNewPart(String title, String sectionPath, String source,
                                 String documentKey, int version, Instant effectiveAt, String content) {
        View view = new View();
        view.title = stripPartSuffix(title);
        view.sectionPath = sectionPath;
        view.source = source;
        view.documentKey = documentKey;
        view.version = Integer.valueOf(version);
        view.effectiveAt = effectiveAt;
        view.createdAt = effectiveAt;
        view.content = content;
        return view;
    }

    /** One detected conflict: older value vs the newer value that wins. */
    public static final class Conflict {
        public final String topic;
        public final String kind;
        public final String oldValue;
        public final String newValue;
        public final View older;
        public final View newer;

        Conflict(String topic, String kind, String oldValue, String newValue, View older, View newer) {
            this.topic = topic;
            this.kind = kind;
            this.oldValue = oldValue;
            this.newValue = newValue;
            this.older = older;
            this.newer = newer;
        }

        public String describe() {
            return topic + ": " + kindLabel(kind) + " changed from " + oldValue
                    + " (" + older.label() + ") to " + newValue + " (" + newer.label()
                    + "). The bot now uses the newer value.";
        }

        public Map<String, Object> toMap() {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("topic", topic);
            row.put("kind", kind);
            row.put("kindLabel", kindLabel(kind));
            row.put("oldValue", oldValue);
            row.put("newValue", newValue);
            row.put("oldSource", older.label());
            row.put("newSource", newer.label());
            row.put("oldVersion", older.version);
            row.put("newVersion", newer.version);
            row.put("oldEffectiveAt", older.when() == null ? null : older.when().toString());
            row.put("newEffectiveAt", newer.when() == null ? null : newer.when().toString());
            row.put("superseded", Boolean.valueOf(older.superseded));
            row.put("message", describe());
            return row;
        }
    }

    public static String kindLabel(String kind) {
        if (kind == null) {
            return "value";
        }
        if ("TIME_RANGE".equals(kind)) {
            return "hours";
        }
        if ("TIME".equals(kind)) {
            return "time";
        }
        if ("DATE".equals(kind)) {
            return "date";
        }
        if ("PRICE".equals(kind)) {
            return "price";
        }
        if ("PERCENT".equals(kind)) {
            return "percentage";
        }
        if ("NUMBER_UNIT".equals(kind)) {
            return "number";
        }
        if (kind.startsWith("POLICY_")) {
            return kind.substring("POLICY_".length()).toLowerCase(Locale.ROOT) + " policy";
        }
        return kind.toLowerCase(Locale.ROOT);
    }

    /** True when {@code a} is strictly newer than {@code b} (effective, then version). */
    public static boolean isNewer(View a, View b) {
        Instant aw = a == null ? null : a.when();
        Instant bw = b == null ? null : b.when();
        if (aw != null && bw != null && !aw.equals(bw)) {
            return aw.isAfter(bw);
        }
        int av = a == null || a.version == null ? 0 : a.version.intValue();
        int bv = b == null || b.version == null ? 0 : b.version.intValue();
        if (av != bv) {
            return av > bv;
        }
        return aw != null && bw == null;
    }

    /**
     * Conflicts between one older and one newer view of (assumed) the same
     * topic. Empty when topics differ or no extractable fact disagrees.
     */
    public static List<Conflict> conflictsBetween(View older, View newer) {
        List<Conflict> out = new ArrayList<Conflict>();
        if (older == null || newer == null || older.content == null || newer.content == null) {
            return out;
        }
        if (older.documentKey != null && older.documentKey.equals(newer.documentKey)) {
            return out;
        }
        Map<String, Set<String>> oldFacts = extractFacts(older.content);
        Map<String, Set<String>> newFacts = extractFacts(newer.content);
        if (oldFacts.isEmpty() || newFacts.isEmpty()) {
            return out;
        }
        boolean sameTopic = sameTopic(older, newer);
        for (Map.Entry<String, Set<String>> entry : oldFacts.entrySet()) {
            String kind = entry.getKey();
            Set<String> newValues = newFacts.get(kind);
            if (newValues == null || newValues.isEmpty()) {
                continue;
            }
            if (!sameTopic && !policyTopic(kind, older, newer)) {
                continue;
            }
            Set<String> oldValues = entry.getValue();
            // New version only adds values: that is more detail, not a conflict.
            if (newValues.containsAll(oldValues)) {
                continue;
            }
            out.add(new Conflict(topicOf(older, newer), kind,
                    join(oldValues), join(newValues), older, newer));
        }
        return out;
    }

    /**
     * All conflicts among a set of chunks, newest version winning. Pairwise
     * with de-duplication; capped so a huge knowledge base stays cheap.
     * Superseded chunks are kept as the "old" side so staff can still see
     * what was replaced.
     */
    public static List<Conflict> detect(List<View> views, int cap) {
        List<Conflict> out = new ArrayList<Conflict>();
        if (views == null || views.size() < 2) {
            return out;
        }
        List<View> sorted = new ArrayList<View>(views);
        Collections.sort(sorted, new Comparator<View>() {
            @Override
            public int compare(View a, View b) {
                if (isNewer(a, b)) {
                    return -1;
                }
                if (isNewer(b, a)) {
                    return 1;
                }
                return 0;
            }
        });
        Set<String> seen = new LinkedHashSet<String>();
        int limit = cap <= 0 ? 50 : cap;
        for (int i = 0; i < sorted.size() && out.size() < limit; i++) {
            for (int j = i + 1; j < sorted.size() && out.size() < limit; j++) {
                View newer = sorted.get(i);
                View older = sorted.get(j);
                if (newer.superseded) {
                    continue;
                }
                if (!isNewer(newer, older) && !older.superseded) {
                    continue;
                }
                for (Conflict conflict : conflictsBetween(older, newer)) {
                    String key = conflict.topic + "|" + conflict.kind + "|"
                            + conflict.oldValue + "|" + conflict.newValue;
                    if (seen.add(key)) {
                        out.add(conflict);
                        if (out.size() >= limit) {
                            break;
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Result of dropping older conflicting passages at retrieval time. */
    public static final class FilterResult {
        public final List<RagPassage> kept;
        public final List<RagPassage> dropped;
        public final List<Conflict> conflicts;

        FilterResult(List<RagPassage> kept, List<RagPassage> dropped, List<Conflict> conflicts) {
            this.kept = kept;
            this.dropped = dropped;
            this.conflicts = conflicts;
        }
    }

    /**
     * Retrieval guard for legacy rows that were never marked superseded:
     * when two retrieved passages conflict on the same topic, the older one
     * is dropped so the prompt only carries the newest fact. Equal-age
     * conflicts keep both (the prompt rule then says the team confirms).
     */
    public static FilterResult filterPassages(List<RagPassage> passages) {
        List<RagPassage> kept = new ArrayList<RagPassage>();
        List<RagPassage> dropped = new ArrayList<RagPassage>();
        List<Conflict> conflicts = new ArrayList<Conflict>();
        if (passages == null || passages.isEmpty()) {
            return new FilterResult(kept, dropped, conflicts);
        }
        List<View> views = new ArrayList<View>();
        for (int i = 0; i < passages.size(); i++) {
            views.add(ofPassage(passages.get(i)));
        }
        boolean[] drop = new boolean[passages.size()];
        for (int i = 0; i < passages.size(); i++) {
            if (passages.get(i) != null && passages.get(i).isSuperseded()) {
                drop[i] = true;
            }
        }
        for (int i = 0; i < views.size(); i++) {
            for (int j = 0; j < views.size(); j++) {
                if (i == j || drop[j]) {
                    continue;
                }
                View newer = views.get(i);
                View older = views.get(j);
                if (newer.superseded || !isNewer(newer, older)) {
                    continue;
                }
                List<Conflict> found = conflictsBetween(older, newer);
                if (!found.isEmpty()) {
                    drop[j] = true;
                    conflicts.addAll(found);
                }
            }
        }
        for (int i = 0; i < passages.size(); i++) {
            if (drop[i]) {
                dropped.add(passages.get(i));
            } else {
                kept.add(passages.get(i));
            }
        }
        // Never answer from nothing because of the guard: if everything was
        // dropped, keep the single newest passage.
        if (kept.isEmpty() && !dropped.isEmpty()) {
            RagPassage best = dropped.get(0);
            for (int i = 1; i < dropped.size(); i++) {
                if (isNewer(ofPassage(dropped.get(i)), ofPassage(best))) {
                    best = dropped.get(i);
                }
            }
            kept.add(best);
            dropped.remove(best);
        }
        return new FilterResult(kept, dropped, conflicts);
    }

    // ------------------------------------------------------------------
    // Topic matching
    // ------------------------------------------------------------------

    private static final Set<String> GENERIC = new LinkedHashSet<String>();
    static {
        String[] words = {"the", "and", "for", "our", "info", "information", "note", "notes",
                "general", "company", "document", "file", "upload", "manual", "details",
                "detail", "about", "list", "menu", "txt", "pdf", "docx", "doc"};
        for (int i = 0; i < words.length; i++) {
            GENERIC.add(words[i]);
        }
    }

    static boolean sameTopic(View a, View b) {
        String at = normalizeTitle(a.title);
        String bt = normalizeTitle(b.title);
        if (!at.isEmpty() && at.equals(bt)) {
            return true;
        }
        String as = normalizeTitle(lastSection(a.sectionPath));
        String bs = normalizeTitle(lastSection(b.sectionPath));
        if (!as.isEmpty() && as.equals(bs) && !GENERIC.contains(as)) {
            return true;
        }
        Set<String> aTokens = topicTokens(a);
        Set<String> bTokens = topicTokens(b);
        if (aTokens.isEmpty() || bTokens.isEmpty()) {
            return false;
        }
        Set<String> shared = new LinkedHashSet<String>(aTokens);
        shared.retainAll(bTokens);
        if (shared.isEmpty()) {
            return false;
        }
        if (aTokens.containsAll(bTokens) || bTokens.containsAll(aTokens)) {
            return true;
        }
        Set<String> union = new LinkedHashSet<String>(aTokens);
        union.addAll(bTokens);
        return (double) shared.size() / (double) union.size() >= 0.3d;
    }

    /** Policy facts also match when a title names the policy noun itself. */
    private static boolean policyTopic(String kind, View a, View b) {
        if (kind == null || !kind.startsWith("POLICY_")) {
            return false;
        }
        String noun = kind.substring("POLICY_".length()).toLowerCase(Locale.ROOT);
        return titleContains(a, noun) || titleContains(b, noun)
                || titleContains(a, "policy") || titleContains(b, "policy");
    }

    private static boolean titleContains(View view, String word) {
        String title = (view.title == null ? "" : view.title) + " "
                + (view.sectionPath == null ? "" : view.sectionPath);
        return title.toLowerCase(Locale.ROOT).contains(word);
    }

    private static String topicOf(View older, View newer) {
        String title = newer.title == null || newer.title.trim().isEmpty()
                ? older.title : newer.title;
        if (title == null || title.trim().isEmpty()) {
            title = "Knowledge";
        }
        String section = lastSection(newer.sectionPath);
        if (section != null && !section.trim().isEmpty()
                && !title.toLowerCase(Locale.ROOT).contains(section.trim().toLowerCase(Locale.ROOT))) {
            return title.trim() + " > " + section.trim();
        }
        return title.trim();
    }

    private static String lastSection(String sectionPath) {
        if (sectionPath == null || sectionPath.trim().isEmpty()) {
            return "";
        }
        String[] parts = sectionPath.split(">");
        return parts[parts.length - 1].trim();
    }

    static String stripPartSuffix(String title) {
        if (title == null) {
            return null;
        }
        return title.trim().replaceFirst("\\s*\\(\\d+\\)\\s*$", "").trim();
    }

    private static String normalizeTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.toLowerCase(Locale.ROOT)
                .replaceAll("\\.(txt|pdf|docx?|md)$", "")
                .replaceAll("[^a-z0-9\\u4e00-\\u9fff]+", " ")
                .trim();
    }

    private static Set<String> topicTokens(View view) {
        Set<String> out = new LinkedHashSet<String>();
        String text = normalizeTitle(view.title) + " " + normalizeTitle(view.sectionPath);
        for (String token : text.split("\\s+")) {
            if (token.length() >= 3 && !GENERIC.contains(token)) {
                out.add(token);
            }
        }
        return out;
    }

    private static String join(Set<String> values) {
        List<String> sorted = new ArrayList<String>(values);
        Collections.sort(sorted);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(sorted.get(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // Fact extraction
    // ------------------------------------------------------------------

    private static final Pattern TIME_RANGE = Pattern.compile(
            "(?i)\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?\\s*(?:-|–|—|to|until|~)\\s*"
                    + "(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)\\b"
                    + "|\\b(\\d{1,2})[:.](\\d{2})\\s*(?:-|–|—|to|until|~)\\s*(\\d{1,2})[:.](\\d{2})\\b");
    private static final Pattern TIME_SINGLE = Pattern.compile(
            "(?i)\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)\\b|\\b([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b");
    private static final Pattern DATE_ISO = Pattern.compile("\\b(20\\d{2})-(\\d{1,2})-(\\d{1,2})\\b");
    private static final Pattern DATE_SLASH = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})/(20\\d{2})\\b");
    private static final Pattern DATE_MONTH = Pattern.compile(
            "(?i)\\b(\\d{1,2})\\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+(20\\d{2})\\b"
                    + "|\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(20\\d{2})\\b");
    private static final Pattern PRICE = Pattern.compile(
            "(?i)(?:rm|myr)\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)");
    private static final Pattern PERCENT = Pattern.compile("\\b(\\d+(?:\\.\\d+)?)\\s*%");
    private static final Pattern NUMBER_UNIT = Pattern.compile(
            "(?i)\\b(\\d+(?:\\.\\d+)?)\\s*(days?|weeks?|months?|years?|hours?|minutes?|mins?|sessions?|times?|pax|persons?|people)\\b"
                    + "|(\\d+)\\s*(天|周|个月|年|小时|分钟|次|人)");
    private static final Pattern OPEN_CLOSE_LINE = Pattern.compile(
            "(?i)open|close|hour|buka|tutup|营业|時間|时间|几点");

    /** Extracts normalized facts by kind. Package-visible for tests. */
    static Map<String, Set<String>> extractFacts(String content) {
        Map<String, Set<String>> facts = new LinkedHashMap<String, Set<String>>();
        if (content == null || content.trim().isEmpty()) {
            return facts;
        }
        String text = content;
        Matcher range = TIME_RANGE.matcher(text);
        while (range.find()) {
            String value;
            if (range.group(1) != null) {
                // Bare start inherits the end's am/pm, except "9-5pm" style
                // opening hours where the start is clearly the morning.
                String inherit = range.group(6);
                if (range.group(3) == null && "pm".equalsIgnoreCase(inherit)
                        && Integer.parseInt(range.group(1)) > Integer.parseInt(range.group(4))) {
                    inherit = "am";
                }
                value = clock(range.group(1), range.group(2), range.group(3), inherit)
                        + "-" + clock(range.group(4), range.group(5), range.group(6), null);
            } else {
                value = clock(range.group(7), range.group(8), null, null)
                        + "-" + clock(range.group(9), range.group(10), null, null);
            }
            add(facts, "TIME_RANGE", value);
        }
        for (String line : text.split("\\r?\\n")) {
            if (!OPEN_CLOSE_LINE.matcher(line).find()) {
                continue;
            }
            if (TIME_RANGE.matcher(line).find()) {
                continue;
            }
            Matcher single = TIME_SINGLE.matcher(line);
            while (single.find()) {
                if (single.group(1) != null) {
                    add(facts, "TIME", clock(single.group(1), single.group(2), single.group(3), null));
                } else {
                    add(facts, "TIME", clock(single.group(4), single.group(5), null, null));
                }
            }
        }
        Matcher iso = DATE_ISO.matcher(text);
        while (iso.find()) {
            add(facts, "DATE", iso.group(1) + "-" + pad(iso.group(2)) + "-" + pad(iso.group(3)));
        }
        Matcher slash = DATE_SLASH.matcher(text);
        while (slash.find()) {
            // Malaysian convention is day/month/year.
            add(facts, "DATE", slash.group(3) + "-" + pad(slash.group(2)) + "-" + pad(slash.group(1)));
        }
        Matcher month = DATE_MONTH.matcher(text);
        while (month.find()) {
            if (month.group(1) != null) {
                add(facts, "DATE", month.group(3) + "-" + pad(String.valueOf(monthNumber(month.group(2))))
                        + "-" + pad(month.group(1)));
            } else {
                add(facts, "DATE", month.group(6) + "-" + pad(String.valueOf(monthNumber(month.group(4))))
                        + "-" + pad(month.group(5)));
            }
        }
        Matcher price = PRICE.matcher(text);
        while (price.find()) {
            add(facts, "PRICE", "RM" + price.group(1).replace(",", ""));
        }
        Matcher percent = PERCENT.matcher(text);
        while (percent.find()) {
            add(facts, "PERCENT", trimNumber(percent.group(1)) + "%");
        }
        Matcher unit = NUMBER_UNIT.matcher(text);
        while (unit.find()) {
            if (unit.group(1) != null) {
                add(facts, "NUMBER_UNIT", trimNumber(unit.group(1)) + " " + singular(unit.group(2)));
            } else {
                add(facts, "NUMBER_UNIT", unit.group(3) + unit.group(4));
            }
        }
        policyFacts(text.toLowerCase(Locale.ROOT), facts);
        return facts;
    }

    private static void policyFacts(String lower, Map<String, Set<String>> facts) {
        policy(lower, facts, "REFUND", "refund",
                new String[]{"no refund", "non-refundable", "non refundable", "refund not allowed",
                        "refunds are not", "no refunds", "不可退款", "不退款"},
                new String[]{"refund allowed", "refunds allowed", "refund is available",
                        "refunds are available", "full refund", "可以退款", "可退款"});
        policy(lower, facts, "CANCELLATION", "cancel",
                new String[]{"no cancellation", "cancellation not allowed", "cannot cancel",
                        "can't cancel", "不可取消", "不能取消"},
                new String[]{"free cancellation", "cancellation allowed", "can cancel",
                        "免费取消", "可以取消"});
        policy(lower, facts, "DEPOSIT", "deposit",
                new String[]{"no deposit", "deposit not required", "without deposit", "无需订金", "不用订金"},
                new String[]{"deposit required", "deposit is required", "requires a deposit",
                        "需要订金", "需付订金"});
        policy(lower, facts, "WARRANTY", "warranty",
                new String[]{"no warranty", "without warranty", "无保修", "没有保修"},
                new String[]{"warranty included", "comes with warranty", "with warranty",
                        "包含保修", "有保修"});
        policy(lower, facts, "EXCHANGE", "exchange",
                new String[]{"no exchange", "exchange not allowed", "不可更换", "不能换"},
                new String[]{"exchange allowed", "free exchange", "可以更换", "可更换"});
    }

    private static void policy(String lower, Map<String, Set<String>> facts, String name, String noun,
                               String[] negative, String[] positive) {
        boolean neg = containsAny(lower, negative);
        // "No deposit required" contains the positive phrase too; remove
        // negative phrases before looking for a positive statement.
        String rest = lower;
        for (int i = 0; i < negative.length; i++) {
            rest = rest.replace(negative[i], " ");
        }
        boolean pos = containsAny(rest, positive);
        if (neg && !pos) {
            add(facts, "POLICY_" + name, noun + " not allowed/required");
        } else if (pos && !neg) {
            add(facts, "POLICY_" + name, noun + " allowed/required");
        }
    }

    private static boolean containsAny(String text, String[] needles) {
        for (int i = 0; i < needles.length; i++) {
            if (text.contains(needles[i])) {
                return true;
            }
        }
        return false;
    }

    private static void add(Map<String, Set<String>> facts, String kind, String value) {
        Set<String> set = facts.get(kind);
        if (set == null) {
            set = new LinkedHashSet<String>();
            facts.put(kind, set);
        }
        set.add(value);
    }

    /** Normalizes a clock reading to 24h HH:MM. {@code inherit} supplies am/pm for a bare start. */
    private static String clock(String hour, String minute, String ampm, String inherit) {
        int h = Integer.parseInt(hour);
        int m = minute == null ? 0 : Integer.parseInt(minute);
        String suffix = ampm == null ? inherit : ampm;
        if (suffix != null) {
            String s = suffix.toLowerCase(Locale.ROOT);
            if ("pm".equals(s) && h < 12) {
                h += 12;
            } else if ("am".equals(s) && h == 12) {
                h = 0;
            }
        }
        return pad(String.valueOf(h)) + ":" + pad(String.valueOf(m));
    }

    private static String pad(String value) {
        return value.length() == 1 ? "0" + value : value;
    }

    private static int monthNumber(String name) {
        String[] months = {"jan", "feb", "mar", "apr", "may", "jun",
                "jul", "aug", "sep", "oct", "nov", "dec"};
        String lower = name.toLowerCase(Locale.ROOT);
        for (int i = 0; i < months.length; i++) {
            if (months[i].equals(lower)) {
                return i + 1;
            }
        }
        return 1;
    }

    private static String trimNumber(String value) {
        if (value.endsWith(".0")) {
            return value.substring(0, value.length() - 2);
        }
        return value;
    }

    private static String singular(String unit) {
        String lower = unit.toLowerCase(Locale.ROOT);
        if ("mins".equals(lower) || "min".equals(lower)) {
            return "minute";
        }
        if (lower.endsWith("s") && !"pax".equals(lower)) {
            return lower.substring(0, lower.length() - 1);
        }
        return lower;
    }
}
