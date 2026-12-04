import { type FormEvent, useEffect, useRef, useState } from "react";
import { SavingDots } from "../components/Busy";
import { CreateChatbotDialog } from "../components/CreateChatbotDialog";
import { api } from "../lib/api";
import { hoverActive, hoverEmerald, hoverSlate, hoverTealChip } from "../lib/hover";
import { platformLabel } from "../lib/platforms";

function shown(value: unknown) {
  if (value == null) return "";
  return String(value);
}

function activityTime(value: unknown) {
  if (value == null || String(value).trim() === "") return "";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) return String(value);
  const pad = (n: number) => String(n).padStart(2, "0");
  return date.getFullYear() + "-" + pad(date.getMonth() + 1) + "-" + pad(date.getDate())
    + " " + pad(date.getHours()) + ":" + pad(date.getMinutes());
}

function conversationSessions(rows: any[]) {
  const order: string[] = [];
  const grouped = new Map<string, any>();
  rows.forEach((row) => {
    const key = String(row.waUser || row.contact || row.name || "");
    if (!key) return;
    if (!grouped.has(key)) {
      order.push(key);
      grouped.set(key, {
        key,
        name: row.name,
        contact: row.contact,
        status: row.status,
        handover: row.handover,
        time: row.time,
        facts: row,
        messages: []
      });
    }
    grouped.get(key).messages.push(row);
  });
  return order.map((key) => {
    const session = grouped.get(key);
    session.messages = session.messages.slice().reverse();
    return session;
  });
}

function sessionStatus(session: any, t: Record<string, string>) {
  if (session.handover) return t.handedToHuman;
  const status = String(session.status || "NEW").toLowerCase().replace(/_/g, " ");
  return status;
}

function sessionWaUser(session: any) {
  const fromFacts = session && session.facts ? session.facts.waUser : "";
  return String(fromFacts || (session && session.key) || "").trim();
}

const PERSONALITY_EMOJI: Record<string, string> = {
  gentle: "😊",
  professional: "🎩",
  playful: "🎉",
  confident: "😎",
  calm: "🧘",
  chatty: "🌸",
  expert: "🔬"
};

const NEW_AGENT = "__new_agent__";

function personalityEmoji(id: string) {
  return PERSONALITY_EMOJI[id] || "🤖";
}

function savedAgentId(session: any) {
  const raw = session && session.facts ? session.facts.chatbotAgentId : null;
  if (raw == null || String(raw).trim() === "") return "";
  return String(raw);
}

function stampActivityAgent(current: any, waUser: string, agentId: string, until?: string | null) {
  if (!current || !Array.isArray(current.activity)) return current;
  const id = Number(agentId);
  return {
    ...current,
    activity: current.activity.map((row: any) => {
      if (String(row.waUser || "") !== waUser) return row;
      const next = { ...row, chatbotAgentId: id };
      if (until != null && until !== "") next.chatbotAgentUntil = until;
      return next;
    })
  };
}

function serverDelay(untilIso: string, serverNowIso: unknown, nowMs: number, receivedAt: number) {
  const until = Date.parse(untilIso);
  if (!Number.isFinite(until)) return null;
  const serverNow = Date.parse(String(serverNowIso || ""));
  if (!Number.isFinite(serverNow)) return until - nowMs;
  return until - (nowMs + (serverNow - receivedAt));
}

function sessionChoiceRequired(session: any, serverNow: unknown, receivedAt: number) {
  const untilRaw = session && session.facts ? session.facts.chatbotAgentUntil : null;
  if (untilRaw == null || String(untilRaw).trim() === "") return false;
  if (!savedAgentId(session)) return true;
  const delay = serverDelay(String(untilRaw), serverNow, Date.now(), receivedAt);
  return delay != null && delay <= 0;
}

function conversationBubbles(row: any) {
  const bubbles: { side: string; text: string; cacheHit: boolean; tokens: number }[] = [];
  const question = shown(row.question);
  if (question && question !== "[staff]") {
    bubbles.push({ side: "user", text: question, cacheHit: false, tokens: 0 });
  }
  const answer = shown(row.answer).replace(/^\[staff\]\s*/, "");
  if (answer) {
    bubbles.push({
      side: row.staff ? "staff" : "bot",
      text: answer,
      cacheHit: row.cacheHit === true,
      tokens: Number(row.tokens) || 0
    });
  }
  return bubbles;
}

