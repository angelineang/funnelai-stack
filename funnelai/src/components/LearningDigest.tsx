import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { SkeletonBlock, SkeletonRows } from "./Skeleton";

/**
 * Daily learning digest (09:00 Asia/Kuala_Lumpur, portal only).
 * Dashboard card + review modal for pending knowledge suggestions and
 * unanswered questions. Dismiss hides the card for today only.
 */
export function LearningDigestCard({ company, t }: { company: string; t: Record<string, string> }) {
  const [digest, setDigest] = useState<any>(null);
  const [reviewOpen, setReviewOpen] = useState(false);
  const [dismissed, setDismissed] = useState(false);
  const [initialLoading, setInitialLoading] = useState(true);
  const [loadError, setLoadError] = useState("");

  const load = useCallback(() => {
    if (!company) { setInitialLoading(false); return; }
    api("/api/bot/" + company + "/learning-digest")
      .then((d) => {
        setDigest(d);
        setLoadError("");
        try {
          setDismissed(localStorage.getItem("learningDigestDismissed:" + company + ":" + d.date) === "1");
        } catch {
          setDismissed(false);
        }
      })
      .catch((err) => { setDigest(null); setLoadError(err instanceof Error ? err.message : String(err)); })
      .finally(() => setInitialLoading(false));
  }, [company]);

  useEffect(() => {
    setDigest(null);
    setLoadError("");
    setInitialLoading(true);
  }, [company]);

  useEffect(() => {
    load();
    const onChanged = () => load();
    window.addEventListener("learning-digest-changed", onChanged);
    return () => window.removeEventListener("learning-digest-changed", onChanged);
  }, [load]);

  if (dismissed) return null;
  if (!digest) {
    if (initialLoading) {
      return (
        <div className="mt-4 rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-4 shadow-lift">
          <p className="text-xs font-semibold uppercase tracking-wide text-amber-200">{t.digestTitle || "Bot learning digest"}</p>
          <SkeletonRows count={2} className="mt-3" />
        </div>
      );
    }
    if (loadError) {
      return (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-red-500/40 bg-red-950/30 p-4 text-sm text-red-200">
          <span>{loadError}</span>
          <button type="button" className={"rounded border border-slate-600 px-3 py-1 text-xs text-slate-100 " + hoverSlate}
            onClick={() => { setLoadError(""); setInitialLoading(true); load(); }}>{t.retry || "Retry"}</button>
        </div>
      );
    }
    return null;
  }
  const pending = Number(digest.pendingCount || 0);
  const knowledgeConflicts: any[] = Array.isArray(digest.knowledgeConflicts)
    ? digest.knowledgeConflicts : [];

  function dismiss() {
    try {
      localStorage.setItem("learningDigestDismissed:" + company + ":" + digest.date, "1");
    } catch {
      /* storage unavailable; hide for this session only */
    }
    setDismissed(true);
  }

  return (
    <div className="mt-4 rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-4 shadow-lift">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-xs font-semibold uppercase tracking-wide text-amber-200">
            {t.digestTitle || "Bot learning digest"} · {digest.date}
          </p>
          {pending === 0 ? (
            <p className="mt-1 text-sm text-slate-200">
              {t.digestAllClear || "All clear — no corrections or unanswered questions waiting."}
            </p>
          ) : (
            <>
              <p className="mt-1 text-sm text-slate-100">
                {(t.digestSummary || "{n} waiting for review: {u} unanswered, {c} corrections.")
                  .replace("{n}", String(pending))
                  .replace("{u}", String(digest.unansweredCount || 0))
                  .replace("{c}", String(digest.correctionsCount || 0))}
                {digest.oldestPendingAgeDays != null && Number(digest.oldestPendingAgeDays) > 0
                  ? " " + (t.digestOldest || "Oldest waiting {d} day(s).").replace("{d}", String(digest.oldestPendingAgeDays))
                  : ""}
              </p>
              {Array.isArray(digest.topQuestions) && digest.topQuestions.length > 0 && (
                <ul className="mt-2 list-disc space-y-0.5 pl-5 text-sm text-slate-300">
                  {digest.topQuestions.slice(0, 5).map((q: string, i: number) => (
                    <li key={i} className="break-words">{q}</li>
                  ))}
                </ul>
              )}
            </>
          )}
          {Number(digest.memoryProposalCount || 0) > 0 && (
            <p className="mt-2 text-sm text-slate-300">
              {(t.digestMemoryProposals || "{n} memory proposal(s) waiting — approve as curated memory in Review or Train bot > Memory. {m} active memor{ies}.")
                .replace("{n}", String(digest.memoryProposalCount))
                .replace("{m}", String(digest.tenantMemoryCount || 0))
                .replace("{ies}", Number(digest.tenantMemoryCount || 0) === 1 ? "y" : "ies")}
            </p>
          )}
          {knowledgeConflicts.length > 0 && (
            <div className="mt-2">
              <p className="text-sm font-medium text-amber-200">
                {(t.digestConflictsTitle || "Knowledge conflicts ({n}) — bot uses the newest version")
                  .replace("{n}", String(knowledgeConflicts.length))}
              </p>
              <ul className="mt-1 list-disc space-y-0.5 pl-5 text-sm text-slate-300">
                {knowledgeConflicts.slice(0, 5).map((conflict: any, i: number) => (
                  <li key={i} className="break-words">{String(conflict.message || "")}</li>
                ))}
              </ul>
            </div>
          )}
        </div>
        <div className="flex shrink-0 items-center gap-2">
          {pending > 0 && (
            <button
              type="button"
              className="rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105"
              onClick={() => setReviewOpen(true)}
            >
              {t.digestReview || "Review"}
            </button>
          )}
          <button
            type="button"
            className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
            aria-label={t.digestDismiss || "Dismiss for today"}
            title={t.digestDismiss || "Dismiss for today"}
            onClick={dismiss}
          >
            ×
          </button>
        </div>
      </div>
      {reviewOpen && (
        <LearningReviewModal
          company={company}
          t={t}
          onClose={() => {
            setReviewOpen(false);
            load();
            window.dispatchEvent(new Event("learning-digest-changed"));
          }}
        />
      )}
    </div>
  );
}

