package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.util.LanguageDetector;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import java.util.Locale;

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

    /** Customer language, or the tenant locale when the message is too short to tell. */
    public String replyLocale(String text, String tenantLocale) {
        return LanguageDetector.resolve(text, tenantLocale);
    }

    public String defaultLocale() {
        return appProperties.getDefaultLocale();
    }
}
