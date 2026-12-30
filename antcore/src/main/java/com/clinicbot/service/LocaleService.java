package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.util.Greetings;
import com.clinicbot.util.LanguageDetector;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class LocaleService {

    private final MessageSource messageSource;
    private final AppProperties appProperties;

    public LocaleService(MessageSource messageSource, AppProperties appProperties) {
        this.messageSource = messageSource;
        this.appProperties = appProperties;
    }

    public Locale toLocale(String code) {
        if (code == null || code.trim().isEmpty()) {
            return Locale.ENGLISH;
        }
        String normalized = code.trim().toLowerCase();
        if (normalized.startsWith("ms") || normalized.startsWith("my") || normalized.startsWith("bm")) {
            return new Locale("ms");
        }
        if (normalized.startsWith("zh")) {
            return new Locale("zh");
        }
        return Locale.ENGLISH;
    }

    public String msg(String key, String localeCode) {
        return messageSource.getMessage(key, null, key, toLocale(localeCode));
    }

    /**
     * Warm hello matched to the customer's greeting kind (morning / afternoon / evening),
     * or a rotating general warm line — not the same saved one-liner every time.
     */
    public String greetingReply(String customerText, String localeCode) {
        String key = Greetings.replyKey(customerText, ThreadLocalRandom.current().nextInt(Greetings.WARM_KEYS.length));
        String line = msg(key, localeCode);
        if (line == null || line.isEmpty() || line.equals(key)) {
            return msg("bot.greeting", localeCode);
        }
        return line;
    }

    /**
     * Deterministic warm hello: no LLM call. Uses the customer's explicit
     * time-of-day greeting when present, otherwise current Asia/Kuala_Lumpur
     * time; tenant name and brand voice shape the line without inventing facts.
     */
    public String greetingReply(String customerText, String localeCode, String businessName,
                                String brandVoice) {
        return greetingReply(customerText, localeCode, businessName, brandVoice,
                LocalTime.now(ZoneId.of("Asia/Kuala_Lumpur")));
    }

    String greetingReply(String customerText, String localeCode, String businessName,
                         String brandVoice, LocalTime now) {
        String locale = localeCode == null ? "en" : localeCode.trim().toLowerCase(Locale.ROOT);
        Greetings.Kind kind = Greetings.kind(customerText);
        if (kind == Greetings.Kind.GENERAL && now != null) {
            int hour = now.getHour();
            kind = hour < 12 ? Greetings.Kind.MORNING
                    : hour < 18 ? Greetings.Kind.AFTERNOON : Greetings.Kind.EVENING;
        }
        String voice = brandVoice == null ? "" : brandVoice.trim().toLowerCase(Locale.ROOT);
        boolean brief = voice.contains("brief") || voice.contains("professional")
                || voice.contains("expert") || voice.contains("confident");
        boolean playful = voice.contains("playful") || voice.contains("chatty")
                || voice.contains("manglish");
        String name = businessName == null ? "" : businessName.trim();
        String hello;
        String invite;
        if (locale.startsWith("zh")) {
            hello = kind == Greetings.Kind.MORNING ? "早上好" : kind == Greetings.Kind.AFTERNOON ? "下午好" : "晚上好";
            invite = brief ? "有什么可以帮您？" : "很高兴收到您的消息，今天想了解什么呢？";
            return hello + (name.isEmpty() ? "" : "，欢迎来到 " + name) + "！" + invite;
        }
        if (locale.startsWith("ms") || locale.startsWith("my") || locale.startsWith("bm")) {
            hello = kind == Greetings.Kind.MORNING ? "Selamat pagi"
                    : kind == Greetings.Kind.AFTERNOON ? "Selamat petang" : "Selamat malam";
            invite = brief ? "Apa yang boleh saya bantu?"
                    : playful ? "Gembira anda mesej kami — nak tanya apa hari ini?"
                    : "Gembira dapat berhubung dengan anda — apa yang boleh saya bantu hari ini?";
            return hello + (name.isEmpty() ? "" : ", selamat datang ke " + name) + "! " + invite;
        }
        hello = kind == Greetings.Kind.MORNING ? "Good morning"
                : kind == Greetings.Kind.AFTERNOON ? "Good afternoon" : "Good evening";
        invite = brief ? "How can I help?"
                : playful ? "So glad you messaged us — what can I help with today?"
                : "Lovely to hear from you — how can I help today?";
        return hello + (name.isEmpty() ? "" : ", welcome to " + name) + "! " + invite;
    }

    /** Customer language, or the tenant locale when the message is too short to tell. */
    public String replyLocale(String text, String tenantLocale) {
        return LanguageDetector.resolve(text, tenantLocale);
    }

    public String defaultLocale() {
        return appProperties.getDefaultLocale();
    }
}
