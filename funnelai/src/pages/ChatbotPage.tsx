import { type FormEvent, useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode, colonyTokenQuota } from "../lib/colony";
import { hoverSlate } from "../lib/hover";

/** Language models ChatbotAgentService accepts. Video and voice engines are not included. */
const BACKEND_LLMS = [
  { id: "openai", label: "ChatGPT / GPT-4o" },
  { id: "claude", label: "Claude" },
  { id: "gemini", label: "Gemini" },
  { id: "deepseek", label: "DeepSeek" },
  { id: "qwen", label: "Qwen" },
  { id: "llama", label: "Llama" }
];

function llmChoices(body: any) {
  const allowed = new Set(BACKEND_LLMS.map((item) => item.id));
  const engines = Array.isArray(body && body.engines) ? body.engines : [];
  const options: { id: string; label: string }[] = [];
  engines.forEach((engine: any) => {
    const id = String(engine && engine.id || "");
    if (!engine || engine.group !== "llm" || !allowed.has(id)) return;
    if (options.some((option) => option.id === id)) return;
    options.push({ id, label: String(engine.name || id) });
  });
  return options.length > 0 ? options : BACKEND_LLMS.slice();
}

const PERSONALITIES = [
  { id: "gentle", mark: "Ge" },
  { id: "professional", mark: "Pr" },
  { id: "playful", mark: "Pl" },
  { id: "confident", mark: "Co" },
  { id: "calm", mark: "Ca" },
  { id: "chatty", mark: "Ch" },
  { id: "expert", mark: "Ex" }
];

const LANGUAGES = [
  { id: "en", key: "langEnglish" },
  { id: "ms", key: "langMalay" },
  { id: "zh", key: "langMandarin" },
  { id: "yue", key: "langCantonese" }
];

function fill(template: string, values: Record<string, string | number>) {
  return template.replace(/\{(\w+)\}/g, (_, key: string) => {
    const value = values[key];
    return value == null ? "" : String(value);
  });
}

function storedCount(value: unknown) {
  if (value == null || value === "") return 0;
  const n = Number(value);
  if (!Number.isFinite(n) || n < 0) return 0;
  return Math.floor(n);
}

function firstName(displayName: string) {
  const part = displayName.trim().split(/\s+/)[0] || "";
  return part.toLowerCase();
}

const labelClass = "text-[11px] font-medium uppercase tracking-wide text-slate-400";
const fieldClass = "mt-1 w-full rounded-lg border border-slate-700 bg-[#0c1222] px-3 py-2 text-sm text-slate-100 outline-none placeholder:text-slate-500 focus:border-orange-500";

function personalityMark(id: string) {
  const found = PERSONALITIES.find((item) => item.id === id);
  return found ? found.mark : "Ai";
}

