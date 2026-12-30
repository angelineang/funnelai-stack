package com.clinicbot.service;

import com.clinicbot.util.VectorUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Detects pure greetings by embedding the customer message and comparing cosine
 * similarity to greeting prototypes (and treatment/booking counter-examples).
 * No chat LLM for classify or reply. Exact/common pure greetings take a
 * zero-embedding fast path; other short greetings use cosine matching.
 * A greeting carrying a real question always falls through to the normal
 * answer path.
 */
@Service
public class SemanticGreetingService {

    private static final Logger log = LoggerFactory.getLogger(SemanticGreetingService.class);

    private static final int MAX_GREETING_CHARS = 48;
    /** Minimum cosine to the best greeting prototype. */
    static final double MIN_GREETING_SCORE = 0.78d;
    /** Greeting must beat the best counter-example by at least this margin. */
    static final double MIN_MARGIN = 0.03d;

    /**
     * Seed phrases for the greeting region of embedding space only.
     * Runtime matching is cosine, not string equality on the customer message.
     */
    private static final String[] GREETING_PROTOTYPES = {
            "hi",
            "hello",
            "hey",
            "good morning",
            "good afternoon",
            "good evening",
            "halo",
            "hai",
            "你好",
            "您好",
            "哈咯",
            "哈喽",
            "嗨",
            "selamat pagi",
            "selamat petang",
            "selamat malam"
    };

    /** Counter-examples so "Halo laser" / booking asks stay off the greeting path. */
    private static final String[] OTHER_PROTOTYPES = {
            "what is halo laser",
            "halo treatment price",
            "halo laser downtime",
            "how much is rejuran",
            "I want to book an appointment",
            "interested in botox",
            "what treatments do you have"
    };

    private final OpenAiClientService openAiClientService;
    private final Object lock = new Object();
    private volatile float[][] greetingVectors;
    private volatile float[][] otherVectors;

    public SemanticGreetingService(OpenAiClientService openAiClientService) {
        this.openAiClientService = openAiClientService;
    }

    /** True when the message should get a warm hello, not knowledge retrieval. */
    public boolean isGreeting(String text) {
        if (text == null) {
            return false;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_GREETING_CHARS
                || hasSubstantiveContent(trimmed)) {
            return false;
        }
        if (isExactPureGreeting(trimmed)) {
            return true;
        }
        try {
            ensurePrototypes();
            float[] vector = openAiClientService.embed(trimmed);
            if (vector == null || vector.length == 0) {
                return shortHeuristic(trimmed);
            }
            double bestGreeting = bestCosine(vector, greetingVectors);
            double bestOther = bestCosine(vector, otherVectors);
            if (bestGreeting < MIN_GREETING_SCORE) {
                return false;
            }
            return bestGreeting >= bestOther + MIN_MARGIN;
        } catch (RuntimeException e) {
            log.warn("Cosine greeting detect failed, using short heuristic: {}", e.getMessage());
            return shortHeuristic(trimmed);
        }
    }

    /**
     * True when a greeting also asks something ("hi, how much is facial?",
     * "hello I want to book", "你好，多少钱"). Those messages must reach the
     * normal deterministic/RAG path instead of receiving only a hello.
     */
    static boolean hasSubstantiveContent(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase(java.util.Locale.ROOT).trim();
        if (t.contains("?") || t.contains("？")) {
            return true;
        }
        String intent = ReplyIntent.classify(text);
        if (!ReplyIntent.GENERAL.equals(intent) && !ReplyIntent.GREETING.equals(intent)) {
            return true;
        }
        String rest = t.replaceAll("[\\p{Punct}，。！？、；：‘’“”]+", " ")
                .replaceAll("\\s+", " ").trim();
        String[] greetings = {
                "good morning", "good afternoon", "good evening", "selamat pagi",
                "selamat petang", "selamat malam", "selamat tengah hari",
                "hi", "hello", "hey", "halo", "hai", "gm",
                "你好", "您好", "哈咯", "哈喽", "嗨", "早上好", "下午好", "晚上好", "早安", "晚安"
        };
        for (String greeting : greetings) {
            if (rest.equals(greeting)) {
                return false;
            }
            if (rest.startsWith(greeting + " ")) {
                rest = rest.substring(greeting.length()).trim();
                break;
            }
            if (rest.startsWith(greeting) && containsCjk(greeting)) {
                rest = rest.substring(greeting.length()).trim();
                break;
            }
        }
        if (rest.isEmpty()) {
            return false;
        }
        String[] fillers = {
                "there", "doctor", "dr", "team", "admin", "miss", "sir", "madam",
                "kak", "abang", "encik", "puan", "老板", "医生", "客服", "小姐", "先生"
        };
        for (String token : rest.split(" ")) {
            boolean filler = false;
            for (String f : fillers) {
                if (f.equals(token)) {
                    filler = true;
                    break;
                }
            }
            // A single remaining name-like token can be a vocative ("hi Angeline").
            // Two or more content tokens, digits, or CJK content are a real ask.
            if (!filler && (containsCjk(token) || token.matches(".*\\d.*"))) {
                return true;
            }
        }
        String[] tokens = rest.split(" ");
        int content = 0;
        for (String token : tokens) {
            boolean filler = false;
            for (String f : fillers) {
                if (f.equals(token)) {
                    filler = true;
                    break;
                }
            }
            if (!filler && !token.isEmpty()) {
                content++;
            }
        }
        return content > 1;
    }

    static boolean isExactPureGreeting(String text) {
        if (text == null || hasSubstantiveContent(text)) {
            return false;
        }
        String t = text.toLowerCase(java.util.Locale.ROOT).trim()
                .replaceAll("[\\p{Punct}，。！？、；：‘’“”]+$", "").trim()
                .replaceAll("\\s+", " ");
        for (String prototype : GREETING_PROTOTYPES) {
            if (t.equals(prototype)) {
                return true;
            }
        }
        return "good night".equals(t) || "selamat tengah hari".equals(t)
                || "早上好".equals(t) || "下午好".equals(t) || "晚上好".equals(t)
                || "早安".equals(t) || "晚安".equals(t);
    }

    private static boolean containsCjk(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') {
                return true;
            }
        }
        return false;
    }

    private void ensurePrototypes() {
        if (greetingVectors != null && otherVectors != null) {
            return;
        }
        synchronized (lock) {
            if (greetingVectors != null && otherVectors != null) {
                return;
            }
            greetingVectors = embedAll(GREETING_PROTOTYPES);
            otherVectors = embedAll(OTHER_PROTOTYPES);
        }
    }

    private float[][] embedAll(String[] phrases) {
        float[][] out = new float[phrases.length][];
        for (int i = 0; i < phrases.length; i++) {
            out[i] = openAiClientService.embed(phrases[i]);
        }
        return out;
    }

    static double bestCosine(float[] vector, float[][] prototypes) {
        double best = -1.0d;
        if (prototypes == null) {
            return best;
        }
        for (int i = 0; i < prototypes.length; i++) {
            double score = VectorUtils.cosineSimilarity(vector, prototypes[i]);
            if (score > best) {
                best = score;
            }
        }
        return best;
    }

    /**
     * Last resort when embeddings are unavailable: length / question / digit cues only.
     * No customer-message phrase list.
     */
    static boolean shortHeuristic(String trimmed) {
        if (trimmed.length() > 12) {
            return false;
        }
        if (trimmed.indexOf(' ') >= 0 || trimmed.indexOf('?') >= 0 || trimmed.indexOf('？') >= 0) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isDigit(trimmed.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
