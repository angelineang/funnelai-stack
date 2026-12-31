package com.clinicbot.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Heading-aware, self-contained chunking for Train-the-bot knowledge.
 *
 * <p>Text is first cut into blocks at headings (Markdown {@code #}, ALL-CAPS
 * lines, {@code **bold**} lines), blank lines, FAQ questions and table/price
 * rows. Blocks are then packed into chunks of at most {@link #PART_CHARS}
 * characters. Every chunk starts with the document title and heading path
 * ({@code Price List > Facial > Trial}) so a retrieved chunk still names its
 * subject, a price row is never split away from its treatment name, and the
 * next chunk repeats the previous chunk's last sentence (one-sentence
 * overlap) so a boundary sentence survives in both. Oversize blocks split at
 * line, then sentence, then character boundaries.
 *
 * <p>Chunks stored before this class existed are untouched; retrieval over
 * old and new chunks is unchanged.
 */
public final class HeadingChunker {

    static final int PART_CHARS = 1800;
    /**
     * Safety cap only: 1000 parts is roughly 1.8M characters of extracted
     * text, far above a normal PDF (a 271KB PDF extracts well under this).
     * The old cap of 40 (~72k chars) rejected ordinary documents as
     * "too long". Tenant knowledge quota still applies separately.
     */
    static final int MAX_PARTS = 1000;
    /** Fallback overlap when no sentence boundary exists near the cut. */
    static final int OVERLAP_CHARS = 200;
    private static final int MAX_OVERLAP_SENTENCE = 280;
    /** Flush on a section change only once the open chunk is at least this full. */
    private static final int SECTION_FLUSH_CHARS = 400;

    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^#{1,6}\\s+\\S.*$");
    private static final Pattern BOLD_HEADING = Pattern.compile("^\\*\\*[^*]{2,80}\\*\\*:?$");
    private static final Pattern FAQ_QUESTION = Pattern.compile("(?i)^Q\\d{0,3}\\s*[:.)]\\s*\\S.*$");
    private static final Pattern FAQ_ANSWER = Pattern.compile("(?i)^A\\d{0,3}\\s*[:.)]\\s*.*$");
    private static final Pattern PRICE_ROW = Pattern.compile(".*(?i)(RM|MYR|SGD|USD|\\$)\\s?\\d.*");

    private HeadingChunker() {
    }

    /** One stored chunk: self-contained text plus where it sat in the document. */
    public static final class Part {
        private final String text;
        private final String sectionPath;

        Part(String text, String sectionPath) {
            this.text = text;
            this.sectionPath = sectionPath;
        }

        public String getText() { return text; }
        public String getSectionPath() { return sectionPath; }
    }

    private static final class Block {
        final String text;
        final String sectionPath;
        final boolean table;
        final boolean faq;

        Block(String text, String sectionPath, boolean table, boolean faq) {
            this.text = text;
            this.sectionPath = sectionPath;
            this.table = table;
            this.faq = faq;
        }
    }

    /**
     * Splits {@code content} into self-contained chunks. {@code documentTitle}
     * may be null (plain split), in which case only the heading path prefixes.
     */
    public static List<Part> chunk(String documentTitle, String content) {
        String text = content == null ? "" : content.replace('\u0000', ' ')
                .replace("\r\n", "\n").replace('\r', '\n').trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(
                    "No text could be read. Type the update, or upload a file that contains text.");
        }
        String title = documentTitle == null ? "" : documentTitle.trim();
        List<Block> blocks = blocks(text);
        List<Part> parts = new ArrayList<Part>();
        StringBuilder current = new StringBuilder();
        String currentSection = "";
        String overlap = "";
        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            int budget = budget(title, block.sectionPath);
            if (block.text.length() > budget) {
                // Oversize block: close the open chunk, then split the block itself.
                overlap = flush(parts, title, current, currentSection);
                current.setLength(0);
                // Reserve room for the one-sentence overlap prepended below.
                int pieceBudget = block.faq || block.table || overlap.isEmpty() ? budget
                        : Math.max(400, budget - MAX_OVERLAP_SENTENCE);
                List<String> pieces = splitOversize(block, pieceBudget);
                for (int p = 0; p < pieces.size(); p++) {
                    boolean last = p == pieces.size() - 1;
                    if (last && pieces.get(p).length() < budget / 2 && i + 1 < blocks.size()) {
                        // Keep a short tail open so following blocks can join it.
                        current.append(withOverlap(overlap, pieces.get(p), block));
                        currentSection = block.sectionPath;
                        overlap = "";
                    } else {
                        addPart(parts, title, block.sectionPath,
                                withOverlap(overlap, pieces.get(p), block));
                        overlap = lastSentence(pieces.get(p));
                    }
                }
                continue;
            }
            boolean sectionChange = current.length() > 0
                    && !sameSection(currentSection, block.sectionPath)
                    && current.length() >= SECTION_FLUSH_CHARS;
            int room = budget(title, current.length() == 0 ? block.sectionPath : currentSection);
            int needed = (current.length() == 0 ? overlap.length() + 1 : current.length() + 2)
                    + block.text.length();
            if (current.length() > 0 && (sectionChange || needed > room)) {
                overlap = flush(parts, title, current, currentSection);
                current.setLength(0);
            }
            if (current.length() == 0) {
                currentSection = block.sectionPath;
                String seed = withOverlap(overlap, block.text, block);
                current.append(seed);
                overlap = "";
            } else {
                current.append("\n\n").append(block.text);
            }
        }
        flush(parts, title, current, currentSection);
        if (parts.isEmpty()) {
            throw new IllegalArgumentException(
                    "No text could be read. Type the update, or upload a file that contains text.");
        }
        if (parts.size() > MAX_PARTS) {
            throw new IllegalArgumentException(
                    "That document is too large to store (over " + MAX_PARTS + " sections). Split it into smaller files and upload those.");
        }
        return parts;
    }

    private static int budget(String title, String sectionPath) {
        int prefix = prefix(title, sectionPath).length();
        return Math.max(400, PART_CHARS - prefix);
    }

    private static String prefix(String title, String sectionPath) {
        StringBuilder out = new StringBuilder();
        if (title != null && !title.isEmpty()) {
            out.append(title);
        }
        if (sectionPath != null && !sectionPath.trim().isEmpty()) {
            if (out.length() > 0) {
                out.append(" > ");
            }
            out.append(sectionPath.trim());
        }
        return out.length() == 0 ? "" : out.toString() + "\n";
    }

    /** Returns the overlap sentence for the next chunk. */
    private static String flush(List<Part> parts, String title, StringBuilder current, String section) {
        if (current.length() == 0) {
            return "";
        }
        String body = current.toString().trim();
        addPart(parts, title, section, body);
        return lastSentence(body);
    }

    private static void addPart(List<Part> parts, String title, String section, String body) {
        if (parts.size() >= MAX_PARTS) {
            throw new IllegalArgumentException(
                    "That document is too large to store (over " + MAX_PARTS + " sections). Split it into smaller files and upload those.");
        }
        String head = prefix(title, section);
        String text = head.isEmpty() || body.startsWith(head.trim()) ? body : head + body;
        parts.add(new Part(text, section == null || section.trim().isEmpty() ? null : section.trim()));
    }

    private static boolean sameSection(String a, String b) {
        String left = a == null ? "" : a.trim();
        String right = b == null ? "" : b.trim();
        return left.equals(right);
    }

    /** Prepends the overlap sentence unless the block should stand alone (FAQ/table/heading). */
    private static String withOverlap(String overlap, String body, Block block) {
        if (overlap == null || overlap.isEmpty() || block.faq || block.table) {
            return body;
        }
        if (body.startsWith(overlap) || body.contains(overlap)) {
            return body;
        }
        if (overlap.length() + 1 + body.length() > PART_CHARS) {
            return body;
        }
        return overlap + "\n" + body;
    }

    /** Last complete sentence of a chunk body, or "" when there is none worth repeating. */
    static String lastSentence(String body) {
        if (body == null) {
            return "";
        }
        String text = body.trim();
        // Ignore a trailing heading-only or price-row line: repeating it adds noise.
        int lastBreak = text.lastIndexOf('\n');
        String lastLine = lastBreak < 0 ? text : text.substring(lastBreak + 1).trim();
        if (isHeading(lastLine) >= 0 || isTableRow(lastLine)) {
            return "";
        }
        int end = -1;
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '\u3002' || c == '\uff01' || c == '\uff1f') {
                end = i;
                break;
            }
        }
        if (end < 0) {
            return "";
        }
        int start = 0;
        for (int i = end - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '\u3002' || c == '\uff01' || c == '\uff1f' || c == '\n') {
                start = i + 1;
                break;
            }
        }
        String sentence = text.substring(start, end + 1).trim();
        if (sentence.length() < 12 || sentence.length() > MAX_OVERLAP_SENTENCE) {
            return "";
        }
        return sentence;
    }

    /** Splits one oversize block at line boundaries first; table rows stay whole. */
    private static List<String> splitOversize(Block block, int budget) {
        List<String> pieces = new ArrayList<String>();
        String[] lines = block.text.split("\n", -1);
        String header = block.table && lines.length > 1 ? lines[0].trim() : "";
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.length() > budget) {
                if (current.length() > 0) {
                    pieces.add(current.toString().trim());
                    current.setLength(0);
                }
                pieces.addAll(splitLongLine(line.trim(), budget));
                continue;
            }
            int needed = current.length() == 0 ? line.length() : current.length() + 1 + line.length();
            if (current.length() > 0 && needed > budget) {
                pieces.add(current.toString().trim());
                current.setLength(0);
                // Repeat the table header so rows keep their column meaning.
                if (!header.isEmpty() && !line.trim().equals(header)
                        && header.length() + 1 + line.length() <= budget) {
                    current.append(header).append('\n');
                }
            }
            if (current.length() > 0) {
                current.append('\n');
            }
            current.append(line);
        }
        if (current.length() > 0 && !current.toString().trim().isEmpty()) {
            pieces.add(current.toString().trim());
        }
        return pieces;
    }

    /** One very long line: cut at the cap, restart at the last sentence start before it. */
    private static List<String> splitLongLine(String line, int budget) {
        List<String> pieces = new ArrayList<String>();
        int start = 0;
        while (start < line.length()) {
            int end = Math.min(start + budget, line.length());
            if (end >= line.length()) {
                String tail = line.substring(start).trim();
                if (!tail.isEmpty()) {
                    pieces.add(tail);
                }
                break;
            }
            String piece = line.substring(start, end).trim();
            if (!piece.isEmpty()) {
                pieces.add(piece);
            }
            int sentenceStart = lastSentenceStart(line, start, end);
            int next = sentenceStart > start ? sentenceStart : end - OVERLAP_CHARS;
            start = next > start ? next : end;
        }
        return pieces;
    }

    /** Start index of the last sentence that begins before {@code end}, or -1. */
    private static int lastSentenceStart(String text, int from, int end) {
        int best = -1;
        for (int i = from; i < end - 1; i++) {
            char c = text.charAt(i);
            if ((c == '.' || c == '!' || c == '?' || c == '\u3002' || c == '\uff01' || c == '\uff1f')
                    && i + 1 < text.length() && Character.isWhitespace(text.charAt(i + 1))) {
                int candidate = i + 1;
                while (candidate < text.length() && Character.isWhitespace(text.charAt(candidate))) {
                    candidate++;
                }
                // Only overlap a sentence that is still mostly ahead of the cut.
                if (candidate < end && end - candidate <= MAX_OVERLAP_SENTENCE + OVERLAP_CHARS) {
                    best = candidate;
                }
            }
        }
        return best;
    }

    /** Cuts raw text into heading/paragraph/FAQ/table blocks with section paths. */
    private static List<Block> blocks(String text) {
        List<Block> out = new ArrayList<Block>();
        List<String> path = new ArrayList<String>();
        String[] lines = text.split("\n", -1);
        StringBuilder current = new StringBuilder();
        boolean currentTable = false;
        boolean currentFaq = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                flushBlock(out, current, path, currentTable, currentFaq);
                currentTable = false;
                currentFaq = false;
                continue;
            }
            int headingLevel = isHeading(line);
            if (headingLevel >= 0) {
                flushBlock(out, current, path, currentTable, currentFaq);
                currentTable = false;
                currentFaq = false;
                while (path.size() >= headingLevel) {
                    path.remove(path.size() - 1);
                }
                while (path.size() < headingLevel - 1) {
                    path.add("");
                }
                path.add(headingText(line));
                current.append(headingText(line));
                continue;
            }
            boolean question = FAQ_QUESTION.matcher(line).matches();
            boolean answer = FAQ_ANSWER.matcher(line).matches();
            boolean row = isTableRow(line);
            if (question && current.length() > 0 && !isOnlyHeading(current.toString(), path)) {
                flushBlock(out, current, path, currentTable, currentFaq);
                currentTable = false;
                currentFaq = false;
            }
            if (row && current.length() > 0 && !currentTable
                    && !isOnlyHeading(current.toString(), path)) {
                flushBlock(out, current, path, currentTable, currentFaq);
                currentFaq = false;
            }
            if (!row && currentTable) {
                flushBlock(out, current, path, true, false);
                currentTable = false;
            }
            if (current.length() > 0) {
                current.append('\n');
            }
            current.append(line);
            if (row) {
                currentTable = true;
            }
            if (question || answer) {
                currentFaq = true;
            }
        }
        flushBlock(out, current, path, currentTable, currentFaq);
        return out;
    }

    private static boolean isOnlyHeading(String current, List<String> path) {
        String trimmed = current.trim();
        return !path.isEmpty() && trimmed.equals(path.get(path.size() - 1));
    }

    private static void flushBlock(List<Block> out, StringBuilder current, List<String> path,
                                   boolean table, boolean faq) {
        String body = current.toString().trim();
        current.setLength(0);
        if (body.isEmpty()) {
            return;
        }
        StringBuilder section = new StringBuilder();
        for (int i = 0; i < path.size(); i++) {
            String step = path.get(i) == null ? "" : path.get(i).trim();
            if (step.isEmpty()) {
                continue;
            }
            if (section.length() > 0) {
                section.append(" > ");
            }
            section.append(step);
        }
        String sectionPath = section.length() == 0 ? null : section.toString();
        if (sectionPath != null && sectionPath.length() > 512) {
            sectionPath = sectionPath.substring(0, 512);
        }
        out.add(new Block(body, sectionPath, table, faq));
    }

    /** Heading level (1-based), or -1 when the line is not a heading. */
    static int isHeading(String line) {
        if (line == null) {
            return -1;
        }
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.length() > 120) {
            return -1;
        }
        if (MARKDOWN_HEADING.matcher(trimmed).matches()) {
            int level = 0;
            while (level < trimmed.length() && trimmed.charAt(level) == '#') {
                level++;
            }
            return Math.min(level, 6);
        }
        if (BOLD_HEADING.matcher(trimmed).matches()) {
            return 2;
        }
        // ALL-CAPS section lines such as "FACIAL TREATMENTS" (no price, no sentence end).
        if (trimmed.length() >= 3 && trimmed.length() <= 80
                && !PRICE_ROW.matcher(trimmed).matches()
                && trimmed.equals(trimmed.toUpperCase())
                && !trimmed.endsWith(".") && !trimmed.endsWith("\u3002")) {
            int letters = 0;
            for (int i = 0; i < trimmed.length(); i++) {
                if (Character.isLetter(trimmed.charAt(i))) {
                    letters++;
                }
            }
            if (letters >= 3) {
                return 1;
            }
        }
        return -1;
    }

    private static String headingText(String line) {
        String trimmed = line.trim();
        if (MARKDOWN_HEADING.matcher(trimmed).matches()) {
            return trimmed.replaceFirst("^#{1,6}\\s+", "").trim();
        }
        if (BOLD_HEADING.matcher(trimmed).matches()) {
            return trimmed.replace("**", "").replaceAll(":$", "").trim();
        }
        return trimmed;
    }

    static boolean isTableRow(String line) {
        if (line == null) {
            return false;
        }
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        if (trimmed.indexOf('|') >= 0 || trimmed.indexOf('\t') >= 0) {
            return true;
        }
        // "Hydra Facial - RM199" style price rows: short, names an item, carries a price.
        return trimmed.length() <= 160 && PRICE_ROW.matcher(trimmed).matches()
                && (trimmed.indexOf('-') >= 0 || trimmed.indexOf(':') >= 0
                || trimmed.indexOf('\u2013') >= 0 || trimmed.indexOf('\u2014') >= 0);
    }
}
