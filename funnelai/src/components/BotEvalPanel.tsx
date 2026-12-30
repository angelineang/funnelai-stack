import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { SavingDots } from "./Busy";
import { SkeletonRows } from "./Skeleton";

/**
 * Stage C bot evaluation card (Train bot page).
 *
 * Deterministic offline metrics: evidence Recall@3/10/20 + nDCG@10 from a
 * retrieval probe, citation precision / grounded rate from checking answer
 * numbers against prompt evidence. Thresholds show pass/fail; past runs are
 * stored server-side and listed as history. Running costs model tokens
 * (one drafted answer per case), so the run is always staff-triggered.
 */

function pct(value: any) {
  const n = Number(value);
  if (!Number.isFinite(n) || n < 0) return "—";
  return Math.round(n * 100) + "%";
}

function metricChip(label: string, value: any, threshold: any, t: Record<string, string>) {
  const scored = Number(value) >= 0;
  const passed = threshold ? threshold.passed === true : null;
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900 px-3 py-2">
      <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-400">{label}</p>
      <p className="mt-0.5 flex flex-wrap items-center gap-2 text-lg font-semibold text-slate-100">
        {pct(value)}
        {passed !== null && scored && (
          <span className={"rounded-full px-2 py-0.5 text-[10px] font-bold " + (passed
            ? "bg-emerald-900 text-emerald-200" : "bg-rose-900 text-rose-200")}>
            {passed ? (t.evalPass || "Pass") : (t.evalFail || "Fail")}
            {threshold && threshold.target != null ? " ≥" + pct(threshold.target) : ""}
          </span>
        )}
        {!scored && <span className="text-xs font-normal text-slate-500">{t.evalNotScored || "not scored"}</span>}
      </p>
    </div>
  );
}

