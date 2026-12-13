import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useConfirm } from "../components/ConfirmDialog";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";

export function EngineHub({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [pickingRole, setPickingRole] = useState<{ id: string; label: string; choices: any[] } | null>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [videoTitle, setVideoTitle] = useState("");
  const [videoPrompt, setVideoPrompt] = useState("");
  const [jobs, setJobs] = useState<any[]>([]);
  const [videoNote, setVideoNote] = useState("");
  const [voiceTitle, setVoiceTitle] = useState("");
  const [voicePrompt, setVoicePrompt] = useState("");
  const [voiceJobs, setVoiceJobs] = useState<any[]>([]);
  const [voiceNote, setVoiceNote] = useState("");
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const action = useActionLock();
  const confirm = useConfirm(t.cancel || "Cancel");

  useEffect(() => {
    api("/api/engines/" + company).then(setData).catch((err) => setError(String(err.message || err)));
    api("/api/video/" + company)
      .then((body) => {
        setJobs(body.jobs || []);
        if (body.note) setVideoNote(String(body.note));
      })
      .catch(() => setJobs([]));
    api("/api/voice/" + company)
      .then((body) => {
        setVoiceJobs(body.jobs || []);
        if (body.note) setVoiceNote(String(body.note));
      })
      .catch(() => setVoiceJobs([]));
  }, [company]);

  async function assign(role: string, engineId: string) {
    if (!action.start("assign:" + role + ":" + engineId)) return;
    setError("");
    setNote("");
    try {
      const next = await api("/api/engines/" + company, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ role, engineId })
      });
      setData(next);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot change engine");
    } finally {
      action.finish();
    }
  }

  async function saveKey(provider: string) {
    const value = (drafts[provider] || "").trim();
    if (!value || !action.start("key:" + provider)) return;
    setError("");
    setNote("");
    try {
      const next = await api("/api/engines/" + company + "/keys/" + encodeURIComponent(provider), {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ apiKey: value })
      });
      setData(next);
      setDrafts((current) => ({ ...current, [provider]: "" }));
      setNote("Saved. Only the last 4 characters stay visible.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot save key");
    } finally {
      action.finish();
    }
  }

  async function clearKey(provider: string) {
    if (!action.start("clear:" + provider)) return;
    setError("");
    setNote("");
    try {
      const next = await api("/api/engines/" + company + "/keys/" + encodeURIComponent(provider), { method: "DELETE" });
      setData(next);
      setDrafts((current) => ({ ...current, [provider]: "" }));
      setNote("This company is using the platform key again.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot clear key");
    } finally {
      action.finish();
    }
  }

  function requestAssign(roleId: string, roleName: string, engine: any) {
    setPickingRole(null);
    confirm.ask({
      kind: "deactivate",
      title: "Switch engine?",
      message: `Set "${roleName}" to ${engine.name}?`,
      confirmLabel: "Switch",
      run: () => assign(roleId, engine.id)
    });
  }

  function requestSaveKey(providerId: string, providerName: string) {
    confirm.ask({
      kind: "deactivate",
      title: "Save company key?",
      message: `Replace the platform key for ${providerName} with your company key?`,
      confirmLabel: "Save key",
      run: () => saveKey(providerId)
    });
  }

  function requestClearKey(providerId: string, providerName: string) {
    confirm.ask({
      kind: "deactivate",
      title: "Remove company key?",
      message: `${providerName} will fall back to the platform key after this.`,
      confirmLabel: "Remove key",
      run: () => clearKey(providerId)
    });
  }

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const engines = data.engines || [];
  const llmEngines = engines.filter((e: any) => e.group === "llm");
  const savedKeys = llmEngines.filter((e: any) => e.companyKey);
  const byokActive = savedKeys.length > 0;

  const keyEditor = data.canEditKeys === true ? {
    drafts,
    busy: action.busy,
    onDraft: (id: string, value: string) => setDrafts((current) => ({ ...current, [id]: value })),
    onSave: requestSaveKey,
    onClear: requestClearKey
  } : null;

  return (
    <section>
      <h1 className="text-2xl font-semibold">AI Engine Hub</h1>
      <p className="mt-1 text-sm text-slate-400">
        Choose how the chatbot picks an AI model. Use Antcore Smart Routing (no keys needed) or bring your own API keys to route to specific providers.
      </p>

      {/* ── Two-card mode selector ── */}
      <div className="mt-5 grid gap-4 md:grid-cols-2">

        {/* Card 1 — Antcore Smart Routing */}
        <div className={`rounded-2xl border p-5 transition-colors ${!byokActive ? "border-teal-500 bg-[#071a1a]" : "border-slate-700 bg-[#0c1220]"}`}>
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-center gap-2">
              <svg viewBox="0 0 24 24" className="h-5 w-5 shrink-0 text-teal-300" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <path d="M12 3l1.5 4.5H18l-3.75 2.7 1.5 4.5L12 12l-3.75 2.7 1.5-4.5L6 7.5h4.5z" />
              </svg>
              <span className="font-semibold text-white">Antcore Smart Routing</span>
            </div>
            {!byokActive ? (
              <span className="shrink-0 rounded-full bg-teal-500/20 px-2 py-0.5 text-xs font-medium text-teal-300">ACTIVE</span>
            ) : (
              <span className="shrink-0 rounded-full bg-slate-800 px-2 py-0.5 text-xs text-slate-500">INACTIVE</span>
            )}
          </div>
          <p className="mt-1 text-xs text-slate-400">Recommended — Antcore provides the AI. No keys needed.</p>

          <ul className="mt-4 space-y-2.5 text-sm">
            <li className="flex items-center gap-3">
              <span className="text-base">📸</span>
              <span className="text-slate-300">Photo message</span>
              <span className="ml-auto flex items-center gap-1 text-sky-300"><LlmMark id="gemini" /> Gemini</span>
            </li>
            <li className="flex items-center gap-3">
              <span className="text-base">💬</span>
              <span className="text-slate-300">General / short</span>
              <span className="ml-auto flex items-center gap-1 text-slate-200"><LlmMark id="openai" /> ChatGPT</span>
            </li>
            <li className="flex items-center gap-3">
              <span className="text-base">🔬</span>
              <span className="text-slate-300">Technical / long</span>
              <span className="ml-auto flex items-center gap-1 text-orange-300"><LlmMark id="claude" /> Claude</span>
            </li>
            <li className="flex items-center gap-3">
              <span className="text-base">🀄</span>
              <span className="text-slate-300">Chinese message</span>
              <span className="ml-auto flex items-center gap-1 text-violet-300"><LlmMark id="qwen" /> Qwen / ChatGPT</span>
            </li>
          </ul>

          {byokActive && (
            <p className="mt-4 text-xs text-slate-500">Remove all company keys below to switch back to Smart Routing.</p>
          )}
        </div>

        {/* Card 2 — Bring Your Own Keys */}
        <div className={`rounded-2xl border p-5 transition-colors ${byokActive ? "border-teal-500 bg-[#071a1a]" : "border-slate-700 bg-[#0c1220]"}`}>
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-center gap-2">
              <svg viewBox="0 0 24 24" className="h-5 w-5 shrink-0 text-teal-300" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <circle cx="8" cy="15" r="3" />
                <path d="M11 15h9M17 12v6" />
              </svg>
              <span className="font-semibold text-white">Bring Your Own Keys</span>
            </div>
            {byokActive ? (
              <span className="shrink-0 rounded-full bg-teal-500/20 px-2 py-0.5 text-xs font-medium text-teal-300">
                ACTIVE · {savedKeys.length} key{savedKeys.length !== 1 ? "s" : ""}
              </span>
            ) : (
              <span className="shrink-0 rounded-full bg-slate-800 px-2 py-0.5 text-xs text-slate-500">INACTIVE</span>
            )}
          </div>
          <p className="mt-1 text-xs text-slate-400">Save at least one key to activate. The routing engine uses only your saved models.</p>

          {data.canEditKeys ? (
            <ul className="mt-4 space-y-3">
              {llmEngines.map((engine: any) => {
                const draft = drafts[engine.id] || "";
                const saving = action.busy === "key:" + engine.id;
                const clearing = action.busy === "clear:" + engine.id;
                return (
                  <li key={engine.id} className="flex flex-wrap items-center gap-2 text-sm">
                    <div className="flex w-24 shrink-0 items-center gap-1.5 text-slate-200">
                      <LlmMark id={engine.id} name={engine.name} />
                      <span className="truncate">{engine.name}</span>
                    </div>
                    {engine.companyKey ? (
                      <>
                        <span className="rounded bg-slate-800 px-2 py-0.5 font-mono text-xs text-emerald-400">{engine.companyKey}</span>
                        <button
                          type="button"
                          className={"rounded px-2 py-0.5 text-xs text-slate-400 disabled:opacity-60 " + hoverSlate}
                          disabled={action.busy !== ""}
                          onClick={() => requestClearKey(engine.id, engine.name)}
                        >
                          {clearing ? "Removing…" : "Remove"}
                        </button>
                      </>
                    ) : (
                      <form
                        className="flex min-w-0 flex-1 items-center gap-1.5"
                        onSubmit={(e) => { e.preventDefault(); if (draft.trim()) requestSaveKey(engine.id, engine.name); }}
                      >
                        <input
                          type="password"
                          name={"key-" + engine.id}
                          autoComplete="new-password"
                          autoCapitalize="off"
                          autoCorrect="off"
                          spellCheck={false}
                          className="min-w-0 flex-1 rounded bg-slate-900 px-2 py-1 text-xs placeholder-slate-600"
                          placeholder="Paste API key…"
                          value={draft}
                          onChange={(e) => setDrafts((c) => ({ ...c, [engine.id]: e.target.value }))}
                        />
                        <button
                          type="submit"
                          className={"shrink-0 rounded bg-teal-600 px-2 py-1 text-xs disabled:opacity-60 " + hoverTeal}
                          disabled={!draft.trim() || action.busy !== ""}
                        >
                          {saving ? "Saving…" : "Save"}
                        </button>
                      </form>
                    )}
                    <TokenPriceTip engineId={engine.id} />
                  </li>
                );
              })}
            </ul>
          ) : (
            <p className="mt-4 text-xs text-slate-500">Only an owner or admin can manage company keys.</p>
          )}
        </div>
      </div>

      {/* ── AI stack roles (always visible) ── */}
      <div className="mt-6 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <h2 className="text-sm text-slate-300">Your AI stack</h2>
        <div className="mt-3 grid gap-3 md:grid-cols-3">
          {(data.roles || []).map((role: any) => {
            const choices = engines.filter((engine: any) => engine.group === role.group && engine.connected);
            return (
              <div key={role.id} className="rounded-lg border border-slate-800 bg-[#101626] p-3">
                <div className="text-xs uppercase tracking-wide text-slate-500">{role.label}</div>
                <div className="mt-2 flex items-center gap-2 text-emerald-300">
                  {role.group === "llm" && role.engineId ? <LlmMark id={role.engineId} name={role.engineName} /> : null}
                  <span>{role.engineName || "None connected"}</span>
                  {role.group === "llm" ? <TokenPriceTip engineId={role.engineId} /> : null}
                </div>
                <p className="mt-1 text-xs text-slate-400">{role.blurb}</p>
                <button
                  className="mt-3 rounded px-1.5 py-0.5 text-xs text-emerald-400 transition-colors hover:bg-teal-900/60 hover:text-teal-200"
                  type="button"
                  onClick={() => setPickingRole({ id: role.id, label: role.label, choices })}
                >
                  Change engine
                </button>
              </div>
            );
          })}
        </div>
        {action.busy.indexOf("assign:") === 0 && <BusyLine label={t.actionWorking} />}
      </div>

      {/* ── Video & Voice engines ── */}
      <div className="mt-4 grid gap-3 lg:grid-cols-2">
        <EngineList title="Video generation engines" engines={engines.filter((e: any) => e.group === "video")} onConnect={setNote} />
        <EngineList title="Voice & audio engines" engines={engines.filter((e: any) => e.group === "voice")} onConnect={setNote} />
      </div>

      {/* ── Video job form ── */}
      <form
        className="mt-4 max-w-xl space-y-2"
        onSubmit={async (event) => {
          event.preventDefault();
          if (videoTitle.trim() === "" && videoPrompt.trim() === "") return;
          if (!action.start("video")) return;
          setError("");
          try {
            const saved = await api("/api/video", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ tenantCode: company, title: videoTitle, prompt: videoPrompt })
            });
            setJobs((rows) => [saved, ...rows.filter((row: any) => row.id !== saved.id)]);
            setVideoTitle("");
            setVideoPrompt("");
            setVideoNote(saved.note || t.videoNote);
            setNote(saved.note || t.videoNote);
          } catch (err) {
            setError(err instanceof Error ? err.message : "Cannot save video job");
          } finally {
            action.finish();
          }
        }}
      >
        <div className="flex items-center justify-between gap-2">
          <h2 className="text-lg">{t.videoJobs}</h2>
          <button
            type="button"
            className={"rounded bg-slate-800 px-3 py-1 text-xs " + hoverSlate}
            disabled={action.busy !== ""}
            onClick={async () => {
              if (!action.start("video-refresh")) return;
              try {
                const body = await api("/api/video/" + company);
                setJobs(body.jobs || []);
                if (body.note) setVideoNote(String(body.note));
              } catch (err) {
                setError(err instanceof Error ? err.message : "Cannot refresh video jobs");
              } finally {
                action.finish();
              }
            }}
          >
            Refresh
          </button>
        </div>
        <p className="text-sm text-slate-400">{videoNote || t.videoNote}</p>
        <input className="w-full rounded bg-slate-900 p-2" placeholder={t.videoTitle} value={videoTitle} onChange={(e) => setVideoTitle(e.target.value)} />
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.videoPrompt} value={videoPrompt} onChange={(e) => setVideoPrompt(e.target.value)} />
        <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={(videoTitle.trim() === "" && videoPrompt.trim() === "") || action.busy !== ""}>
          {action.busy === "video" && <BusySpinner onDark />}
          {action.busy === "video" ? t.knowledgeSaving : t.createVideo}
          {action.busy === "video" && <SavingDots />}
        </button>
        {action.busy === "video" && <BusyLine label={t.knowledgeSaving} />}
      </form>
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
                Open video
              </a>
            ) : null}
          </li>
        ))}
        {jobs.length === 0 && <li className="text-slate-500">0</li>}
      </ul>

      {/* ── Voice job form ── */}
      <form
        className="mt-6 max-w-xl space-y-2"
        onSubmit={async (event) => {
          event.preventDefault();
          if (voiceTitle.trim() === "" && voicePrompt.trim() === "") return;
          if (!action.start("voice")) return;
          setError("");
          try {
            const saved = await api("/api/voice", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ tenantCode: company, title: voiceTitle, prompt: voicePrompt })
            });
            setVoiceJobs((rows) => [saved, ...rows.filter((row: any) => row.id !== saved.id)]);
            setVoiceTitle("");
            setVoicePrompt("");
            setVoiceNote(saved.note || t.voiceNote || "");
            setNote(saved.note || t.voiceNote || "");
          } catch (err) {
            setError(err instanceof Error ? err.message : "Cannot save voice job");
          } finally {
            action.finish();
          }
        }}
      >
        <div className="flex items-center justify-between gap-2">
          <h2 className="text-lg">{t.voiceJobs || "Voice jobs"}</h2>
          <button
            type="button"
            className={"rounded bg-slate-800 px-3 py-1 text-xs " + hoverSlate}
            disabled={action.busy !== ""}
            onClick={async () => {
              if (!action.start("voice-refresh")) return;
              try {
                const body = await api("/api/voice/" + company);
                setVoiceJobs(body.jobs || []);
                if (body.note) setVoiceNote(String(body.note));
              } catch (err) {
                setError(err instanceof Error ? err.message : "Cannot refresh voice jobs");
              } finally {
                action.finish();
              }
            }}
          >
            Refresh
          </button>
        </div>
        <p className="text-sm text-slate-400">{voiceNote || t.voiceNote || "Set RUNWAY_API_KEY and assign Voice & audio, then create a speech job."}</p>
        <input className="w-full rounded bg-slate-900 p-2" placeholder={t.voiceTitle || "Voice title"} value={voiceTitle} onChange={(e) => setVoiceTitle(e.target.value)} />
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.voicePrompt || "Script to speak"} value={voicePrompt} onChange={(e) => setVoicePrompt(e.target.value)} />
        <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={(voiceTitle.trim() === "" && voicePrompt.trim() === "") || action.busy !== ""}>
          {action.busy === "voice" && <BusySpinner onDark />}
          {action.busy === "voice" ? t.knowledgeSaving : (t.createVoice || "Create speech")}
          {action.busy === "voice" && <SavingDots />}
        </button>
        {action.busy === "voice" && <BusyLine label={t.knowledgeSaving} />}
      </form>
      <ul className="mt-3 max-w-xl space-y-2 text-sm">
        {voiceJobs.map((job: any) => (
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
                Open audio
              </a>
            ) : null}
          </li>
        ))}
        {voiceJobs.length === 0 && <li className="text-slate-500">0</li>}
      </ul>

      {note && <p className="mt-3 text-sm text-slate-300">{note}</p>}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}

      {/* ── Floating engine picker modal ── */}
      {pickingRole && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4"
          onClick={() => setPickingRole(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="w-full max-w-sm rounded-2xl border border-slate-700 bg-[#0c1220] p-5 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-base font-medium text-white">Change engine</h3>
              <button
                type="button"
                className="rounded p-1 text-slate-400 transition-colors hover:text-white"
                onClick={() => setPickingRole(null)}
                aria-label="Close"
              >
                ✕
              </button>
            </div>
            <p className="mt-0.5 text-xs uppercase tracking-wide text-slate-400">{pickingRole.label}</p>
            <ul className="mt-3 space-y-2">
              {pickingRole.choices.length === 0 && (
                <li className="text-xs text-slate-500">No connected engine for this layer.</li>
              )}
              {pickingRole.choices.map((engine: any) => (
                <li key={engine.id} className="flex items-center gap-2">
                  <button
                    type="button"
                    className={"flex min-w-0 flex-1 items-center gap-2 rounded-lg border border-slate-800 bg-slate-900 px-3 py-2 text-left text-sm transition-colors " + hoverSlate}
                    onClick={() => requestAssign(pickingRole.id, pickingRole.label, engine)}
                  >
                    {engine.group === "llm" ? <LlmMark id={engine.id} name={engine.name} /> : null}
                    <span>{engine.name}</span>
                  </button>
                  {engine.group === "llm" ? <TokenPriceTip engineId={engine.id} /> : null}
                </li>
              ))}
            </ul>
          </div>
        </div>
      )}

      {confirm.dialog}
    </section>
  );
}

