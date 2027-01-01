import { useEffect, useRef, useState, type FormEvent, type PointerEvent as ReactPointerEvent } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { SkeletonRows } from "../components/Skeleton";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { DisabledHint } from "../components/DisabledHint";
import { isDirty } from "../lib/dirty";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal, hoverTealChip, tealButtonClass } from "../lib/hover";

type Tab = "questions" | "rules";

type QuestionDraft = {
  kind: "question";
  index: number | null;
  id: string;
  field: string;
  label: string;
  required: boolean;
};

type RuleDraft = {
  kind: "rule";
  index: number | null;
  id: string;
  label: string;
  phrases: string;
  required: boolean;
  medical: boolean;
};

type Draft = QuestionDraft | RuleDraft;

function reorderRows<T>(rows: T[], from: number, to: number) {
  if (from === to || from < 0 || to < 0 || from >= rows.length || to >= rows.length) return rows;
  const next = rows.slice();
  const [item] = next.splice(from, 1);
  if (item === undefined) return rows;
  next.splice(to, 0, item);
  return next;
}

function pickKey(kind: "question" | "rule", row: any, index: number) {
  return kind + ":" + (row && row.id ? row.id : index);
}

function questionPayload(rows: any[]) {
  return rows
    .filter((row) => String(row.label || "").trim())
    .map((row) => ({
      id: row.id || "",
      field: row.field || "",
      label: String(row.label).trim(),
      required: !!row.required
    }));
}

function rulePayload(rows: any[]) {
  return rows
    .filter((row) => String(row.phrases || "").trim())
    .map((row) => ({
      id: row.id || "",
      label: String(row.label || "").trim(),
      phrases: String(row.phrases).trim(),
      required: row.required !== false,
      medical: !!row.medical
    }));
}

function mandatoryFilled(draft: Draft) {
  if (draft.kind === "question") return draft.label.trim().length > 0;
  return draft.phrases.trim().length > 0;
}

function rowIndexAt(clientY: number) {
  const nodes = document.querySelectorAll<HTMLElement>("[data-intake-row]");
  let found: number | null = null;
  nodes.forEach((node) => {
    const box = node.getBoundingClientRect();
    if (clientY >= box.top && clientY < box.bottom) {
      const value = Number(node.getAttribute("data-intake-row"));
      if (!Number.isNaN(value)) found = value;
    }
  });
  return found;
}

function useRowDrag(onDrop: (from: number, to: number) => void, locked: boolean) {
  const dropRef = useRef(onDrop);
  dropRef.current = onDrop;
  const lockedRef = useRef(locked);
  lockedRef.current = locked;
  const stopRef = useRef<(() => void) | null>(null);
  const [from, setFrom] = useState<number | null>(null);
  const [over, setOver] = useState<number | null>(null);

  useEffect(() => () => stopRef.current?.(), []);

  useEffect(() => {
    if (!locked) return;
    setFrom(null);
    setOver(null);
  }, [locked]);

  function pointerDown(event: ReactPointerEvent<HTMLTableRowElement>, index: number) {
    if (locked || event.button !== 0) return;
    const target = event.target;
    const el = target instanceof Element ? target : null;
    if (el && el.closest("button, input, textarea, select, a, label")) return;
    stopRef.current?.();
    const pointerId = event.pointerId;
    const startY = event.clientY;
    let dragFrom: number | null = null;
    let dragOver = index;

    function move(ev: PointerEvent) {
      if (ev.pointerId !== pointerId) return;
      if (dragFrom == null) {
        if (Math.abs(ev.clientY - startY) < 5) return;
        dragFrom = index;
        setFrom(index);
        setOver(index);
      }
      ev.preventDefault();
      const next = rowIndexAt(ev.clientY);
      if (next != null && next !== dragOver) {
        dragOver = next;
        setOver(next);
      }
      if (ev.clientY < 72) window.scrollBy(0, -14);
      else if (ev.clientY > window.innerHeight - 72) window.scrollBy(0, 14);
    }

    function up(ev: PointerEvent) {
      if (ev.pointerId !== pointerId) return;
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", up);
      stopRef.current = null;
      const start = dragFrom;
      const end = dragOver;
      setFrom(null);
      setOver(null);
      if (start == null || start === end || lockedRef.current) return;
      dropRef.current(start, end);
    }

    stopRef.current = () => {
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", up);
    };
    window.addEventListener("pointermove", move, { passive: false });
    window.addEventListener("pointerup", up);
    window.addEventListener("pointercancel", up);
  }

  return { from, over, pointerDown };
}

