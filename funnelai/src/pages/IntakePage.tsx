import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverEmerald, hoverSlate } from "../lib/hover";
import { moveItem } from "../lib/moveItem";

function intakeKey(questions: any[], rules: any[]) {
  const questionText = questions.map((row) => [row?.id || "", row?.field || "", row?.label || "", row?.required ? "1" : "0"].join("\t")).join("\n");
  const ruleText = rules.map((row) => [row?.id || "", row?.label || "", row?.phrases || "", row?.required !== false ? "1" : "0", row?.medical ? "1" : "0"].join("\t")).join("\n");
  return questionText + "\n--\n" + ruleText;
}

export function Intake({ company, t }: { company: string; t: Record<string, string> }) {
  const [questions, setQuestions] = useState<any[]>([]);
  const [rules, setRules] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [intakeSnap, setIntakeSnap] = useState(intakeKey([], []));
  const action = useActionLock();
  const intakeDirty = intakeKey(questions, rules) !== intakeSnap;

  useEffect(() => {
    api("/api/settings/intake/" + company)
      .then((data) => {
        const nextQuestions = data.questions || [];
        const nextRules = data.handoverRules || [];
        setQuestions(nextQuestions);
        setRules(nextRules);
        setIntakeSnap(intakeKey(nextQuestions, nextRules));
      })
      .catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

  function patchQuestion(index: number, patch: Record<string, unknown>) {
    setQuestions(questions.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }
  function patchRule(index: number, patch: Record<string, unknown>) {
    setRules(rules.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }

  async function save() {
    if (!intakeDirty) return;
    if (!action.start("save")) return;
    setError("");
    setNote("");
    try {
      const data = await api("/api/settings/intake/" + company, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          questions: questions.filter((row) => String(row.label || "").trim()),
          handoverRules: rules.filter((row) => String(row.label || "").trim() && String(row.phrases || "").trim())
        })
      });
      const nextQuestions = data.questions || [];
      const nextRules = data.handoverRules || [];
      setQuestions(nextQuestions);
      setRules(nextRules);
      setIntakeSnap(intakeKey(nextQuestions, nextRules));
      setNote(t.saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.intake}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.intakeIntro}</p>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.questionsTitle}</h2>
          <div className="flex gap-2">
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(questions.concat([{ id: "", field: "", label: "", required: true, selected: false }]))}>{t.addRow}</button>
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(questions.filter((row) => !row.selected))}>{t.deleteSelected}</button>
          </div>
        </div>
        <ul className="mt-3 space-y-2">
          {questions.map((row, index) => (
            <li key={row.id || "q" + index} className="flex flex-wrap items-center gap-2 rounded bg-slate-900 p-2 text-sm">
              <input type="checkbox" checked={!!row.selected} aria-label={t.deleteSelected} onChange={(e) => patchQuestion(index, { selected: e.target.checked })} />
              <input className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.questionLabel} value={row.label || ""} onChange={(e) => patchQuestion(index, { label: e.target.value })} />
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={!!row.required} onChange={(e) => patchQuestion(index, { required: e.target.checked })} />
                {t.required}
              </label>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(moveItem(questions, index, -1))}>{t.moveUp}</button>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setQuestions(moveItem(questions, index, 1))}>{t.moveDown}</button>
            </li>
          ))}
        </ul>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.handoverTitle}</h2>
          <div className="flex gap-2">
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(rules.concat([{ id: "", label: "", phrases: "", required: true, medical: false, selected: false }]))}>{t.addRow}</button>
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(rules.filter((row) => !row.selected))}>{t.deleteSelected}</button>
          </div>
        </div>
        <ul className="mt-3 space-y-2">
          {rules.map((row, index) => (
            <li key={row.id || "r" + index} className="flex flex-wrap items-center gap-2 rounded bg-slate-900 p-2 text-sm">
              <input type="checkbox" checked={!!row.selected} aria-label={t.deleteSelected} onChange={(e) => patchRule(index, { selected: e.target.checked })} />
              <input className="w-36 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.handoverTitle} value={row.label || ""} onChange={(e) => patchRule(index, { label: e.target.value })} />
              <input className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.phrases} value={row.phrases || ""} onChange={(e) => patchRule(index, { phrases: e.target.value })} />
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={row.required !== false} onChange={(e) => patchRule(index, { required: e.target.checked })} />
                {t.required}
              </label>
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={!!row.medical} onChange={(e) => patchRule(index, { medical: e.target.checked })} />
                {t.medical}
              </label>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(moveItem(rules, index, -1))}>{t.moveUp}</button>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setRules(moveItem(rules, index, 1))}>{t.moveDown}</button>
            </li>
          ))}
        </ul>
      </div>

      <button type="button" className={"mt-4 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!intakeDirty || action.busy !== ""} onClick={save}>
        {action.busy === "save" && <BusySpinner />}
        {action.busy === "save" ? t.knowledgeSaving : t.save}
        {action.busy === "save" && <SavingDots />}
      </button>
      {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
    </section>
  );
}
