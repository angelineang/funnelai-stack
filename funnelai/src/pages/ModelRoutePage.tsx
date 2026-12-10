import { useEffect, useState, type DragEvent, type ReactNode } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

const MODEL_LABELS: Record<string, string> = {
  openai: "ChatGPT", claude: "Claude", gemini: "Gemini", grok: "Grok",
  deepseek: "DeepSeek", qwen: "Qwen", llama: "Llama",
};
const ALL_MODELS = ["claude", "openai", "gemini", "grok", "deepseek", "qwen", "llama"];
const DEFAULT_ORDER = ["PHOTO", "CHINESE", "INDUSTRY"];
const DETAIL_STAGES = ["PHOTO", "CHINESE", "TECHNICAL", "GENERAL"] as const;

type StageName = (typeof DETAIL_STAGES)[number];

type StageLearning = {
  defaultOrder?: string[];
  learnedOrder?: string[];
  learningActive?: boolean;
  botUses?: "learned" | "default";
  lastRearranged?: string | null;
  minScored?: number;
};

type IndustryRow = {
  id: string;
  label: string;
  TECHNICAL?: string[];
  GENERAL?: string[];
  usesGlobalDefault?: boolean;
  learningActive?: boolean;
  botUses?: "learned" | "default";
  lastRearranged?: string | null;
  stages?: Partial<Record<StageName, StageLearning>>;
};

const MODEL_DRAG = "application/x-model-order";

function modelLabel(model: string) {
  return MODEL_LABELS[model] || model;
}

function formatWhen(iso: string | null | undefined) {
  if (!iso) return "—";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" });
}

function stageTitle(stage: StageName, t: Record<string, string>) {
  if (stage === "PHOTO") return t.routingPhoto || "Photo";
  if (stage === "CHINESE") return t.routingChinese || "Chinese";
  if (stage === "TECHNICAL") return t.routingTechnical || "Technical questions";
  return t.routingGeneral || "General questions";
}

function stageHint(stage: StageName) {
  if (stage === "PHOTO" || stage === "CHINESE") {
    return "Shared for every industry. Learned order still uses this industry’s scores.";
  }
  return "Order for this industry.";
}

// ─── reorderable model preference list ───────────────────────────────────────

function ModelOrderList({
  models,
  onChange,
  readOnly,
}: {
  models: string[];
  onChange?: (next: string[]) => void;
  readOnly?: boolean;
}) {
  const [dragging, setDragging] = useState("");
  const [over, setOver] = useState("");

  function dropOn(target: string) {
    if (readOnly || !onChange) return;
    const from = dragging;
    setDragging("");
    setOver("");
    if (!from || from === target) return;
    const next = models.slice();
    const fromIndex = next.indexOf(from);
    const toIndex = next.indexOf(target);
    if (fromIndex < 0 || toIndex < 0) return;
    next.splice(fromIndex, 1);
    next.splice(toIndex, 0, from);
    onChange(next);
  }

  return (
    <div className="flex flex-wrap gap-1.5">
      {models.map((model, mi) => (
        <div
          key={model}
          draggable={!readOnly}
          title={readOnly ? undefined : "Drag to change the order"}
          onDragStart={(event) => {
            if (readOnly) return;
            event.stopPropagation();
            event.dataTransfer.setData(MODEL_DRAG, model);
            event.dataTransfer.effectAllowed = "move";
            setDragging(model);
          }}
          onDragEnd={() => { setDragging(""); setOver(""); }}
          onDragOver={(event) => {
            if (readOnly) return;
            if (!Array.from(event.dataTransfer.types).includes(MODEL_DRAG)) return;
            event.preventDefault();
            event.stopPropagation();
            setOver(model);
          }}
          onDrop={(event) => {
            if (readOnly) return;
            if (!Array.from(event.dataTransfer.types).includes(MODEL_DRAG)) return;
            event.preventDefault();
            event.stopPropagation();
            dropOn(model);
          }}
          className={"rounded border px-2 py-1 text-xs font-mono text-slate-200 "
            + (readOnly ? "cursor-default border-slate-700 bg-slate-950 " : "cursor-grab border-slate-700 bg-slate-900 active:cursor-grabbing ")
            + (dragging === model ? "opacity-50 " : "")
            + (over === model && dragging !== model ? "border-teal-400" : "")}
        >
          {mi + 1}. {modelLabel(model)}
        </div>
      ))}
    </div>
  );
}

