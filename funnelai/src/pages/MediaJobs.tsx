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
  const saveLabel = kind === "video" ? t.createVideo : (t.createVoice || "Create speech");
  const emptyNote = kind === "video"
    ? t.videoNote
    : (t.voiceNote || "Connect the platform voice key, assign Voice & audio, then create a speech job.");
  const openLabel = kind === "video" ? (t.openVideo || "Open video") : (t.openAudio || "Open audio");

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

  return (
    <div>
      <form
        className="max-w-xl space-y-2"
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
        <div className="flex items-center justify-between gap-2">
          <h2 className="text-lg text-slate-100">{heading}</h2>
          <button type="button" className={"rounded bg-slate-800 px-3 py-1 text-xs " + hoverSlate} disabled={action.busy !== ""} onClick={refresh}>
            {t.refreshJob || "Refresh"}
          </button>
        </div>
        <p className="text-sm text-slate-400">{jobNote || emptyNote}</p>
        <input className="w-full rounded bg-slate-900 p-2" placeholder={titleLabel} value={title} onChange={(e) => setTitle(e.target.value)} />
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder={promptLabel} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
        <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={(title.trim() === "" && prompt.trim() === "") || action.busy !== ""}>
          {action.busy === "save" && <BusySpinner onDark />}
          {action.busy === "save" ? t.knowledgeSaving : saveLabel}
          {action.busy === "save" && <SavingDots />}
        </button>
        {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
      </form>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      <ul className="mt-3 max-w-xl space-y-2 text-sm">
        {jobs.map((job: any) => (
          <li key={job.id} className="rounded bg-slate-900 p-3">
            <div>{job.title}</div>
            <div className="text-slate-400">{job.prompt}</div>
            <div className="text-amber-200">
              {job.provider ? String(job.provider) + " · " : ""}
              {job.status || t.notConnected}
            </div>
            {job.failureMessage ? <div className="text-red-300">{job.failureMessage}</div> : null}
            {job.outputUrl ? (
              <a className="text-teal-300 underline" href={job.outputUrl} target="_blank" rel="noreferrer">
                {openLabel}
              </a>
            ) : null}
          </li>
        ))}
        {jobs.length === 0 && <li className="text-slate-500">0</li>}
      </ul>
    </div>
  );
}
