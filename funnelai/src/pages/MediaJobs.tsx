import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";

type Kind = "video" | "voice";

export function MediaJobs({ kind, company, t }: { kind: Kind; company: string; t: Record<string, string> }) {
  const [title, setTitle] = useState("");
  const [prompt, setPrompt] = useState("");
  const [jobs, setJobs] = useState<any[]>([]);
  const [jobNote, setJobNote] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const path = kind === "video" ? "/api/video" : "/api/voice";
  const heading = kind === "video" ? t.videoJobs : (t.voiceJobs || "Voice jobs");
  const titleLabel = kind === "video" ? t.videoTitle : (t.voiceTitle || "Voice title");
  const promptLabel = kind === "video" ? t.videoPrompt : (t.voicePrompt || "Script to speak");
  const saveLabel = kind === "video" ? t.createVideo : (t.createVoice || "Save voice job");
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
    api(path + "/" + company)
      .then((body) => {
        setJobs(body.jobs || []);
        if (body.note) setJobNote(String(body.note));
      })
      .catch(() => setJobs([]));
  }, [company, path]);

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
      action.finish();
    }
  }

  const canSave = title.trim() !== "" || prompt.trim() !== "";

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-lg text-slate-100">{heading}</h2>
          <p className="mt-1 text-sm text-slate-400">{jobNote || emptyNote}</p>
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <button type="button" className={"rounded bg-slate-800 px-3 py-2 text-xs " + hoverSlate} disabled={action.busy !== ""} onClick={refresh}>
            {t.refreshJob || "Refresh"}
          </button>
          <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 text-sm disabled:opacity-70 " + hoverTeal} type="submit" form={formId} disabled={!canSave || action.busy !== ""}>
            {action.busy === "save" && <BusySpinner onDark />}
            {action.busy === "save" ? t.knowledgeSaving : saveLabel}
            {action.busy === "save" && <SavingDots />}
          </button>
        </div>
      </div>
      <form
        id={formId}
        className="mt-3 max-w-xl space-y-2"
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
            setJobNote(saved.note || emptyNote);
          } catch (err) {
            setError(err instanceof Error ? err.message : "Cannot save");
          } finally {
            action.finish();
          }
        }}
      >
        <input className="w-full rounded bg-slate-900 p-2" placeholder={titleLabel} value={title} onChange={(e) => setTitle(e.target.value)} />
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder={promptLabel} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
        {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
      </form>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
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
                <tr key={job.id} className="border-t border-slate-800 bg-[#0c1220]">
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
            {jobs.length === 0 && (
              <tr className="border-t border-slate-800 bg-[#0c1220]">
                <td className="px-3 py-6 text-center text-slate-500" colSpan={4}>0</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
