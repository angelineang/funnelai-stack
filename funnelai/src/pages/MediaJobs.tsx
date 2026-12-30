import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { SkeletonBlock, SkeletonRows } from "../components/Skeleton";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

type Kind = "video" | "voice";

export function MediaJobs({ kind, company, t }: { kind: Kind; company: string; t: Record<string, string> }) {
  const [title, setTitle] = useState("");
  const [prompt, setPrompt] = useState("");
  const [jobs, setJobs] = useState<any[]>([]);
  const [jobNote, setJobNote] = useState("");
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [formOpen, setFormOpen] = useState(false);
  const action = useActionLock();
  const path = kind === "video" ? "/api/video" : "/api/voice";
  const heading = kind === "video" ? t.videoJobs : (t.voiceJobs || "Voice jobs");
  const titleLabel = kind === "video" ? t.videoTitle : (t.voiceTitle || "Voice title");
  const promptLabel = kind === "video" ? t.videoPrompt : (t.voicePrompt || "Script to speak");
  const saveLabel = kind === "video" ? (t.createVideo || "Create Video Job") : (t.createVoice || "Save voice job");
  const emptyNote = kind === "video"
    ? t.videoNote
    : (t.voiceNote || "Connect the platform voice key, assign Voice & audio, then create a speech job.");
  const openLabel = kind === "video" ? (t.openVideo || "Open video") : (t.openAudio || "Open audio");
  const formId = "media-job-" + kind;

  function statusView(raw: unknown) {
    const code = String(raw || "").toUpperCase();
    if (code === "SUCCEEDED" || code === "POSTED") {
      return { label: t.jobPosted || "posted", tone: "bg-emerald-950 text-emerald-200" };
    }
    if (code === "FAILED") {
      return { label: t.jobFailed || "failed", tone: "bg-red-950/70 text-red-200" };
    }
    return { label: t.jobPending || "pending", tone: "bg-amber-950/70 text-amber-200" };
  }

  useEffect(() => {
    let stopped = false;
    setInitialLoading(true);
    api(path + "/" + company)
      .then((body) => {
        if (stopped) return;
        setJobs(body.jobs || []);
        if (body.note) setJobNote(String(body.note));
        setError("");
      })
      .catch((err) => { if (!stopped) setError(err instanceof Error ? err.message : "Cannot load jobs"); })
      .finally(() => { if (!stopped) setInitialLoading(false); });
    return () => { stopped = true; };
  }, [company, path]);

  useEffect(() => {
    if (!formOpen) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape" && action.busy !== "save") setFormOpen(false);
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [formOpen, action.busy]);

  async function refresh() {
    if (!action.start("refresh")) return;
    setError("");
    try {
      const body = await api(path + "/" + company);
      setJobs(body.jobs || []);
      if (body.note) setJobNote(String(body.note));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot refresh");
    } finally {
      setInitialLoading(false);
      action.finish();
    }
  }

  const canSave = title.trim() !== "" || prompt.trim() !== "";

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-lg text-slate-100">{heading}</h2>
          {initialLoading && !jobNote
            ? <SkeletonBlock className="mt-2 h-4 w-64 max-w-full" />
            : <p className="mt-1 text-sm text-slate-400">{jobNote || emptyNote}</p>}
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <button type="button" className={"rounded bg-slate-800 px-3 py-2 text-xs " + hoverSlate} disabled={action.busy !== ""} onClick={refresh}>
            {t.refreshJob || "Refresh"}
          </button>
          <button type="button" className={"inline-flex items-center gap-2 rounded-full bg-gold-grad font-bold text-[#1a1206] shadow-gold hover:brightness-105 px-4 py-2 text-sm disabled:opacity-70 "} disabled={action.busy !== ""} onClick={() => { setError(""); setFormOpen(true); }}>
            {saveLabel}
          </button>
        </div>
      </div>
      {formOpen && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => { if (action.busy !== "save") setFormOpen(false); }}
        >
          <form
            id={formId}
            role="dialog"
            aria-modal="true"
            aria-labelledby={formId + "-title"}
            className="mt-16 w-full max-w-lg space-y-3 rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-5 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
            onSubmit={async (event) => {
              event.preventDefault();
              if (title.trim() === "" && prompt.trim() === "") return;
              if (!action.start("save")) return;
              setError("");
              try {
                const saved = await api(path, {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ tenantCode: company, title, prompt })
                });
                setJobs((rows) => [saved, ...rows.filter((row: any) => row.id !== saved.id)]);
                setTitle("");
                setPrompt("");
                setFormOpen(false);
                setJobNote(saved.note || emptyNote);
              } catch (err) {
                setError(err instanceof Error ? err.message : "Cannot save");
              } finally {
                action.finish();
              }
            }}
          >
            <div className="flex items-start justify-between gap-3">
              <h3 id={formId + "-title"} className="text-lg text-slate-100">{saveLabel}</h3>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate} aria-label={t.close || "Close"} disabled={action.busy === "save"} onClick={() => setFormOpen(false)}>×</button>
            </div>
            <input className="w-full rounded bg-slate-900 p-2" placeholder={titleLabel} value={title} onChange={(e) => setTitle(e.target.value)} />
            <textarea className="w-full rounded bg-slate-900 p-2" rows={4} placeholder={promptLabel} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
            {error && <p className="text-sm text-red-300">{error}</p>}
            {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
            <div className="flex justify-end">
              <button className={"inline-flex items-center gap-2 rounded-full bg-gold-grad font-bold text-[#1a1206] shadow-gold hover:brightness-105 px-4 py-2 text-sm disabled:opacity-70 "} type="submit" disabled={!canSave || action.busy !== ""}>
                {action.busy === "save" && <BusySpinner onDark />}
                {action.busy === "save" ? t.knowledgeSaving : saveLabel}
                {action.busy === "save" && <SavingDots />}
              </button>
            </div>
          </form>
        </div>
      )}
      {error && !formOpen && (
        <p className="mt-2 flex flex-wrap items-center gap-2 text-sm text-red-300">
          {error}
          <button type="button" className={"rounded-full border border-red-500/40 px-3 py-1 text-xs font-semibold text-red-200 " + hoverSlate} disabled={action.busy !== ""} onClick={refresh}>
            {t.retry || "Retry"}
          </button>
        </p>
      )}
      <div className="mt-4 overflow-x-auto rounded-xl border border-slate-800">
        <table className="w-full min-w-[40rem] text-left text-sm">
          <thead className="bg-slate-900 text-xs uppercase tracking-wide text-slate-400">
            <tr>
              <th className="px-3 py-2 font-medium">{t.jobColTitle || "Title"}</th>
              <th className="px-3 py-2 font-medium">{t.jobColPrompt || "Prompt"}</th>
              <th className="px-3 py-2 font-medium">{t.jobColStatus || "Status"}</th>
              <th className="px-3 py-2 font-medium">{t.jobColDetails || "Details"}</th>
            </tr>
          </thead>
          <tbody>
            {jobs.map((job: any) => {
              const status = statusView(job.status);
              return (
                <tr key={job.id} className="border-t border-slate-800 bg-[#0b1426]">
                  <td className="px-3 py-3 align-top text-slate-100">{job.title || "—"}</td>
                  <td className="max-w-xs px-3 py-3 align-top text-slate-400">
                    <div className="line-clamp-3 whitespace-pre-wrap">{job.prompt || "—"}</div>
                  </td>
                  <td className="px-3 py-3 align-top">
                    <span className={"inline-flex rounded-full px-2 py-0.5 text-[11px] font-medium " + status.tone}>{status.label}</span>
                    {job.provider ? <div className="mt-1 text-xs text-slate-500">{job.provider}</div> : null}
                  </td>
                  <td className="px-3 py-3 align-top">
                    {job.failureMessage ? <div className="text-red-300">{job.failureMessage}</div> : null}
                    {job.outputUrl ? (
                      <a className="text-teal-300 underline" href={job.outputUrl} target="_blank" rel="noreferrer">
                        {openLabel}
                      </a>
                    ) : null}
                    {!job.failureMessage && !job.outputUrl ? <span className="text-slate-500">—</span> : null}
                  </td>
                </tr>
              );
            })}
            {initialLoading && jobs.length === 0 && (
              <tr className="border-t border-slate-800 bg-[#0b1426]">
                <td className="px-3 py-3" colSpan={4}><SkeletonRows count={3} /></td>
              </tr>
            )}
            {!initialLoading && !error && jobs.length === 0 && (
              <tr className="border-t border-slate-800 bg-[#0b1426]">
                <td className="px-3 py-6 text-center text-slate-500" colSpan={4}>0</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
