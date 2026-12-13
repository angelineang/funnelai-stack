package com.clinicbot.service;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Video engines shown in Engine Hub and the superuser Video models tab.
 * Backed by RUNWAY_API_KEY when connected.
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

        EngineDef(String id, String name, String defaultModel) {
            this.id = id;
            this.name = name;
            this.vendor = "";
            this.defaultModel = defaultModel;
            this.runwayHosted = true;
        }
    }

    private static final List<EngineDef> ENGINES = Collections.unmodifiableList(Arrays.asList(
            new EngineDef("runway", "Runway Gen-4.5", "gen4.5"),
            new EngineDef("aleph", "Aleph 2.0", "aleph2"),
            new EngineDef("act-two", "Act Two", "act_two"),
            new EngineDef("seedance", "Seedance 2.5", "seedance2_5"),
            new EngineDef("kling", "Kling 4", "kling_4"),
            new EngineDef("gemini-omni", "Gemini Omni Flash", "gemini_omni_flash_1.2"),
            new EngineDef("veo", "Veo 3.1", "veo3.1"),
            new EngineDef("grok-imagine", "Grok Imagine", "grok_imagine_1_5"),
            new EngineDef("wan", "Wan 3", "wan3"),
            new EngineDef("happywan", "HappyWan", "happywan"),
            new EngineDef("hailuo", "Hailuo 3", "hailuo3"),
            new EngineDef("happyhorse", "HappyHorse", "happyhorse_1_0")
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
