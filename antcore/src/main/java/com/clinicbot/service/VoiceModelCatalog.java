package com.clinicbot.service;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Runway Dev–hosted voice/audio engines for Engine Hub and the superuser Voice models tab. */
public final class VoiceModelCatalog {

    private VoiceModelCatalog() {
    }

    public static final class EngineDef {
        public final String id;
        public final String name;
        public final String vendor;
        public final String defaultModel;
        public final boolean runwayHosted;

        EngineDef(String id, String name, String vendor, String defaultModel, boolean runwayHosted) {
            this.id = id;
            this.name = name;
            this.vendor = vendor;
            this.defaultModel = defaultModel;
            this.runwayHosted = runwayHosted;
        }
    }

    private static final List<EngineDef> ENGINES = Collections.unmodifiableList(Arrays.asList(
            new EngineDef("eleven", "Eleven v4", "ElevenLabs via Runway", "eleven_v4", true),
            new EngineDef("eleven-turbo", "Eleven v4 Turbo", "ElevenLabs via Runway", "eleven_v4_turbo", true),
            new EngineDef("eleven-v3", "Eleven v3", "ElevenLabs via Runway", "eleven_v3", true),
            new EngineDef("eleven-multilingual", "Eleven Multilingual v2", "ElevenLabs via Runway", "eleven_multilingual_v2", true),
            new EngineDef("seed-audio", "Seed Audio", "ByteDance via Runway", "seed_audio", true),
            new EngineDef("gemini-tts", "Gemini Flash TTS", "Google via Runway", "gemini_3.8_flash_tts", true)
    ));

    private static final Map<String, EngineDef> BY_ID;

    static {
        Map<String, EngineDef> map = new LinkedHashMap<String, EngineDef>();
        for (EngineDef e : ENGINES) {
            map.put(e.id, e);
        }
        BY_ID = Collections.unmodifiableMap(map);
    }

    public static List<EngineDef> engines() {
        return ENGINES;
    }

    public static EngineDef get(String engineId) {
        if (engineId == null) {
            return null;
        }
        return BY_ID.get(engineId.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean isRunwayHosted(String engineId) {
        EngineDef def = get(engineId);
        return def != null && def.runwayHosted;
    }

    public static String defaultModel(String engineId) {
        EngineDef def = get(engineId);
        return def == null ? "" : def.defaultModel;
    }
}
