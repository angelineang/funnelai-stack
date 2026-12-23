/** Curated chat model options for the superuser LLM models tab.
 * Prices are USD per 1M tokens (standard tier), checked Dec 2026.
 * Blank id = keep server env / application.yml default.
 */

export type LlmModelOption = {
  id: string;
  label: string;
  /** Input $ / 1M tokens */
  input: number | null;
  /** Output $ / 1M tokens */
  output: number | null;
  note?: string;
};

export const LLM_MODEL_OPTIONS: Record<string, LlmModelOption[]> = {
  openai: [
    { id: "gpt-6-luna", label: "GPT-6 Luna", input: 0.1, output: 0.5, note: "Cheapest current OpenAI chat" },
    { id: "gpt-6.1-terra", label: "GPT-6.1 Terra", input: 1.0, output: 5.0 },
    { id: "gpt-6.2-sol", label: "GPT-6.2 Sol", input: 2.0, output: 10.0 },
    { id: "gpt-6.3-astra", label: "GPT-6.3 Astra", input: 8.0, output: 40.0 },
    { id: "gpt-4o-mini", label: "GPT-4o mini (legacy)", input: 0.15, output: 0.6, note: "Current env default in application.yml" }
  ],
  claude: [
    { id: "claude-haiku-5-5", label: "Claude Haiku 5.5", input: 0.1, output: 0.5, note: "Fast / high volume" },
    { id: "claude-haiku-4-5", label: "Claude Haiku 4.5", input: 1.0, output: 5.0, note: "Current env default" },
    { id: "claude-sonnet-5-5", label: "Claude Sonnet 5.5", input: 2.0, output: 10.0 },
    { id: "claude-opus-5-5", label: "Claude Opus 5.5", input: 4.0, output: 20.0 }
  ],
  gemini: [
    { id: "gemini-3.1-flash-lite", label: "Gemini 3.1 Flash-Lite", input: 0.25, output: 1.5 },
    { id: "gemini-3.5-flash-lite", label: "Gemini 3.5 Flash-Lite", input: 0.3, output: 2.5 },
    { id: "gemini-3.8-flash", label: "Gemini 3.8 Flash", input: 0.75, output: 3.75, note: "Current env default" },
    { id: "gemini-4-hydrogen", label: "Gemini 4 Hydrogen", input: 1.5, output: 7.5 }
  ],
  grok: [
    { id: "grok-4.3", label: "Grok 4.3", input: 1.25, output: 2.5 },
    { id: "grok-4", label: "Grok 4", input: 1.25, output: 2.5, note: "Current env default (alias)" },
    { id: "grok-4.5", label: "Grok 4.5", input: 2.0, output: 6.0 },
    { id: "grok-4.7", label: "Grok 4.7", input: 2.0, output: 6.0 }
  ],
  deepseek: [
    { id: "deepseek-chat", label: "DeepSeek Chat", input: 0.3, output: 1.2, note: "Env default · Flash-class pricing" },
    { id: "deepseek-reasoner", label: "DeepSeek Reasoner", input: 1.32, output: 3.96, note: "V4 Pro class" }
  ],
  qwen: [
    { id: "qwen-plus", label: "Qwen Plus", input: 0.4, output: 1.2, note: "Current env default (approx.)" },
    { id: "qwen4-35b-a3b", label: "Qwen4 35B-A3B", input: 0.06, output: 0.36 },
    { id: "qwen4-max", label: "Qwen4-Max", input: 1.5, output: 4.5 },
    { id: "qwen3.8-max", label: "Qwen 3.8 Max", input: 2.0, output: 6.0 }
  ],
  "muse-spark": [
    { id: "muse-spark-1.3", label: "Muse Spark 1.3", input: 1.25, output: 4.25, note: "Strong tier · Meta Model API · env default" },
    { id: "muse-spark-1.2", label: "Muse Spark 1.2", input: null, output: null },
    { id: "muse-spark-1.1", label: "Muse Spark 1.1", input: null, output: null }
  ],
  "muse-ember": [
    { id: "muse-ember-1.1", label: "Muse Ember 1.1", input: 0.07, output: 0.35, note: "Cheap/fast tier · Meta Model API · env default" },
    { id: "muse-ember-1.0", label: "Muse Ember 1.0", input: null, output: null }
  ],
  llama: [
    {
      id: "meta-llama/llama-3.3-70b-instruct",
      label: "Llama 3.3 70B (OpenRouter)",
      input: 0.12,
      output: 0.3,
      note: "Current env default · host-dependent"
    },
    {
      id: "meta-llama/llama-4-scout",
      label: "Llama 4 Scout",
      input: 0.08,
      output: 0.24,
      note: "Hosted list price · OpenRouter"
    },
    {
      id: "meta-llama/llama-4-maverick",
      label: "Llama 4 Maverick",
      input: 0.35,
      output: 1.0,
      note: "Hosted list price · OpenRouter"
    }
  ]
};

export const LLM_PRICE_AS_OF = "Dec 2026";

export function formatUsd(n: number) {
  if (n >= 1) return "$" + n.toFixed(2);
  if (n >= 0.1) return "$" + n.toFixed(2);
  return "$" + n.toFixed(3).replace(/0+$/, "").replace(/\.$/, "");
}

/** One-line price for tooltips and the pre-save hint. */
export function priceTooltip(option: LlmModelOption | null | undefined, envFallback?: string) {
  if (!option) {
    if (envFallback) return "Uses env default (" + envFallback + "). Provider list price depends on that model.";
    return "Uses the server env / application.yml default.";
  }
  const parts: string[] = [];
  if (option.input != null && option.output != null) {
    parts.push(
      "API ~ " + formatUsd(option.input) + " in / " + formatUsd(option.output) + " out per 1M tokens (" + LLM_PRICE_AS_OF + ")"
    );
  } else {
    parts.push("List price not stored — check the provider.");
  }
  if (option.note) parts.push(option.note);
  return parts.join(" · ");
}

export function findOption(provider: string, modelId: string): LlmModelOption | null {
  const id = (modelId || "").trim();
  if (!id) return null;
  const list = LLM_MODEL_OPTIONS[provider] || [];
  return list.find((row) => row.id === id) || null;
}

/** Options for a provider, plus a custom row when the saved id is not in the catalog. */
export function optionsFor(provider: string, currentId: string): LlmModelOption[] {
  const list = (LLM_MODEL_OPTIONS[provider] || []).slice();
  const id = (currentId || "").trim();
  if (id && !list.some((row) => row.id === id)) {
    list.unshift({
      id,
      label: id + " (saved)",
      input: null,
      output: null,
      note: "Not in the curated list — kept so you can keep or clear it"
    });
  }
  return list;
}