function canConnectAccounts() {
  try {
    const raw = sessionStorage.getItem("roles");
    const roles = raw ? JSON.parse(raw) : [];
    if (!Array.isArray(roles)) return false;
    return roles.indexOf("owner") >= 0 || roles.indexOf("admin") >= 0 || roles.indexOf("superuser") >= 0;
  } catch {
    return false;
  }
}

function CapturedFacts({ session, t }: { session: any; t: Record<string, string> }) {
  const facts = [
    [t.bookingName, session.facts.name],
    [t.bookingContact, session.facts.contact],
    [t.conversationInterest, session.facts.interest],
    [t.bookingConcern, session.facts.mainConcern],
    [t.bookingDate, session.facts.preferredDate],
    [t.conversationTime, session.facts.preferredTime],
    [t.bookingIc, session.facts.ic],
    [t.bookingOccupation, session.facts.occupation],
    [t.bookingBudget, session.facts.budget],
    [t.bookingFound, session.facts.referralSource],
    [t.bookingVisit, session.facts.visitType],
    [t.bookingPrevious, session.facts.previousTreatments]
  ].filter((pair) => shown(pair[1]) !== "");
  if (facts.length === 0) return null;
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-950/60 p-3">
      <div className="text-xs uppercase tracking-wide text-slate-500">{t.capturedData} ({facts.length})</div>
      <div className="mt-2 flex flex-wrap gap-2">
        {facts.map((pair) => (
          <div key={pair[0]} className="min-w-[8rem] rounded-lg bg-slate-900 px-2 py-1">
            <div className="text-[10px] uppercase tracking-wide text-slate-500">{pair[0]}</div>
            <div className="text-sm text-slate-100">{shown(pair[1])}</div>
          </div>
        ))}
      </div>
    </div>
  );
}

