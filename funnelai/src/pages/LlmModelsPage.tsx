import { useEffect, useState } from "react";
import { BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";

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
    <div className="space-y-4">
      <div>
        <h2 className="text-lg font-semibold text-white">{t.modelsTitle || "LLM models"}</h2>
        <p className="mt-1 text-sm text-slate-400">
          {t.modelsHint || "Set the chat model id for each platform LLM. Leave blank to use the server env default."}
        </p>
      </div>

      {error && <p className="text-sm text-red-300">{error}</p>}
      {note && <p className="text-sm text-emerald-300">{note}</p>}

      <div className="overflow-x-auto rounded-lg border border-slate-800">
        <table className="min-w-full text-left text-sm">
          <thead className="bg-slate-900/80 text-xs uppercase tracking-wide text-slate-400">
            <tr>
              <th className="px-3 py-2 font-medium">{t.modelsProvider || "Provider"}</th>
              <th className="px-3 py-2 font-medium">{t.modelsDbModel || "Database model"}</th>
              <th className="px-3 py-2 font-medium">{t.modelsEnv || "Env default"}</th>
              <th className="px-3 py-2 font-medium">{t.modelsEffective || "Effective"}</th>
              <th className="px-3 py-2 font-medium">{t.modelsSource || "Source"}</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.provider} className="border-t border-slate-800">
                <td className="px-3 py-2 text-slate-100">{LABELS[row.provider] || row.provider}</td>
                <td className="px-3 py-2">
                  <input
                    className="w-full min-w-[14rem] rounded border border-slate-700 bg-slate-950 px-2 py-1.5 font-mono text-xs text-slate-100 outline-none focus:border-teal-600"
                    value={drafts[row.provider] ?? ""}
                    placeholder={row.envDefault || (t.modelsBlankEnv || "env default")}
                    onChange={(e) => setDrafts((current) => ({ ...current, [row.provider]: e.target.value }))}
                    spellCheck={false}
                    autoComplete="off"
                  />
                </td>
                <td className="px-3 py-2 font-mono text-xs text-slate-400">{row.envDefault || "—"}</td>
                <td className="px-3 py-2 font-mono text-xs text-teal-300">{row.effective || "—"}</td>
                <td className="px-3 py-2 text-xs text-slate-400">
                  {row.source === "database" ? (t.modelsSourceDb || "database") : (t.modelsSourceEnv || "env")}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="flex items-center gap-3">
        <button
          type="button"
          className={"rounded bg-teal-600 px-3 py-1.5 text-sm font-medium text-white disabled:opacity-50 " + hoverTeal}
          disabled={action.busy !== ""}
          onClick={() => saveAll()}
        >
          {action.busy === "save-models" ? <span className="inline-flex items-center gap-1">{t.saving || "Saving"}<SavingDots /></span> : (t.modelsSave || "Save models")}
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
    </div>
  );
}
