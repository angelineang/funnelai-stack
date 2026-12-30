package com.clinicbot.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shortens a retrieved chunk to the lines that answer the question.
 * Prices, item names, conditions, dates, and the lines beside them stay.
 * If that shorter text would drop the answer, the original chunk is kept.
 */
public final class RagChunkTrimmer {

    private static final Pattern PRICE = Pattern.compile(
            "(?i)(?:rm|myr)\\s*\\d|\\d+(?:\\.\\d+)?\\s*(?:rm|myr|ringgit)");
    private static final Pattern DATE = Pattern.compile(
            "(?i)\\b\\d{1,2}[:.]\\d{2}\\b|\\b\\d{1,2}\\s*(?:am|pm)\\b|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\b|\\b\\d{1,2}[/-]\\d{1,2}(?:[/-]\\d{2,4})?\\b|\\b20\\d{2}\\b");
    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?。！？])\\s+");

    private static final String[] STOP = {
            "how", "much", "price", "prices", "harga", "berapa", "cost", "the", "for", "and",
            "you", "your", "what", "when", "where", "who", "why", "is", "are", "do", "does",
            "a", "an", "of", "to", "me", "please", "this", "that", "with", "from", "can",
            "have", "has", "was", "were", "will", "about", "any", "there"
    };

    private RagChunkTrimmer() {
    }

    public static List<RagPassage> trimAll(String question, List<RagPassage> passages, int maxChars) {
        List<RagPassage> out = trimAll(question, passages);
        if (maxChars > 0) {
            for (RagPassage passage : out) {
                String content = passage.getContent();
                if (content != null && content.length() > maxChars) {
                    passage.setContent(capKeepingPriceLines(content, maxChars));
                }
            }
        }
        return out;
    }

    /** Cap length, preferring to keep price/date lines when truncating. */
    static String capKeepingPriceLines(String content, int maxChars) {
        if (content == null || content.length() <= maxChars) {
            return content;
        }
        String[] lines = content.split("\n");
        StringBuilder kept = new StringBuilder();
        for (String line : lines) {
            if (PRICE.matcher(line).find() || DATE.matcher(line).find()) {
                if (kept.length() + line.length() + 1 <= maxChars) {
                    kept.append(line).append('\n');
                }
            }
        }
        String head = content.substring(0, Math.max(0, maxChars - kept.length()));
        String out = (head + "\n" + kept.toString()).trim();
        return out.length() > maxChars ? out.substring(0, maxChars) : out;
    }

    public static List<RagPassage> trimAll(String question, List<RagPassage> passages) {
        List<RagPassage> out = new ArrayList<RagPassage>();
        if (passages == null) {
            return out;
        }
        for (int i = 0; i < passages.size(); i++) {
            RagPassage passage = passages.get(i);
            if (passage == null) {
                continue;
            }
            RagPassage copy = copy(passage);
            copy.setContent(trim(question, passage.getContent()));
            out.add(copy);
        }
        return out;
    }

    public static String trim(String question, String chunk) {
        if (chunk == null) {
            return "";
        }
        String original = chunk.trim();
        if (original.isEmpty()) {
            return original;
        }
        List<String> lines = units(original);
        if (lines.size() < 2) {
            return original;
        }
        List<String> tokens = tokens(question);
        boolean[] keep = new boolean[lines.size()];
        int hits = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (answers(lines.get(i), tokens)) {
                hits++;
                mark(keep, i - 2, i + 2);
            }
        }
        if (hits == 0) {
            return original;
        }
        keepDependents(lines, keep, question);
        String trimmed = join(lines, keep);
        if (trimmed.isEmpty() || trimmed.length() >= original.length()) {
            return original;
        }
        if (!keepsMeaning(question, original, trimmed, tokens)) {
            return original;
        }
        return trimmed;
    }

    private static boolean keepsMeaning(String question, String original, String trimmed, List<String> tokens) {
        String kept = trimmed.toLowerCase(Locale.ROOT);
        String full = original.toLowerCase(Locale.ROOT);
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (full.contains(token) && !kept.contains(token)) {
                return false;
            }
        }
        if (priceAsk(question) && PRICE.matcher(original).find() && !PRICE.matcher(trimmed).find()) {
            return false;
        }
        if (priceAsk(question)) {
            Matcher prices = PRICE.matcher(original);
            while (prices.find()) {
                if (!trimmed.contains(prices.group())) {
                    String itemLine = lineWith(original, prices.start());
                    if (answers(itemLine, tokens) && !trimmed.contains(itemLine.trim())) {
                        return false;
                    }
                }
            }
        }
        if (asksWhen(question) && DATE.matcher(original).find() && !DATE.matcher(trimmed).find()) {
            return false;
        }
        return true;
    }

    private static void keepDependents(List<String> lines, boolean[] keep, String question) {
        for (int i = 0; i < lines.size(); i++) {
            if (!keep[i]) {
                continue;
            }
            if (i > 0 && heading(lines.get(i - 1))) {
                keep[i - 1] = true;
            }
            if (priceAsk(question) && !PRICE.matcher(lines.get(i)).find()) {
                if (i + 1 < lines.size() && PRICE.matcher(lines.get(i + 1)).find()) {
                    keep[i + 1] = true;
                }
                if (i > 0 && PRICE.matcher(lines.get(i - 1)).find()) {
                    keep[i - 1] = true;
                }
            }
            if (condition(lines.get(i))) {
                mark(keep, i - 1, i + 1);
            }
        }
    }

    private static boolean answers(String line, List<String> tokens) {
        if (line == null || tokens.isEmpty()) {
            return false;
        }
        String text = line.toLowerCase(Locale.ROOT);
        for (int i = 0; i < tokens.size(); i++) {
            if (text.contains(tokens.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> units(String chunk) {
        String[] raw = chunk.split("\\r?\\n");
        List<String> lines = new ArrayList<String>();
        for (int i = 0; i < raw.length; i++) {
            String line = raw[i].trim();
            if (!line.isEmpty()) {
                lines.add(line);
            }
        }
        if (lines.size() >= 2) {
            return lines;
        }
        String[] sentences = SENTENCE.split(chunk.trim());
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < sentences.length; i++) {
            String sentence = sentences[i].trim();
            if (!sentence.isEmpty()) {
                out.add(sentence);
            }
        }
        return out.isEmpty() ? lines : out;
    }

    private static List<String> tokens(String question) {
        List<String> tokens = new ArrayList<String>();
        if (question == null) {
            return tokens;
        }
        String[] parts = question.toLowerCase(Locale.ROOT).split("[^a-z0-9\\u4e00-\\u9fff]+");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.length() < 3 || stop(part) || tokens.contains(part)) {
                continue;
            }
            tokens.add(part);
        }
        return tokens;
    }

    private static boolean stop(String part) {
        for (int i = 0; i < STOP.length; i++) {
            if (STOP[i].equals(part)) {
                return true;
            }
        }
        return false;
    }

    private static boolean priceAsk(String question) {
        if (question == null) {
            return false;
        }
        String text = question.toLowerCase(Locale.ROOT);
        return text.contains("price") || text.contains("harga") || text.contains("berapa")
                || text.contains("how much") || text.contains("cost") || text.contains("rm")
                || text.contains("多少钱") || text.contains("几多钱");
    }

    private static boolean asksWhen(String question) {
        if (question == null) {
            return false;
        }
        String text = question.toLowerCase(Locale.ROOT);
        return text.contains("when") || text.contains("what time") || text.contains("hour")
                || text.contains("open") || text.contains("close") || text.contains("date")
                || text.contains("bila") || text.contains("几点") || text.contains("几时");
    }

    private static boolean heading(String line) {
        String text = line == null ? "" : line.trim();
        return text.length() > 0 && text.length() <= 48 && !text.endsWith(".") && !PRICE.matcher(text).find();
    }

    private static boolean condition(String line) {
        String text = line == null ? "" : line.toLowerCase(Locale.ROOT);
        return text.contains("if ") || text.contains("unless") || text.contains("only ")
                || text.contains("valid") || text.contains("until") || text.contains("after ")
                || text.contains("before ") || text.contains("must ") || text.contains("need ");
    }

    private static void mark(boolean[] keep, int from, int to) {
        int start = Math.max(0, from);
        int end = Math.min(keep.length - 1, to);
        for (int i = start; i <= end; i++) {
            keep[i] = true;
        }
    }

    private static String join(List<String> lines, boolean[] keep) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (!keep[i]) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(lines.get(i));
        }
        return out.toString();
    }

    private static String lineWith(String original, int index) {
        int start = original.lastIndexOf('\n', Math.max(0, index - 1)) + 1;
        int end = original.indexOf('\n', index);
        if (end < 0) {
            end = original.length();
        }
        return original.substring(start, end);
    }

    private static RagPassage copy(RagPassage passage) {
        RagPassage copy = new RagPassage();
        copy.setContent(passage.getContent());
        copy.setTitle(passage.getTitle());
        copy.setSource(passage.getSource());
        copy.setDocumentKey(passage.getDocumentKey());
        copy.setUploadedAt(passage.getUploadedAt());
        copy.setCosine(passage.getCosine());
        copy.setLexical(passage.getLexical());
        copy.setKeyword(passage.isKeyword());
        copy.setNeighbor(passage.isNeighbor());
        copy.setVersion(passage.getVersion());
        copy.setEffectiveAt(passage.getEffectiveAt());
        copy.setSectionPath(passage.getSectionPath());
        copy.setSuperseded(passage.isSuperseded());
        copy.setChunkId(passage.getChunkId());
        copy.setScore(passage.getScore());
        copy.setRerankScore(passage.getRerankScore());
        copy.setMemoryId(passage.getMemoryId());
        copy.setMemoryCategory(passage.getMemoryCategory());
        copy.setMemoryVersion(passage.getMemoryVersion());
        copy.setCuratedMemory(passage.isCuratedMemory());
        return copy;
    }
}