export function Child({
  company,
  colony,
  displayName,
  t
}: {
  company: string;
  colony: string;
  displayName: string;
  t: Record<string, string>;
}) {
  const [agents, setAgents] = useState<any[] | null>(null);
  const [usage, setUsage] = useState({ tokensMonth: 0, messagesMonth: 0, cacheHitsMonth: 0 });
  const [providers, setProviders] = useState<{ id: string; label: string }[]>([]);
  const [creating, setCreating] = useState(false);
  const [botName, setBotName] = useState("");
  const [botIndustry, setBotIndustry] = useState("");
  const [botLanguage, setBotLanguage] = useState("en");
  const [botProvider, setBotProvider] = useState("openai");
  const [botGreeting, setBotGreeting] = useState("");
  const [botPersonality, setBotPersonality] = useState("gentle");
  const [botContext, setBotContext] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const name = firstName(displayName);
  const quota = colonyTokenQuota[colonyCode(colony, company)] || colonyTokenQuota.sprout;
  const tokens = usage.tokensMonth;
  const messages = usage.messagesMonth;
  const cacheHits = usage.cacheHitsMonth;
  const pct = quota > 0 ? Math.round((tokens / quota) * 100) : 0;
  const rate = messages > 0 ? Math.round((cacheHits / messages) * 100) : 0;

  function languageLabel(id: string) {
    const found = LANGUAGES.find((item) => item.id === id);
    return found ? t[found.key] : id;
  }

  function providerLabel(id: string) {
    if (id === "azure-openai") return t.azureOpenAi;
    const found = providers.find((item) => item.id === id);
    return found ? found.label : id;
  }

  function resetForm() {
    setBotName("");
    setBotIndustry("");
    setBotGreeting("");
    setBotContext("");
    setBotPersonality("gentle");
    setBotLanguage("en");
    setBotProvider(providers.some((item) => item.id === "openai") ? "openai" : providers[0] ? providers[0].id : "openai");
  }

  function closeDialog() {
    if (action.busy !== "") return;
    resetForm();
    setCreating(false);
  }

  useEffect(() => {
    let stopped = false;
    api("/api/child/" + company + "/agents")
      .then((body) => {
        if (stopped) return;
        setAgents(body.agents || []);
        const month = body.usage || {};
        setUsage({
          tokensMonth: storedCount(month.tokensMonth),
          messagesMonth: storedCount(month.messagesMonth),
          cacheHitsMonth: storedCount(month.cacheHitsMonth)
        });
      })
      .catch((err) => {
        if (!stopped) setError(String(err.message || err));
      });
    api("/api/engines/" + company)
      .then((body) => {
        if (stopped) return;
        const options = llmChoices(body);
        setProviders(options);
        setBotProvider((current) => (options.some((option) => option.id === current) ? current : options[0].id));
      })
      .catch(() => {
        if (stopped) return;
        setProviders(BACKEND_LLMS);
        setBotProvider((current) => (BACKEND_LLMS.some((option) => option.id === current) ? current : "openai"));
      });
    return () => {
      stopped = true;
    };
  }, [company]);

  useEffect(() => {
    if (!creating) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape" && action.busy === "") {
        resetForm();
        setCreating(false);
      }
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [creating, action.busy, providers]);

  async function createBot(event: FormEvent) {
    event.preventDefault();
    if (botName.trim() === "" || !action.start("create-bot")) return;
    setError("");
    try {
      const saved = await api("/api/child/" + company + "/agents", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: botName.trim(),
          industry: botIndustry.trim(),
          language: botLanguage,
          llmProvider: botProvider || "openai",
          greeting: botGreeting.trim(),
          personality: botPersonality,
          context: botContext.trim()
        })
      });
      setAgents(saved.agents || []);
      const month = saved.usage || {};
      setUsage({
        tokensMonth: storedCount(month.tokensMonth),
        messagesMonth: storedCount(month.messagesMonth),
        cacheHitsMonth: storedCount(month.cacheHitsMonth)
      });
      resetForm();
      setCreating(false);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold text-white">{name ? fill(t.chatHi, { name }) : t.chatHiPlain}</h1>
        <p className="mt-2 max-w-3xl text-sm text-slate-400">{t.chatIsolated}</p>
      </div>
      <div className="grid gap-3 md:grid-cols-3">
        <article className="rounded-xl border border-slate-800 bg-[#101624] p-4">
          <div className="text-xs uppercase tracking-wide text-slate-500">{t.chatThisMonth} · {t.chatTokensUsed}</div>
          <div className="mt-2 text-xl font-semibold text-white">
            {tokens.toLocaleString("en-US")} / {quota.toLocaleString("en-US")}
          </div>
          <div className="mt-3 h-1 overflow-hidden rounded-full bg-slate-800">
            <div className="h-full bg-orange-500" style={{ width: Math.min(100, Math.max(0, pct)) + "%" }} />
          </div>
          <p className="mt-2 text-xs text-slate-400">{fill(t.chatQuotaLine, { pct, colony: colonyCode(colony, company) })}</p>
        </article>
        <article className="rounded-xl border border-slate-800 bg-[#101624] p-4">
          <div className="text-xs uppercase tracking-wide text-slate-500">{t.chatCacheRate}</div>
          <div className="mt-2 text-xl font-semibold text-white">{rate}%</div>
          <p className="mt-2 text-xs text-slate-400">{fill(t.chatServed, { n: cacheHits.toLocaleString("en-US") })}</p>
        </article>
        <article className="rounded-xl border border-slate-800 bg-[#101624] p-4">
          <div className="text-xs uppercase tracking-wide text-slate-500">{t.chatbotCount}</div>
          <div className="mt-2 text-xl font-semibold text-white">{agents ? agents.length : 0}</div>
        </article>
      </div>
      <div>
        <h2 className="text-lg font-medium text-white">{t.chatYours}</h2>
        {error && !creating && <p className="mt-2 text-sm text-red-300">{error}</p>}
        <div className="mt-3 grid gap-3 lg:grid-cols-2">
          {(agents || []).map((agent) => {
            const channels = storedCount(agent.channelCount != null ? agent.channelCount : agent.channels);
            const unanswered = storedCount(agent.unanswered);
            const knowledge = storedCount(agent.knowledge);
            const cache30 = storedCount(agent.cacheHits30d);
            const messages30 = storedCount(agent.messages30d);
            const live = String(agent.status || "").toUpperCase() === "LIVE" || agent.live === true;
            return (
              <article key={agent.id} className="rounded-xl border border-slate-800 bg-[#101624] p-4">
                <div className="flex gap-3">
                  <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-orange-500/15 text-xs font-semibold text-orange-200" title={t["bot" + String(agent.personality || "").charAt(0).toUpperCase() + String(agent.personality || "").slice(1)] || ""}>
                    {personalityMark(String(agent.personality || ""))}
                  </div>
                  <div className="min-w-0">
                    <div className="font-medium text-white">{agent.name}</div>
                    <div className="text-sm text-slate-400">{languageLabel(String(agent.language || ""))} · {providerLabel(String(agent.llmProvider || ""))}</div>
                    <div className="mt-2 flex flex-wrap gap-2">
                      <span className={`rounded-full border px-2 py-0.5 text-[11px] font-medium tracking-wide ${live ? "border-emerald-700 text-emerald-200" : "border-slate-600 text-slate-300"}`}>{live ? t.chatLive : t.chatDraft}</span>
                      <span className="rounded-full border border-slate-700 px-2 py-0.5 text-[11px] text-slate-300">{fill(t.chatChannelCount, { n: channels })}</span>
                      <span className="rounded-full border border-slate-700 px-2 py-0.5 text-[11px] text-slate-300">{fill(t.chatUnanswered, { n: unanswered })}</span>
                    </div>
                    <p className="mt-2 text-xs text-slate-500">
                      {knowledge.toLocaleString("en-US")} {t.chatKnowledge} · {cache30.toLocaleString("en-US")} {t.chatCache30} · {messages30.toLocaleString("en-US")} {t.chatMessages30}
                    </p>
                  </div>
                </div>
              </article>
            );
          })}
          {!creating && (
            <button
              type="button"
              className="flex min-h-[8rem] items-center justify-center rounded-xl border border-dashed border-slate-600 bg-transparent px-4 py-6 text-sm text-slate-300 transition-colors hover:border-orange-500 hover:text-white"
              onClick={() => {
                resetForm();
                setError("");
                setCreating(true);
              }}
            >
              {t.chatCreate}
            </button>
          )}
        </div>
      </div>
      {creating && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={closeDialog}
        >
          <form
            role="dialog"
            aria-modal="true"
            aria-labelledby="create-chatbot-title"
            className="mt-6 w-full max-w-5xl space-y-4 rounded-2xl border border-slate-700 bg-[#0c1220] p-5 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
            onSubmit={createBot}
          >
            <div>
              <h2 id="create-chatbot-title" className="text-xl font-medium text-white">{t.chatCreateTitle}</h2>
              <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.chatCreateLead}</p>
            </div>
            <section className="rounded-xl border border-slate-800 bg-[#101624] p-4">
              <h3 className="text-sm font-medium text-white">{t.chatBasics}</h3>
              <div className="mt-3 grid gap-3 md:grid-cols-2">
                <label className="block">
                  <span className={labelClass}>{t.chatBotName}</span>
                  <input className={fieldClass} placeholder={t.chatNamePh} value={botName} autoFocus onChange={(e) => setBotName(e.target.value)} />
                </label>
                <label className="block">
                  <span className={labelClass}>{t.chatIndustry}</span>
                  <input className={fieldClass} placeholder={t.chatIndustryPh} value={botIndustry} onChange={(e) => setBotIndustry(e.target.value)} />
                </label>
                <label className="block">
                  <span className={labelClass}>{t.chatLanguage}</span>
                  <select className={fieldClass} value={botLanguage} onChange={(e) => setBotLanguage(e.target.value)}>
                    {LANGUAGES.map((item) => <option key={item.id} value={item.id}>{t[item.key]}</option>)}
                  </select>
                </label>
                <label className="block">
                  <span className={labelClass}>{t.chatProvider}</span>
                  <select className={fieldClass} value={botProvider} onChange={(e) => setBotProvider(e.target.value)}>
                    {providers.map((item) => (
                      <option key={item.id} value={item.id}>{item.label}</option>
                    ))}
                  </select>
                </label>
                <label className="block md:col-span-2">
                  <span className={labelClass}>{t.chatGreeting}</span>
                  <input className={fieldClass} placeholder={t.chatGreetingPh} value={botGreeting} onChange={(e) => setBotGreeting(e.target.value)} />
                </label>
              </div>
            </section>
            <section className="rounded-xl border border-slate-800 bg-[#101624] p-4">
              <h3 className="text-sm font-medium text-white">{t.chatPersonality}</h3>
              <p className="mt-1 text-sm text-slate-400">{t.chatVibe}</p>
              <div className="mt-3 grid grid-cols-2 gap-2 md:grid-cols-4" role="radiogroup" aria-label={t.chatPersonality}>
                {PERSONALITIES.map((item) => {
                  const selected = botPersonality === item.id;
                  const key = "bot" + item.id.charAt(0).toUpperCase() + item.id.slice(1);
                  return (
                    <button
                      key={item.id}
                      type="button"
                      role="radio"
                      aria-checked={selected}
                      className={`rounded-xl border-2 px-3 py-3 text-left ${selected ? "border-orange-500 bg-orange-500/10" : "border-slate-800 bg-[#0c1222] hover:border-slate-600"}`}
                      onClick={() => setBotPersonality(item.id)}
                    >
                      <span className="block text-sm font-medium text-slate-100">{t[key]}</span>
                      <span className="mt-1 block text-xs leading-snug text-slate-400">{t[key + "Detail"]}</span>
                    </button>
                  );
                })}
              </div>
            </section>
            <section className="rounded-xl border border-slate-800 bg-[#101624] p-4">
              <label className="block">
                <span className="text-sm font-medium text-white">{t.chatContext}</span>
                <textarea className={fieldClass + " h-24"} placeholder={t.chatContextPh} value={botContext} onChange={(e) => setBotContext(e.target.value)} />
              </label>
            </section>
            {error && <p className="text-sm text-red-300">{error}</p>}
            {action.busy === "create-bot" && <BusyLine label={t.knowledgeSaving} />}
            <div className="flex flex-wrap justify-end gap-2">
              <button className={"rounded-lg border border-slate-600 px-4 py-2 text-sm text-slate-100 " + hoverSlate} type="button" onClick={closeDialog}>
                {t.chatCancel}
              </button>
              <button className="inline-flex items-center gap-2 rounded-lg bg-orange-500 px-4 py-2 text-sm font-medium text-white transition-colors enabled:hover:bg-orange-400 disabled:opacity-70" type="submit" disabled={botName.trim() === "" || action.busy !== ""}>
                {action.busy === "create-bot" && <BusySpinner onDark />}
                {action.busy === "create-bot" ? t.knowledgeSaving : t.chatCreateBot}
                {action.busy === "create-bot" && <SavingDots />}
              </button>
            </div>
          </form>
        </div>
      )}
    </section>
  );
}