export function Dashboard({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [step, setStep] = useState("");
  const [openRow, setOpenRow] = useState<number | null>(null);
  const [sessionKey, setSessionKey] = useState("");
  const [replyText, setReplyText] = useState("");
  const [threadBusy, setThreadBusy] = useState<"" | "reply" | "handover" | "handback" | "suggest" | "agent">("");
  const [channelBusy, setChannelBusy] = useState("");
  const [channelError, setChannelError] = useState("");
  const [connectForm, setConnectForm] = useState("");
  const [connectValue, setConnectValue] = useState("");
  const [threadError, setThreadError] = useState("");
  const [panel, setPanel] = useState<"overview" | "conversation">("overview");
  const [agents, setAgents] = useState<any[] | null>(null);
  const [agentId, setAgentId] = useState("");
  const [addingAgent, setAddingAgent] = useState(false);
  const autoAgentKey = useRef("");
  const expireKey = useRef("");
  const dataAt = useRef(Date.now());
  const seenData = useRef<any>(null);
  const companyRef = useRef(company);
  companyRef.current = company;
  if (seenData.current !== data) {
    seenData.current = data;
    dataAt.current = Date.now();
  }

  useEffect(() => {
    setSessionKey("");
    setReplyText("");
    setThreadError("");
    setThreadBusy("");
    setConnectForm("");
    setConnectValue("");
    setChannelError("");
    setAgents(null);
    setAgentId("");
    setAddingAgent(false);
    autoAgentKey.current = "";
    api("/api/dashboard/" + company).then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);

  useEffect(() => {
    let stopped = false;
    api("/api/child/" + company + "/agents")
      .then((body) => {
        if (stopped || companyRef.current !== company) return;
        setAgents(Array.isArray(body.agents) ? body.agents : []);
      })
      .catch((err) => {
        if (stopped || companyRef.current !== company) return;
        setThreadError(err instanceof Error ? err.message : String(err));
      });
    return () => {
      stopped = true;
    };
  }, [company]);

  useEffect(() => {
    const sessions = conversationSessions((data && data.activity) || []);
    const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!agents || !selected) {
      if (!agents || agents.length === 0) setAgentId("");
      return;
    }
    if (sessionChoiceRequired(selected, data && data.serverNow, dataAt.current)) {
      setAgentId("");
      return;
    }
    const saved = savedAgentId(selected);
    const known = agents.some((agent) => String(agent.id) === saved);
    if (known) {
      setAgentId(saved);
      return;
    }
    const untilRaw = selected.facts ? selected.facts.chatbotAgentUntil : null;
    const neverStarted = untilRaw == null || String(untilRaw).trim() === "";
    if (neverStarted && agents.length === 1) {
      setAgentId(String(agents[0].id));
      return;
    }
    setAgentId("");
  }, [agents, data, sessionKey]);

  useEffect(() => {
    if (!agents || agents.length !== 1 || !data) return;
    const sessions = conversationSessions(data.activity || []);
    const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!selected) return;
    const only = String(agents[0].id);
    if (savedAgentId(selected) === only) return;
    const untilRaw = selected.facts ? selected.facts.chatbotAgentUntil : null;
    if (untilRaw != null && String(untilRaw).trim() !== "") return;
    if (sessionChoiceRequired(selected, data.serverNow, dataAt.current)) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const token = company + ":" + waUser + ":" + only;
    if (autoAgentKey.current === token) return;
    autoAgentKey.current = token;
    const forCompany = company;
    api("/api/inbox/" + forCompany + "/agent", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ waUser, agentId: Number(only) })
    }).then((saved) => {
      if (companyRef.current !== forCompany) return;
      const until = saved && saved.chatbotAgentUntil ? String(saved.chatbotAgentUntil) : "";
      setData((current: any) => stampActivityAgent(current, waUser, only, until));
    }).catch(() => {
      if (autoAgentKey.current === token) autoAgentKey.current = "";
    });
  }, [agents, data, sessionKey, company]);

  useEffect(() => {
    if (!data) return;
    const sessions = conversationSessions(data.activity || []);
    const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!selected) return;
    const untilRaw = selected.facts ? selected.facts.chatbotAgentUntil : null;
    const saved = savedAgentId(selected);
    if (untilRaw == null || String(untilRaw).trim() === "" || saved === "") return;
    const delay = serverDelay(String(untilRaw), data.serverNow, Date.now(), dataAt.current);
    if (delay == null) return;
    const wait = delay;
    const forCompany = company;
    const keepKey = selected.key;
    function reload() {
      const token = forCompany + ":" + keepKey + ":" + String(untilRaw);
      if (wait <= 0 && expireKey.current === token) return;
      if (wait <= 0) expireKey.current = token;
      api("/api/dashboard/" + forCompany).then((next) => {
        if (companyRef.current !== forCompany) return;
        setSessionKey(keepKey);
        setData(next);
      }).catch(() => {});
    }
    if (wait <= 0) {
      reload();
      return;
    }
    const timer = window.setTimeout(reload, wait);
    return () => window.clearTimeout(timer);
  }, [data, sessionKey, company]);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const result = params.get("result");
    const channel = params.get("channel");
    if (!channel && !result) return;
    if (result && result !== "connected") {
      const name = platformLabel[channel || ""] || "This channel";
      setChannelError(name + " did not connect. Try again.");
    }
    params.delete("channel");
    params.delete("result");
    const rest = params.toString();
    window.history.replaceState({}, "", window.location.pathname + (rest ? "?" + rest : ""));
  }, [company]);

  useEffect(() => {
    if (!step) return;
    function onKey(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      if (openRow != null) setOpenRow(null);
      else setStep("");
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [step, openRow]);

  if (error) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;
  const counts = data.funnel?.counts || {};
  const labels = data.funnel?.labels || {};
  const sessions = conversationSessions(data.activity || []);
  const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
  const needsAgent = selected ? sessionChoiceRequired(selected, data.serverNow, dataAt.current) : false;
  const shownAgentId = needsAgent ? "" : agentId;

  async function reloadConversation(keepKey: string, forCompany: string) {
    const next = await api("/api/dashboard/" + forCompany);
    if (companyRef.current !== forCompany) return;
    setSessionKey(keepKey);
    setData(next);
  }

  async function sendStaffReply(event: FormEvent) {
    event.preventDefault();
    if (!selected || threadBusy) return;
    const text = replyText.trim();
    if (!text) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const keepKey = selected.key;
    const forCompany = company;
    setThreadError("");
    setThreadBusy("reply");
    setSessionKey(keepKey);
    try {
      await api("/api/inbox/" + forCompany + "/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser, text })
      });
      if (companyRef.current !== forCompany) return;
      setReplyText("");
      await reloadConversation(keepKey, forCompany);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }

  async function handToPerson() {
    if (!selected || threadBusy) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const keepKey = selected.key;
    const forCompany = company;
    setThreadError("");
    setThreadBusy("handover");
    setSessionKey(keepKey);
    try {
      await api("/api/leads/" + forCompany + "/" + encodeURIComponent(waUser) + "/handover", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ active: true })
      });
      await reloadConversation(keepKey, forCompany);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }

  async function handBackToBot() {
    if (!selected || threadBusy) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const keepKey = selected.key;
    const forCompany = company;
    setThreadError("");
    setThreadBusy("handback");
    setSessionKey(keepKey);
    try {
      await api("/api/inbox/" + forCompany + "/handover/clear", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser })
      });
      await reloadConversation(keepKey, forCompany);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }

  const threadStatus = threadBusy === "reply"
    ? t.conversationReplying
    : threadBusy === "suggest"
      ? (t.conversationGenerating || "Generating")
      : threadBusy === "agent"
        ? (t.conversationAgent || "Agent")
        : threadBusy === "handover"
          ? t.conversationHandOver
          : threadBusy === "handback"
            ? t.conversationHandBack
            : "";

  async function chooseAgent(value: string) {
    if (!selected || threadBusy || !value || value === shownAgentId) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const previous = agentId;
    const keepKey = selected.key;
    const forCompany = company;
    setAgentId(value);
    setThreadError("");
    setThreadBusy("agent");
    setSessionKey(keepKey);
    try {
      const saved = await api("/api/inbox/" + forCompany + "/agent", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser, agentId: Number(value) })
      });
      if (companyRef.current !== forCompany) return;
      const until = saved && saved.chatbotAgentUntil ? String(saved.chatbotAgentUntil) : "";
      setData((current: any) => stampActivityAgent(current, waUser, value, until));
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setAgentId(previous);
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }

  async function generateReply() {
    if (!selected || threadBusy || !agentId) return;
    const waUser = sessionWaUser(selected);
    if (!waUser) return;
    const keepKey = selected.key;
    const forCompany = company;
    setThreadError("");
    setThreadBusy("suggest");
    setSessionKey(keepKey);
    try {
      const body = await api("/api/inbox/" + forCompany + "/suggest", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser, agentId: Number(agentId) })
      });
      if (companyRef.current !== forCompany) return;
      const text = shown(body.text).trim();
      if (!text) {
        setThreadError("No reply was generated.");
        return;
      }
      setReplyText(text);
      if (body.agentId != null) {
        const until = body.chatbotAgentUntil ? String(body.chatbotAgentUntil) : "";
        setData((current: any) => stampActivityAgent(current, waUser, String(body.agentId), until));
      }
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
  }
  async function connectPlatform(platform: string) {
    if (channelBusy) return;
    setChannelError("");
    if (platform === "whatsapp" || platform === "telegram") {
      setConnectValue("");
      setConnectForm(platform);
      return;
    }
    setChannelBusy(platform);
    try {
      const started = await api("/api/channels/" + company + "/" + platform + "/start");
      if (started.url) {
        window.location.href = started.url;
        return;
      }
      setChannelError("Cannot open the business login.");
    } catch (err) {
      setChannelError(err instanceof Error ? err.message : "Cannot connect this channel");
    } finally {
      setChannelBusy("");
    }
  }

  async function submitChannelForm(event: FormEvent) {
    event.preventDefault();
    if (!connectForm || channelBusy) return;
    const value = connectValue.trim();
    if (!value) return;
    const platform = connectForm;
    const forCompany = company;
    setChannelBusy(platform);
    setChannelError("");
    try {
      const path = platform === "whatsapp"
        ? "/api/channels/" + forCompany + "/whatsapp"
        : "/api/channels/" + forCompany + "/telegram";
      const body = platform === "whatsapp" ? { phoneNumberId: value } : { token: value };
      await api(path, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body)
      });
      const next = await api("/api/dashboard/" + forCompany);
      if (companyRef.current !== forCompany) return;
      setData(next);
      setConnectForm("");
      setConnectValue("");
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setChannelError(err instanceof Error ? err.message : "Cannot connect this channel");
    } finally {
      if (companyRef.current === forCompany) setChannelBusy("");
    }
  }

  const platforms = data.platforms || [];
  const allowConnect = canConnectAccounts();
  const people = (data.funnelPeople || []).filter((row: any) => row.step === step);
  const stepTitle = step ? (t[funnelCopyKey(step)] || labels[step] || step) : "";
  const person = openRow != null ? people[openRow] : null;
  const leads = Number(data.leadCount);
  const conversion = !Number.isFinite(leads) || leads <= 0
    ? 0
    : (Number.isFinite(Number(data.conversionPercent)) ? String(data.conversionPercent) + "%" : 0);
  const tabClass = (on: boolean) => "rounded-full px-3 py-1 text-sm " + (on ? "bg-teal-800 text-white " + hoverTealChip : "text-slate-300 " + hoverSlate);
  const tabs = dashboardTabLabels(t);
  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.dashboard}</h1>
      <div className="mt-4 flex flex-wrap gap-2 border-b border-slate-800 pb-3" role="tablist">
        <button type="button" role="tab" aria-selected={panel === "overview"} className={tabClass(panel === "overview")} onClick={() => setPanel("overview")}>{tabs.overview}</button>
        <button type="button" role="tab" aria-selected={panel === "conversation"} className={tabClass(panel === "conversation")} onClick={() => setPanel("conversation")}>{tabs.conversation}</button>
      </div>
      {panel === "overview" && (
      <div role="tabpanel">
      <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <Card label={t.totalLeads} value={data.leadCount} />
        <Card label={t.conversion} value={conversion} hint={t.conversionBasis} />
        <Card
          label={t.revenue}
          value={data.revenueStored === true ? data.revenue : 0}
          hint={data.revenueStored === true ? undefined : t.revenueNote}
        />
        <Card label={t.aiToday} value={data.aiActionsToday == null ? 0 : data.aiActionsToday} />
      </div>
      <h2 className="mt-6 text-lg">{t.funnelPerformance}</h2>
      <div className="mt-2 grid grid-cols-2 gap-2 text-sm md:grid-cols-5">
        {Object.keys(counts).map((id) => (
          <button
            key={id}
            type="button"
            aria-pressed={step === id}
            className={`min-w-0 break-words rounded-xl border p-3 text-left ${step === id ? `border-teal-400 bg-teal-950 ${hoverActive}` : `border-slate-800 bg-[#101624] ${hoverSlate}`}`}
            onClick={() => {
              setOpenRow(null);
              setStep(step === id ? "" : id);
            }}
          >
            {t[funnelCopyKey(id)] || labels[id] || id}
            <div className="text-lg">{counts[id]}</div>
          </button>
        ))}
      </div>
      {step && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={() => { setOpenRow(null); setStep(""); }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={stepTitle}
            className="mt-8 w-full max-w-3xl rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <h3 className="text-lg text-slate-100">{stepTitle}</h3>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => { setOpenRow(null); setStep(""); }}
              >
                ×
              </button>
            </div>
            {people.length === 0 && <p className="mt-4 text-sm text-slate-500">{t.funnelEmpty}</p>}
            {people.length > 0 && (
              <div className="mt-3 overflow-x-auto">
                <table className="w-full min-w-[36rem] border-collapse text-left text-sm">
                  <thead>
                    <tr className="text-xs text-slate-500">
                      <th className="px-3 py-2 font-medium">{t.bookingName}</th>
                      <th className="px-3 py-2 font-medium">{t.bookingContact}</th>
                      <th className="px-3 py-2 font-medium">{t.funnelWhen}</th>
                      <th className="px-3 py-2 font-medium">{t.funnelNote}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {people.map((row: any, i: number) => (
                      <tr
                        key={i}
                        className="cursor-pointer border-t border-slate-800 hover:bg-slate-900"
                        onClick={() => setOpenRow(i)}
                      >
                        <td className="px-3 py-2">{shown(row.name)}</td>
                        <td className="px-3 py-2">{shown(row.contact)}</td>
                        <td className="whitespace-nowrap px-3 py-2">{activityTime(row.time)}</td>
                        <td className="px-3 py-2">{shown(row.note || row.preferredDate)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}
      {person && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setOpenRow(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={shown(person.name)}
            className="mt-16 w-full max-w-lg rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 className="text-lg text-slate-100">{shown(person.name)}</h3>
                <p className="text-sm text-slate-400">{shown(person.contact)}</p>
                <p className="text-xs text-slate-500">{activityTime(person.time)}</p>
              </div>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => setOpenRow(null)}
              >
                ×
              </button>
            </div>
            <dl className="mt-4 grid gap-3 text-sm sm:grid-cols-2">
              <div><dt className="text-xs text-slate-500">{t.bookingIc}</dt><dd className="break-words">{shown(person.ic)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingDate}</dt><dd className="break-words">{shown(person.preferredDate)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingConcern}</dt><dd className="break-words">{shown(person.mainConcern)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingOccupation}</dt><dd className="break-words">{shown(person.occupation)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingBudget}</dt><dd className="break-words">{shown(person.budget)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingFound}</dt><dd className="break-words">{shown(person.referralSource)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingVisit}</dt><dd className="break-words">{shown(person.visitType)}</dd></div>
              <div className="sm:col-span-2"><dt className="text-xs text-slate-500">{t.bookingPrevious}</dt><dd className="break-words">{shown(person.previousTreatments)}</dd></div>
            </dl>
          </div>
        </div>
      )}
      <h2 className="mt-6 text-lg">{t.platformOverview}</h2>
      {channelError && connectForm === "" && <p className="mt-2 text-sm text-red-300">{channelError}</p>}
      <ul className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
        {platforms.map((row: any) => (
          <li key={row.id} className="min-w-0 break-words rounded-xl border border-slate-800 bg-[#101624] p-3">
            <div className="text-sm text-slate-300">{platformLabel[row.id] || row.id}</div>
            <div className="text-lg">{row.value}</div>
            <div className="text-xs text-slate-500">{row.metric === "messages" ? t.metricMessages : row.metric === "posts" ? t.posts : row.metric}</div>
            {row.connected ? (
              <p className="mt-1 text-xs text-teal-200">{row.accountName || t.connected || "Connected"}</p>
            ) : (
              <p className="mt-1 text-xs text-slate-400">{t.notConnected}</p>
            )}
            {row.connectable && !row.connected && allowConnect && (
              <button
                type="button"
                className={"mt-2 rounded bg-teal-700 px-2 py-1 text-xs text-white disabled:opacity-60 " + hoverSlate}
                disabled={channelBusy !== ""}
                onClick={() => connectPlatform(row.id)}
              >
                {channelBusy === row.id ? t.actionWorking : t.connect}
              </button>
            )}
          </li>
        ))}
      </ul>
      {connectForm !== "" && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => { if (channelBusy === "") setConnectForm(""); }}
        >
          <form
            role="dialog"
            aria-modal="true"
            aria-label={platformLabel[connectForm] || connectForm}
            className="mt-16 w-full max-w-md rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
            onSubmit={submitChannelForm}
          >
            <div className="flex items-start justify-between gap-3">
              <h3 className="text-lg text-slate-100">{platformLabel[connectForm] || connectForm}</h3>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => { if (channelBusy === "") setConnectForm(""); }}
              >
                ×
              </button>
            </div>
            <label className="mt-4 block text-xs text-slate-400" htmlFor="channel-account">
              {connectForm === "whatsapp" ? "Phone number ID" : "Bot token"}
            </label>
            <input
              id="channel-account"
              className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100"
              type={connectForm === "telegram" ? "password" : "text"}
              autoComplete="off"
              value={connectValue}
              disabled={channelBusy !== ""}
              onChange={(event) => setConnectValue(event.target.value)}
            />
            {channelError && <p className="mt-2 text-sm text-red-300">{channelError}</p>}
            <button
              type="submit"
              className={"mt-3 rounded bg-teal-700 px-3 py-1.5 text-sm text-white disabled:opacity-60 " + hoverSlate}
              disabled={channelBusy !== "" || connectValue.trim() === ""}
            >
              {channelBusy !== "" ? t.actionWorking : t.save}
            </button>
          </form>
        </div>
      )}
      </div>
      )}
      {panel === "conversation" && (
      <div role="tabpanel">
      <h2 className="mt-6 text-lg">{t.activity}</h2>
      {sessions.length === 0 && <p className="mt-2 text-sm text-slate-500">{t.noConversations}</p>}
      {sessions.length > 0 && selected && (
        <div className="mt-2 grid min-h-[32rem] grid-cols-1 gap-3 lg:grid-cols-[18rem_minmax(0,1fr)]">
          <div className="max-h-[40rem] overflow-y-auto rounded-xl border border-slate-800 bg-[#101624] p-3">
            <div className="text-sm text-slate-300">{t.recentSessions}</div>
            <div className="mt-2 space-y-2">
              {sessions.map((row) => (
                <button
                  key={row.key}
                  type="button"
                  className={`w-full rounded-xl border px-3 py-2 text-left ${selected.key === row.key ? `border-orange-500 bg-slate-950 ${hoverActive}` : `border-slate-800 bg-slate-950/40 ${hoverSlate}`}`}
                  onClick={() => {
                    if (row.key !== selected.key) {
                      setReplyText("");
                      setThreadError("");
                    }
                    setSessionKey(row.key);
                  }}
                >
                  <div className="font-medium text-slate-100">{shown(row.name)}</div>
                  <div className="mt-1 text-xs text-slate-400">WhatsApp · {sessionStatus(row, t)} · {activityTime(row.time)}</div>
                </button>
              ))}
            </div>
          </div>
          <div className="flex max-h-[40rem] min-h-[24rem] flex-col overflow-hidden rounded-xl border border-slate-800 bg-[#0c1220]">
            <div className="min-h-0 flex-1 overflow-y-auto p-4">
              <CapturedFacts session={selected} t={t} />
              <div className="mt-4 space-y-3">
                {selected.messages.flatMap((row: any, index: number) => conversationBubbles(row).map((bubble, bubbleIndex) => (
                  <div key={index + "-" + bubbleIndex} className={bubble.side === "user" ? "flex justify-end" : "flex justify-start"}>
                    <div className={bubble.side === "user" ? "max-w-[80%] rounded-2xl bg-orange-500 px-3 py-2 text-sm text-white" : "max-w-[80%] rounded-2xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-slate-100"}>
                      {bubble.cacheHit && <div className="mb-1 text-[10px] font-medium uppercase tracking-wide text-emerald-300">{t.cacheHit}</div>}
                      <div className="whitespace-pre-wrap">{bubble.text}</div>
                      {bubble.side !== "user" && bubble.tokens > 0 && <div className="mt-1 text-[10px] text-slate-500">{bubble.tokens} tok</div>}
                    </div>
                  </div>
                )))}
              </div>
            </div>
            <div className="shrink-0 border-t border-slate-800 p-3">
              {threadError && <p className="mb-2 text-sm text-red-300">{threadError}</p>}
              {threadBusy !== "" && (
                <div className="mb-2 flex items-center gap-2 rounded-lg border border-teal-800 bg-teal-950 px-3 py-2 text-sm text-teal-100" role="status">
                  <span className="h-4 w-4 animate-spin rounded-full border-2 border-teal-200 border-t-transparent" aria-hidden="true" />
                  <span>{threadStatus}<SavingDots /></span>
                </div>
              )}
              <div className="mb-2 flex flex-wrap items-center gap-2">
                <label htmlFor="conversation-agent" className="text-sm text-slate-200">{t.conversationAgent || "Agent"}</label>
                <select
                  id="conversation-agent"
                  className="min-w-[12rem] flex-1 rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100 disabled:opacity-70"
                  value={agents != null && agents.length === 0 ? "" : shownAgentId}
                  disabled={threadBusy !== "" || agents == null}
                  onChange={(event) => {
                    if (event.target.value === NEW_AGENT) {
                      setAddingAgent(true);
                      return;
                    }
                    void chooseAgent(event.target.value);
                  }}
                >
                  {agents == null && <option value="">…</option>}
                  {agents != null && agents.length === 0 && <option value="">{t.conversationNoAgent || "No agent"}</option>}
                  {agents != null && agents.length > 0 && shownAgentId === "" && <option value="">{t.conversationChooseAgent || "Choose an agent"}</option>}
                  {agents != null && agents.map((agent) => (
                    <option key={String(agent.id)} value={String(agent.id)}>
                      {personalityEmoji(String(agent.personality || "")) + " " + shown(agent.name)}
                    </option>
                  ))}
                  {agents != null && <option value={NEW_AGENT}>Add new agent</option>}
                </select>
              </div>
              {(selected.handover || needsAgent) ? (
                <div className="space-y-2">
                  <button
                    type="button"
                    className={"inline-flex items-center gap-2 rounded bg-slate-800 px-3 py-2 text-sm text-slate-100 disabled:opacity-70 " + hoverSlate}
                    disabled={threadBusy !== "" || shownAgentId === ""}
                    onClick={() => { void generateReply(); }}
                  >
                    {threadBusy === "suggest" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                    {threadBusy === "suggest" ? (t.conversationGenerating || "Generating") : (t.conversationGenerate || "Generate reply")}
                    {threadBusy === "suggest" && <SavingDots />}
                  </button>
                  <form className="flex gap-2" onSubmit={sendStaffReply}>
                    <input
                      className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100 disabled:opacity-70"
                      placeholder={t.conversationReply}
                      value={replyText}
                      disabled={threadBusy !== ""}
                      onChange={(e) => setReplyText(e.target.value)}
                    />
                    <button
                      type="submit"
                      className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald}
                      disabled={threadBusy !== "" || replyText.trim() === ""}
                    >
                      {threadBusy === "reply" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
                      {threadBusy === "reply" ? t.conversationReplying : t.conversationSend}
                      {threadBusy === "reply" && <SavingDots />}
                    </button>
                  </form>
                  {selected.handover && (
                  <button
                    type="button"
                    className={"inline-flex items-center gap-2 rounded bg-slate-800 px-3 py-2 text-sm text-slate-100 disabled:opacity-70 " + hoverSlate}
                    disabled={threadBusy !== ""}
                    onClick={handBackToBot}
                  >
                    {threadBusy === "handback" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                    {t.conversationHandBack}
                    {threadBusy === "handback" && <SavingDots />}
                  </button>
                  )}
                </div>
              ) : null}
              {!selected.handover && (
                <button
                  type="button"
                  className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald}
                  disabled={threadBusy !== ""}
                  onClick={handToPerson}
                >
                  {threadBusy === "handover" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
                  {t.conversationHandOver}
                  {threadBusy === "handover" && <SavingDots />}
                </button>
              )}
            </div>
          </div>
        </div>
      )}
      </div>
      )}
      <CreateChatbotDialog
        company={company}
        t={t}
        open={addingAgent}
        onClose={() => setAddingAgent(false)}
        onCreated={(saved) => {
          const list = Array.isArray(saved.agents) ? saved.agents : [];
          setAgents(list);
          setAddingAgent(false);
          const createdId = saved.agent && saved.agent.id != null ? String(saved.agent.id) : "";
          if (createdId) void chooseAgent(createdId);
        }}
      />
    </section>
  );
}

function dashboardTabLabels(t: Record<string, string>) {
  if (t.dashboard === "仪表板") return { overview: "概览", conversation: "对话" };
  if (t.dashboard === "Papan pemuka") return { overview: "Gambaran", conversation: "Perbualan" };
  return { overview: "Overview", conversation: "Conversation" };
}

function funnelCopyKey(step: string) {
  if (!step) return "";
  return "funnel" + step.charAt(0) + step.slice(1).toLowerCase();
}

function Card({ label, value, hint }: { label: string; value: number | string; hint?: string }) {
  return (
    <div className="min-w-0 rounded-2xl border border-slate-800 bg-[#101624] px-4 py-4">
      <div className="break-words text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
      <div className="mt-3 break-words text-3xl font-semibold tracking-tight text-white">{value}</div>
      {hint && <p className="mt-2 break-words text-xs text-slate-500">{hint}</p>}
    </div>
  );
}