// ─── default / learned expandable checkbox rows ──────────────────────────────

function OrderChoice({
  id,
  label,
  checked,
  expanded,
  onToggleExpand,
  badge,
  meta,
  children,
}: {
  id: string;
  label: string;
  checked: boolean;
  expanded: boolean;
  onToggleExpand: () => void;
  badge?: string;
  meta?: string;
  children: ReactNode;
}) {
  return (
    <div className={"rounded-lg border " + (checked ? "border-teal-600/70 bg-teal-950/20" : "border-slate-700 bg-[#0d1220]")}>
      <div className="flex items-start gap-2 px-3 py-2.5">
        <input
          id={id}
          type="checkbox"
          checked={checked}
          readOnly
          tabIndex={-1}
          className="mt-1 h-3.5 w-3.5 accent-teal-500"
          aria-label={label}
        />
        <div className="min-w-0 flex-1">
          <label htmlFor={id} className="block text-sm text-slate-200">
            {label}
            {badge && (
              <span className="ml-2 rounded bg-teal-900 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-teal-200">
                {badge}
              </span>
            )}
          </label>
          {meta && <p className="mt-0.5 text-xs text-slate-500">{meta}</p>}
        </div>
        <button
          type="button"
          onClick={onToggleExpand}
          className={"shrink-0 rounded border border-slate-600 px-2 py-1 text-xs text-slate-300 " + hoverSlate}
          aria-expanded={expanded}
        >
          {expanded ? "Collapse" : "Expand"}
        </button>
      </div>
      {expanded && <div className="border-t border-slate-800 px-3 py-3">{children}</div>}
    </div>
  );
}

function StageDetail({
  stage,
  industry,
  learning,
  t,
  onDefaultChange,
}: {
  stage: StageName;
  industry: IndustryRow;
  learning: StageLearning | undefined;
  t: Record<string, string>;
  onDefaultChange: (next: string[]) => void;
}) {
  const [showDefault, setShowDefault] = useState(false);
  const [showLearned, setShowLearned] = useState(false);
  const defaultOrder = learning?.defaultOrder
    || (stage === "TECHNICAL" || stage === "GENERAL" ? industry[stage] : undefined)
    || ALL_MODELS.slice();
  const learnedOrder = learning?.learnedOrder || defaultOrder;
  const botUses = learning?.botUses || "default";
  const learningActive = !!learning?.learningActive;

  return (
    <div className="rounded-xl border border-slate-700 bg-[#101626] p-4">
      <div className="mb-3">
        <div className="flex items-center gap-2">
          <span className="rounded bg-slate-800 px-2 py-0.5 text-xs font-semibold text-slate-200">
            {stageTitle(stage, t)}
          </span>
          {(stage === "PHOTO" || stage === "CHINESE") && (
            <span className="text-xs text-slate-500">shared</span>
          )}
        </div>
        <p className="mt-1 text-xs text-slate-500">{stageHint(stage)}</p>
      </div>

      <div className="space-y-2">
        <OrderChoice
          id={`${industry.id}-${stage}-default`}
          label={t.routingDefaultOrder || "Your default order"}
          checked={botUses === "default"}
          expanded={showDefault}
          onToggleExpand={() => setShowDefault((v) => !v)}
          badge={botUses === "default" ? (t.routingBotUsesNow || "Bot uses this now") : undefined}
          meta={t.routingDefaultHint || "Drag models after you expand. Saved for this rule."}
        >
          <ModelOrderList models={defaultOrder} onChange={onDefaultChange} />
        </OrderChoice>

        <OrderChoice
          id={`${industry.id}-${stage}-learned`}
          label={t.routingLearnedOrder || "Current learned order"}
          checked={botUses === "learned"}
          expanded={showLearned}
          onToggleExpand={() => setShowLearned((v) => !v)}
          badge={botUses === "learned" ? (t.routingBotUsesNow || "Bot uses this now") : undefined}
          meta={learningActive
            ? `${t.routingLastRearranged || "Last rearranged"}: ${formatWhen(learning?.lastRearranged)}`
            : (t.routingLearningIdle || `Learning starts after ${learning?.minScored || 20} rated replies per model.`)}
        >
          <ModelOrderList models={learnedOrder} readOnly />
        </OrderChoice>
      </div>
    </div>
  );
}

