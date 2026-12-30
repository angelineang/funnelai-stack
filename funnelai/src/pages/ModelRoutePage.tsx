import { useEffect, useState, type ReactNode } from "react";
import { SkeletonRows } from "../components/Skeleton";
import { api } from "../lib/api";
import { EngineLogo } from "../components/EngineLogo";
import { hoverSlate } from "../lib/hover";

const MODEL_LABELS: Record<string, string> = {
  openai: "ChatGPT", claude: "Claude", gemini: "Gemini", grok: "Grok",
  deepseek: "DeepSeek", qwen: "Qwen", llama: "Llama",
  "muse-spark": "Muse Spark", "muse-ember": "Muse Ember",
};
const ALL_MODELS = ["claude", "openai", "gemini", "grok", "deepseek", "qwen", "llama", "muse-spark", "muse-ember"];
const DETAIL_STAGES = ["PHOTO", "CHINESE", "TECHNICAL", "GENERAL"] as const;

type StageName = (typeof DETAIL_STAGES)[number];

type StageLearning = {
  defaultOrder?: string[];
  learnedOrder?: string[];
  learningActive?: boolean;
  botUses?: "learned" | "default";
  learnedRanking?: string;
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
          <span className="flex items-center gap-1.5"><span>{mi + 1}.</span><EngineLogo id={model} name={modelLabel(model)} className="h-3.5 w-3.5" /><span>{modelLabel(model)}</span></span>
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

function sameOrder(a: string[], b: string[]) {
  if (a.length !== b.length) return false;
  for (let i = 0; i < a.length; i++) {
    if (a[i] !== b[i]) return false;
  }
  return true;
}

function StageDetail({
  stage,
  industry,
  learning,
  t,
  onSaveDefault,
}: {
  stage: StageName;
  industry: IndustryRow;
  learning: StageLearning | undefined;
  t: Record<string, string>;
  onSaveDefault: (next: string[]) => Promise<void> | void;
}) {
  const [showDefault, setShowDefault] = useState(false);
  const [showLearned, setShowLearned] = useState(false);
  const [saving, setSaving] = useState(false);
  const savedOrder = learning?.defaultOrder
    || (stage === "TECHNICAL" || stage === "GENERAL" ? industry[stage] : undefined)
    || ALL_MODELS.slice();
  const [draftOrder, setDraftOrder] = useState<string[]>(() => savedOrder.slice());
  const learnedOrder = learning?.learnedOrder || savedOrder;
  const botUses = learning?.botUses || "default";
  const learningActive = !!learning?.learningActive;
  const dirty = !sameOrder(draftOrder, savedOrder);

  useEffect(() => {
    setDraftOrder(savedOrder.slice());
  }, [industry.id, stage, savedOrder.join("|")]);

  async function saveCard() {
    if (!dirty || saving) return;
    setSaving(true);
    try {
      await onSaveDefault(draftOrder.slice());
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="rounded-xl border border-slate-700 bg-[#101626] p-4">
      <div className="mb-3 flex flex-wrap items-start justify-between gap-2">
        <div className="min-w-0">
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
        <button
          type="button"
          disabled={!dirty || saving}
          onClick={() => { void saveCard(); }}
          className={"inline-flex items-center rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-1.5 text-xs font-medium font-bold text-[#1a1206] disabled:opacity-50 "}
        >
          {saving ? (t.actionWorking || "Saving…") : (t.save || "Save")}
        </button>
      </div>

      <div className="space-y-2">
        <OrderChoice
          id={`${industry.id}-${stage}-default`}
          label={t.routingDefaultOrder || "Your default order"}
          checked={botUses === "default"}
          expanded={showDefault}
          onToggleExpand={() => setShowDefault((v) => !v)}
          badge={botUses === "default" ? (t.routingBotUsesNow || "Bot uses this now") : undefined}
          meta={t.routingDefaultHint || "Drag models after you expand, then Save this card."}
        >
          <ModelOrderList models={draftOrder} onChange={setDraftOrder} />
          {dirty && (
            <p className="mt-2 text-xs text-amber-300/90">
              {t.routingUnsaved || "Unsaved changes — click Save on this card."}
            </p>
          )}
        </OrderChoice>

        <OrderChoice
          id={`${industry.id}-${stage}-learned`}
          label={t.routingLearnedOrder || "Current learned order"}
          checked={botUses === "learned"}
          expanded={showLearned}
          onToggleExpand={() => setShowLearned((v) => !v)}
          badge={botUses === "learned" ? (t.routingBotUsesNow || "Bot uses this now") : undefined}
          meta={learningActive
            ? `${t.routingLastRearranged || "Last rearranged"}: ${formatWhen(learning?.lastRearranged)} · Beta-mean board (live pick uses Thompson)`
            : (t.routingLearningIdle || "Learning starts after the first rated reply for a model on this rule.")}
        >
          <ModelOrderList models={learnedOrder} readOnly />
        </OrderChoice>
      </div>
    </div>
  );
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
  async function saveSharedPreference(stage: "PHOTO" | "CHINESE", preference: string[]) {
    const next = routingRules.map((r: any) => r.name === stage ? { ...r, preference } : r);
    await api("/api/admin/routing-rules", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ rules: next }),
    });
    onRulesSaved(next);
    onNote(t.routingSaved || "Order saved.");
  }

  async function saveIndustryPrefs(prefs: { TECHNICAL: string[]; GENERAL: string[] }) {
    const body = { [industry.id]: { TECHNICAL: prefs.TECHNICAL, GENERAL: prefs.GENERAL } };
    const b = await api("/api/admin/routing-rules/industry", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    onIndustrySaved(b.industries || []);
    onNote(t.routingSaved || "Order saved.");
  }

  async function onSaveDefault(stage: StageName, next: string[]) {
    try {
      if (stage === "PHOTO" || stage === "CHINESE") {
        await saveSharedPreference(stage, next);
        return;
      }
      const technical = stage === "TECHNICAL" ? next : (industry.TECHNICAL || ALL_MODELS.slice());
      const general = stage === "GENERAL" ? next : (industry.GENERAL || ALL_MODELS.slice());
      await saveIndustryPrefs({ TECHNICAL: technical, GENERAL: general });
    } catch {
      onNote(t.routingSaveFailed || "Could not save the order.");
      throw new Error("save-failed");
    }
  }

  const live = industry;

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
              : (t.routingLearningOff || "Still on your default order. Learning starts after the first staff rating.")}
          </p>
          <p className="mt-1 text-xs text-slate-500">
            {(t.routingLastRearranged || "Last rearranged") + ": " + formatWhen(industry.lastRearranged)}
          </p>
        </div>
      </div>

      {DETAIL_STAGES.map((stage) => {
        const learning = live.stages?.[stage];
        const patched: StageLearning = { ...(learning || {}) };
        if (stage === "PHOTO" || stage === "CHINESE") {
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
            onSaveDefault={(next) => onSaveDefault(stage, next)}
          />
        );
      })}
    </div>
  );
}

