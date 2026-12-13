/** Curated Runway Dev video model options for the superuser Video models tab.
 * Prices are approximate USD per second of output at default resolution (1 credit = $0.01).
 */

export type VideoModelOption = {
  id: string;
  label: string;
  /** Approx $ per second of output */
  perSecond: number | null;
  note?: string;
};

export const VIDEO_MODEL_OPTIONS: Record<string, VideoModelOption[]> = {
  runway: [
    { id: "gen4.5", label: "Gen-4.5", perSecond: 0.12, note: "Default" },
    { id: "gen4_turbo", label: "Gen-4 Turbo", perSecond: 0.05 }
  ],
  aleph: [{ id: "aleph2", label: "Aleph 2.0", perSecond: 0.28, note: "Default · 56 credit min" }],
  "act-two": [{ id: "act_two", label: "Act Two", perSecond: 0.05, note: "Default" }],
  seedance: [
    { id: "seedance2_5", label: "Seedance 2.5 (720p)", perSecond: 0.3, note: "Default · 80 credit min" },
    { id: "seedance2_5_flash", label: "Seedance 2.5 Flash (720p)", perSecond: 0.2 },
    { id: "seedance2", label: "Seedance 2.0 (720p)", perSecond: 0.3 },
    { id: "seedance2_fast", label: "Seedance 2.0 Fast (720p)", perSecond: 0.24 },
    { id: "seedance2_mini", label: "Seedance 2.0 Mini (720p)", perSecond: 0.15 }
  ],
  kling: [
    { id: "kling_4", label: "Kling 4 (720p)", perSecond: 0.157, note: "Default" },
    { id: "kling_4_flash", label: "Kling 4 Flash (720p)", perSecond: 0.094 },
    { id: "kling3.0_pro", label: "Kling 3.0 Pro (audio)", perSecond: 0.17 },
    { id: "kling3.0_standard", label: "Kling 3.0 Standard (audio)", perSecond: 0.13 },
    { id: "kling2.5_turbo_pro", label: "Kling 2.5 Turbo Pro", perSecond: 0.12 }
  ],
  "gemini-omni": [
    { id: "gemini_omni_flash_1.2", label: "Gemini Omni Flash 1.2 (720p)", perSecond: 0.07, note: "Default" },
    { id: "gemini_omni_flash", label: "Gemini Omni Flash", perSecond: 0.1 },
    { id: "gemini_omni_flash_1.1", label: "Gemini Omni Flash 1.1 (720p)", perSecond: 0.1 }
  ],
  veo: [
    { id: "veo3.1", label: "Veo 3.1 (audio)", perSecond: 0.4, note: "Default" },
    { id: "veo3.1_fast", label: "Veo 3.1 Fast (audio)", perSecond: 0.15 }
  ],
  "grok-imagine": [
    { id: "grok_imagine_1_5", label: "Grok Imagine 1.5 (720p)", perSecond: 0.16, note: "Default" },
    { id: "grok_imagine_1_5_lite", label: "Grok Imagine 1.5 Lite (720p)", perSecond: 0.03 }
  ],
  wan: [
    { id: "wan3", label: "Wan 3 (720p)", perSecond: 0.1, note: "Default" },
    { id: "wan3_prime", label: "Wan 3 Prime (720p)", perSecond: 0.14 }
  ],
  happywan: [
    { id: "happywan", label: "HappyWan (720p)", perSecond: 0.1, note: "Default" },
    { id: "happywan_prime", label: "HappyWan Prime (720p)", perSecond: 0.14 }
  ],
  hailuo: [
    { id: "hailuo3", label: "Hailuo 3 (768p)", perSecond: 0.1, note: "Default" },
    { id: "h3_max", label: "Hailuo H3 Max (768p)", perSecond: 0.08 },
    { id: "hailuo3_highspeed", label: "Hailuo 3 Highspeed", perSecond: null }
  ],
  happyhorse: [{ id: "happyhorse_1_0", label: "HappyHorse 1.0 (720p)", perSecond: 0.15, note: "Default" }]
};

export const VIDEO_PRICE_AS_OF = "Dec 2026";

export function videoOptionsFor(engine: string, currentId?: string): VideoModelOption[] {
  const list = VIDEO_MODEL_OPTIONS[engine] || [];
  if (!currentId || list.some((o) => o.id === currentId)) return list;
  return [{ id: currentId, label: currentId, perSecond: null, note: "Saved custom id" }, ...list];
}

export function findVideoOption(engine: string, id: string): VideoModelOption | null {
  if (!id) return null;
  const list = VIDEO_MODEL_OPTIONS[engine] || [];
  return list.find((o) => o.id === id) || { id, label: id, perSecond: null };
}

export function videoPriceTooltip(option: VideoModelOption | null, fallbackId?: string): string {
  if (!option) {
    return fallbackId ? "Default model: " + fallbackId : "Use built-in default";
  }
  if (option.perSecond == null) {
    return option.label + (option.note ? " · " + option.note : "") + " · see Runway Dev pricing";
  }
  return (
    option.label +
    " · ~$" +
    option.perSecond.toFixed(option.perSecond < 0.1 ? 3 : 2) +
    "/sec output (Runway credits)" +
    (option.note ? " · " + option.note : "")
  );
}