function llmMarkKind(id?: string, name?: string) {
  const key = `${id || ""}`.trim().toLowerCase();
  if (key === "openai" || key === "chatgpt") return "openai";
  if (key === "claude") return "claude";
  if (key === "gemini") return "gemini";
  if (key === "deepseek") return "deepseek";
  if (key === "qwen") return "qwen";
  if (key === "llama") return "llama";
  if (key === "grok") return "grok";
  const label = `${name || ""}`.toLowerCase();
  if (label.includes("chatgpt") || label.includes("gpt-4") || label.includes("openai")) return "openai";
  if (label.includes("claude")) return "claude";
  if (label.includes("gemini")) return "gemini";
  if (label.includes("deepseek")) return "deepseek";
  if (label.includes("qwen")) return "qwen";
  if (label.includes("llama")) return "llama";
  if (label.includes("grok")) return "grok";
  return "";
}

function LlmMark({ id, name }: { id?: string; name?: string }) {
  const kind = llmMarkKind(id, name);
  if (!kind) return null;
  const box = "h-5 w-5 shrink-0";
  if (kind === "openai") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-slate-100`} aria-hidden="true">
        {[0, 60, 120, 180, 240, 300].map((angle) => (
          <path
            key={angle}
            fill="currentColor"
            transform={`rotate(${angle} 12 12)`}
            d="M12 2.4C13.8 2.8 15.3 4.4 15.1 6.4 14.9 8.2 13.6 9.6 12.4 10.2 12.15 10.35 11.85 10.35 11.6 10.2 10.4 9.6 9.1 8.2 8.9 6.4 8.7 4.4 10.2 2.8 12 2.4Z"
          />
        ))}
      </svg>
    );
  }
  if (kind === "claude") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-orange-300`} aria-hidden="true">
        <path fill="currentColor" d="M12 1.8 13.2 8.2 19.4 4.8 15.6 10.1 22.2 12 15.6 13.9 19.4 19.2 13.2 15.8 12 22.2 10.8 15.8 4.6 19.2 8.4 13.9 1.8 12 8.4 10.1 4.6 4.8 10.8 8.2z" />
      </svg>
    );
  }
  if (kind === "gemini") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-sky-300`} aria-hidden="true">
        <path fill="currentColor" d="M12 2.2c.5 5.8 3 9.4 8.2 9.8-4.8.5-7.8 3-8.2 9.8-.5-5.8-3-9.4-8.2-9.8 4.8-.5 7.8-3 8.2-9.8z" />
      </svg>
    );
  }
  if (kind === "deepseek") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-cyan-300`} aria-hidden="true">
        <path fill="currentColor" d="M4.8 13.1 2.1 10.3C3.4 11.4 4.6 12.1 5.8 12.4 6.6 10.2 8.8 8.8 11.6 8.6 14 8.2 16.2 8.8 17.6 10.2 19.4 10.6 21.2 12 20.6 13.6 20 15.4 17.6 17.2 14.2 17.4 10.6 17.6 7.6 16.4 6.2 14.8L2.1 16.4C3.2 15.2 4.2 14.2 4.8 13.1Z" />
        <path d="M15.2 8.6c.4-1.2 1-2.2 1.5-3M16.8 8.8c.6-1.1 1.5-1.9 2.4-2.6" fill="none" stroke="currentColor" strokeWidth="1.2" strokeLinecap="round" />
        <circle cx="17.4" cy="12.6" r="0.55" fill="#101626" />
      </svg>
    );
  }
  if (kind === "grok") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-slate-100`} aria-hidden="true">
        <path fill="currentColor" d="M4 6.2h2.2l5.8 8.4 5.8-8.4H20L12.6 18h-1.2z" />
      </svg>
    );
  }
  if (kind === "qwen") {
    return (
      <svg viewBox="0 0 24 24" className={`${box} text-violet-300`} fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true">
        <circle cx="11.5" cy="11.2" r="5.2" />
        <path d="M15.1 15 18.6 19" />
      </svg>
    );
  }
  return (
    <svg viewBox="0 0 24 24" className={`${box} text-amber-200`} aria-hidden="true">
      <path fill="currentColor" d="M4.6 13.2c.8-.15 1.5.45 1.55 1.15-.7.45-1.6.35-2.15-.25.15-.35.35-.7.6-.9z" />
      <ellipse cx="10" cy="14.6" rx="5.1" ry="2.9" fill="currentColor" />
      <path fill="currentColor" d="M11.8 12.8c.8-3.2 2.4-5.2 3.8-6l1.6 1.8c-1.2 1.6-2 3.8-2.4 6.2z" />
      <ellipse cx="17.1" cy="7.5" rx="3.1" ry="1.85" fill="currentColor" />
      <path fill="currentColor" d="M15.3 6.3 16.2 2.5 18.1 6.2z" />
      <path fill="currentColor" d="M6.5 16.2h2.5V20.6H6.5zM11.3 16.4h2.5v4.2h-2.5z" />
    </svg>
  );
}

const TOKEN_PRICES: Record<string, string> = {
  openai: "List price for gpt-4o-mini: $0.15 in / $0.60 out per 1M tokens.",
  claude: "List price for claude-3-5-haiku-20241022: $0.80 in / $4.00 out per 1M tokens.",
  gemini: "List price for gemini-3.8-flash: $0.75 in / $3.75 out per 1M tokens through December 31, 2026.",
  deepseek: "DeepSeek's current table does not list deepseek-chat. Listed Flash is $0.15 off-peak or $0.30 peak in, and $0.60 or $1.20 out, per 1M tokens.",
  qwen: "List price for qwen-plus, prompts up to 256K: $0.40 in / $1.20 out per 1M tokens. Thinking output is $4.",
  llama: "OpenRouter lists Llama 3.3 70B from $0.10 in / $0.32 out per 1M tokens. The host can charge more.",
  grok: "xAI prices Grok per 1M tokens. The server model is grok-4 unless GROK_MODEL is set."
};

function TokenPriceTip({ engineId }: { engineId?: string }) {
  const text = engineId ? TOKEN_PRICES[engineId] : "";
  if (!text) return null;
  return (
    <span className="relative inline-flex shrink-0">
      <button
        type="button"
        className="peer inline-flex h-4 w-4 items-center justify-center rounded-full border border-slate-600 text-[10px] leading-none text-slate-400 hover:border-teal-300 hover:text-teal-200 focus:border-teal-300 focus:text-teal-200"
        aria-label="Token price"
      >
        ?
      </button>
      <span
        role="tooltip"
        className="pointer-events-none absolute left-0 top-5 z-30 hidden w-64 rounded border border-slate-700 bg-slate-950 px-2 py-1.5 text-left text-xs font-normal normal-case tracking-normal text-slate-200 shadow-lg peer-hover:block peer-focus:block"
      >
        {text}
      </span>
    </span>
  );
}

function EngineList({ title, engines, onConnect }: { title: string; engines: any[]; onConnect: (note: string) => void }) {
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-950 p-4">
      <h2 className="text-sm text-slate-300">{title}</h2>
      <ul className="mt-3 space-y-2">
        {engines.map((engine) => (
          <li key={engine.id} className="rounded-lg border border-slate-800 bg-[#101626] px-3 py-2 text-sm">
            <div className="flex items-center justify-between gap-2">
              <div className="flex min-w-0 items-center gap-2">
                {engine.group === "llm" ? <LlmMark id={engine.id} name={engine.name} /> : null}
                <div className="min-w-0">
                  <div className="flex items-center gap-1">
                    <span>{engine.name}</span>
                    {engine.group === "llm" ? <TokenPriceTip engineId={engine.id} /> : null}
                  </div>
                  <div className="text-xs text-slate-500">{engine.vendor}</div>
                </div>
              </div>
              {engine.connected ? (
                <span className="shrink-0 text-xs text-emerald-400">Connected</span>
              ) : (
                <button type="button" className={"shrink-0 rounded bg-slate-800 px-2 py-1 text-xs text-slate-300 " + hoverSlate} onClick={() => onConnect(engine.name + " is not connected. " + engine.note + ".")}>
                  Connect
                </button>
              )}
            </div>
          </li>
        ))}
      </ul>
    </div>
  );
}