export function BotEvalPanel({ company, t }: { company: string; t: Record<string, string> }) {
  const [report, setReport] = useState<any>(null);
  const [history, setHistory] = useState<any[]>([]);
  const [running, setRunning] = useState(false);
  const [error, setError] = useState("");
  const [maxCases, setMaxCases] = useState("9");
  const [openCase, setOpenCase] = useState(-1);
  const [historyLoading, setHistoryLoading] = useState(true);

  const loadHistory = useCallback(() => {
    if (!company) { setHistoryLoading(false); return; }
    api("/api/bot/" + company + "/eval/history?limit=10")
      .then((d) => setHistory(Array.isArray(d.runs) ? d.runs : []))
      .catch(() => setHistory([]))
      .finally(() => setHistoryLoading(false));
  }, [company]);

  useEffect(() => {
    setReport(null);
    setError("");
    setHistoryLoading(true);
    loadHistory();
  }, [company, loadHistory]);

  async function runEval() {
    if (running || !company) return;
    setRunning(true);
    setError("");
    try {
      const body: any = {};
      const n = Number(maxCases);
      if (Number.isFinite(n) && n > 0) body.maxCases = n;
      const data = await api("/api/bot/" + company + "/eval/run", {
        method: "POST",
        body: JSON.stringify(body)
      });
      setReport(data);
      setOpenCase(-1);
      loadHistory();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setRunning(false);
    }
  }

  const thresholds = report && report.thresholds ? report.thresholds : {};
  const cases: any[] = report && Array.isArray(report.cases) ? report.cases : [];

  return (
    <div className="mt-4 rounded-xl border border-[rgba(216,180,106,.3)] bg-slate-950 p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-sm font-semibold text-slate-100">{t.evalTitle || "Bot evaluation"}</h2>
          <p className="mt-1 max-w-3xl text-xs text-slate-400">
            {t.evalLead || "Checks retrieval (Recall@k, nDCG) and groundedness (answer numbers vs evidence) against golden cases. Each case drafts one answer, so a run uses model tokens."}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <label className="flex items-center gap-1.5 text-xs text-slate-400">
            {t.evalCases || "Cases"}
            <select
              className="rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-sm text-slate-100"
              value={maxCases}
              disabled={running}
              onChange={(e) => setMaxCases(e.target.value)}
            >
              <option value="9">9</option>
              <option value="18">18</option>
              <option value="0">{t.evalAllCases || "All"}</option>
            </select>
          </label>
          <button
            type="button"
            disabled={running}
            className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-70"
            onClick={() => { void runEval(); }}
          >
            {running && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
            {running ? (t.evalRunning || "Running") : (t.evalRun || "Run evaluation")}
            {running && <SavingDots />}
          </button>
        </div>
      </div>

      {error && <p className="mt-3 text-sm text-red-300" role="status">{error}</p>}

      {report && (
        <div className="mt-4">
          <p className="flex flex-wrap items-center gap-2 text-sm text-slate-200">
            <span className={"rounded-full px-2.5 py-0.5 text-xs font-bold " + (report.gatePassed
              ? "bg-emerald-900 text-emerald-200" : "bg-rose-900 text-rose-200")}>
              {report.gatePassed ? (t.evalGatePass || "Gate passed") : (t.evalGateFail || "Gate not passed")}
            </span>
            <span>
              {(t.evalSummary || "{passed}/{total} cases passed · {scored} retrieval-scored")
                .replace("{passed}", String(report.passed ?? 0))
                .replace("{total}", String(report.total ?? 0))
                .replace("{scored}", String(report.retrievalScoredCases ?? 0))}
            </span>
            {report.judgeEnabled === true && report.judgeScore != null && (
              <span className="text-slate-400">
                {(t.evalJudge || "LLM judge")}: {pct(report.judgeScore)}
              </span>
            )}
            {report.historySaved === false && (
              <span className="text-amber-300">{t.evalHistoryNotSaved || "Run finished but history could not be saved."}</span>
            )}
          </p>
          <div className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-4">
            {metricChip("Recall@3", report.recallAt3, null, t)}
            {metricChip("Recall@10", report.recallAt10, null, t)}
            {metricChip("Recall@20", report.recallAt20, thresholds.recallAt20, t)}
            {metricChip("nDCG@10", report.ndcgAt10, null, t)}
            {metricChip(t.evalCitation || "Citation precision", report.citationPrecision, thresholds.citationPrecision, t)}
            {metricChip(t.evalGrounded || "Grounded rate", report.groundedRate, thresholds.groundedRate, t)}
            {metricChip(t.evalAccuracy || "Accuracy", report.accuracy, thresholds.accuracy, t)}
            {metricChip(t.evalHandover || "Handover rate", report.handoverRate, null, t)}
          </div>
          {report.metricNotes && <p className="mt-2 text-[11px] text-slate-500">{String(report.metricNotes)}</p>}

          <ul className="mt-3 space-y-2">
            {cases.map((row: any, index: number) => (
              <li key={index} className="rounded-lg border border-slate-800 bg-slate-900 px-3 py-2 text-sm">
                <button
                  type="button"
                  className="flex w-full flex-wrap items-center gap-2 text-left"
                  onClick={() => setOpenCase(openCase === index ? -1 : index)}
                >
                  <span className={"rounded-full px-2 py-0.5 text-[10px] font-bold " + (row.passed
                    ? "bg-emerald-900 text-emerald-200" : "bg-rose-900 text-rose-200")}>
                    {row.passed ? (t.evalPass || "Pass") : (t.evalFail || "Fail")}
                  </span>
                  <span className="min-w-0 flex-1 break-words text-slate-100">{String(row.question || "")}</span>
                  <span className="text-xs text-slate-400">
                    R@20 {pct(row.recallAt20)} · nDCG {pct(row.ndcgAt10)}
                    {row.grounded === false ? " · " + (t.evalUngrounded || "unsupported number") : ""}
                  </span>
                </button>
                {openCase === index && (
                  <div className="mt-2 space-y-2 text-xs text-slate-300">
                    {row.error && <p className="text-red-300">{String(row.error)}</p>}
                    <p className="whitespace-pre-wrap break-words">
                      <span className="font-semibold text-slate-400">{t.evalAnswer || "Answer"}: </span>
                      {String(row.answer || "—")}
                    </p>
                    {Array.isArray(row.unsupportedNumbers) && row.unsupportedNumbers.length > 0 && (
                      <p className="text-rose-200">
                        {(t.evalUnsupported || "Unsupported numbers")}: {row.unsupportedNumbers.join(", ")}
                      </p>
                    )}
                    <p>
                      <span className="font-semibold text-slate-400">{t.evalExpected || "Expected evidence"}: </span>
                      {[
                        ...(Array.isArray(row.expected?.titles) ? row.expected.titles : []),
                        ...(Array.isArray(row.expected?.keywords) ? row.expected.keywords : [])
                      ].join(", ") || (t.evalNotScored || "not scored")}
                    </p>
                    <div>
                      <p className="font-semibold text-slate-400">{t.evalRetrieved || "Retrieved (best first)"}</p>
                      {Array.isArray(row.retrieved) && row.retrieved.length > 0 ? (
                        <ul className="mt-1 space-y-0.5">
                          {row.retrieved.slice(0, 10).map((hit: any, hitIndex: number) => (
                            <li key={hitIndex} className="break-words">
                              {String(hit.rank ?? hitIndex + 1)}. {String(hit.title || "—")}
                              {hit.chunkId != null ? " · #" + String(hit.chunkId) : ""}
                              {hit.section ? " · " + String(hit.section) : ""}
                              {hit.version != null ? " · v" + String(hit.version) : ""}
                              {" · cos " + Number(hit.cosine || 0).toFixed(3)}
                              {hit.rerankScore != null ? " · rerank " + Number(hit.rerankScore).toFixed(3) : ""}
                              {hit.relevant ? " · ✓" : ""}
                            </li>
                          ))}
                        </ul>
                      ) : (
                        <p className="text-slate-500">{t.evalNoRetrieved || "Nothing retrieved."}</p>
                      )}
                    </div>
                  </div>
                )}
              </li>
            ))}
          </ul>
        </div>
      )}

      <div className="mt-4 border-t border-slate-800 pt-3">
        <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-400">
          {t.evalHistory || "Past runs"}
        </h3>
        {historyLoading ? (
          <SkeletonRows count={2} className="mt-2" />
        ) : history.length === 0 ? (
          <p className="mt-1 text-xs text-slate-500">{t.evalNoHistory || "No evaluation runs yet."}</p>
        ) : (
          <ul className="mt-2 space-y-1 text-xs text-slate-300">
            {history.map((run: any) => (
              <li key={String(run.id)} className="flex flex-wrap items-center gap-2">
                <span className={"rounded-full px-2 py-0.5 text-[10px] font-bold " + (run.gatePassed
                  ? "bg-emerald-900 text-emerald-200" : "bg-rose-900 text-rose-200")}>
                  {run.gatePassed ? (t.evalPass || "Pass") : (t.evalFail || "Fail")}
                </span>
                <span>{run.createdAt ? new Date(String(run.createdAt)).toLocaleString() : ""}</span>
                <span className="text-slate-400">
                  {String(run.passed ?? 0)}/{String(run.total ?? 0)} · Recall@20 {pct(run.recallAt20)}
                  {" · "}{t.evalCitation || "Citation"} {pct(run.citationPrecision)}
                  {" · "}{t.evalGrounded || "Grounded"} {pct(run.groundedRate)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
