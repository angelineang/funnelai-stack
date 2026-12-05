import { useEffect, useState, type DragEvent, type ReactNode } from "react";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";

const MODEL_LABELS: Record<string, string> = {
  openai: "ChatGPT", claude: "Claude", gemini: "Gemini", grok: "Grok",
  deepseek: "DeepSeek", qwen: "Qwen", llama: "Llama",
};
const ALL_MODELS = ["claude", "openai", "gemini", "grok", "deepseek", "qwen", "llama"];
const DEFAULT_ORDER = ["PHOTO", "CHINESE", "INDUSTRY"];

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
  rule, onMoveModelUp, onMoveModelDown,
}: {
  rule: any;
  onMoveModelUp: (i: number) => void; onMoveModelDown: (i: number) => void;
}) {
  const badge = "bg-sky-900 text-sky-200";
  return (
    <div className="rounded-xl border border-slate-700 bg-[#101626] p-4">
      <div className="min-w-0">
        <div className="flex items-center gap-2">
          <span className={`rounded px-2 py-0.5 text-xs font-mono font-semibold ${badge}`}>{rule.name}</span>
        </div>
        <p className="mt-1 text-sm text-slate-300">{rule.description}</p>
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

function StageFrame({
  label, dragging, active, onHandleDragStart, onDragEnd, onDragOver, onDrop, children,
}: {
  label: string;
  dragging: boolean;
  active: boolean;
  onHandleDragStart: (event: DragEvent) => void;
  onDragEnd: () => void;
  onDragOver: (event: DragEvent) => void;
  onDrop: () => void;
  children: ReactNode;
}) {
  return (
    <div
      onDragOver={onDragOver}
      onDrop={onDrop}
      className={"rounded-xl " + (active ? "ring-2 ring-teal-500" : "") + (dragging ? " opacity-60" : "")}
    >
      <div className="mb-1 flex items-center gap-2 px-1">
        <button
          type="button"
          draggable
          onDragStart={onHandleDragStart}
          onDragEnd={onDragEnd}
          aria-label={"Drag " + label}
          className="cursor-grab rounded px-1.5 py-1 text-sm tracking-tighter text-slate-400 hover:bg-slate-800 hover:text-slate-200 active:cursor-grabbing"
        >
          ::
        </button>
        <span className="text-xs font-semibold uppercase tracking-wide text-slate-400">{label}</span>
      </div>
      {children}
    </div>
  );
}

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
  const [order, setOrder] = useState<string[]>(DEFAULT_ORDER);
  const [dragging, setDragging] = useState("");
  const [dragOver, setDragOver] = useState("");
  const [routingLoaded, setRoutingLoaded] = useState(false);
  const [industries, setIndustries] = useState<any[]>([]);
  const [note, setNote] = useState("");

  useEffect(() => {
    api("/api/admin/routing-rules")
      .then((b) => {
        setRoutingRules(b.rules || []);
        if (Array.isArray(b.order) && b.order.length > 0) setOrder(b.order);
        setRoutingLoaded(true);
      })
      .catch(() => setRoutingLoaded(true));
    api("/api/admin/routing-rules/industry")
      .then((b) => setIndustries(b.industries || []))
      .catch(() => {});
  }, []);

  const techRule = routingRules.find((r: any) => r.name === "TECHNICAL");
  const genRule  = routingRules.find((r: any) => r.name === "GENERAL");

  function saveOrder(next: string[]) {
    setOrder(next);
    api("/api/admin/routing-rules", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ order: next }),
    }).then(() => setNote(t.routingSaved || "Order saved."))
      .catch(() => setNote(t.routingSaveFailed || "Could not save the order."));
  }

  function dropOn(target: string) {
    const from = dragging;
    setDragging("");
    setDragOver("");
    if (!from || from === target) return;
    const next = order.slice();
    const fromIndex = next.indexOf(from);
    const toIndex = next.indexOf(target);
    if (fromIndex < 0 || toIndex < 0) return;
    next.splice(fromIndex, 1);
    next.splice(toIndex, 0, from);
    saveOrder(next);
  }

  function moveGlobalModel(ruleName: string, modelIndex: number, dir: 1 | -1) {
    const rule = routingRules.find((r: any) => r.name === ruleName);
    if (!rule) return;
    const pref: string[] = rule.preference.slice();
    [pref[modelIndex + dir], pref[modelIndex]] = [pref[modelIndex], pref[modelIndex + dir]];
    const next = routingRules.map((r: any) => r.name === ruleName ? { ...r, preference: pref } : r);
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
          {t.routingHint || "Photo and Chinese are checked before the company industry. Drag a card to put industry first, or to place Photo or Chinese under industry. The order is saved. Technical and general questions stay last."}
        </p>
        {note && <p className="mt-1 text-xs text-amber-400">{note}</p>}
      </div>

      {!routingLoaded && <p className="text-sm text-slate-400">Loading…</p>}

      {order.map((stage) => {
        const frame = (label: string, body: ReactNode) => (
          <StageFrame
            key={stage}
            label={label}
            dragging={dragging === stage}
            active={dragOver === stage && dragging !== stage}
            onHandleDragStart={(event) => {
              event.dataTransfer.setData("text/plain", stage);
              event.dataTransfer.effectAllowed = "move";
              setDragging(stage);
            }}
            onDragEnd={() => { setDragging(""); setDragOver(""); }}
            onDragOver={(event) => { event.preventDefault(); setDragOver(stage); }}
            onDrop={() => dropOn(stage)}
          >
            {body}
          </StageFrame>
        );
        if (stage === "INDUSTRY") {
          return frame(t.routingIndustry || "Industry", (
            <div className="rounded-xl border border-slate-700 p-1">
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
          ));
        }
        const rule = routingRules.find((r: any) => r.name === stage);
        if (!rule) return null;
        return frame(stage, (
          <GlobalRuleCard
            rule={rule}
            onMoveModelUp={(mi) => moveGlobalModel(stage, mi, -1)}
            onMoveModelDown={(mi) => moveGlobalModel(stage, mi, 1)}
          />
        ));
      })}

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
                .then((b) => {
                  setRoutingRules(b.rules || []);
                  setOrder(Array.isArray(b.order) && b.order.length > 0 ? b.order : DEFAULT_ORDER);
                  setNote("Rules reset to defaults.");
                })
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
