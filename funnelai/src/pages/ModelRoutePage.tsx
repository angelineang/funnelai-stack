import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";

const MODEL_LABELS: Record<string, string> = {
  openai: "ChatGPT", claude: "Claude", gemini: "Gemini", grok: "Grok",
  deepseek: "DeepSeek", qwen: "Qwen", llama: "Llama",
};
const ALL_MODELS = ["claude", "openai", "gemini", "grok", "deepseek", "qwen", "llama"];

// ─── reorderable model preference list ───────────────────────────────────────

function ModelOrderList({
  models,
  onChange,
}: {
  models: string[];
  onChange: (next: string[]) => void;
}) {
  return (
    <div className="flex flex-wrap gap-1.5">
      {models.map((model, mi) => (
        <div key={model} className="flex items-center gap-0.5 rounded border border-slate-700 bg-slate-900 pl-2 pr-1 py-1">
          <span className="text-xs font-mono text-slate-200">{mi + 1}. {MODEL_LABELS[model] || model}</span>
          <div className="ml-1 flex flex-col">
            <button type="button" disabled={mi === 0}
              onClick={() => { const n = models.slice(); [n[mi - 1], n[mi]] = [n[mi], n[mi - 1]]; onChange(n); }}
              className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▲</button>
            <button type="button" disabled={mi === models.length - 1}
              onClick={() => { const n = models.slice(); [n[mi], n[mi + 1]] = [n[mi + 1], n[mi]]; onChange(n); }}
              className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▼</button>
          </div>
        </div>
      ))}
    </div>
  );
}

// ─── PHOTO / CHINESE global rule card ────────────────────────────────────────

function GlobalRuleCard({
  rule, index, totalRules, onMoveUp, onMoveDown, onMoveModelUp, onMoveModelDown,
}: {
  rule: any; index: number; totalRules: number;
  onMoveUp: () => void; onMoveDown: () => void;
  onMoveModelUp: (i: number) => void; onMoveModelDown: (i: number) => void;
}) {
  const badge = "bg-sky-900 text-sky-200";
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
            className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-300 disabled:opacity-30 hover:bg-slate-700">↑</button>
          <button type="button" disabled={index === totalRules - 1} onClick={onMoveDown}
            className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-300 disabled:opacity-30 hover:bg-slate-700">↓</button>
        </div>
      </div>
      <div className="mt-3">
        <p className="mb-1.5 text-xs uppercase tracking-wide text-slate-500">Model preference</p>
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
    </div>
  );
}

// ─── industry card ────────────────────────────────────────────────────────────

function IndustryCard({
  row,
  onSave,
}: {
  row: any;
  onSave: (updated: { TECHNICAL: string[]; GENERAL: string[] }) => void;
}) {
  const [technical, setTechnical] = useState<string[]>(row.TECHNICAL || ALL_MODELS.slice());
  const [general, setGeneral] = useState<string[]>(row.GENERAL || ALL_MODELS.slice());
  const [dirty, setDirty] = useState(false);

  useEffect(() => {
    setTechnical(row.TECHNICAL || ALL_MODELS.slice());
    setGeneral(row.GENERAL || ALL_MODELS.slice());
    setDirty(false);
  }, [row]);

  function save() {
    onSave({ TECHNICAL: technical, GENERAL: general });
    setDirty(false);
  }

  function reset() {
    setTechnical(row.TECHNICAL || ALL_MODELS.slice());
    setGeneral(row.GENERAL || ALL_MODELS.slice());
    setDirty(false);
  }

  return (
    <div className="rounded-xl border border-slate-700 bg-[#101626] p-4">
      <div className="mb-3 flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className="rounded bg-teal-900 px-2 py-0.5 text-xs font-semibold text-teal-200">{row.label}</span>
          {row.usesGlobalDefault && <span className="text-xs text-slate-500">inherits global default</span>}
        </div>
        {dirty && (
          <div className="flex gap-1.5">
            <button type="button" onClick={save}
              className={"rounded bg-teal-700 px-2 py-1 text-xs text-white " + hoverTeal}>Save</button>
            <button type="button" onClick={reset}
              className={"rounded bg-slate-800 px-2 py-1 text-xs text-slate-300 " + hoverSlate}>Cancel</button>
          </div>
        )}
      </div>

      <div className="space-y-3">
        <div>
          <p className="mb-1.5 text-xs uppercase tracking-wide text-slate-500">Technical questions</p>
          <ModelOrderList models={technical} onChange={(n) => { setTechnical(n); setDirty(true); }} />
        </div>
        <div>
          <p className="mb-1.5 text-xs uppercase tracking-wide text-slate-500">General questions</p>
          <ModelOrderList models={general} onChange={(n) => { setGeneral(n); setDirty(true); }} />
        </div>
      </div>
    </div>
  );
}

