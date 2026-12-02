package com.clinicbot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LanguageDetectorTest {

    @Test
    void chineseSentenceIsSimplifiedChinese() {
        assertEquals("zh", LanguageDetector.detect("玻尿酸多少钱，可以预约明天吗？"));
        assertEquals("zh", LanguageDetector.detect("你好"));
    }

    @Test
    void malaySentenceIsMalay() {
        assertEquals("ms", LanguageDetector.detect("Berapa harga botox dan boleh tempah esok?"));
    }

    @Test
    void englishSentenceIsEnglish() {
        assertEquals("en", LanguageDetector.detect("How much is botox and can I book tomorrow?"));
    }

    @Test
    void shortAmbiguousMessageFallsBackToTenantLocale() {
        assertNull(LanguageDetector.detect("Hi"));
        assertEquals("zh", LanguageDetector.resolve("Hi", "zh"));
        assertEquals("ms", LanguageDetector.resolve("Hi", "ms"));
        assertEquals("en", LanguageDetector.resolve("Hi", "en"));
        assertEquals("ms", LanguageDetector.resolve("Aina Rahman", "bm"));
        assertEquals("zh", LanguageDetector.resolve("60123456789", "zh-CN"));
    }
}
