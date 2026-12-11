package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.util.Greetings;
import com.clinicbot.util.LanguageDetector;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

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

    /** Customer language, or the tenant locale when the message is too short to tell. */
    public String replyLocale(String text, String tenantLocale) {
        return LanguageDetector.resolve(text, tenantLocale);
    }

    public String defaultLocale() {
        return appProperties.getDefaultLocale();
    }
}
