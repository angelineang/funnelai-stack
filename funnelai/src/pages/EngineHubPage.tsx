import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate, hoverTeal } from "../lib/hover";

export function EngineHub({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [picking, setPicking] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [videoTitle, setVideoTitle] = useState("");
  const [videoPrompt, setVideoPrompt] = useState("");
  const [jobs, setJobs] = useState<any[]>([]);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const action = useActionLock();

  useEffect(() => {
    api("/api/engines/" + company).then(setData).catch((err) => setError(String(err.message || err)));
    api("/api/video/" + company).then((body) => setJobs(body.jobs || [])).catch(() => setJobs([]));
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
      setPicking("");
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

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const engines = data.engines || [];

  return (
    <section>
      <h1 className="text-2xl font-semibold">AI Engine Hub</h1>
      <p className="mt-1 text-sm text-slate-400">Bring your own AI and assign it to a layer. An owner or admin can save a company key for ChatGPT, Claude, Gemini, DeepSeek, Qwen, and Llama. Chat uses that key when it is saved, and the platform key otherwise. Video and voice engines stay unconnected.</p>
      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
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
                <button className="mt-3 rounded px-1.5 py-0.5 text-xs text-emerald-400 transition-colors hover:bg-teal-900/60 hover:text-teal-200" type="button" onClick={() => setPicking(picking === role.id ? "" : role.id)}>
                  Change engine
                </button>
                {picking === role.id && (
                  <div className="mt-2 space-y-1">
                    {choices.length === 0 && <p className="text-xs text-slate-500">No connected engine for this layer.</p>}
                    {choices.map((engine: any) => (
                      <div key={engine.id} className="flex items-center gap-1">
                        <button type="button" className={"flex min-w-0 flex-1 items-center gap-2 rounded bg-slate-900 px-2 py-1 text-left text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => assign(role.id, engine.id)}>
                          {action.busy === "assign:" + role.id + ":" + engine.id ? (
                            <>
                              <BusySpinner onDark />
                              <span>{t.actionWorking}</span>
                              <SavingDots />
                            </>
                          ) : (
                            <>
                              {engine.group === "llm" ? <LlmMark id={engine.id} name={engine.name} /> : null}
                              <span>{engine.name}</span>
                            </>
                          )}
                        </button>
                        {engine.group === "llm" ? <TokenPriceTip engineId={engine.id} /> : null}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>
        {action.busy.indexOf("assign:") === 0 && <BusyLine label={t.actionWorking} />}
      </div>
      <div className="mt-4 grid gap-3 lg:grid-cols-2">
        <EngineList
          title="LLM engines"
          engines={engines.filter((engine: any) => engine.group === "llm")}
          onConnect={setNote}
          keys={data.canEditKeys === true ? {
            drafts,
            busy: action.busy,
            onDraft: (id, value) => setDrafts((current) => ({ ...current, [id]: value })),
            onSave: saveKey,
            onClear: clearKey
          } : null}
        />
        <div className="space-y-3">
          <EngineList title="Video generation engines" engines={engines.filter((engine: any) => engine.group === "video")} onConnect={setNote} />
          <EngineList title="Voice & audio engines" engines={engines.filter((engine: any) => engine.group === "voice")} onConnect={setNote} />
        </div>
      </div>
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
            setJobs((rows) => [saved, ...rows.filter((row) => row.id !== saved.id)]);
            setVideoTitle("");
            setVideoPrompt("");
            setNote(t.videoNote);
          } catch (err) {
            setError(err instanceof Error ? err.message : "Cannot save video job");
          } finally {
            action.finish();
          }
        }}
      >
        <h2 className="text-lg">{t.videoJobs}</h2>
        <p className="text-sm text-slate-400">{t.videoNote}</p>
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
        {jobs.map((job) => (
          <li key={job.id} className="rounded bg-slate-900 p-3">
            <div>{job.title}</div>
            <div className="text-slate-400">{job.prompt}</div>
            <div className="text-amber-200">{t.notConnected}</div>
          </li>
        ))}
        {jobs.length === 0 && <li className="text-slate-500">0</li>}
      </ul>
      {note && <p className="mt-3 text-sm text-slate-300">{note}</p>}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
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

const COMPANY_KEY_PROVIDERS = ["openai", "claude", "gemini", "grok", "deepseek", "qwen", "llama"];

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

type KeyEditor = {
  drafts: Record<string, string>;
  busy: string;
  onDraft: (id: string, value: string) => void;
  onSave: (id: string) => void;
  onClear: (id: string) => void;
};

function EngineList({ title, engines, onConnect, keys }: { title: string; engines: any[]; onConnect: (note: string) => void; keys?: KeyEditor | null }) {
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-950 p-4">
      <h2 className="text-sm text-slate-300">{title}</h2>
      <ul className="mt-3 space-y-2">
        {engines.map((engine) => {
          const canEditKey = !!keys && COMPANY_KEY_PROVIDERS.indexOf(engine.id) >= 0;
          const draft = keys && keys.drafts[engine.id] ? keys.drafts[engine.id] : "";
          const saving = !!keys && keys.busy === "key:" + engine.id;
          const clearing = !!keys && keys.busy === "clear:" + engine.id;
          return (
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
              {canEditKey && keys && (
                <form className="mt-2 space-y-2 border-t border-slate-800 pt-2" onSubmit={(event) => { event.preventDefault(); if (draft.trim()) keys.onSave(engine.id); }}>
                  <p className="text-xs text-slate-400">{engine.companyKey ? "Company key " + engine.companyKey : "Using the platform key."}</p>
                  <div className="flex flex-wrap gap-2">
                    <input
                      type="password"
                      name="company-model-key"
                      autoComplete="new-password"
                      autoCapitalize="off"
                      autoCorrect="off"
                      spellCheck={false}
                      className="min-w-0 flex-1 rounded bg-slate-900 px-2 py-1 text-xs"
                      placeholder="Company API key"
                      aria-label={engine.name + " company API key"}
                      value={draft}
                      onChange={(event) => keys.onDraft(engine.id, event.target.value)}
                    />
                    <button type="submit" className={"rounded bg-teal-600 px-2 py-1 text-xs disabled:opacity-70 " + hoverTeal} disabled={draft.trim() === "" || keys.busy !== ""}>
                      {saving ? "Saving" : "Save key"}
                    </button>
                    {engine.companyKey ? (
                      <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs text-slate-300 disabled:opacity-70 " + hoverSlate} disabled={keys.busy !== ""} onClick={() => keys.onClear(engine.id)}>
                        {clearing ? "Clearing" : "Use platform key"}
                      </button>
                    ) : null}
                  </div>
                </form>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}
