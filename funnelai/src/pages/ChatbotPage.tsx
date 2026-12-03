import { type FormEvent, useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode, colonyTokenQuota } from "../lib/colony";
import { hoverSlate, hoverTeal } from "../lib/hover";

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
  const [botProvider, setBotProvider] = useState("");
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
    setBotProvider(providers[0] ? providers[0].id : "");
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
        const connected = (body.engines || []).filter((engine: any) => engine.group === "llm" && engine.connected);
        const azure = body.provider === "AZURE";
        const options: { id: string; label: string }[] = [];
        if (azure) options.push({ id: "azure-openai", label: "Azure OpenAI (platform)" });
        connected.forEach((engine: any) => {
          if (engine.id === "openai" && azure) return;
          if (options.some((option) => option.id === engine.id)) return;
          options.push({ id: String(engine.id), label: String(engine.name || engine.id) });
        });
        setProviders(options);
        setBotProvider((current) => (options.some((option) => option.id === current) ? current : options[0] ? options[0].id : ""));
      })
      .catch(() => {
        if (stopped) return;
        setProviders([{ id: "azure-openai", label: "Azure OpenAI (platform)" }]);
        setBotProvider((current) => current || "azure-openai");
      });
    return () => {
      stopped = true;
    };
  }, [company]);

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
        {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
        {creating && (
          <form className="mt-3 space-y-4 rounded-xl border border-slate-800 bg-[#101624] p-4" onSubmit={createBot}>
            <h3 className="text-sm font-medium text-white">{t.chatBasics}</h3>
            <div className="grid gap-3 md:grid-cols-2">
              <label className="block text-sm text-slate-300">{t.chatBotName}
                <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#0c1222] p-2" value={botName} onChange={(e) => setBotName(e.target.value)} />
              </label>
              <label className="block text-sm text-slate-300">{t.chatIndustry}
                <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#0c1222] p-2" value={botIndustry} onChange={(e) => setBotIndustry(e.target.value)} />
              </label>
              <label className="block text-sm text-slate-300">{t.chatLanguage}
                <select className="mt-1 w-full rounded-lg border border-slate-800 bg-[#0c1222] p-2" value={botLanguage} onChange={(e) => setBotLanguage(e.target.value)}>
                  {LANGUAGES.map((item) => <option key={item.id} value={item.id}>{t[item.key]}</option>)}
                </select>
              </label>
              <label className="block text-sm text-slate-300">{t.chatProvider}
                <select className="mt-1 w-full rounded-lg border border-slate-800 bg-[#0c1222] p-2" value={botProvider} onChange={(e) => setBotProvider(e.target.value)}>
                  {providers.map((item) => (
                    <option key={item.id} value={item.id}>{item.id === "azure-openai" ? t.azureOpenAi : item.label}</option>
                  ))}
                </select>
              </label>
            </div>
            <label className="block text-sm text-slate-300">{t.chatGreeting}
              <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#0c1222] p-2" value={botGreeting} onChange={(e) => setBotGreeting(e.target.value)} />
            </label>
            <fieldset className="space-y-2">
              <legend className="text-sm font-medium text-white">{t.chatPersonality}</legend>
              {PERSONALITIES.map((item) => {
                const selected = botPersonality === item.id;
                return (
                  <label key={item.id} className={`flex items-start gap-2 rounded-lg border px-3 py-2 text-sm ${selected ? "border-orange-500 bg-[#0c1222]" : "border-slate-800 bg-[#0c1222]"}`}>
                    <input className="mt-1" type="radio" name="bot-personality" checked={selected} onChange={() => setBotPersonality(item.id)} />
                    <span>
                      <span className="font-medium text-slate-100">{t["bot" + item.id.charAt(0).toUpperCase() + item.id.slice(1)]}</span>
                      <span className="block text-slate-400">{t["bot" + item.id.charAt(0).toUpperCase() + item.id.slice(1) + "Detail"]}</span>
                    </span>
                  </label>
                );
              })}
            </fieldset>
            <label className="block text-sm text-slate-300">{t.chatContext}
              <textarea className="mt-1 h-24 w-full rounded-lg border border-slate-800 bg-[#0c1222] p-2" value={botContext} onChange={(e) => setBotContext(e.target.value)} />
            </label>
            <div className="flex flex-wrap gap-2">
              <button
                className={"rounded-lg border border-slate-600 px-4 py-2 text-sm " + hoverSlate}
                type="button"
                onClick={() => {
                  resetForm();
                  setCreating(false);
                }}
              >
                {t.chatCancel}
              </button>
              <button className={"inline-flex items-center gap-2 rounded-lg bg-teal-600 px-4 py-2 text-sm disabled:opacity-70 " + hoverTeal} type="submit" disabled={botName.trim() === "" || action.busy !== ""}>
                {action.busy === "create-bot" && <BusySpinner onDark />}
                {action.busy === "create-bot" ? t.knowledgeSaving : t.chatCreateBot}
                {action.busy === "create-bot" && <SavingDots />}
              </button>
            </div>
            {action.busy === "create-bot" && <BusyLine label={t.knowledgeSaving} />}
          </form>
        )}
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
              onClick={() => setCreating(true)}
            >
              {t.chatCreate}
            </button>
          )}
        </div>
      </div>
    </section>
  );
}