// ─── stage-order frame on the list page ──────────────────────────────────────

function StageFrame({
  label, dragging, active, onHandleDragStart, onDragEnd, onDragOver, onDrop, children,
}: {
  label: string;
  dragging: boolean;
  active: boolean;
  onHandleDragStart: (event: DragEvent) => void;
  onDragEnd: () => void;
  onDragOver: (event: DragEvent) => void;
  onDrop: (event: DragEvent) => void;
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

// ─── detail view ─────────────────────────────────────────────────────────────

function IndustryDetail({
  industry,
  routingRules,
  t,
  onBack,
  onNote,
  onIndustrySaved,
  onRulesSaved,
}: {
  industry: IndustryRow;
  routingRules: any[];
  t: Record<string, string>;
  onBack: () => void;
  onNote: (msg: string) => void;
  onIndustrySaved: (next: IndustryRow[]) => void;
  onRulesSaved: (next: any[]) => void;
}) {
  function setSharedPreference(stage: "PHOTO" | "CHINESE", preference: string[]) {
    const next = routingRules.map((r: any) => r.name === stage ? { ...r, preference } : r);
    onRulesSaved(next);
    saveRules(next);
    onNote(t.routingSaved || "Order saved.");
  }

  function saveIndustryPrefs(prefs: { TECHNICAL: string[]; GENERAL: string[] }) {
    const body = { [industry.id]: { TECHNICAL: prefs.TECHNICAL, GENERAL: prefs.GENERAL } };
    api("/api/admin/routing-rules/industry", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    }).then((b) => {
      onIndustrySaved(b.industries || []);
      onNote(t.routingSaved || "Order saved.");
    }).catch(() => onNote(t.routingSaveFailed || "Could not save the order."));
  }

  function onDefaultChange(stage: StageName, next: string[]) {
    if (stage === "PHOTO" || stage === "CHINESE") {
      setSharedPreference(stage, next);
      return;
    }
    if (industry.id === "none") {
      const ruleName = stage;
      const nextRules = routingRules.map((r: any) => r.name === ruleName ? { ...r, preference: next } : r);
      onRulesSaved(nextRules);
      saveRules(nextRules);
      onNote(t.routingSaved || "Order saved.");
      return;
    }
    const technical = stage === "TECHNICAL" ? next : (industry.TECHNICAL || ALL_MODELS.slice());
    const general = stage === "GENERAL" ? next : (industry.GENERAL || ALL_MODELS.slice());
    saveIndustryPrefs({ TECHNICAL: technical, GENERAL: general });
  }

  const live = industry; // stages come from last industry fetch; local default edits refresh via parent reload on save

  return (
    <div className="space-y-4">
      <div className="flex items-start gap-3">
        <button
          type="button"
          onClick={onBack}
          className={"rounded border border-slate-700 px-2.5 py-1 text-xs text-slate-300 " + hoverSlate}
        >
          ← {t.routingBack || "Industries"}
        </button>
        <div className="min-w-0 flex-1">
          <p className="text-base font-semibold text-white">{industry.label}</p>
          <p className="mt-1 text-xs text-slate-400">
            {industry.learningActive
              ? (t.routingLearningOn || "Learning is on — bot uses the learned order when a model has enough ratings.")
              : (t.routingLearningOff || "Still on your default order. Learning starts after enough staff ratings.")}
          </p>
          <p className="mt-1 text-xs text-slate-500">
            {(t.routingLastRearranged || "Last rearranged") + ": " + formatWhen(industry.lastRearranged)}
          </p>
        </div>
      </div>

      {DETAIL_STAGES.map((stage) => {
        const learning = live.stages?.[stage];
        // Prefer live rule preference for shared stages after local edit
        const patched: StageLearning = { ...(learning || {}) };
        if (stage === "PHOTO" || stage === "CHINESE") {
          const rule = routingRules.find((r: any) => r.name === stage);
          if (rule?.preference) patched.defaultOrder = rule.preference;
        } else if (industry.id === "none") {
          const rule = routingRules.find((r: any) => r.name === stage);
          if (rule?.preference) patched.defaultOrder = rule.preference;
        } else if (stage === "TECHNICAL" && industry.TECHNICAL) {
          patched.defaultOrder = industry.TECHNICAL;
        } else if (stage === "GENERAL" && industry.GENERAL) {
          patched.defaultOrder = industry.GENERAL;
        }
        return (
          <StageDetail
            key={stage}
            stage={stage}
            industry={industry}
            learning={patched}
            t={t}
            onDefaultChange={(next) => onDefaultChange(stage, next)}
          />
        );
      })}
    </div>
  );
}

// ─── page ─────────────────────────────────────────────────────────────────────

export function ModelRoute({ t }: { t: Record<string, string> }) {
  const [routingRules, setRoutingRules] = useState<any[]>([]);
  const [order, setOrder] = useState<string[]>(DEFAULT_ORDER);
  const [dragging, setDragging] = useState("");
  const [dragOver, setDragOver] = useState("");
  const [routingLoaded, setRoutingLoaded] = useState(false);
  const [industries, setIndustries] = useState<IndustryRow[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [note, setNote] = useState("");

  function loadIndustries() {
    return api("/api/admin/routing-rules/industry")
      .then((b) => setIndustries(b.industries || []))
      .catch(() => {});
  }

  useEffect(() => {
    api("/api/admin/routing-rules")
      .then((b) => {
        setRoutingRules(b.rules || []);
        if (Array.isArray(b.order) && b.order.length > 0) setOrder(b.order);
        setRoutingLoaded(true);
      })
      .catch(() => setRoutingLoaded(true));
    loadIndustries();
  }, []);

  const selected = selectedId ? industries.find((row) => row.id === selectedId) || null : null;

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

  if (selected) {
    return (
      <div className="mx-auto max-w-2xl space-y-4">
        <div>
          <p className="text-base font-semibold text-white">{t.routing || "Model Route"}</p>
          {note && <p className="mt-1 text-xs text-amber-400">{note}</p>}
        </div>
        <IndustryDetail
          industry={selected}
          routingRules={routingRules}
          t={t}
          onBack={() => { setSelectedId(null); loadIndustries(); }}
          onNote={setNote}
          onIndustrySaved={(next) => {
            setIndustries(next);
          }}
          onRulesSaved={setRoutingRules}
        />
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <div>
        <p className="text-base font-semibold text-white">{t.routing || "Model Route"}</p>
        <p className="mt-1 text-xs text-slate-400">
          {t.routingHint || "Open an industry to see your default order and the learned order. Drag Photo, Chinese, and Industry cards to change which rule runs first."}
        </p>
        {note && <p className="mt-1 text-xs text-amber-400">{note}</p>}
      </div>

      {!routingLoaded && <p className="text-sm text-slate-400">Loading…</p>}

      {order.map((stage) => {
        if (stage === "INDUSTRY") {
          return (
            <StageFrame
              key={stage}
              label={t.routingIndustry || "Industry"}
              dragging={dragging === stage}
              active={dragOver === stage && dragging !== stage}
              onHandleDragStart={(event) => {
                event.dataTransfer.setData("text/plain", stage);
                event.dataTransfer.effectAllowed = "move";
                setDragging(stage);
              }}
              onDragEnd={() => { setDragging(""); setDragOver(""); }}
              onDragOver={(event) => {
                if (Array.from(event.dataTransfer.types).includes(MODEL_DRAG)) return;
                event.preventDefault();
                setDragOver(stage);
              }}
              onDrop={(event) => {
                if (Array.from(event.dataTransfer.types).includes(MODEL_DRAG)) return;
                dropOn(stage);
              }}
            >
              <div className="overflow-hidden rounded-xl border border-slate-700">
                <table className="w-full text-left text-sm">
                  <thead className="bg-[#0d1220] text-xs uppercase tracking-wide text-slate-500">
                    <tr>
                      <th className="px-3 py-2 font-medium">{t.routingIndustry || "Industry"}</th>
                      <th className="px-3 py-2 font-medium">{t.routingStatus || "Status"}</th>
                      <th className="px-3 py-2 font-medium">{t.routingLastRearranged || "Last rearranged"}</th>
                      <th className="px-3 py-2" />
                    </tr>
                  </thead>
                  <tbody>
                    {industries.map((row) => (
                      <tr
                        key={row.id}
                        className="cursor-pointer border-t border-slate-800 hover:bg-slate-900/60"
                        onClick={() => setSelectedId(row.id)}
                      >
                        <td className="px-3 py-2.5 text-slate-200">
                          {row.label}
                          {row.usesGlobalDefault && row.id !== "none" && (
                            <span className="ml-2 text-xs text-slate-500">inherits default</span>
                          )}
                        </td>
                        <td className="px-3 py-2.5">
                          {row.learningActive ? (
                            <span className="rounded bg-teal-900/80 px-1.5 py-0.5 text-xs text-teal-200">
                              {t.routingLearning || "Learning"}
                            </span>
                          ) : (
                            <span className="rounded bg-slate-800 px-1.5 py-0.5 text-xs text-slate-400">
                              {t.routingDefault || "Default"}
                            </span>
                          )}
                        </td>
                        <td className="px-3 py-2.5 text-xs text-slate-400">{formatWhen(row.lastRearranged)}</td>
                        <td className="px-3 py-2.5 text-right text-slate-500">›</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </StageFrame>
          );
        }
        const rule = routingRules.find((r: any) => r.name === stage);
        if (!rule) return null;
        return (
          <StageFrame
            key={stage}
            label={stageTitle(stage as StageName, t)}
            dragging={dragging === stage}
            active={dragOver === stage && dragging !== stage}
            onHandleDragStart={(event) => {
              event.dataTransfer.setData("text/plain", stage);
              event.dataTransfer.effectAllowed = "move";
              setDragging(stage);
            }}
            onDragEnd={() => { setDragging(""); setDragOver(""); }}
            onDragOver={(event) => {
              if (Array.from(event.dataTransfer.types).includes(MODEL_DRAG)) return;
              event.preventDefault();
              setDragOver(stage);
            }}
            onDrop={(event) => {
              if (Array.from(event.dataTransfer.types).includes(MODEL_DRAG)) return;
              dropOn(stage);
            }}
          >
            <div className="rounded-xl border border-slate-700 bg-[#101626] px-4 py-3">
              <p className="text-sm text-slate-300">{rule.description}</p>
              <p className="mt-2 text-xs text-slate-500">
                {t.routingOpenIndustry || "Open an industry below to edit default vs learned order."}
              </p>
            </div>
          </StageFrame>
        );
      })}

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
                  return loadIndustries();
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
