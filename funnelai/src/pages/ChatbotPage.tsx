import { type FormEvent, useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode, colonyTokenQuota } from "../lib/colony";
import { hoverSlate } from "../lib/hover";

/** Platform Azure plus the six language models this server can call. */
const LLM_OPTIONS = [
  { id: "azure-openai", label: "Azure OpenAI (platform)" },
  { id: "openai", label: "ChatGPT / GPT-4o" },
  { id: "claude", label: "Claude" },
  { id: "gemini", label: "Gemini" },
  { id: "deepseek", label: "DeepSeek" },
  { id: "qwen", label: "Qwen" },
  { id: "llama", label: "Llama" }
];

const PROVIDER_CODE: Record<string, string> = {
  "azure-openai": "AZURE_OPENAI",
  openai: "OPENAI",
  claude: "ANTHROPIC",
  gemini: "GEMINI",
  deepseek: "DEEPSEEK",
  qwen: "QWEN",
  llama: "LLAMA"
};

const PERSONALITIES = [
  { id: "gentle", emoji: "😊" },
  { id: "professional", emoji: "🎩" },
  { id: "playful", emoji: "🎉" },
  { id: "confident", emoji: "😎" },
  { id: "calm", emoji: "🧘" },
  { id: "chatty", emoji: "🌸" },
  { id: "expert", emoji: "🔬" }
];

const CREATE_LEAD = "Give your bot a name and a voice. Each bot gets its own Azure AI Search index and its own QA cache — fully isolated from any other clinic.";
const CONTEXT_HINT = "Anything the bot should always remember — policies, tone, what not to say. Facts go in the Knowledge tab after you create the chatbot.";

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
const emojiStyle = { fontFamily: '"Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji", emoji, sans-serif' };

function personalityEmoji(id: string) {
  const found = PERSONALITIES.find((item) => item.id === id);
  return found ? found.emoji : "🤖";
}

function providerCode(id: string) {
  const key = id.trim().toLowerCase();
  if (PROVIDER_CODE[key]) return PROVIDER_CODE[key];
  if (key === "") return "";
  return key.replace(/[^a-z0-9]+/g, "_").toUpperCase();
}

function planColony(colony: string, company: string) {
  const raw = colony.trim().toLowerCase();
  if (raw === "free" || raw === "sprout" || raw === "grove" || raw === "canopy") return raw;
  return colonyCode(colony, company);
}

