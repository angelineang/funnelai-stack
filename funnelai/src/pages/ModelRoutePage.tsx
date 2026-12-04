import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

// Industry-aware preference overrides — mirrors ModelRuleEngine.INDUSTRY_PREFERENCES in Java.
// Only TECHNICAL and GENERAL differ per industry. PHOTO and CHINESE use the global rule.
const INDUSTRY_OVERRIDES: Record<string, { TECHNICAL: string; GENERAL: string }> = {
  healthcare:   { TECHNICAL: "Claude",   GENERAL: "Claude"   },
  education:    { TECHNICAL: "Claude",   GENERAL: "Claude"   },
  law:          { TECHNICAL: "Claude",   GENERAL: "Claude"   },
  professional: { TECHNICAL: "Claude",   GENERAL: "Claude"   },
  automotive:   { TECHNICAL: "Claude",   GENERAL: "ChatGPT"  },
  beauty:       { TECHNICAL: "Claude",   GENERAL: "ChatGPT"  },
  fnb:          { TECHNICAL: "ChatGPT",  GENERAL: "ChatGPT"  },
  ecommerce:    { TECHNICAL: "ChatGPT",  GENERAL: "ChatGPT"  },
  realestate:   { TECHNICAL: "ChatGPT",  GENERAL: "ChatGPT"  },
};

const INDUSTRY_LABELS: Record<string, string> = {
  healthcare:   "Healthcare / Dental",
  education:    "Education / Tuition",
  law:          "Law / Legal",
  professional: "Professional Services",
  automotive:   "Automotive",
  beauty:       "Beauty & Wellness",
  fnb:          "F&B / Restaurant",
  ecommerce:    "E-commerce",
  realestate:   "Real Estate",
};

