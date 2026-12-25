import { engineLogoKey, engineLogoNeedsChip } from "./components/EngineLogo";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

// Every catalog provider maps to an official logo.
for (const id of ["openai", "claude", "gemini", "grok", "deepseek", "qwen", "llama", "muse-spark", "muse-ember",
  "runway", "aleph", "act-two", "seedance", "kling", "gemini-omni", "veo", "grok-imagine", "wan", "happywan",
  "hailuo", "happyhorse", "eleven", "eleven-turbo", "eleven-v3", "eleven-multilingual", "seed-audio", "gemini-tts"]) {
  assert(engineLogoKey(id) !== "", id + " must map to a logo");
}
assert(engineLogoKey("muse-spark") === "meta", "Muse uses Meta mark");
assert(engineLogoKey("seedance") === "bytedance", "Seedance uses ByteDance mark");
assert(engineLogoKey(undefined, "Runway Gen-4.5") === "runway", "name fallback");
assert(engineLogoKey("unknown-engine", "Mystery") === "", "unknown falls back to generic");
assert(engineLogoKey() === "", "empty falls back to generic");
for (const id of ["openai", "grok", "runway", "act-two", "eleven", "happyhorse"]) {
  assert(engineLogoNeedsChip(id), id + " dark logo needs bright chip");
}
for (const id of ["claude", "gemini", "deepseek", "qwen", "llama", "muse-spark", "kling", "seedance", "hailuo", "wan"]) {
  assert(!engineLogoNeedsChip(id), id + " colour logo needs no chip");
}
assert(!engineLogoNeedsChip("unknown-engine", "Mystery"), "unknown needs no chip");
console.log("engineLogo.test ok");