function mark(on: boolean) {
  return on ? "✓" : "—";
}

export function Intake({ company, t }: { company: string; t: Record<string, string> }) {
  const [tab, setTab] = useRememberedTab<Tab>("intakeTab", "questions", ["questions", "rules"] as const);
  const [questions, setQuestions] = useState<any[]>([]);
  const [rules, setRules] = useState<any[]>([]);
  const [picked, setPicked] = useState<Record<string, boolean>>({});
  const [draft, setDraft] = useState<Draft | null>(null);
  const [draftSaved, setDraftSaved] = useState<Draft | null>(null);
  const [tried, setTried] = useState(false);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [ready, setReady] = useState(false);
  const [initialLoading, setInitialLoading] = useState(true);
  const [reloadTick, setReloadTick] = useState(0);
  const action = useActionLock();
  const confirmGate = useConfirm(t.usersCancel || "Cancel");
  const companyRef = useRef(company);
  const readyRef = useRef(false);
  companyRef.current = company;
  const questionsRef = useRef(questions);
  const rulesRef = useRef(rules);
  questionsRef.current = questions;
  rulesRef.current = rules;

  useEffect(() => {
    let ignore = false;
    readyRef.current = false;
    setReady(false);
    setInitialLoading(true);
    setDraft(null);
    setPicked({});
    setQuestions([]);
    setRules([]);
    setError("");
    setNote("");
    api("/api/settings/intake/" + company)
      .then((data) => {
        if (ignore) return;
        setQuestions(data.questions || []);
        setRules(data.handoverRules || []);
        readyRef.current = true;
        setReady(true);
      })
      .catch((err) => {
        if (!ignore) setError(err instanceof Error ? err.message : String(err));
      })
      .finally(() => {
        if (!ignore) setInitialLoading(false);
      });
    return () => {
      ignore = true;
    };
  }, [company, reloadTick]);

  useEffect(() => {
    if (!draft) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape" && !action.held()) setDraft(null);
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [draft, action]);

  async function persist(nextQuestions: any[], nextRules: any[], prevQuestions: any[], prevRules: any[]) {
    if (!readyRef.current || !action.start("save")) return;
    const savingCompany = companyRef.current;
    setQuestions(nextQuestions);
    setRules(nextRules);
    setError("");
    setNote("");
    try {
      const data = await api("/api/settings/intake/" + savingCompany, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          questions: questionPayload(nextQuestions),
          handoverRules: rulePayload(nextRules)
        })
      });
      if (companyRef.current !== savingCompany) return;
      setQuestions(data.questions || []);
      setRules(data.handoverRules || []);
      setNote(t.saved);
      setDraft(null);
      setTried(false);
    } catch (err) {
      if (companyRef.current === savingCompany) {
        setQuestions(prevQuestions);
        setRules(prevRules);
        setError(err instanceof Error ? err.message : String(err));
      }
    } finally {
      action.finish();
    }
  }

  function selectTab(next: Tab) {
    setTab(next);
    setDraft(null);
    setTried(false);
    setPicked({});
  }

  function openNew() {
    if (!readyRef.current || action.held()) return;
    setTried(false);
    const blank: Draft = tab === "questions"
      ? { kind: "question", index: null, id: "", field: "", label: "", required: false }
      : { kind: "rule", index: null, id: "", label: "", phrases: "", required: true, medical: false };
    setDraft(blank);
    setDraftSaved(JSON.parse(JSON.stringify(blank)));
  }

  function openQuestion(row: any, index: number) {
    if (action.held()) return;
    setTried(false);
    const openedQ: Draft = {
      kind: "question",
      index,
      id: row.id || "",
      field: row.field || "",
      label: row.label || "",
      required: !!row.required
    };
    setDraft(openedQ);
    setDraftSaved(JSON.parse(JSON.stringify(openedQ)));
  }

  function openRule(row: any, index: number) {
    if (action.held()) return;
    setTried(false);
    const openedR: Draft = {
      kind: "rule",
      index,
      id: row.id || "",
      label: row.label || "",
      phrases: row.phrases || "",
      required: row.required !== false,
      medical: !!row.medical
    };
    setDraft(openedR);
    setDraftSaved(JSON.parse(JSON.stringify(openedR)));
  }

  function placeRow(rows: any[], index: number | null, id: string, row: any) {
    if (index == null) return rows.concat([row]);
    const at = id ? rows.findIndex((item) => item.id === id) : -1;
    const target = at >= 0 ? at : index;
    if (target < 0 || target >= rows.length) return rows.concat([row]);
    return rows.map((item, i) => (i === target ? { ...item, ...row } : item));
  }

  function saveDraft(event: FormEvent) {
    event.preventDefault();
    if (!draft || action.held()) return;
    if (!mandatoryFilled(draft)) {
      setTried(true);
      return;
    }
    if (draft.kind === "question") {
      const row = {
        id: draft.id,
        field: draft.field,
        label: draft.label.trim(),
        required: draft.required
      };
      const next = placeRow(questionsRef.current, draft.index, draft.id, row);
      void persist(next, rulesRef.current, questionsRef.current, rulesRef.current);
      return;
    }
    const phrases = draft.phrases.trim();
    const row = {
      id: draft.id,
      label: draft.label.trim(),
      phrases,
      required: draft.required,
      medical: draft.medical
    };
    const next = placeRow(rulesRef.current, draft.index, draft.id, row);
    void persist(questionsRef.current, next, questionsRef.current, rulesRef.current);
  }

  function removeSelected() {
    if (action.held()) return;
    if (tab === "questions") {
      const next = questions.filter((row, index) => !picked[pickKey("question", row, index)]);
      if (next.length === questions.length) return;
      setPicked({});
      return persist(next, rules, questions, rules);
    }
    const next = rules.filter((row, index) => !picked[pickKey("rule", row, index)]);
    if (next.length === rules.length) return;
    setPicked({});
    return persist(questions, next, questions, rules);
  }

  function onDrop(from: number, to: number) {
    if (action.held() || from === to) return;
    if (tab === "questions") {
      const next = reorderRows(questionsRef.current, from, to);
      void persist(next, rulesRef.current, questionsRef.current, rulesRef.current);
      return;
    }
    const next = reorderRows(rulesRef.current, from, to);
    void persist(questionsRef.current, next, questionsRef.current, rulesRef.current);
  }

  const drag = useRowDrag(onDrop, !ready || action.busy !== "" || draft != null);
  const kind = tab === "questions" ? "question" : "rule";
  const rows = tab === "questions" ? questions : rules;
  const anyPicked = rows.some((row, index) => picked[pickKey(kind, row, index)]);
  const pickedCount = rows.filter((row, index) => picked[pickKey(kind, row, index)]).length;
  const canSave = draft != null && mandatoryFilled(draft) && action.busy === "" && isDirty(draftSaved, draft);
  const tabClass = (on: boolean) => "rounded-full px-3 py-1 text-sm " + (on ? "bg-teal-800 text-white " + hoverTealChip : "text-slate-300 " + hoverSlate);
  const newClass = "inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-4 py-2 text-sm font-bold text-[#1a1206] disabled:opacity-70 ";
  const fieldClass = "mt-1 w-full rounded border bg-slate-950 px-2 py-2 text-sm text-slate-100 ";

  function togglePicked(key: string) {
    setPicked((current) => ({ ...current, [key]: !current[key] }));
  }

  function rowClass(index: number) {
    const parts = ["border-t border-slate-800 align-top"];
    if (drag.from === index) parts.push("opacity-40");
    else if (drag.over === index && drag.from != null) parts.push("bg-slate-900");
    if (ready && action.busy === "" && draft == null) parts.push("cursor-grab");
    return parts.join(" ");
  }

  const questionInvalid = tried && draft != null && draft.kind === "question" && !draft.label.trim();
  const phraseInvalid = tried && draft != null && draft.kind === "rule" && !draft.phrases.trim();

  return (
    <section>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-4xl leading-none text-[#f4eee2]">{t.intake}</h1>
        <div className="ml-auto flex flex-wrap items-center justify-end gap-2">
          <button type="button" className={newClass} disabled={!ready || action.busy !== ""} onClick={openNew}>{t.usersNew || "+ New"}</button>
          <DisabledHint hint={!anyPicked ? (t.selectRecordToDelete || "Please select a record to delete") : undefined}>
            <button type="button" className={tealButtonClass} disabled={!anyPicked || action.busy !== ""} onClick={() => {
              if (!pickedCount || action.held()) return;
              confirmGate.ask({
                ...confirmCopy(t, "delete", pickedCount),
                run: () => removeSelected()
              });
            }}>{t.deleteSelected}</button>
          </DisabledHint>
        </div>
      </div>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.intakeIntro}</p>
      {error && (
        <p className="mt-2 flex flex-wrap items-center gap-3 text-sm text-red-300">
          <span>{error}</span>
          {!ready && (
            <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
              onClick={() => setReloadTick((n) => n + 1)}>{t.retry || "Retry"}</button>
          )}
        </p>
      )}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 flex flex-wrap gap-2 border-b border-slate-800 pb-3" role="tablist">
        <button type="button" role="tab" aria-selected={tab === "questions"} className={tabClass(tab === "questions")} onClick={() => selectTab("questions")}>{t.questionsTitle}</button>
        <button type="button" role="tab" aria-selected={tab === "rules"} className={tabClass(tab === "rules")} onClick={() => selectTab("rules")}>{t.handoverTitle}</button>
      </div>

      <div className="mt-4" role="tabpanel">
        {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
        {initialLoading && !ready ? (
          <SkeletonRows count={5} />
        ) : !ready && error ? null : (
        <div className="overflow-x-auto rounded-xl border border-slate-800 bg-slate-950">
          <table className="w-full min-w-[36rem] border-collapse text-left text-sm">
            <thead>
              <tr className="text-xs uppercase tracking-wide text-slate-400">
                <th className="w-8 px-2 py-2" aria-hidden="true" />
                <th className="w-8 px-2 py-2" />
                <th className="w-10 px-2 py-2 font-medium">#</th>
                {tab === "questions" ? (
                  <>
                    <th className="px-2 py-2 font-medium">{t.questionLabel}</th>
                    <th className="px-2 py-2 font-medium">{t.required}</th>
                  </>
                ) : (
                  <>
                    <th className="px-2 py-2 font-medium">{t.usersName}</th>
                    <th className="px-2 py-2 font-medium">{t.phrases}</th>
                    <th className="px-2 py-2 font-medium">{t.required}</th>
                    <th className="px-2 py-2 font-medium">{t.medical}</th>
                  </>
                )}
                <th className="px-2 py-2 font-medium">{t.usersActions}</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row, index) => {
                const key = pickKey(kind, row, index);
                return (
                  <tr
                    key={key}
                    data-intake-row={index}
                    className={rowClass(index)}
                    onPointerDown={(event) => drag.pointerDown(event, index)}
                  >
                    <td className="px-2 py-2 text-center text-slate-500 select-none" aria-label="Drag to reorder">⋮⋮</td>
                    <td className="px-2 py-2">
                      <input type="checkbox" checked={!!picked[key]} aria-label={t.deleteSelected} onChange={() => togglePicked(key)} />
                    </td>
                    <td className="px-2 py-2 tabular-nums text-slate-400">{index + 1}</td>
                    {tab === "questions" ? (
                      <>
                        <td className="px-2 py-2 text-slate-100">{row.label}</td>
                        <td className="px-2 py-2 text-slate-300">{mark(!!row.required)}</td>
                      </>
                    ) : (
                      <>
                        <td className="px-2 py-2 text-slate-100">{row.label}</td>
                        <td className="max-w-md break-words px-2 py-2 text-slate-300">{row.phrases}</td>
                        <td className="px-2 py-2 text-slate-300">{mark(row.required !== false)}</td>
                        <td className="px-2 py-2 text-slate-300">{mark(!!row.medical)}</td>
                      </>
                    )}
                    <td className="px-2 py-2">
                      <button
                        type="button"
                        className={"cursor-pointer rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate}
                        disabled={action.busy !== ""}
                        onClick={() => (tab === "questions" ? openQuestion(row, index) : openRule(row, index))}
                      >
                        {t.usersEdit || "Edit"}
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
        )}
      </div>

      {draft && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={() => {
            if (!action.held()) setDraft(null);
          }}
        >
          <form
            role="dialog"
            aria-modal="true"
            aria-labelledby="intake-editor-title"
            className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
            noValidate
            onClick={(event) => event.stopPropagation()}
            onSubmit={saveDraft}
          >
            <div className="flex items-start justify-between gap-3">
              <h3 id="intake-editor-title" className="text-lg text-slate-100">
                {(draft.index == null ? (t.usersNew || "+ New") : (t.usersEdit || "Edit")) + " · " + (draft.kind === "question" ? t.questionsTitle : t.handoverTitle)}
              </h3>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate} aria-label="Close" onClick={() => { if (!action.held()) setDraft(null); }}>×</button>
            </div>
            {draft.kind === "question" ? (
              <div className="mt-4 space-y-3">
                <label className="block text-sm text-slate-300">
                  {t.questionLabel} <span className="text-red-300">*</span>
                  <input
                    className={fieldClass + (questionInvalid ? "border-red-400" : "border-slate-700")}
                    value={draft.label}
                    autoFocus
                    aria-required="true"
                    onChange={(event) => setDraft({ ...draft, label: event.target.value })}
                  />
                </label>
                <label className="flex items-center gap-2 text-sm text-slate-300">
                  <input type="checkbox" checked={draft.required} onChange={(event) => setDraft({ ...draft, required: event.target.checked })} />
                  {t.required}
                </label>
              </div>
            ) : (
              <div className="mt-4 space-y-3">
                <label className="block text-sm text-slate-300">
                  {t.usersName}
                  <input
                    className={fieldClass + "border-slate-700"}
                    value={draft.label}
                    onChange={(event) => setDraft({ ...draft, label: event.target.value })}
                  />
                </label>
                <label className="block text-sm text-slate-300">
                  {t.phrases} <span className="text-red-300">*</span>
                  <input
                    className={fieldClass + (phraseInvalid ? "border-red-400" : "border-slate-700")}
                    value={draft.phrases}
                    autoFocus
                    aria-required="true"
                    onChange={(event) => setDraft({ ...draft, phrases: event.target.value })}
                  />
                </label>
                <label className="flex items-center gap-2 text-sm text-slate-300">
                  <input type="checkbox" checked={draft.required} onChange={(event) => setDraft({ ...draft, required: event.target.checked })} />
                  {t.required}
                </label>
                <label className="flex items-center gap-2 text-sm text-slate-300">
                  <input type="checkbox" checked={draft.medical} onChange={(event) => setDraft({ ...draft, medical: event.target.checked })} />
                  {t.medical}
                </label>
              </div>
            )}
            <div className="mt-4 flex gap-2">
              <button className={newClass} type="submit" disabled={!canSave}>
                {action.busy === "save" && <BusySpinner onDark />}
                {action.busy === "save" ? t.knowledgeSaving : t.save}
                {action.busy === "save" && <SavingDots />}
              </button>
              <button type="button" className={"rounded bg-slate-800 px-3 py-2 text-sm " + hoverSlate} onClick={() => { if (!action.held()) setDraft(null); }}>{t.usersCancel || "Cancel"}</button>
            </div>
          </form>
        </div>
      )}
      {confirmGate.dialog}
    </section>
  );
}