function IndustryContextTable() {
  return (
    <div className="rounded-xl border border-slate-700 bg-[#101626] p-4">
      <p className="mb-3 text-sm font-medium text-white">Industry Context — Auto Preference</p>
      <p className="mb-3 text-xs text-slate-400">
        PHOTO and CHINESE rules use the global preference above. TECHNICAL and GENERAL automatically favour the best model for each industry.
        Platform companies (no BYOK key) always fall back to the platform pool: Gemini, ChatGPT, Claude.
      </p>
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead>
            <tr className="border-b border-slate-700">
              <th className="pb-2 text-left text-xs font-medium text-slate-400">Industry</th>
              <th className="pb-2 text-left text-xs font-medium text-slate-400">Technical questions</th>
              <th className="pb-2 text-left text-xs font-medium text-slate-400">General questions</th>
            </tr>
          </thead>
          <tbody>
            {Object.entries(INDUSTRY_OVERRIDES).map(([id, pref]) => (
              <tr key={id} className="border-t border-slate-800">
                <td className="py-1.5 text-slate-300">{INDUSTRY_LABELS[id]}</td>
                <td className="py-1.5">
                  <span className={`rounded px-1.5 py-0.5 text-xs font-medium ${pref.TECHNICAL === "Claude" ? "bg-violet-900 text-violet-200" : "bg-sky-900 text-sky-200"}`}>
                    {pref.TECHNICAL} first
                  </span>
                </td>
                <td className="py-1.5">
                  <span className={`rounded px-1.5 py-0.5 text-xs font-medium ${pref.GENERAL === "Claude" ? "bg-violet-900 text-violet-200" : "bg-sky-900 text-sky-200"}`}>
                    {pref.GENERAL} first
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}

const MODEL_LABELS: Record<string, string> = {
  openai: "ChatGPT", claude: "Claude", gemini: "Gemini", grok: "Grok",
  deepseek: "DeepSeek", qwen: "Qwen", llama: "Llama"
};

function RoutingRuleCard({
  rule, index, totalRules, onMoveUp, onMoveDown, onMoveModelUp, onMoveModelDown
}: {
  rule: any; index: number; totalRules: number;
  onMoveUp: () => void; onMoveDown: () => void;
  onMoveModelUp: (i: number) => void; onMoveModelDown: (i: number) => void;
}) {
  const badge = index === 0 ? "bg-sky-900 text-sky-200" : index === 1 ? "bg-violet-900 text-violet-200" : "bg-slate-800 text-slate-300";
  return (
    <div className="rounded-xl border border-slate-700 bg-[#101626] p-4">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <div className="flex items-center gap-2">
            <span className={`rounded px-2 py-0.5 text-xs font-mono font-semibold ${badge}`}>{rule.name}</span>
            <span className="text-xs text-slate-500">Priority {rule.priority}</span>
          </div>
          <p className="mt-1 text-sm text-slate-300">{rule.description}</p>
        </div>
        <div className="flex shrink-0 flex-col gap-1">
          <button type="button" disabled={index === 0} onClick={onMoveUp}
            className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-300 disabled:opacity-30 hover:bg-slate-700">↑ Rule</button>
          <button type="button" disabled={index === totalRules - 1} onClick={onMoveDown}
            className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-300 disabled:opacity-30 hover:bg-slate-700">↓ Rule</button>
        </div>
      </div>
      <div className="mt-3">
        <p className="mb-1.5 text-xs text-slate-500 uppercase tracking-wide">Model preference (1st = best match)</p>
        <div className="flex flex-wrap gap-1.5">
          {(rule.preference as string[]).map((model: string, mi: number) => (
            <div key={model} className="flex items-center gap-0.5 rounded border border-slate-700 bg-slate-900 pl-2 pr-1 py-1">
              <span className="text-xs text-slate-200 font-mono">{mi + 1}. {MODEL_LABELS[model] || model}</span>
              <div className="ml-1 flex flex-col">
                <button type="button" disabled={mi === 0} onClick={() => onMoveModelUp(mi)}
                  className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▲</button>
                <button type="button" disabled={mi === (rule.preference as string[]).length - 1} onClick={() => onMoveModelDown(mi)}
                  className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▼</button>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

function saveRoutingRules(rules: any[]) {
  api("/api/admin/routing-rules", {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ rules })
  }).catch(() => { /* best-effort */ });
}

export function ModelRoute({ t }: { t: Record<string, string> }) {
  const [routingRules, setRoutingRules] = useState<any[]>([]);
  const [routingLoaded, setRoutingLoaded] = useState(false);
  const [routingNote, setRoutingNote] = useState("");

  useEffect(() => {
    api("/api/admin/routing-rules")
      .then((body) => { setRoutingRules(body.rules || []); setRoutingNote(body.note || ""); setRoutingLoaded(true); })
      .catch((err) => { setRoutingNote(String(err.message || err)); setRoutingLoaded(true); });
  }, []);

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <div>
        <p className="text-base font-semibold text-white">{t.routing || "Model Route"}</p>
        <p className="mt-1 text-xs text-slate-400">Rule Engine — Model Routing</p>
        {routingNote && <p className="mt-1 text-xs text-slate-400">{routingNote}</p>}
      </div>
      {!routingLoaded && <p className="text-sm text-slate-400">Loading…</p>}
      {routingLoaded && routingRules.length === 0 && <p className="text-sm text-slate-400">No rules found.</p>}
      {routingLoaded && routingRules.map((rule: any, index: number) => (
        <RoutingRuleCard
          key={rule.name}
          rule={rule}
          index={index}
          totalRules={routingRules.length}
          onMoveUp={() => {
            if (index === 0) return;
            const next = routingRules.slice();
            [next[index - 1], next[index]] = [next[index], next[index - 1]];
            setRoutingRules(next);
            saveRoutingRules(next);
          }}
          onMoveDown={() => {
            if (index === routingRules.length - 1) return;
            const next = routingRules.slice();
            [next[index], next[index + 1]] = [next[index + 1], next[index]];
            setRoutingRules(next);
            saveRoutingRules(next);
          }}
          onMoveModelUp={(modelIndex: number) => {
            const pref: string[] = rule.preference.slice();
            if (modelIndex === 0) return;
            [pref[modelIndex - 1], pref[modelIndex]] = [pref[modelIndex], pref[modelIndex - 1]];
            const next = routingRules.map((r: any, i: number) => i === index ? { ...r, preference: pref } : r);
            setRoutingRules(next);
            saveRoutingRules(next);
          }}
          onMoveModelDown={(modelIndex: number) => {
            const pref: string[] = rule.preference.slice();
            if (modelIndex === pref.length - 1) return;
            [pref[modelIndex], pref[modelIndex + 1]] = [pref[modelIndex + 1], pref[modelIndex]];
            const next = routingRules.map((r: any, i: number) => i === index ? { ...r, preference: pref } : r);
            setRoutingRules(next);
            saveRoutingRules(next);
          }}
        />
      ))}
      {routingLoaded && (
        <button
          type="button"
          className={"rounded border border-slate-700 px-3 py-1.5 text-xs text-slate-300 " + hoverSlate}
          onClick={() => {
            api("/api/admin/routing-rules/reset", { method: "PUT" })
              .then((body) => { setRoutingRules(body.rules || []); setRoutingNote("Reset to code defaults."); })
              .catch((err) => setRoutingNote(String(err.message || err)));
          }}
        >
          Reset to defaults
        </button>
      )}
      <IndustryContextTable />
    </div>
  );
}
