import { useEffect, useMemo, useState } from "react";
import { BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";
import {
  LLM_PRICE_AS_OF,
  findOption,
  optionsFor,
  priceTooltip,
  type LlmModelOption
} from "../lib/llmModelCatalog";

const LABELS: Record<string, string> = {
  openai: "ChatGPT",
  claude: "Claude",
  gemini: "Gemini",
  grok: "Grok",
  deepseek: "DeepSeek",
  qwen: "Qwen",
  llama: "Llama"
};

type ModelRow = {
  provider: string;
  saved: string;
  envDefault: string;
  effective: string;
  source: string;
};

function optionLabel(option: LlmModelOption) {
  if (option.input != null && option.output != null) {
    return option.label + " · $" + option.input + "/$" + option.output;
  }
  return option.label;
}

export function LlmModels({ t }: { t: Record<string, string> }) {
  const [rows, setRows] = useState<ModelRow[]>([]);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const action = useActionLock();

  function applyView(body: any) {
    const list: ModelRow[] = Array.isArray(body?.models) ? body.models : [];
    setRows(list);
    const next: Record<string, string> = {};
    for (const row of list) {
      next[row.provider] = row.saved || "";
    }
    setDrafts(next);
  }

  useEffect(() => {
    setLoading(true);
    setError("");
    api("/api/admin/llm-models")
      .then((body) => applyView(body))
      .catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => setLoading(false));
  }, []);

  const dirtyPrices = useMemo(() => {
    const lines: string[] = [];
    for (const row of rows) {
      const draft = (drafts[row.provider] || "").trim();
      const saved = (row.saved || "").trim();
      if (draft === saved) continue;
      const option = findOption(row.provider, draft);
      const name = LABELS[row.provider] || row.provider;
      if (!draft) {
        lines.push(name + ": env default");
        continue;
      }
      lines.push(name + ": " + (draft || "—") + " — " + priceTooltip(option, row.envDefault));
    }
    return lines;
  }, [rows, drafts]);

  const saveTitle =
    dirtyPrices.length > 0
      ? (t.modelsSavePriceHint || "Prices before save") + ":\n" + dirtyPrices.join("\n")
      : t.modelsNoChanges || "No changes to save.";

  async function saveAll() {
    if (!action.start("save-models")) return;
    setError("");
    setNote("");
    const models: Record<string, string> = {};
    for (const row of rows) {
      models[row.provider] = (drafts[row.provider] || "").trim();
    }
    try {
      const body = await api("/api/admin/llm-models", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ models })
      });
      applyView(body);
      setNote(t.modelsSaved || "Model ids saved.");
    } catch (err) {
      setError(err instanceof Error ? err.message : (t.modelsSaveFailed || "Could not save model ids."));
    } finally {
      action.finish();
    }
  }

  if (loading && rows.length === 0) {
    return <p className="text-slate-300">{t.loading || "Loading…"}</p>;
  }

  return (
    <section className="flex h-full min-h-0 flex-col gap-4">
      <div className="shrink-0">
        <h2 className="text-lg font-semibold text-white">{t.modelsTitle || "LLM models"}</h2>
        <p className="mt-1 text-sm text-slate-400">
          {t.modelsHint || "Pick a chat model for each platform LLM. Leave as env default to keep the server setting."}
        </p>
        <p className="mt-1 text-xs text-slate-500">
          {(t.modelsPriceNote || "List prices are USD per 1M tokens (input / output), as of") + " " + LLM_PRICE_AS_OF + "."}
        </p>
      </div>

      {error && <p className="shrink-0 text-sm text-red-300">{error}</p>}
      {note && <p className="shrink-0 text-sm text-emerald-300">{note}</p>}

      <div className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-lg border border-slate-800 bg-[#101624]">
        <div className="min-h-0 flex-1 overflow-auto">
          <table className="min-w-full text-left text-sm">
            <thead className="sticky top-0 z-10 bg-slate-900/95 text-xs uppercase tracking-wide text-slate-400 backdrop-blur">
              <tr>
                <th className="px-3 py-2 font-medium">{t.modelsProvider || "Provider"}</th>
                <th className="px-3 py-2 font-medium">{t.modelsDbModel || "Database model"}</th>
                <th className="px-3 py-2 font-medium">{t.modelsPrice || "Price"}</th>
                <th className="px-3 py-2 font-medium">{t.modelsEnv || "Env default"}</th>
                <th className="px-3 py-2 font-medium">{t.modelsEffective || "Effective"}</th>
                <th className="px-3 py-2 font-medium">{t.modelsSource || "Source"}</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => {
                const value = drafts[row.provider] ?? "";
                const choices = optionsFor(row.provider, value);
                const selected = findOption(row.provider, value);
                const tip = priceTooltip(selected, row.envDefault);
                return (
                  <tr key={row.provider} className="border-t border-slate-800 align-top">
                    <td className="px-3 py-2 text-slate-100">{LABELS[row.provider] || row.provider}</td>
                    <td className="px-3 py-2">
                      <div className="group relative min-w-[16rem]">
                        <select
                          className="w-full rounded border border-slate-700 bg-slate-950 px-2 py-1.5 text-xs text-slate-100 outline-none focus:border-teal-600"
                          value={value}
                          title={tip}
                          aria-label={(LABELS[row.provider] || row.provider) + " model"}
                          onChange={(e) =>
                            setDrafts((current) => ({ ...current, [row.provider]: e.target.value }))
                          }
                        >
                          <option value="" title={priceTooltip(null, row.envDefault)}>
                            {t.modelsUseEnv || "Env default"}
                            {row.envDefault ? " (" + row.envDefault + ")" : ""}
                          </option>
                          {choices.map((option) => (
                            <option key={option.id} value={option.id} title={priceTooltip(option)}>
                              {optionLabel(option)}
                            </option>
                          ))}
                        </select>
                        <span
                          role="tooltip"
                          className="pointer-events-none absolute left-0 top-full z-20 mt-1 hidden w-max max-w-[22rem] rounded-md border border-slate-600 bg-slate-900 px-2 py-1.5 text-left text-xs leading-snug text-slate-100 shadow-lg group-hover:block group-focus-within:block"
                        >
                          {tip}
                        </span>
                      </div>
                    </td>
                    <td className="px-3 py-2 text-xs text-amber-200/90">
                      {selected && selected.input != null && selected.output != null ? (
                        <span title={tip}>
                          ${selected.input} / ${selected.output}
                          <span className="ml-1 text-slate-500">{t.modelsPerMillion || "/1M"}</span>
                        </span>
                      ) : (
                        <span className="text-slate-500" title={tip}>
                          {value ? (t.modelsPriceUnknown || "see provider") : (t.modelsEnvPrice || "env")}
                        </span>
                      )}
                    </td>
                    <td className="px-3 py-2 font-mono text-xs text-slate-400">{row.envDefault || "—"}</td>
                    <td className="px-3 py-2 font-mono text-xs text-teal-300">{row.effective || "—"}</td>
                    <td className="px-3 py-2 text-xs text-slate-400">
                      {row.source === "database" ? (t.modelsSourceDb || "database") : (t.modelsSourceEnv || "env")}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>

      {dirtyPrices.length > 0 && (
        <div className="shrink-0 rounded-lg border border-amber-900/60 bg-amber-950/30 px-3 py-2 text-xs text-amber-100/90">
          <p className="font-medium text-amber-200">{t.modelsSavePriceHint || "Prices before save"}</p>
          <ul className="mt-1 list-disc space-y-0.5 pl-4">
            {dirtyPrices.map((line) => (
              <li key={line}>{line}</li>
            ))}
          </ul>
        </div>
      )}

      <div className="flex shrink-0 items-center gap-3">
        <button
          type="button"
          className={"rounded bg-teal-600 px-3 py-1.5 text-sm font-medium text-white disabled:opacity-50 " + hoverTeal}
          disabled={action.busy !== ""}
          title={saveTitle}
          onClick={() => saveAll()}
        >
          {action.busy === "save-models" ? (
            <span className="inline-flex items-center gap-1">
              {t.saving || "Saving"}
              <SavingDots />
            </span>
          ) : (
            t.modelsSave || "Save models"
          )}
        </button>
        {action.busy === "save-models" && <BusySpinner />}
        <button
          type="button"
          className={"rounded px-3 py-1.5 text-sm text-slate-300 disabled:opacity-50 " + hoverSlate}
          disabled={action.busy !== ""}
          onClick={() => {
            const next: Record<string, string> = {};
            for (const row of rows) next[row.provider] = row.saved || "";
            setDrafts(next);
            setNote("");
            setError("");
          }}
        >
          {t.cancel || "Cancel"}
        </button>
      </div>
    </section>
  );
}
