import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";

const MODEL_LABELS: Record<string, string> = {
  openai: "ChatGPT", claude: "Claude", gemini: "Gemini", grok: "Grok",
  deepseek: "DeepSeek", qwen: "Qwen", llama: "Llama",
};
const ALL_MODELS = ["claude", "openai", "gemini", "grok", "deepseek", "qwen", "llama"];
const RULES_WITH_INDUSTRY = ["TECHNICAL", "GENERAL"];

// ─── industry preference section inside TECHNICAL / GENERAL cards ────────────

function IndustrySectionInCard({
  ruleName,
  industries,
  onSave,
}: {
  ruleName: string;
  industries: any[];
  onSave: (updated: any[]) => void;
}) {
  const [editing, setEditing] = useState(false);
  const [local, setLocal] = useState<any[]>(industries);

  useEffect(() => { setLocal(industries); }, [industries]);

  function leadModel(pref: string[]): string {
    return Array.isArray(pref) && pref.length > 0 ? pref[0] : "gemini";
  }

  function setLead(industryId: string, newLead: string) {
    setLocal((prev) =>
      prev.map((row) => {
        if (row.id !== industryId) return row;
        const current: string[] = Array.isArray(row[ruleName]) ? row[ruleName] : ALL_MODELS.slice();
        const without = current.filter((m: string) => m !== newLead);
        return { ...row, [ruleName]: [newLead, ...without] };
      })
    );
  }

  function save() {
    onSave(local);
    setEditing(false);
  }

  function cancel() {
    setLocal(industries);
    setEditing(false);
  }

  function modelBadge(lead: string) {
    if (lead === "claude") return "bg-violet-900 text-violet-200";
    if (lead === "openai") return "bg-sky-900 text-sky-200";
    if (lead === "gemini") return "bg-emerald-900 text-emerald-200";
    return "bg-slate-800 text-slate-300";
  }

  return (
    <div className="mt-4 border-t border-slate-700 pt-3">
      <div className="mb-2 flex items-center justify-between gap-2">
        <p className="text-xs uppercase tracking-wide text-slate-500">Industry context</p>
        {!editing ? (
          <button type="button" onClick={() => setEditing(true)}
            className={"rounded px-2 py-0.5 text-xs " + hoverSlate}>
            Edit
          </button>
        ) : (
          <div className="flex gap-1.5">
            <button type="button" onClick={save}
              className={"rounded bg-teal-700 px-2 py-0.5 text-xs text-white " + hoverTeal}>Save</button>
            <button type="button" onClick={cancel}
              className={"rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-300 " + hoverSlate}>Cancel</button>
          </div>
        )}
      </div>
      <table className="w-full text-xs">
        <tbody>
          {local.map((row: any) => {
            const pref: string[] = Array.isArray(row[ruleName]) ? row[ruleName] : ALL_MODELS.slice();
            const lead = leadModel(pref);
            return (
              <tr key={row.id} className="border-t border-slate-800">
                <td className="py-1 pr-2 text-slate-400">{row.label}</td>
                <td className="py-1">
                  {editing ? (
                    <select
                      value={lead}
                      onChange={(e) => setLead(row.id, e.target.value)}
                      className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-200"
                    >
                      {ALL_MODELS.map((m) => (
                        <option key={m} value={m}>{MODEL_LABELS[m] || m}</option>
                      ))}
                    </select>
                  ) : (
                    <span className={`rounded px-1.5 py-0.5 font-medium ${modelBadge(lead)}`}>
                      {MODEL_LABELS[lead] || lead} first
                      {row.usesGlobalDefault && <span className="ml-1 opacity-60">(global)</span>}
                    </span>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

// ─── rule card ────────────────────────────────────────────────────────────────

function RoutingRuleCard({
  rule, index, totalRules, industries, onMoveUp, onMoveDown, onMoveModelUp, onMoveModelDown, onSaveIndustry,
}: {
  rule: any; index: number; totalRules: number; industries: any[];
  onMoveUp: () => void; onMoveDown: () => void;
  onMoveModelUp: (i: number) => void; onMoveModelDown: (i: number) => void;
  onSaveIndustry: (updated: any[]) => void;
}) {
  const badge = index === 0 ? "bg-sky-900 text-sky-200"
    : index === 1 ? "bg-violet-900 text-violet-200"
    : "bg-slate-800 text-slate-300";
  const hasIndustry = RULES_WITH_INDUSTRY.includes(rule.name);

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
        <p className="mb-1.5 text-xs uppercase tracking-wide text-slate-500">Default preference (1st = best match)</p>
        <div className="flex flex-wrap gap-1.5">
          {(rule.preference as string[]).map((model: string, mi: number) => (
            <div key={model} className="flex items-center gap-0.5 rounded border border-slate-700 bg-slate-900 pl-2 pr-1 py-1">
              <span className="text-xs font-mono text-slate-200">{mi + 1}. {MODEL_LABELS[model] || model}</span>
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

      {hasIndustry && industries.length > 0 && (
        <IndustrySectionInCard
          ruleName={rule.name}
          industries={industries}
          onSave={onSaveIndustry}
        />
      )}
    </div>
  );
}

// ─── helpers ──────────────────────────────────────────────────────────────────

function saveRoutingRules(rules: any[]) {
  api("/api/admin/routing-rules", {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ rules }),
  }).catch(() => {});
}

function saveIndustryRules(industries: any[]) {
  const body: Record<string, Record<string, string[]>> = {};
  for (const row of industries) {
    body[row.id] = {
      TECHNICAL: row.TECHNICAL || [],
      GENERAL: row.GENERAL || [],
    };
  }
  api("/api/admin/routing-rules/industry", {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  }).catch(() => {});
}

// ─── page ─────────────────────────────────────────────────────────────────────

export function ModelRoute({ t }: { t: Record<string, string> }) {
  const [routingRules, setRoutingRules] = useState<any[]>([]);
  const [routingLoaded, setRoutingLoaded] = useState(false);
  const [routingNote, setRoutingNote] = useState("");
  const [industries, setIndustries] = useState<any[]>([]);

  useEffect(() => {
    api("/api/admin/routing-rules")
      .then((body) => { setRoutingRules(body.rules || []); setRoutingNote(body.note || ""); setRoutingLoaded(true); })
      .catch((err) => { setRoutingNote(String(err.message || err)); setRoutingLoaded(true); });
    api("/api/admin/routing-rules/industry")
      .then((body) => setIndustries(body.industries || []))
      .catch(() => {});
  }, []);

  function handleSaveIndustry(updated: any[]) {
    setIndustries(updated);
    saveIndustryRules(updated);
  }

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <div>
        <p className="text-base font-semibold text-white">{t.routing || "Model Route"}</p>
        <p className="mt-1 text-xs text-slate-400">
          Rule Engine — Model Routing. TECHNICAL and GENERAL rules support per-industry model preference.
        </p>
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
          industries={industries}
          onSaveIndustry={handleSaveIndustry}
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
        <div className="flex gap-2">
          <button
            type="button"
            className={"rounded border border-slate-700 px-3 py-1.5 text-xs text-slate-300 " + hoverSlate}
            onClick={() => {
              api("/api/admin/routing-rules/reset", { method: "PUT" })
                .then((body) => { setRoutingRules(body.rules || []); setRoutingNote("Rules reset to code defaults."); })
                .catch((err) => setRoutingNote(String(err.message || err)));
            }}
          >
            Reset rules to defaults
          </button>
          <button
            type="button"
            className={"rounded border border-slate-700 px-3 py-1.5 text-xs text-slate-300 " + hoverSlate}
            onClick={() => {
              api("/api/admin/routing-rules/industry/reset", { method: "PUT" })
                .then((body) => { setIndustries(body.industries || []); setRoutingNote("Industry preferences reset to code defaults."); })
                .catch((err) => setRoutingNote(String(err.message || err)));
            }}
          >
            Reset industry to defaults
          </button>
        </div>
      )}
    </div>
  );
}