function tokenQuota(colony: string, company: string) {
  const code = planColony(colony, company);
  if (code === "free") return colonyTokenQuota.free;
  if (code === "grove" || code === "canopy" || code === "sprout") return colonyTokenQuota[code];
  return colonyTokenQuota.sprout;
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
  const [creating, setCreating] = useState(false);
  const [botName, setBotName] = useState("");
  const [botIndustry, setBotIndustry] = useState("");
  const [botLanguage, setBotLanguage] = useState("en");
  const [botProvider, setBotProvider] = useState("azure-openai");
  const [botGreeting, setBotGreeting] = useState("");
  const [botPersonality, setBotPersonality] = useState("gentle");
  const [botContext, setBotContext] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const name = firstName(displayName);
  const quota = tokenQuota(colony, company);
  const tokens = usage.tokensMonth;
  const messages = usage.messagesMonth;
  const cacheHits = usage.cacheHitsMonth;
  const pct = quota > 0 ? Math.round((tokens / quota) * 100) : 0;
  const rate = messages > 0 ? Math.round((cacheHits / messages) * 100) : 0;

  function resetForm() {
    setBotName("");
    setBotIndustry("");
    setBotGreeting("");
    setBotContext("");
    setBotPersonality("gentle");
    setBotLanguage("en");
    setBotProvider("azure-openai");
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
  }, [creating, action.busy]);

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
          llmProvider: botProvider || "azure-openai",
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
        <h1 className="text-3xl font-semibold text-white">{name ? fill(t.chatHi, { name }) : t.chatHiPlain}</h1>
        <p className="mt-2 max-w-3xl text-sm text-slate-400">{t.chatIsolated}</p>
      </div>
      <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_11rem]">
        <article className="flex flex-col justify-between gap-4 rounded-xl border border-slate-800 bg-[#101624] p-4 sm:flex-row sm:items-center">
          <div className="min-w-0 flex-1">
            <div className="text-xs text-slate-500">{t.chatThisMonth} · {t.chatTokensUsed}</div>
            <div className="mt-2">
              <span className="text-3xl font-semibold text-white">{tokens.toLocaleString("en-US")}</span>
              <span className="text-lg text-slate-400"> / {quota.toLocaleString("en-US")}</span>
            </div>
            <div className="mt-3 h-1 max-w-md overflow-hidden rounded-full bg-slate-800">
              <div className="h-full bg-orange-500" style={{ width: Math.min(100, Math.max(0, pct)) + "%" }} />
            </div>
            <p className="mt-2 text-xs text-slate-500">{fill(t.chatQuotaLine, { pct, colony: planColony(colony, company) })}</p>
          </div>
          <div className="shrink-0 sm:text-right">
            <div className="text-xs text-slate-500">{t.chatCacheRate}</div>
            <div className="mt-1 text-3xl font-semibold text-sky-400">{rate}%</div>
            <p className="mt-1 text-xs text-slate-500">{fill(t.chatServed, { n: cacheHits.toLocaleString("en-US") })}</p>
          </div>
        </article>
        <article className="rounded-xl border border-slate-800 bg-[#101624] p-4">
          <div className="text-xs text-slate-500">{t.chatbotCount}</div>
          <div className="mt-2 text-3xl font-semibold text-white">{agents ? agents.length : 0}</div>
        </article>
      </div>
      <div>
        <h2 className="text-lg font-medium text-white">{t.chatYours}</h2>
        {error && !creating && <p className="mt-2 text-sm text-red-300">{error}</p>}
        <div className="mt-3 grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
          {(agents || []).map((agent) => {
            const channels = storedCount(agent.channelCount != null ? agent.channelCount : agent.channels);
            const unanswered = storedCount(agent.unanswered);
            const knowledge = storedCount(agent.knowledge);
            const cache30 = storedCount(agent.cacheHits30d);
            const messages30 = storedCount(agent.messages30d);
            const live = String(agent.status || "").toUpperCase() === "LIVE" || agent.live === true;
            const language = String(agent.language || "").toUpperCase();
            const provider = providerCode(String(agent.llmProvider || ""));
            return (
              <article key={agent.id} className="rounded-xl border border-slate-800 bg-[#101624] p-4">
                <div className="block text-2xl leading-none" style={emojiStyle} aria-hidden="true">{personalityEmoji(String(agent.personality || ""))}</div>
                <div className="mt-2 font-medium text-white">{agent.name}</div>
                <div className="text-xs uppercase tracking-wide text-slate-500">{language}{provider ? " · " + provider : ""}</div>
                <div className="mt-3 flex flex-wrap gap-2">
                  <span className={`rounded-full border px-2 py-0.5 text-[11px] font-medium uppercase tracking-wide ${live ? "border-emerald-600 text-emerald-300" : "border-slate-600 text-slate-400"}`}>{live ? t.chatLive : t.chatDraft}</span>
                  <span className="rounded-full border border-amber-800 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wide text-amber-200/90">{fill(t.chatChannelCount, { n: channels })}</span>
                  <span className="rounded-full border border-amber-800 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wide text-amber-200/90">{fill(t.chatUnanswered, { n: unanswered })}</span>
                </div>
                <div className="mt-4 grid grid-cols-3 gap-2 text-xs text-slate-500">
                  <div>
                    <div className="text-sm text-slate-200">{knowledge.toLocaleString("en-US")}</div>
                    {t.chatKnowledge}
                  </div>
                  <div>
                    <div className="text-sm text-slate-200">{cache30.toLocaleString("en-US")}</div>
                    {t.chatCache30}
                  </div>
                  <div>
                    <div className="text-sm text-slate-200">{messages30.toLocaleString("en-US")}</div>
                    {t.chatMessages30}
                  </div>
                </div>
              </article>
            );
          })}
          <button
            type="button"
            className="flex min-h-[11rem] flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-slate-600 bg-transparent px-4 py-6 text-sm text-slate-400 transition-colors hover:border-orange-500 hover:text-white"
            onClick={() => {
              resetForm();
              setError("");
              setCreating(true);
            }}
          >
            <span className="text-2xl leading-none" aria-hidden="true">+</span>
            <span>{String(t.chatCreate || "Create new chatbot").replace(/^\+\s*/, "")}</span>
          </button>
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
              <h2 id="create-chatbot-title" className="text-2xl font-medium text-white">{t.chatCreateTitle || "Create a chatbot"}</h2>
              <p className="mt-1 max-w-3xl text-sm text-slate-400">{CREATE_LEAD}</p>
            </div>
            <section className="rounded-xl border border-slate-800 bg-[#101624] p-4">
              <h3 className="text-sm font-medium text-white">{t.chatBasics}</h3>
              <div className="mt-3 space-y-3">
                <label className="block">
                  <span className={labelClass}>{t.chatBotName}</span>
                  <input className={fieldClass} placeholder={t.chatNamePh || "e.g. Luna from Glow Clinic"} value={botName} autoFocus onChange={(e) => setBotName(e.target.value)} />
                </label>
                <div className="grid gap-3 md:grid-cols-[minmax(0,1.3fr)_minmax(0,0.8fr)_minmax(0,1.2fr)]">
                  <label className="block">
                    <span className={labelClass}>{t.chatIndustry}</span>
                    <input className={fieldClass} placeholder={t.chatIndustryPh || "e.g. aesthetic clinic"} value={botIndustry} onChange={(e) => setBotIndustry(e.target.value)} />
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
                      {LLM_OPTIONS.map((item) => (
                        <option key={item.id} value={item.id}>{item.label}</option>
                      ))}
                    </select>
                  </label>
                </div>
                <label className="block">
                  <span className={labelClass}>{t.chatGreeting}</span>
                  <input className={fieldClass} placeholder={t.chatGreetingPh || "Leave blank for default"} value={botGreeting} onChange={(e) => setBotGreeting(e.target.value)} />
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
                      className={`rounded-xl border-2 px-3 py-3 text-left ${selected ? "border-orange-500 bg-[#0c1222]" : "border-slate-800 bg-[#0c1222] hover:border-slate-600"}`}
                      onClick={() => setBotPersonality(item.id)}
                    >
                      <span className="block text-2xl leading-none" style={emojiStyle} aria-hidden="true">{item.emoji}</span>
                      <span className="mt-2 block text-sm font-medium text-slate-100">{t[key]}</span>
                      <span className="mt-1 block text-xs leading-snug text-slate-400">{t[key + "Detail"]}</span>
                    </button>
                  );
                })}
              </div>
            </section>
            <section className="rounded-xl border border-slate-800 bg-[#101624] p-4">
              <label className="block">
                <span className="text-sm font-medium text-white">{t.chatContext}</span>
                <span className="mt-1 block text-xs text-slate-500">{CONTEXT_HINT}</span>
                <textarea className={fieldClass + " h-24"} placeholder={t.chatContextPh || "e.g. We only book appointments Mon–Sat 10am–7pm."} value={botContext} onChange={(e) => setBotContext(e.target.value)} />
              </label>
            </section>
            {error && <p className="text-sm text-red-300">{error}</p>}
            {action.busy === "create-bot" && <BusyLine label={t.knowledgeSaving} />}
            <div className="flex flex-wrap gap-2">
              <button className={"rounded-full border border-slate-600 px-4 py-2 text-sm text-slate-100 " + hoverSlate} type="button" onClick={closeDialog}>
                {t.chatCancel}
              </button>
              <button className="inline-flex items-center gap-2 rounded-full bg-orange-500 px-4 py-2 text-sm font-medium text-white transition-colors enabled:hover:bg-orange-400 disabled:opacity-70" type="submit" disabled={botName.trim() === "" || action.busy !== ""}>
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
