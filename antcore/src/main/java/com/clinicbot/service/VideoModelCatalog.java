package com.clinicbot.service;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runway Dev–hosted video engines shown in Engine Hub and the superuser Video models tab.
 * One RUNWAY_API_KEY drives all of these (Sora is listed but retired).
 */
public final class VideoModelCatalog {

    private VideoModelCatalog() {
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
            new EngineDef("runway", "Runway Gen-4.5", "Runway", "gen4.5", true),
            new EngineDef("aleph", "Aleph 2.0", "Runway", "aleph2", true),
            new EngineDef("act-two", "Act Two", "Runway", "act_two", true),
            new EngineDef("seedance", "Seedance 2.5", "ByteDance via Runway", "seedance2_5", true),
            new EngineDef("kling", "Kling 4", "Kuaishou via Runway", "kling_4", true),
            new EngineDef("gemini-omni", "Gemini Omni Flash", "Google via Runway", "gemini_omni_flash_1.2", true),
            new EngineDef("veo", "Veo 3.1", "Google via Runway", "veo3.1", true),
            new EngineDef("grok-imagine", "Grok Imagine", "xAI via Runway", "grok_imagine_1_5", true),
            new EngineDef("wan", "Wan 3", "Alibaba via Runway", "wan3", true),
            new EngineDef("happywan", "HappyWan", "via Runway", "happywan", true),
            new EngineDef("hailuo", "Hailuo 3", "MiniMax via Runway", "hailuo3", true),
            new EngineDef("happyhorse", "HappyHorse", "via Runway", "happyhorse_1_0", true),
            new EngineDef("sora", "Sora", "OpenAI", "", false)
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

    public static boolean isKnownEngine(String engineId) {
        return get(engineId) != null;
    }
}
