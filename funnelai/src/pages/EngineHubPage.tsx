import { useEffect, useState } from "react";
import { BusyLine } from "../components/Busy";
import { EngineLogo } from "../components/EngineLogo";
import { SkeletonCards } from "../components/Skeleton";
import { useConfirm } from "../components/ConfirmDialog";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

export function EngineHub({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [pickingRole, setPickingRole] = useState<{ id: string; label: string; choices: any[] } | null>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const action = useActionLock();
  const confirm = useConfirm(t.cancel || "Cancel");

  useEffect(() => {
    api("/api/engines/" + company).then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);

  // Errors/notes float at the top of the screen (toast) instead of
  // sitting at the page bottom where they are easy to miss.
  useEffect(() => {
    if (!error) return;
    const timer = setTimeout(() => setError(""), 10000);
    return () => clearTimeout(timer);
  }, [error]);
  useEffect(() => {
    if (!note) return;
    const timer = setTimeout(() => setNote(""), 8000);
    return () => clearTimeout(timer);
  }, [note]);

  const toast = (error || note) && (
    <div className="pointer-events-none fixed inset-x-0 top-4 z-[80] flex flex-col items-center gap-2 px-4" role="status" aria-live="polite">
      {error && (
        <div className="pointer-events-auto flex w-full max-w-2xl items-start gap-3 rounded-xl border border-red-400/50 bg-[#2a0f14]/95 px-4 py-3 text-sm text-red-200 shadow-2xl backdrop-blur">
          <span className="flex-1">{error}</span>
          <button type="button" aria-label="Close" onClick={() => setError("")} className="shrink-0 rounded-full px-1 text-red-200/80 hover:text-white">×</button>
        </div>
      )}
      {note && (
        <div className="pointer-events-auto flex w-full max-w-2xl items-start gap-3 rounded-xl border border-[rgba(216,180,106,.45)] bg-[#101a2e]/95 px-4 py-3 text-sm text-slate-100 shadow-2xl backdrop-blur">
          <span className="flex-1">{note}</span>
          <button type="button" aria-label="Close" onClick={() => setNote("")} className="shrink-0 rounded-full px-1 text-slate-300/80 hover:text-white">×</button>
        </div>
      )}
    </div>
  );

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
      const test = next.keyTest || {};
      const testNote = test.status === "VALID"
        ? "Key tested: Valid."
        : "Key tested: " + (test.status || "Untested") + (test.message ? " — " + test.message : "");
      if (next.llmMode !== "BYOK") {
        // Saving a key never silently flips the mode; prompt to switch.
        setNote("Saved encrypted. Only the last 4 characters stay visible. " + testNote
          + " The key stays inactive in Smart Routing until you switch to BYOK.");
        if (test.status === "VALID" || test.status === "QUOTA") {
          confirm.ask({
            kind: "deactivate",
            title: "Switch to BYOK now?",
            message: "Your key is saved and encrypted. Switch to BYOK so the bot uses your keys? "
              + "You pay the providers directly and no plan AI credits are used. "
              + "There is no platform fallback in BYOK if your keys fail. "
              + "You can switch back to Smart Routing anytime; keys stay saved.",
            confirmLabel: "Switch to BYOK",
            run: () => switchMode("BYOK")
          });
        }
      } else {
        setNote("Saved encrypted. Only the last 4 characters stay visible. " + testNote);
      }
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
      setNote(next.llmMode === "BYOK" && !(next.usableKeyCount > 0)
        ? "Key removed. BYOK now has no usable key — the bot cannot answer until you add a valid key or switch to Smart Routing."
        : "Key removed. Mode unchanged.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot clear key");
    } finally {
      action.finish();
    }
  }

  async function switchMode(mode: string) {
    if (!action.start("mode:" + mode)) return;
    setError("");
    setNote("");
    try {
      const next = await api("/api/engines/" + company + "/mode", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ mode })
      });
      setData(next);
      setNote(mode === "BYOK"
        ? "BYOK active. The bot uses only your keys — you pay providers, no plan AI credits."
        : "Smart Routing active. Usage uses plan AI credits. Saved keys stay encrypted and inactive.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot switch mode");
    } finally {
      action.finish();
    }
  }

  function requestSwitchMode(mode: string) {
    if (!data || data.llmMode === mode || !data.canEditKeys) return;
    if (mode === "BYOK" && !(data.usableKeyCount > 0)) {
      setError("Add and test at least one valid API key below before switching to BYOK. "
        + "BYOK has no platform fallback, so the bot would have no model to answer with.");
      return;
    }
    confirm.ask({
      kind: "deactivate",
      title: mode === "BYOK" ? "Switch to BYOK?" : "Switch to Smart Routing?",
      message: mode === "BYOK"
        ? "The bot will use only your saved keys. You pay the providers directly and no plan AI credits are used. "
          + "If all your keys fail (invalid/quota), the bot cannot answer — there is no platform fallback in BYOK."
        : "The bot will use Antcore Smart Routing and usage counts against your plan AI credits. "
          + "Your saved keys stay encrypted and inactive, ready if you switch back to BYOK.",
      confirmLabel: mode === "BYOK" ? "Switch to BYOK" : "Switch to Smart Routing",
      run: () => switchMode(mode)
    });
  }

  async function testKey(provider: string) {
    if (!action.start("test:" + provider)) return;
    setError("");
    setNote("");
    try {
      const next = await api("/api/engines/" + company + "/keys/" + encodeURIComponent(provider) + "/test", { method: "POST" });
      setData(next);
      const test = next.keyTest || {};
      setNote("Key test: " + (test.status || "Untested") + (test.message ? " — " + test.message : ""));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot test key");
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
    const byok = data && data.llmMode === "BYOK";
    confirm.ask({
      kind: "deactivate",
      title: "Save company key?",
      message: byok
        ? `Save your ${providerName} key (encrypted) and test it? BYOK replies will use your keys.`
        : `Save your ${providerName} key (encrypted) and test it? It stays inactive in Smart Routing until you switch to BYOK — saving does not switch the mode.`,
      confirmLabel: "Save key",
      run: () => saveKey(providerId)
    });
  }

  function requestClearKey(providerId: string, providerName: string) {
    confirm.ask({
      kind: "deactivate",
      title: "Remove company key?",
      message: data && data.llmMode === "BYOK"
        ? `${providerName} will be removed from your BYOK pool. There is no platform fallback in BYOK.`
        : `Remove the saved ${providerName} key? Smart Routing is unaffected.`,
      confirmLabel: "Remove key",
      run: () => clearKey(providerId)
    });
  }

  if (!data) {
    return (
      <section>
        {toast}
        <h1 className="text-4xl leading-none text-[#f4eee2]">AI Engine Hub</h1>
        {error
          ? <p className="mt-4 rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">AI Engine Hub could not load.</p>
          : <SkeletonCards count={2} gridClassName="mt-5 grid gap-4 md:grid-cols-2" />}
      </section>
    );
  }

  const engines = data.engines || [];
  const llmEngines = engines.filter((e: any) => e.group === "llm");
  const savedKeys = llmEngines.filter((e: any) => e.companyKey);
  const byokActive = data.llmMode === "BYOK";
  const problemKeys = savedKeys.filter((e: any) => e.keyStatus === "INVALID" || e.keyStatus === "QUOTA");

  const keyEditor = data.canEditKeys === true ? {
    drafts,
    busy: action.busy,
    onDraft: (id: string, value: string) => setDrafts((current) => ({ ...current, [id]: value })),
    onSave: requestSaveKey,
    onClear: requestClearKey
  } : null;

  return (
    <section>
      {toast}
      <h1 className="text-4xl leading-none text-[#f4eee2]">AI Engine Hub</h1>
      <p className="mt-1 text-sm text-slate-400">
        Choose one AI Engine mode. Smart Routing uses plan AI credits with no keys needed. BYOK uses only your own keys — you pay providers, no credits.
      </p>
      {byokActive && problemKeys.length > 0 && (
        <p className="mt-3 rounded-xl border border-amber-400/40 bg-amber-400/10 px-3 py-2 text-sm text-amber-200">
          BYOK alert: {problemKeys.map((e: any) => e.name + " key is " + String(e.keyStatus).toLowerCase()).join(", ")}.
          {data.usableKeyCount > 0
            ? " Replies use your other valid keys."
            : " No usable key left — the bot cannot answer until you fix a key or switch to Smart Routing."}
        </p>
      )}

      {/* ── Two-card mode selector ── */}
      <div className="mt-5 grid gap-4 md:grid-cols-2">

        {/* Card 1 — Antcore Smart Routing */}
        <div
          role="radio"
          aria-checked={!byokActive}
          onClick={() => requestSwitchMode("PLATFORM")}
          className={`rounded-2xl border p-5 transition-colors ${!byokActive ? "border-teal-500 bg-[#071a1a]" : "border-slate-700 bg-[#0b1426]"} ${byokActive && data.canEditKeys ? "cursor-pointer" : ""}`}
        >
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
          <p className="mt-1 text-xs text-slate-400">Recommended — Antcore provides the AI. No keys needed. Uses plan AI credits.</p>

          <ul className="mt-4 space-y-2.5 text-sm">
            <li className="flex items-center gap-3">
              <span className="text-base">📸</span>
              <span className="text-slate-300">Photo message</span>
              <span className="ml-auto flex items-center gap-1 text-sky-300"><EngineLogo id="gemini" /> Gemini</span>
            </li>
            <li className="flex items-center gap-3">
              <span className="text-base">💬</span>
              <span className="text-slate-300">General / short</span>
              <span className="ml-auto flex items-center gap-1 text-slate-200"><EngineLogo id="openai" /> ChatGPT</span>
            </li>
            <li className="flex items-center gap-3">
              <span className="text-base">🔬</span>
              <span className="text-slate-300">Technical / long</span>
              <span className="ml-auto flex items-center gap-1 text-orange-300"><EngineLogo id="claude" /> Claude</span>
            </li>
            <li className="flex items-center gap-3">
              <span className="text-base">🀄</span>
              <span className="text-slate-300">Chinese message</span>
              <span className="ml-auto flex items-center gap-1 text-slate-200"><EngineLogo id="openai" /> ChatGPT</span>
            </li>
          </ul>

          {byokActive && data.canEditKeys && (
            <button
              type="button"
              className="mt-4 rounded-full border border-teal-500/50 px-3 py-1 text-xs font-medium text-teal-300 disabled:opacity-60"
              disabled={action.busy !== ""}
              onClick={(e) => { e.stopPropagation(); requestSwitchMode("PLATFORM"); }}
            >
              Switch to Smart Routing
            </button>
          )}
          {byokActive && (
            <p className="mt-2 text-xs text-slate-500">Saved keys stay encrypted and inactive in Smart Routing.</p>
          )}
        </div>

        {/* Card 2 — Bring Your Own Keys */}
        <div
          role="radio"
          aria-checked={byokActive}
          className={`rounded-2xl border p-5 transition-colors ${byokActive ? "border-teal-500 bg-[#071a1a]" : "border-slate-700 bg-[#0b1426]"}`}
        >
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-center gap-2">
              <svg viewBox="0 0 24 24" className="h-5 w-5 shrink-0 text-teal-300" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <circle cx="8" cy="15" r="3" />
                <path d="M11 15h9M17 12v6" />
              </svg>
              <span className="font-semibold text-white">BYOK — Bring Your Own Keys</span>
            </div>
            {byokActive ? (
              <span className="shrink-0 rounded-full bg-teal-500/20 px-2 py-0.5 text-xs font-medium text-teal-300">
                ACTIVE · {savedKeys.length} key{savedKeys.length !== 1 ? "s" : ""}
              </span>
            ) : (
              <span className="shrink-0 rounded-full bg-slate-800 px-2 py-0.5 text-xs text-slate-500">INACTIVE</span>
            )}
          </div>
          <p className="mt-1 text-xs text-slate-400">You pay providers directly, no plan AI credits. Routing uses only your saved valid keys — no platform fallback.</p>
          {!byokActive && data.canEditKeys && (
            <button
              type="button"
              className="mt-3 rounded-full border border-teal-500/50 px-3 py-1 text-xs font-medium text-teal-300 disabled:opacity-60"
              disabled={action.busy !== ""}
              onClick={() => requestSwitchMode("BYOK")}
            >
              Switch to BYOK
            </button>
          )}
          {!byokActive && savedKeys.length > 0 && (
            <p className="mt-2 text-xs text-slate-500">{savedKeys.length} key{savedKeys.length !== 1 ? "s" : ""} saved encrypted, inactive until you switch to BYOK.</p>
          )}

          {data.canEditKeys ? (
            <ul className="mt-4 space-y-3">
              {llmEngines.map((engine: any) => {
                const draft = drafts[engine.id] || "";
                const saving = action.busy === "key:" + engine.id;
                const clearing = action.busy === "clear:" + engine.id;
                return (
                  <li key={engine.id} className="flex flex-wrap items-center gap-2 text-sm">
                    <div className="flex w-32 shrink-0 items-center gap-1.5 text-slate-200">
                      <EngineLogo id={engine.id} name={engine.name} />
                      <span className="truncate">{engine.name}</span>
                    </div>
                    {engine.companyKey ? (
                      <>
                        <span className="rounded bg-slate-800 px-2 py-0.5 font-mono text-xs text-emerald-400">{engine.companyKey}</span>
                        <KeyStatusChip status={engine.keyStatus} />
                        <button
                          type="button"
                          className={"rounded px-2 py-0.5 text-xs text-teal-300 disabled:opacity-60 " + hoverSlate}
                          disabled={action.busy !== ""}
                          onClick={() => testKey(engine.id)}
                        >
                          {action.busy === "test:" + engine.id ? "Testing…" : "Test key"}
                        </button>
                        <button
                          type="button"
                          className={"rounded px-2 py-0.5 text-xs text-slate-400 disabled:opacity-60 " + hoverSlate}
                          disabled={action.busy !== ""}
                          onClick={() => requestClearKey(engine.id, engine.name)}
                        >
                          {clearing ? "Removing…" : "Remove"}
                        </button>
                        {(engine.keyLastTestedAt || engine.keyLastError) && (
                          <span className="w-full text-[11px] text-slate-500">
                            {engine.keyLastTestedAt ? "Last tested " + new Date(engine.keyLastTestedAt).toLocaleString() : ""}
                            {engine.keyLastError ? (engine.keyLastTestedAt ? " · " : "") + engine.keyLastError : ""}
                          </span>
                        )}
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
                          className={"min-w-[3.75rem] shrink-0 rounded-full bg-gold-grad px-2 py-1 text-center text-xs font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60"}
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
                  {role.engineId ? <EngineLogo id={role.engineId} name={role.engineName} /> : null}
                  <span>{role.engineName || "None connected"}</span>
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
      <p className="mt-3 text-sm text-slate-400">{t.engineJobsMoved || "Video jobs and voice jobs are the tabs in Social Publisher."}</p>


      {/* ── Floating engine picker modal ── */}
      {pickingRole && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4"
          onClick={() => setPickingRole(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="w-full max-w-sm rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-5 shadow-2xl"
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
                    <EngineLogo id={engine.id} name={engine.name} />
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


function KeyStatusChip({ status }: { status?: string }) {
  const value = (status || "UNTESTED").toUpperCase();
  const style = value === "VALID"
    ? "bg-emerald-500/15 text-emerald-300"
    : value === "INVALID"
      ? "bg-rose-500/15 text-rose-300"
      : value === "QUOTA"
        ? "bg-amber-500/15 text-amber-300"
        : "bg-slate-800 text-slate-400";
  const label = value === "VALID" ? "Valid" : value === "INVALID" ? "Invalid" : value === "QUOTA" ? "Quota" : "Untested";
  return <span className={`shrink-0 rounded-full px-2 py-0.5 text-[11px] font-medium ${style}`}>{label}</span>;
}

const TOKEN_PRICES: Record<string, string> = {
  openai: "List price for gpt-4o-mini: $0.15 in / $0.60 out per 1M tokens.",
  claude: "List price for claude-3-5-haiku-20241022: $0.80 in / $4.00 out per 1M tokens.",
  gemini: "List price for gemini-3.8-flash: $0.75 in / $3.75 out per 1M tokens through December 31, 2026.",
  deepseek: "DeepSeek's current table does not list deepseek-chat. Listed Flash is $0.15 off-peak or $0.30 peak in, and $0.60 or $1.20 out, per 1M tokens.",
  qwen: "List price for qwen-plus, prompts up to 256K: $0.40 in / $1.20 out per 1M tokens. Thinking output is $4.",
  llama: "OpenRouter lists Llama 3.3 70B from $0.10 in / $0.32 out per 1M tokens. The host can charge more.",
  grok: "xAI prices Grok per 1M tokens. The server model is grok-4 unless GROK_MODEL is set.",
  "muse-spark": "Meta Model API list price for muse-spark-1.3: $1.25 in / $4.25 out per 1M tokens (cached input $0.15). Strong tier for complex replies.",
  "muse-ember": "Meta Model API list price for muse-ember-1.1: $0.07 in / $0.35 out per 1M tokens (cached input $0.002). Cheap/fast tier for simple replies."
};

function TokenPriceTip({ engineId }: { engineId?: string }) {
  const key = `${engineId || ""}`.trim().toLowerCase().replace(/_/g, "-");
  const text = TOKEN_PRICES[key] || (key === "spark" ? TOKEN_PRICES["muse-spark"] : key === "ember" ? TOKEN_PRICES["muse-ember"] : "");
  if (!text) return <span className="inline-flex h-4 w-4 shrink-0" aria-hidden="true" />;
  return (
    <span className="relative inline-flex h-4 w-4 shrink-0 items-center justify-center">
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
                <EngineLogo id={engine.id} name={engine.name} />
                <div className="min-w-0">
                  <div className="flex items-center gap-1">
                    <span>{engine.name}</span>
                    {engine.group === "llm" ? <TokenPriceTip engineId={engine.id} /> : null}
                  </div>
                </div>
              </div>
              {engine.connected ? (
                <span className="inline-flex shrink-0 items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-xs font-medium text-gold-200"><span className="h-1.5 w-1.5 rounded-full bg-emerald-400" aria-hidden="true" />Connected</span>
              ) : (
                <button type="button" className={"shrink-0 rounded-full bg-gold-grad px-3 py-1 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105"} onClick={() => onConnect(engine.name + " is not connected. " + engine.note + ".")}>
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