/**
 * Compact Review entry for the Chatbot page tab row. Same digest count and
 * review modal as the Dashboard card; approve/reject in the modal dispatch
 * "learning-digest-changed", which this button, the Dashboard card and the
 * sidebar badge all listen to, so every count stays in sync.
 */
export function LearningReviewButton({ company, t }: { company: string; t: Record<string, string> }) {
  const [pending, setPending] = useState<number | null>(null);
  const [reviewOpen, setReviewOpen] = useState(false);
  const [initialLoading, setInitialLoading] = useState(true);

  const load = useCallback(() => {
    if (!company) {
      setPending(null);
      setInitialLoading(false);
      return;
    }
    api("/api/bot/" + company + "/learning-digest")
      .then((d) => setPending(Number(d.pendingCount || 0)))
      .catch(() => setPending(null))
      .finally(() => setInitialLoading(false));
  }, [company]);

  useEffect(() => {
    setPending(null);
    setInitialLoading(true);
  }, [company]);

  useEffect(() => {
    load();
    const onChanged = () => load();
    window.addEventListener("learning-digest-changed", onChanged);
    return () => window.removeEventListener("learning-digest-changed", onChanged);
  }, [load]);

  if (pending === null) {
    return initialLoading ? <SkeletonBlock className="ml-auto h-9 w-28 shrink-0 rounded-full" /> : null;
  }
  const active = pending > 0;

  return (
    <>
      <button
        type="button"
        title={t.digestReviewTitle || "Review bot learning"}
        aria-label={(t.digestReviewTitle || "Review bot learning") + " (" + pending + ")"}
        className={
          "ml-auto inline-flex shrink-0 items-center gap-2 rounded-full px-4 py-1.5 text-sm font-semibold " +
          (active
            ? "bg-gold-grad text-[#1a1206] shadow-gold hover:brightness-105"
            : "border border-[rgba(216,180,106,.22)] text-slate-300 hover:border-[#d8b46a] hover:text-[#f1dba4]")
        }
        onClick={() => setReviewOpen(true)}
      >
        {t.digestReview || "Review"}
        <span
          className={
            "rounded-full px-2 py-0.5 text-xs font-bold " +
            (active ? "bg-[#1a1206] text-[#f6e2ad]" : "border border-[rgba(216,180,106,.35)] text-[#f1dba4]")
          }
        >
          {pending}
        </span>
      </button>
      {reviewOpen && (
        <LearningReviewModal
          company={company}
          t={t}
          onClose={() => {
            setReviewOpen(false);
            load();
            window.dispatchEvent(new Event("learning-digest-changed"));
          }}
        />
      )}
    </>
  );
}

