package com.clinicbot.service;

import java.util.List;

/**
 * Immutable snapshot of everything the routing engine needs to know about one message.
 * Rules read from this object; they never change it.
 */
public final class RoutingFact {

    private final String question;
    private final String questionLower;
    private final int wordCount;
    private final boolean chineseCharactersPresent;
    private final List<String> enabledModels;
    private final String industry;

    public RoutingFact(String question, List<String> enabledModels) {
        this(question, enabledModels, null);
    }

    public RoutingFact(String question, List<String> enabledModels, String industry) {
        this.question = question == null ? "" : question;
        this.questionLower = this.question.trim().toLowerCase();
        String[] words = this.questionLower.trim().isEmpty() ? new String[0] : this.questionLower.trim().split("\\s+");
        this.wordCount = words.length;
        this.chineseCharactersPresent = detectChinese(this.question);
        this.enabledModels = enabledModels == null ? java.util.Collections.<String>emptyList() : enabledModels;
        this.industry = industry == null ? "" : industry.trim().toLowerCase();
    }

    public String getQuestion() {
        return question;
    }

    public String getQuestionLower() {
        return questionLower;
    }

    public int getWordCount() {
        return wordCount;
    }

    /** The providers the company has saved a key for. Empty means the platform route. */
    public List<String> getEnabledModels() {
        return enabledModels;
    }

    /** Industry template id of the company (e.g. "healthcare", "fnb"). Empty string if unknown. */
    public String getIndustry() {
        return industry;
    }

    public boolean startsWith(String prefix) {
        return questionLower.startsWith(prefix);
    }

    public boolean contains(String fragment) {
        return questionLower.contains(fragment);
    }

    public boolean wordsExceed(int limit) {
        return wordCount > limit;
    }

    /**
     * True when the message contains at least one CJK (Chinese/Japanese/Korean) character.
     * Covers the main Unified Ideographs block plus Extension A, which covers all
     * standard Simplified and Traditional Chinese characters.
     */
    public boolean hasChinese() {
        return chineseCharactersPresent;
    }

    private static boolean detectChinese(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // CJK Unified Ideographs (most common)
            if (c >= '\u4E00' && c <= '\u9FFF') return true;
            // CJK Extension A
            if (c >= '\u3400' && c <= '\u4DBF') return true;
            // CJK Compatibility Ideographs
            if (c >= '\uF900' && c <= '\uFAFF') return true;
        }
        return false;
    }
}