// ─── default fallback card (TECHNICAL + GENERAL global rules) ─────────────────

function DefaultFallbackCard({
  techRule,
  genRule,
  onMoveModelUp,
  onMoveModelDown,
}: {
  techRule: any;
  genRule: any;
  onMoveModelUp: (ruleName: string, i: number) => void;
  onMoveModelDown: (ruleName: string, i: number) => void;
}) {
  if (!techRule && !genRule) return null;
  return (
    <div className="rounded-xl border border-slate-600 bg-[#0d1220] p-4">
      <div className="mb-3 flex items-center gap-2">
        <span className="rounded bg-slate-700 px-2 py-0.5 text-xs font-semibold text-slate-300">Default</span>
        <span className="text-xs text-slate-500">Used when company has no industry set</span>
      </div>
      {techRule && (
        <div className="mb-3">
          <p className="mb-1.5 text-xs uppercase tracking-wide text-slate-500">Technical questions</p>
          <div className="flex flex-wrap gap-1.5">
            {(techRule.preference as string[]).map((model: string, mi: number) => (
              <div key={model} className="flex items-center gap-0.5 rounded border border-slate-700 bg-slate-900 pl-2 pr-1 py-1">
                <span className="text-xs font-mono text-slate-200">{mi + 1}. {MODEL_LABELS[model] || model}</span>
                <div className="ml-1 flex flex-col">
                  <button type="button" disabled={mi === 0} onClick={() => onMoveModelUp("TECHNICAL", mi)}
                    className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▲</button>
                  <button type="button" disabled={mi === (techRule.preference as string[]).length - 1} onClick={() => onMoveModelDown("TECHNICAL", mi)}
                    className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▼</button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
      {genRule && (
        <div>
          <p className="mb-1.5 text-xs uppercase tracking-wide text-slate-500">General questions</p>
          <div className="flex flex-wrap gap-1.5">
            {(genRule.preference as string[]).map((model: string, mi: number) => (
              <div key={model} className="flex items-center gap-0.5 rounded border border-slate-700 bg-slate-900 pl-2 pr-1 py-1">
                <span className="text-xs font-mono text-slate-200">{mi + 1}. {MODEL_LABELS[model] || model}</span>
                <div className="ml-1 flex flex-col">
                  <button type="button" disabled={mi === 0} onClick={() => onMoveModelUp("GENERAL", mi)}
                    className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▲</button>
                  <button type="button" disabled={mi === (genRule.preference as string[]).length - 1} onClick={() => onMoveModelDown("GENERAL", mi)}
                    className="text-[9px] leading-none text-slate-400 hover:text-teal-200 disabled:opacity-20">▼</button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

// ─── helpers ──────────────────────────────────────────────────────────────────

function saveRules(rules: any[]) {
  api("/api/admin/routing-rules", {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ rules }),
  }).catch(() => {});
}

// ─── page ─────────────────────────────────────────────────────────────────────

export function ModelRoute({ t }: { t: Record<string, string> }) {
  const [routingRules, setRoutingRules] = useState<any[]>([]);
  const [routingLoaded, setRoutingLoaded] = useState(false);
  const [industries, setIndustries] = useState<any[]>([]);
  const [note, setNote] = useState("");

  useEffect(() => {
    api("/api/admin/routing-rules")
      .then((b) => { setRoutingRules(b.rules || []); setRoutingLoaded(true); })
      .catch(() => setRoutingLoaded(true));
    api("/api/admin/routing-rules/industry")
      .then((b) => setIndustries(b.industries || []))
      .catch(() => {});
  }, []);

  // Split rules: photo/chinese go on top; technical/general become the Default card
  const globalRules = routingRules.filter((r: any) => r.name !== "TECHNICAL" && r.name !== "GENERAL");
  const techRule = routingRules.find((r: any) => r.name === "TECHNICAL");
  const genRule  = routingRules.find((r: any) => r.name === "GENERAL");

  function moveGlobalRule(index: number, dir: 1 | -1) {
    const idx = routingRules.indexOf(globalRules[index]);
    const next = routingRules.slice();
    [next[idx + dir], next[idx]] = [next[idx], next[idx + dir]];
    setRoutingRules(next);
    saveRules(next);
  }

  function moveGlobalModel(ruleIndex: number, modelIndex: number, dir: 1 | -1) {
    const rule = globalRules[ruleIndex];
    const pref: string[] = rule.preference.slice();
    [pref[modelIndex + dir], pref[modelIndex]] = [pref[modelIndex], pref[modelIndex + dir]];
    const next = routingRules.map((r: any) => r.name === rule.name ? { ...r, preference: pref } : r);
    setRoutingRules(next);
    saveRules(next);
  }

  function moveDefaultModel(ruleName: string, modelIndex: number, dir: 1 | -1) {
    const next = routingRules.map((r: any) => {
      if (r.name !== ruleName) return r;
      const pref: string[] = r.preference.slice();
      [pref[modelIndex + dir], pref[modelIndex]] = [pref[modelIndex], pref[modelIndex + dir]];
      return { ...r, preference: pref };
    });
    setRoutingRules(next);
    saveRules(next);
  }

  function saveIndustry(industryId: string, prefs: { TECHNICAL: string[]; GENERAL: string[] }) {
    setIndustries((prev) => prev.map((r) => r.id === industryId ? { ...r, ...prefs, usesGlobalDefault: false } : r));
    const body: Record<string, Record<string, string[]>> = { [industryId]: { TECHNICAL: prefs.TECHNICAL, GENERAL: prefs.GENERAL } };
    api("/api/admin/routing-rules/industry", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    }).catch(() => {});
  }

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <div>
        <p className="text-base font-semibold text-white">{t.routing || "Model Route"}</p>
        <p className="mt-1 text-xs text-slate-400">
          PHOTO and CHINESE are global rules. Each industry has its own TECHNICAL and GENERAL model preference.
        </p>
        {note && <p className="mt-1 text-xs text-amber-400">{note}</p>}
      </div>

      {!routingLoaded && <p className="text-sm text-slate-400">Loading…</p>}

      {/* PHOTO and CHINESE global rule cards */}
      {globalRules.map((rule: any, i: number) => (
        <GlobalRuleCard
          key={rule.name}
          rule={rule}
          index={i}
          totalRules={globalRules.length}
          onMoveUp={() => moveGlobalRule(i, -1)}
          onMoveDown={() => moveGlobalRule(i, 1)}
          onMoveModelUp={(mi) => moveGlobalModel(i, mi, -1)}
          onMoveModelDown={(mi) => moveGlobalModel(i, mi, 1)}
        />
      ))}

      {/* Per-industry cards */}
      {industries.length > 0 && (
        <div className="rounded-xl border border-slate-700 p-1">
          <p className="px-3 py-2 text-xs font-semibold uppercase tracking-wide text-slate-400">Industry routing</p>
          <div className="space-y-3 p-2">
            {industries.map((row: any) => (
              <IndustryCard
                key={row.id}
                row={row}
                onSave={(prefs) => saveIndustry(row.id, prefs)}
              />
            ))}
          </div>
        </div>
      )}

      {/* Default fallback card */}
      {routingLoaded && (techRule || genRule) && (
        <DefaultFallbackCard
          techRule={techRule}
          genRule={genRule}
          onMoveModelUp={(name, mi) => moveDefaultModel(name, mi, -1)}
          onMoveModelDown={(name, mi) => moveDefaultModel(name, mi, 1)}
        />
      )}

      {/* Reset buttons */}
      {routingLoaded && (
        <div className="flex gap-2">
          <button type="button"
            className={"rounded border border-slate-700 px-3 py-1.5 text-xs text-slate-300 " + hoverSlate}
            onClick={() =>
              api("/api/admin/routing-rules/reset", { method: "PUT" })
                .then((b) => { setRoutingRules(b.rules || []); setNote("Rules reset to defaults."); })
                .catch(() => {})
            }>
            Reset rules
          </button>
          <button type="button"
            className={"rounded border border-slate-700 px-3 py-1.5 text-xs text-slate-300 " + hoverSlate}
            onClick={() =>
              api("/api/admin/routing-rules/industry/reset", { method: "PUT" })
                .then((b) => { setIndustries(b.industries || []); setNote("Industry preferences reset to defaults."); })
                .catch(() => {})
            }>
            Reset industries
          </button>
        </div>
      )}
    </div>
  );
}