// ─── page ─────────────────────────────────────────────────────────────────────

export function ModelRoute({ t }: { t: Record<string, string> }) {
  const [routingRules, setRoutingRules] = useState<any[]>([]);
  const [routingLoaded, setRoutingLoaded] = useState(false);
  const [industries, setIndustries] = useState<IndustryRow[]>([]);
  const [initialLoading, setInitialLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [note, setNote] = useState("");

  function loadIndustries() {
    return api("/api/admin/routing-rules/industry")
      .then((b) => setIndustries(b.industries || []))
      .catch((err) => setLoadError(err instanceof Error ? err.message : String(err)))
      .finally(() => setInitialLoading(false));
  }

  function loadRouting() {
    return api("/api/admin/routing-rules")
      .then((b) => setRoutingRules(b.rules || []))
      .catch((err) => setLoadError(err instanceof Error ? err.message : String(err)))
      .finally(() => setRoutingLoaded(true));
  }

  useEffect(() => {
    void loadRouting();
    void loadIndustries();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const selected = selectedId ? industries.find((row) => row.id === selectedId) || null : null;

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
          {t.routingHint || "Open an industry to edit Photo, Chinese, technical, and general model order — default and learned."}
        </p>
        {note && <p className="mt-1 text-xs text-amber-400">{note}</p>}
      </div>

      {loadError && !initialLoading && (
        <p className="flex flex-wrap items-center gap-3 text-sm text-red-300">
          <span>{loadError}</span>
          <button type="button" className={"rounded border border-slate-700 px-3 py-1.5 text-xs text-slate-200 " + hoverSlate}
            onClick={() => { setLoadError(""); if (industries.length === 0) setInitialLoading(true); setRoutingLoaded(false); void loadRouting(); void loadIndustries(); }}>
            {t.retry || "Retry"}
          </button>
        </p>
      )}
      {(initialLoading || !routingLoaded) && industries.length === 0 ? (
        <SkeletonRows count={6} />
      ) : industries.length === 0 && !loadError ? (
        <p className="text-sm text-slate-400">{t.routingEmpty || "No industries yet."}</p>
      ) : (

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
                  {row.usesGlobalDefault && (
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
      )}

      {routingLoaded && !initialLoading && industries.length > 0 && (
        <div className="flex gap-2">
          <button type="button"
            className={"rounded border border-slate-700 px-3 py-1.5 text-xs text-slate-300 " + hoverSlate}
            onClick={() =>
              api("/api/admin/routing-rules/reset", { method: "PUT" })
                .then((b) => {
                  setRoutingRules(b.rules || []);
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
