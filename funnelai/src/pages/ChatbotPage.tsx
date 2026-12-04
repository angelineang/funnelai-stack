import { useEffect, useState } from "react";
import { CreateChatbotDialog, modelType, personalityEmoji } from "../components/CreateChatbotDialog";
import { api } from "../lib/api";
import { colonyCode, colonyTokenQuota } from "../lib/colony";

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

const emojiStyle = { fontFamily: '"Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji", emoji, sans-serif' };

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
  const [error, setError] = useState("");
  const name = firstName(displayName);
  const quota = tokenQuota(colony, company);
  const tokens = usage.tokensMonth;
  const messages = usage.messagesMonth;
  const cacheHits = usage.cacheHitsMonth;
  const pct = quota > 0 ? Math.round((tokens / quota) * 100) : 0;
  const rate = messages > 0 ? Math.round((cacheHits / messages) * 100) : 0;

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

  function applySaved(saved: any) {
    setAgents(saved.agents || []);
    const month = saved.usage || {};
    setUsage({
      tokensMonth: storedCount(month.tokensMonth),
      messagesMonth: storedCount(month.messagesMonth),
      cacheHitsMonth: storedCount(month.cacheHitsMonth)
    });
    setError("");
    setCreating(false);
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
        <h2 className="text-lg font-medium text-white">Chatbot agent</h2>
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
            const provider = modelType(String(agent.llmProvider || ""));
            return (
              <article key={agent.id} className="rounded-xl border border-slate-800 bg-[#101624] p-4">
                <div className="block text-2xl leading-none" style={emojiStyle} aria-hidden="true">{personalityEmoji(String(agent.personality || ""))}</div>
                <div className="mt-2 font-medium text-white">{agent.name}</div>
                <div className="text-xs tracking-wide text-slate-500"><span className="uppercase">{language}</span>{provider ? " · " + provider : ""}</div>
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
              setError("");
              setCreating(true);
            }}
          >
            <span className="text-2xl leading-none" aria-hidden="true">+</span>
            <span>Create new chatbot agent</span>
          </button>
        </div>
      </div>
      <CreateChatbotDialog
        company={company}
        t={t}
        open={creating}
        onClose={() => setCreating(false)}
        onFailed={setError}
        onCreated={applySaved}
      />
    </section>
  );
}
