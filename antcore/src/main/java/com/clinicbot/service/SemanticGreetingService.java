package com.clinicbot.service;

import com.clinicbot.util.VectorUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Detects pure greetings by embedding the customer message and comparing cosine
 * similarity to greeting prototypes (and treatment/booking counter-examples).
 * No chat LLM for classify, and the customer text is not matched as a fixed phrase list.
 * Warm reply still comes from the LLM separately.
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
        if (trimmed.isEmpty() || trimmed.length() > MAX_GREETING_CHARS) {
            return false;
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
