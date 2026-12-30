import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { SkeletonRows } from "./Skeleton";

/**
 * Stage C staff-only "Why this answer" pop-out for one bot message.
 * Shows the stored retrieval trace (evidence chunks + scores, model/route,
 * knowledge version, context budget). Old messages and replies that never
 * retrieved show an honest no-trace state. Customers never see this.
 */
export function AnswerTraceModal({ company, chatLogId, t, onClose }: {
  company: string;
  chatLogId: number;
  t: Record<string, string>;
  onClose: () => void;
}) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError("");
    setData(null);
    api("/api/bot/" + company + "/trace/" + String(chatLogId))
      .then((d) => { if (!cancelled) setData(d); })
      .catch((err) => { if (!cancelled) setError(err instanceof Error ? err.message : String(err)); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [company, chatLogId]);

  const trace = data && data.trace ? data.trace : null;
  const passages: any[] = trace && Array.isArray(trace.passages) ? trace.passages : [];
  const memories: any[] = trace && Array.isArray(trace.memories) ? trace.memories
    : passages.filter((passage: any) => passage && passage.curatedMemory);

  function score(value: any) {
    const n = Number(value);
    return Number.isFinite(n) ? n.toFixed(3) : "—";
  }

  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={onClose}>
      <div
        className="mt-16 w-full max-w-2xl rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-lift"
        onClick={(event) => event.stopPropagation()}
        role="dialog"
        aria-label={t.traceTitle || "Why this answer"}
      >
        <div className="flex items-center justify-between gap-3">
          <h2 className="text-lg text-slate-100">{t.traceTitle || "Why this answer"}</h2>
          <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate} aria-label="Close" onClick={onClose}>×</button>
        </div>
        <p className="mt-1 text-xs text-slate-400">
          {t.traceStaffOnly || "Staff only — customers never see this."}
        </p>

        {loading && <SkeletonRows count={4} className="mt-4" />}
        {!loading && error && <p className="mt-4 text-sm text-red-300" role="status">{error}</p>}

        {!loading && !error && data && data.hasTrace !== true && (
          <p className="mt-4 rounded-xl border border-slate-800 bg-slate-900 px-3 py-3 text-sm text-slate-300">
            {String(data.reason || t.traceNone || "No retrieval trace was recorded for this message.")}
          </p>
        )}

        {!loading && !error && trace && (
          <div className="mt-4 space-y-3 text-sm text-slate-200">
            <dl className="grid grid-cols-2 gap-2 text-xs sm:grid-cols-3">
              <div className="rounded-lg border border-slate-800 bg-slate-900 px-3 py-2">
                <dt className="font-semibold uppercase tracking-wide text-slate-400">{t.traceModel || "Model / route"}</dt>
                <dd className="mt-0.5 break-words">{[trace.model, trace.route].filter(Boolean).join(" · ") || "—"}</dd>
              </div>
              <div className="rounded-lg border border-slate-800 bg-slate-900 px-3 py-2">
                <dt className="font-semibold uppercase tracking-wide text-slate-400">{t.traceOutcome || "Outcome"}</dt>
                <dd className="mt-0.5 break-words">{String(trace.outcome || data.outcome || "—")}</dd>
              </div>
              <div className="rounded-lg border border-slate-800 bg-slate-900 px-3 py-2">
                <dt className="font-semibold uppercase tracking-wide text-slate-400">{t.traceConfidence || "Confidence"}</dt>
                <dd className="mt-0.5">{trace.confidence == null ? "—" : Math.round(Number(trace.confidence) * 100) + "%"}</dd>
              </div>
              <div className="rounded-lg border border-slate-800 bg-slate-900 px-3 py-2">
                <dt className="font-semibold uppercase tracking-wide text-slate-400">{t.traceKnowledgeVersion || "Knowledge version"}</dt>
                <dd className="mt-0.5 break-all">{String(trace.knowledgeVersion || "—")}</dd>
              </div>
              <div className="col-span-2 rounded-lg border border-slate-800 bg-slate-900 px-3 py-2">
                <dt className="font-semibold uppercase tracking-wide text-slate-400">{t.traceBudget || "Context budget"}</dt>
                <dd className="mt-0.5 break-all">{String(trace.contextBudget || data.contextBudget || "—")}</dd>
              </div>
            </dl>

            {memories.length > 0 && (
              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-400">
                  {(t.traceMemoryUsed || "Curated memory used ({n})").replace("{n}", String(memories.length))}
                </h3>
                <ul className="mt-2 space-y-2">
                  {memories.map((memory: any, index: number) => (
                    <li key={index} className="rounded-xl border border-[rgba(216,180,106,.35)] bg-slate-900 px-3 py-2.5">
                      <p className="flex flex-wrap items-center gap-2">
                        <span className="rounded-full bg-gold-grad px-2 py-0.5 text-[10px] font-bold text-[#1a1206]">
                          M{index + 1}
                        </span>
                        <span className="min-w-0 flex-1 break-words font-medium text-slate-100">
                          {String(memory.title || "—")}
                        </span>
                        {memory.memoryId != null && <span className="text-xs text-slate-500">#{String(memory.memoryId)}</span>}
                      </p>
                      <p className="mt-1 text-xs text-slate-400">
                        {[
                          memory.category || memory.memoryCategory ? String(memory.category || memory.memoryCategory) : "",
                          (memory.version ?? memory.memoryVersion) != null ? "v" + String(memory.version ?? memory.memoryVersion) : "",
                          memory.source ? String(memory.source) : "",
                          t.traceMemoryWins || "wins over older knowledge"
                        ].filter(Boolean).join(" · ")}
                      </p>
                    </li>
                  ))}
                </ul>
              </div>
            )}

            {passages.length === 0 ? (
              <p className="rounded-xl border border-slate-800 bg-slate-900 px-3 py-3 text-sm text-slate-300">
                {trace.outcome === "cache"
                  ? (t.traceCache || "Answered from the FAQ cache — no knowledge retrieval ran for this message.")
                  : trace.outcome === "greeting"
                    ? (t.traceGreeting || "Greeting reply — no knowledge retrieval ran for this message.")
                    : (t.traceNoPassages || "No evidence passages entered the prompt for this reply.")}
              </p>
            ) : (
              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-400">
                  {(t.traceEvidence || "Evidence used ({n})").replace("{n}", String(passages.length))}
                </h3>
                <ul className="mt-2 space-y-2">
                  {passages.map((passage: any, index: number) => (
                    <li key={index} className="rounded-xl border border-slate-800 bg-slate-900 px-3 py-2.5">
                      <p className="flex flex-wrap items-center gap-2">
                        <span className="rounded-full bg-[rgba(216,180,106,.15)] px-2 py-0.5 text-[10px] font-bold text-[#f1dba4]">
                          {passage.curatedMemory ? "M" : "K"}{String(passage.rank ?? index + 1)}
                        </span>
                        {passage.curatedMemory && (
                          <span className="rounded-full border border-[rgba(216,180,106,.4)] px-2 py-0.5 text-[10px] font-semibold text-[#f6e2ad]">
                            {t.traceMemoryBadge || "Curated memory"}
                            {passage.memoryCategory ? " · " + String(passage.memoryCategory) : ""}
                            {passage.memoryVersion != null ? " · v" + String(passage.memoryVersion) : ""}
                            {passage.memoryId != null ? " · #" + String(passage.memoryId) : ""}
                          </span>
                        )}
                        <span className="min-w-0 flex-1 break-words font-medium text-slate-100">
                          {String(passage.title || "—")}
                        </span>
                        {passage.chunkId != null && <span className="text-xs text-slate-500">#{String(passage.chunkId)}</span>}
                      </p>
                      <p className="mt-1 text-xs text-slate-400">
                        {[
                          passage.section ? String(passage.section) : "",
                          passage.version != null ? "v" + String(passage.version) : "",
                          passage.effectiveAt ? (t.traceEffective || "effective") + " " + String(passage.effectiveAt).slice(0, 10) : "",
                          passage.source ? String(passage.source) : "",
                          passage.keyword ? (t.traceKeywordHit || "keyword hit") : "",
                          passage.neighbor ? (t.traceNeighbor || "neighbour chunk") : ""
                        ].filter(Boolean).join(" · ")}
                      </p>
                      <p className="mt-1 text-xs text-slate-400">
                        {(t.traceScores || "vector {cos} · keyword {kw} · fused {score} · rerank {rerank}")
                          .replace("{cos}", score(passage.cosine))
                          .replace("{kw}", score(passage.keywordScore))
                          .replace("{score}", score(passage.score))
                          .replace("{rerank}", passage.rerankScore == null ? "—" : score(passage.rerankScore))}
                      </p>
                      {passage.snippet && (
                        <p className="mt-1.5 break-words text-xs leading-relaxed text-slate-300">{String(passage.snippet)}</p>
                      )}
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