function LearningReviewModal({ company, t, onClose }: { company: string; t: Record<string, string>; onClose: () => void }) {
  const [items, setItems] = useState<any[] | null>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(() => {
    api("/api/bot/" + company + "/suggestions")
      .then((d) => setItems(Array.isArray(d.suggestions) ? d.suggestions : []))
      .catch((err) => setError(String(err.message || err)))
      .finally(() => setInitialLoading(false));
  }, [company]);

  useEffect(load, [load]);

  async function act(item: any, kind: "approve" | "reject" | "memory") {
    const key = String(item.id ?? item.question);
    if (busy) return;
    setBusy(key);
    setError("");
    try {
      const answer = (answers[key] ?? item.suggestedAnswer ?? "").trim();
      if (kind === "memory") {
        if (item.id != null) {
          await api("/api/bot/" + company + "/tenant-memory/proposals/" + item.id + "/approve", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ content: answer })
          });
        } else {
          await api("/api/bot/" + company + "/tenant-memory/proposals/approve-unanswered", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ question: item.question, content: answer })
          });
        }
      } else if (item.id != null) {
        await api("/api/bot/" + company + "/suggestions/" + item.id + "/" + kind, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(kind === "approve" ? { answer } : {})
        });
      } else {
        await api("/api/bot/" + company + "/suggestions/" + kind + "-unanswered", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ question: item.question, answer })
        });
      }
      setItems((prev) => (prev || []).filter((row) => String(row.id ?? row.question) !== key));
      window.dispatchEvent(new Event("learning-digest-changed"));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setBusy("");
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label={t.digestReviewTitle || "Review bot learning"}
        className="mt-8 w-full max-w-3xl rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-lift"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-3">
          <h3 className="text-lg text-slate-100">{t.digestReviewTitle || "Review bot learning"}</h3>
          <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate} aria-label="Close" onClick={onClose}>
            ×
          </button>
        </div>
        <p className="mt-1 text-sm text-slate-400">
          {t.digestReviewLead || "Knowledge = documents the bot searches. Memory = confirmed facts the bot trusts first. Approve to knowledge, or approve as memory — nothing is learned until you approve."}
        </p>
        {error && (
          <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-red-300">
            <span>{error}</span>
            {items === null && (
              <button type="button" className={"rounded border border-slate-600 px-3 py-1 text-xs text-slate-100 " + hoverSlate}
                onClick={() => { setError(""); setInitialLoading(true); load(); }}>{t.retry || "Retry"}</button>
            )}
          </p>
        )}
        {initialLoading && items === null && !error && <SkeletonRows count={4} className="mt-4" />}
        {items !== null && items.length === 0 && (
          <p className="mt-4 text-sm text-slate-300">{t.digestAllClear || "All clear — nothing waiting."}</p>
        )}
        <div className="mt-4 space-y-3">
          {(items || []).map((item) => {
            const key = String(item.id ?? item.question);
            const needsAnswer = !String(item.suggestedAnswer || "").trim();
            return (
              <div key={key} className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-3">
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span className="rounded-full border border-[rgba(216,180,106,.4)] bg-[rgba(216,180,106,.1)] px-2 py-0.5 font-semibold text-[#f6e2ad]">
                    {item.source === "UNANSWERED" ? (t.digestUnanswered || "Unanswered") : (t.digestCorrection || "Correction")}
                  </span>
                  <span className="text-slate-400">×{item.hitCount || 1}</span>
                </div>
                <p className="mt-2 break-words text-sm font-semibold text-slate-100">{item.question}</p>
                {item.botAnswer ? (
                  <p className="mt-1 break-words text-sm text-slate-400">
                    {(t.digestBotSaid || "Bot said:") + " " + item.botAnswer}
                  </p>
                ) : null}
                <textarea
                  className="mt-2 w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100"
                  rows={2}
                  placeholder={needsAnswer ? (t.digestAnswerPlaceholder || "Write the correct answer…") : ""}
                  value={answers[key] ?? item.suggestedAnswer ?? ""}
                  onChange={(e) => setAnswers((prev) => ({ ...prev, [key]: e.target.value }))}
                />
                <div className="mt-2 flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={busy === key || !(answers[key] ?? item.suggestedAnswer ?? "").trim()}
                    className="rounded-full bg-gold-grad px-4 py-1.5 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-50"
                    onClick={() => act(item, "approve")}
                  >
                    {t.digestApprove || "Approve"}
                  </button>
                  <button
                    type="button"
                    disabled={busy === key || !(answers[key] ?? item.suggestedAnswer ?? "").trim()}
                    className={"rounded-full border border-[rgba(216,180,106,.5)] px-4 py-1.5 text-sm font-semibold text-[#f6e2ad] disabled:opacity-50 " + hoverSlate}
                    onClick={() => act(item, "memory")}
                  >
                    {t.memoryApprove || "Approve as memory"}
                  </button>
                  <button
                    type="button"
                    disabled={busy === key}
                    className={"rounded-full border border-slate-600 px-4 py-1.5 text-sm text-slate-100 disabled:opacity-50 " + hoverSlate}
                    onClick={() => act(item, "reject")}
                  >
                    {t.digestReject || "Reject"}
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
}
