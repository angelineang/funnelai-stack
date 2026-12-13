/** Curated Runway Dev speech model options for the superuser Voice models tab. */

export type VoiceModelOption = {
  id: string;
  label: string;
  /** Approx price note */
  price: string | null;
  note?: string;
};

export const VOICE_MODEL_OPTIONS: Record<string, VoiceModelOption[]> = {
  eleven: [
    { id: "eleven_v4", label: "Eleven v4", price: "$0.05/1k chars", note: "Default" },
    { id: "eleven_v4_turbo", label: "Eleven v4 Turbo", price: "$0.03/1k chars" },
    { id: "eleven_v3", label: "Eleven v3", price: "$0.01/50 chars" }
  ],
  "eleven-turbo": [
    { id: "eleven_v4_turbo", label: "Eleven v4 Turbo", price: "$0.03/1k chars", note: "Default" },
    { id: "eleven_v4", label: "Eleven v4", price: "$0.05/1k chars" }
  ],
  "eleven-v3": [
    { id: "eleven_v3", label: "Eleven v3", price: "$0.01/50 chars", note: "Default" },
    { id: "eleven_v4", label: "Eleven v4", price: "$0.05/1k chars" }
  ],
  "eleven-multilingual": [
    { id: "eleven_multilingual_v2", label: "Multilingual v2", price: "$0.01/50 chars", note: "Default" }
  ],
  "seed-audio": [
    { id: "seed_audio", label: "Seed Audio 1.0", price: "$0.0025/sec", note: "Default" },
    { id: "seed_audio_1_5", label: "Seed Audio 1.5", price: "see Runway pricing" }
  ],
  "gemini-tts": [
    { id: "gemini_3.8_flash_tts", label: "Gemini 3.8 Flash TTS", price: "see Runway pricing", note: "Default" },
    { id: "gemini_3.8_flash_lite_tts", label: "Gemini 3.8 Flash Lite TTS", price: "see Runway pricing" }
  ]
};

export const VOICE_PRICE_AS_OF = "Dec 2026";

export function voiceOptionsFor(engine: string, currentId?: string): VoiceModelOption[] {
  const list = VOICE_MODEL_OPTIONS[engine] || [];
  if (!currentId || list.some((o) => o.id === currentId)) return list;
  return [{ id: currentId, label: currentId, price: null, note: "Saved custom id" }, ...list];
}

export function findVoiceOption(engine: string, id: string): VoiceModelOption | null {
  if (!id) return null;
  const list = VOICE_MODEL_OPTIONS[engine] || [];
  return list.find((o) => o.id === id) || { id, label: id, price: null };
}

export function voicePriceTooltip(option: VoiceModelOption | null, fallbackId?: string): string {
  if (!option) {
    return fallbackId ? "Default model: " + fallbackId : "Use built-in default";
  }
  return option.label + (option.price ? " · " + option.price : "") + (option.note ? " · " + option.note : "");
}
