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
    private final List<String> enabledModels;

    public RoutingFact(String question, List<String> enabledModels) {
        this.question = question == null ? "" : question;
        this.questionLower = this.question.trim().toLowerCase();
        String[] words = this.questionLower.trim().isEmpty() ? new String[0] : this.questionLower.trim().split("\\s+");
        this.wordCount = words.length;
        this.enabledModels = enabledModels == null ? java.util.Collections.<String>emptyList() : enabledModels;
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

    public boolean startsWith(String prefix) {
        return questionLower.startsWith(prefix);
    }

    public boolean contains(String fragment) {
        return questionLower.contains(fragment);
    }

    public boolean wordsExceed(int limit) {
        return wordCount > limit;
    }
}
