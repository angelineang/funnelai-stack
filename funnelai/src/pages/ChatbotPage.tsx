import { type FormEvent, useEffect, useLayoutEffect, useRef, useState } from "react";
import { SavingDots } from "../components/Busy";
import { CreateChatbotDialog, modelType, personalityEmoji } from "../components/CreateChatbotDialog";
import { api } from "../lib/api";
import { colonyCode, colonyTokenQuota } from "../lib/colony";
import { firstSessionKey, inboxMessages, mergeNewestFirst } from "../lib/inboxRefresh";
import { hoverActive, hoverEmerald, hoverSlate, hoverTealChip } from "../lib/hover";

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

function sessionChannel(session: any) {
  const raw = session && session.facts ? session.facts.channel : "";
  return String(raw || "").toLowerCase() === "facebook" ? "Facebook" : "WhatsApp";
}

function sessionWaUser(session: any) {
  const fromFacts = session && session.facts ? session.facts.waUser : "";
  return String(fromFacts || (session && session.key) || "").trim();
}

const NEW_AGENT = "__new_agent__";
const HISTORY_PAGE = 30;
const INBOX_POLL_MS = 5000;

function messageId(row: any) {
  const id = Number(row && row.id);
  return Number.isFinite(id) ? id : null;
}

function oldestMessageId(rows: any[]) {
  let oldest: number | null = null;
  rows.forEach((row) => {
    const id = messageId(row);
    if (id == null) return;
    if (oldest == null || id < oldest) oldest = id;
  });
  return oldest;
}

function visibleThread(all: any[], floorId: number | null, olderRows: any[]) {
  const tail = floorId == null
    ? (all.length > HISTORY_PAGE ? all.slice(all.length - HISTORY_PAGE) : all.slice())
    : all.filter((row) => {
      const id = messageId(row);
      return id == null || id >= floorId;
    });
  const seen = new Set<string>();
  const merged: any[] = [];
  olderRows.concat(tail).forEach((row) => {
    const id = messageId(row);
    const key = id == null ? "" : String(id);
    if (key !== "" && seen.has(key)) return;
    if (key !== "") seen.add(key);
    merged.push(row);
  });
  merged.sort((a, b) => {
    const ia = messageId(a);
    const ib = messageId(b);
    if (ia != null && ib != null && ia !== ib) return ia - ib;
    const ta = Date.parse(String((a && (a.createdAt || a.time)) || "")) || 0;
    const tb = Date.parse(String((b && (b.createdAt || b.time)) || "")) || 0;
    return ta - tb;
  });
  return merged;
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

function storedInstant(value: unknown): Date | null {
  if (value == null || value === "") return null;
  if (typeof value === "number" && Number.isFinite(value)) {
    const ms = value > 0 && value < 1e12 ? value * 1000 : value;
    const date = new Date(ms);
    return Number.isNaN(date.getTime()) ? null : date;
  }
  if (Array.isArray(value) && typeof value[0] === "number") {
    const nanos = typeof value[1] === "number" ? value[1] : 0;
    const date = new Date(value[0] * 1000 + Math.floor(nanos / 1e6));
    return Number.isNaN(date.getTime()) ? null : date;
  }
  if (typeof value === "object") {
    const record = value as { epochSecond?: unknown; seconds?: unknown; nano?: unknown };
    const seconds = typeof record.epochSecond === "number" ? record.epochSecond : record.seconds;
    if (typeof seconds === "number") {
      const nanos = typeof record.nano === "number" ? record.nano : 0;
      const date = new Date(seconds * 1000 + Math.floor(nanos / 1e6));
      return Number.isNaN(date.getTime()) ? null : date;
    }
  }
  const text = String(value).trim();
  if (text === "" || text === "[object Object]") return null;
  const date = new Date(text);
  return Number.isNaN(date.getTime()) ? null : date;
}

function messageInstant(row: any): Date | null {
  if (!row) return null;
  const created = storedInstant(row.createdAt);
  if (created) return created;
  const time = storedInstant(row.time);
  if (time) return time;
  return storedInstant(row.at);
}

function shortClock(date: Date) {
  return date.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" });
}

function hoverStamp(date: Date) {
  const day = date.toLocaleDateString("en-US", {
    weekday: "long",
    month: "long",
    day: "numeric",
    year: "numeric"
  });
  const clock = date.toLocaleTimeString("en-US", { hour: "numeric", minute: "2-digit" });
  return day + " at " + clock;
}

function dayKey(date: Date) {
  return date.getFullYear() + "-" + date.getMonth() + "-" + date.getDate();
}

function dayLabel(date: Date) {
  return date.toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
}

type ThreadBubble = {
  side: string;
  text: string;
  agentName: string;
  cacheHit: boolean;
  tokens: number;
  time: string;
  hover: string;
  day: string;
  dayLabel: string;
  id: number | null;
  rating: string;
  ratingReason: string;
  lowConfidence: boolean;
  rateable: boolean;
};

function conversationBubbles(row: any): ThreadBubble[] {
  const bubbles: ThreadBubble[] = [];
  const instant = messageInstant(row);
  const time = instant ? shortClock(instant) : "";
  const hover = instant ? hoverStamp(instant) : "";
  const day = instant ? dayKey(instant) : "";
  const label = instant ? dayLabel(instant) : "";
  const emptyMeta = { id: null as number | null, rating: "", ratingReason: "", lowConfidence: false, rateable: false };
  const question = shown(row.question);
  if (question && question !== "[staff]") {
    bubbles.push({ side: "user", text: question, agentName: "", cacheHit: false, tokens: 0, time, hover, day, dayLabel: label, ...emptyMeta });
  }
  const answer = shown(row.answer).replace(/^\[staff\]\s*/, "");
  if (answer) {
    const bot = row.staff !== true;
    const idNum = Number(row.id);
    bubbles.push({
      side: bot ? "bot" : "staff",
      text: answer,
      agentName: bot ? shown(row.agentName).trim() : "",
      cacheHit: row.cacheHit === true,
      tokens: Number(row.tokens) || 0,
      time,
      hover,
      day,
      dayLabel: label,
      id: bot && Number.isFinite(idNum) && idNum > 0 ? idNum : null,
      rating: bot && (row.rating === "up" || row.rating === "down") ? row.rating : "",
      ratingReason: bot && (row.ratingReason === "model" || row.ratingReason === "knowledge") ? row.ratingReason : "",
      lowConfidence: bot && row.lowConfidence === true,
      rateable: bot && row.rateable === true
    });
  }
  return bubbles;
}

function ThumbIcon({ kind }: { kind: "up" | "down" }) {
  return (
    <svg viewBox="0 0 20 20" className="h-3.5 w-3.5" aria-hidden="true" fill="currentColor">
      {kind === "up" ? (
        <path d="M11.5 2.5c-.6 0-1.1.4-1.3.9L9 7H4.8c-1 0-1.8.9-1.7 1.9l.7 6c.1.9.9 1.6 1.7 1.6H13c.8 0 1.5-.5 1.7-1.3l1.2-4.2c.3-1-.5-1.9-1.5-1.9h-3.2l.7-2.8c.2-.9-.5-1.8-1.4-1.8zm-8 6.5h1.5v7H4.5c-.3 0-.5-.2-.5-.5l-.7-6c0-.3.2-.5.5-.5z" />
      ) : (
        <path d="M8.5 17.5c.6 0 1.1-.4 1.3-.9L11 13h4.2c1 0 1.8-.9 1.7-1.9l-.7-6c-.1-.9-.9-1.6-1.7-1.6H7c-.8 0-1.5.5-1.7 1.3L4.1 9c-.3 1 .5 1.9 1.5 1.9h3.2l-.7 2.8c-.2.9.5 1.8 1.4 1.8zm8-6.5h-1.5v-7H15.5c.3 0 .5.2.5.5l.7 6c0 .3-.2.5-.5.5z" />
      )}
    </svg>
  );
}

function threadPieces(messages: any[]) {
  const pieces: Array<{ kind: "date"; key: string; label: string } | { kind: "bubble"; key: string; bubble: ThreadBubble }> = [];
  let lastDay = "";
  messages.forEach((row, index) => {
    conversationBubbles(row).forEach((bubble, bubbleIndex) => {
      if (bubble.day && bubble.day !== lastDay) {
        pieces.push({ kind: "date", key: "day-" + index + "-" + bubbleIndex, label: bubble.dayLabel });
      }
      if (bubble.day) lastDay = bubble.day;
      pieces.push({ kind: "bubble", key: index + "-" + bubbleIndex, bubble });
    });
  });
  return pieces;
}

function conversationTabLabel(t: Record<string, string>) {
  if (t.dashboard === "仪表板") return "对话";
  if (t.dashboard === "Papan pemuka") return "Perbualan";
  return "Conversation";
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
    <div className="shrink-0 px-4 pt-4">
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
    </div>
  );
}

function storedChatbotPanel(): "chatbot" | "conversation" {
  return sessionStorage.getItem("chatbotPanel") === "chatbot" ? "chatbot" : "conversation";
}

function storedChatbotSession(company: string): string {
  return sessionStorage.getItem("chatbotSession:" + company) || "";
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
  const [assignCreated, setAssignCreated] = useState(false);
  const [error, setError] = useState("");
  const [panel, setPanel] = useState<"chatbot" | "conversation">(storedChatbotPanel);
  const [activity, setActivity] = useState<any>(null);
  const [sessionKey, setSessionKey] = useState(() => storedChatbotSession(company));
  const [replyText, setReplyText] = useState("");
  const [threadBusy, setThreadBusy] = useState<"" | "reply" | "handover" | "handback" | "suggest" | "agent">("");
  const [threadError, setThreadError] = useState("");
  const [downReasonFor, setDownReasonFor] = useState<number | null>(null);
  const [agentId, setAgentId] = useState("");
  const [olderMessages, setOlderMessages] = useState<any[]>([]);
  const [floorId, setFloorId] = useState<number | null>(null);
  const [historyBusy, setHistoryBusy] = useState(false);
  const [historyDone, setHistoryDone] = useState(false);
  const autoAgentKey = useRef("");
  const historyLock = useRef(false);
  const scrollMode = useRef<"bottom" | "anchor" | "hold">("bottom");
  const pendingAnchor = useRef<{ height: number; top: number } | null>(null);
  const threadScrollRef = useRef<HTMLDivElement | null>(null);
  const readyForHistory = useRef(false);
  const activeWaRef = useRef("");
  const adjustingScroll = useRef(false);
  const expireKey = useRef("");
  const dataAt = useRef(Date.now());
  const seenData = useRef<any>(null);
  const companyRef = useRef(company);
  companyRef.current = company;
  const dashboardSeq = useRef(0);
  const inboxSeq = useRef(0);
  if (seenData.current !== activity) {
    seenData.current = activity;
    dataAt.current = Date.now();
  }
  function pinThread() {
    if (scrollMode.current === "anchor") return;
    const el = threadScrollRef.current;
    if (!el) return;
    const fromBottom = el.scrollHeight - el.scrollTop - el.clientHeight;
    if (fromBottom <= 80) scrollMode.current = "bottom";
  }

  function applyDashboard(body: any) {
    pinThread();
    setActivity((current: any) => {
      const prev = current && Array.isArray(current.activity) ? current.activity : [];
      const incoming = body && Array.isArray(body.activity) ? body.activity : [];
      if (prev.length === 0) return body;
      return { ...body, activity: mergeNewestFirst(prev, incoming, true) };
    });
    const key = firstSessionKey(body && body.activity);
    if (key) setSessionKey((current) => current || key);
  }

  function applyInbox(rows: any[]) {
    if (!rows || rows.length === 0) return;
    pinThread();
    setActivity((current: any) => {
      if (!current) return current;
      const prev = Array.isArray(current.activity) ? current.activity : [];
      return { ...current, activity: mergeNewestFirst(prev, rows, false) };
    });
  }

  async function loadDashboard(forCompany: string) {
    const seq = ++dashboardSeq.current;
    try {
      const body = await api("/api/dashboard/" + forCompany);
      if (companyRef.current !== forCompany || seq !== dashboardSeq.current) return null;
      return body;
    } catch (err) {
      if (companyRef.current !== forCompany || seq !== dashboardSeq.current) return null;
      dashboardSeq.current -= 1;
      throw err;
    }
  }

  async function loadOpenThread(forCompany: string, waUser: string) {
    const seq = ++inboxSeq.current;
    try {
      const body = await api("/api/inbox/" + forCompany + "?waUser=" + encodeURIComponent(waUser));
      if (companyRef.current !== forCompany || seq !== inboxSeq.current || activeWaRef.current !== waUser) return null;
      return inboxMessages(body, waUser);
    } catch (err) {
      if (companyRef.current !== forCompany || seq !== inboxSeq.current) return null;
      inboxSeq.current -= 1;
      throw err;
    }
  }

  const name = firstName(displayName);
  const quota = tokenQuota(colony, company);
  const tokens = usage.tokensMonth;
  const messages = usage.messagesMonth;
  const cacheHits = usage.cacheHitsMonth;
  const pct = quota > 0 ? Math.round((tokens / quota) * 100) : 0;
  const rate = messages > 0 ? Math.round((cacheHits / messages) * 100) : 0;

  useEffect(() => {
    let stopped = false;
    setAgents(null);
    api("/api/child/" + company + "/agents")
      .then((body) => {
        if (stopped || companyRef.current !== company) return;
        setAgents(body.agents || []);
        const month = body.usage || {};
        setUsage({
          tokensMonth: storedCount(month.tokensMonth),
          messagesMonth: storedCount(month.messagesMonth),
          cacheHitsMonth: storedCount(month.cacheHitsMonth)
        });
      })
      .catch((err) => {
        if (!stopped && companyRef.current === company) setError(String(err.message || err));
      });
    return () => {
      stopped = true;
    };
  }, [company]);

  useEffect(() => {
    let stopped = false;
    setActivity(null);
    setSessionKey(storedChatbotSession(company));
    setReplyText("");
    setThreadError("");
    setThreadBusy("");
    setAgentId("");
    setAssignCreated(false);
    setCreating(false);
    autoAgentKey.current = "";
    expireKey.current = "";
    setOlderMessages([]);
    setFloorId(null);
    setHistoryBusy(false);
    setHistoryDone(false);
    historyLock.current = false;
    scrollMode.current = "bottom";
    readyForHistory.current = false;
    loadDashboard(company)
      .then((body) => {
        if (stopped || !body || companyRef.current !== company) return;
        applyDashboard(body);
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
    sessionStorage.setItem("chatbotPanel", panel);
  }, [panel]);

  useEffect(() => {
    if (sessionKey) sessionStorage.setItem("chatbotSession:" + company, sessionKey);
  }, [sessionKey, company]);

  useEffect(() => {
    const sessions = conversationSessions((activity && activity.activity) || []);
    if (sessions.length === 0 || sessions.some((row) => row.key === sessionKey)) return;
    setSessionKey(sessions[0].key);
  }, [activity, sessionKey]);

  useEffect(() => {
    const sessions = conversationSessions((activity && activity.activity) || []);
    const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!agents || !selected) {
      if (!agents || agents.length === 0) setAgentId("");
      return;
    }
    if (sessionChoiceRequired(selected, activity && activity.serverNow, dataAt.current)) {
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
  }, [agents, activity, sessionKey]);

  useEffect(() => {
    if (!agents || agents.length !== 1 || !activity) return;
    const sessions = conversationSessions(activity.activity || []);
    const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!selected) return;
    const only = String(agents[0].id);
    if (savedAgentId(selected) === only) return;
    const untilRaw = selected.facts ? selected.facts.chatbotAgentUntil : null;
    if (untilRaw != null && String(untilRaw).trim() !== "") return;
    if (sessionChoiceRequired(selected, activity.serverNow, dataAt.current)) return;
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
      setActivity((current: any) => stampActivityAgent(current, waUser, only, until));
    }).catch(() => {
      if (autoAgentKey.current === token) autoAgentKey.current = "";
    });
  }, [agents, activity, sessionKey, company]);

  useEffect(() => {
    if (!activity) return;
    const sessions = conversationSessions(activity.activity || []);
    const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!selected) return;
    const untilRaw = selected.facts ? selected.facts.chatbotAgentUntil : null;
    const saved = savedAgentId(selected);
    if (untilRaw == null || String(untilRaw).trim() === "" || saved === "") return;
    const delay = serverDelay(String(untilRaw), activity.serverNow, Date.now(), dataAt.current);
    if (delay == null) return;
    const wait = delay;
    const forCompany = company;
    const keepKey = selected.key;
    function reload() {
      const token = forCompany + ":" + keepKey + ":" + String(untilRaw);
      if (wait <= 0 && expireKey.current === token) return;
      if (wait <= 0) expireKey.current = token;
      loadDashboard(forCompany).then((next) => {
        if (!next || companyRef.current !== forCompany) return;
        setSessionKey(keepKey);
        applyDashboard(next);
      }).catch(() => {});
    }
    if (wait <= 0) {
      reload();
      return;
    }
    const timer = window.setTimeout(reload, wait);
    return () => window.clearTimeout(timer);
  }, [activity, sessionKey, company]);

  useEffect(() => {
    if (panel !== "conversation") return;
    setOlderMessages([]);
    setFloorId(null);
    setHistoryBusy(false);
    setHistoryDone(false);
    historyLock.current = false;
    scrollMode.current = "bottom";
    readyForHistory.current = false;
  }, [company, sessionKey, panel]);

  useEffect(() => {
    if (panel !== "conversation") return;
    let stopped = false;
    let timer = 0;

    let busy = false;

    async function refresh() {
      if (stopped || document.visibilityState === "hidden" || busy) return;
      busy = true;
      const forCompany = company;
      const waUser = activeWaRef.current;
      try {
        const dashboardPromise = loadDashboard(forCompany).catch(() => null);
        const inboxPromise = waUser
          ? loadOpenThread(forCompany, waUser).catch(() => null)
          : Promise.resolve(null);
        const dashboard = await dashboardPromise;
        const thread = await inboxPromise;
        if (stopped || companyRef.current !== forCompany) return;
        if (dashboard) applyDashboard(dashboard);
        if (thread && activeWaRef.current === waUser) applyInbox(thread);
      } finally {
        busy = false;
      }
    }

    function arm() {
      window.clearInterval(timer);
      if (document.visibilityState === "hidden") return;
      timer = window.setInterval(() => {
        void refresh();
      }, INBOX_POLL_MS);
    }

    void refresh();
    arm();

    function onVisibility() {
      if (stopped) return;
      if (document.visibilityState === "hidden") {
        window.clearInterval(timer);
        timer = 0;
        return;
      }
      void refresh();
      arm();
    }

    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      stopped = true;
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [company, panel]);

  useEffect(() => {
    if (panel !== "conversation") return;
    const waUser = activeWaRef.current;
    if (!waUser) return;
    let stopped = false;
    const forCompany = company;
    loadOpenThread(forCompany, waUser)
      .then((rows) => {
        if (stopped || !rows || companyRef.current !== forCompany || activeWaRef.current !== waUser) return;
        applyInbox(rows);
      })
      .catch(() => {});
    return () => {
      stopped = true;
    };
  }, [company, panel, sessionKey]);

  useEffect(() => {
    if (floorId != null || !activity) return;
    const sessions = conversationSessions(activity.activity || []);
    const current = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!current) return;
    const all = current.messages || [];
    const page = all.length > HISTORY_PAGE ? all.slice(all.length - HISTORY_PAGE) : all;
    const oldest = oldestMessageId(page);
    if (oldest == null) {
      setFloorId(-1);
      setHistoryDone(true);
      return;
    }
    setFloorId(oldest);
    setHistoryDone(all.length < HISTORY_PAGE);
  }, [activity, sessionKey, company, floorId]);

  const sessions = conversationSessions((activity && activity.activity) || []);
  const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
  const needsAgent = selected && activity ? sessionChoiceRequired(selected, activity.serverNow, dataAt.current) : false;
  const shownAgentId = needsAgent ? "" : agentId;
  const threadMessages = visibleThread(selected ? selected.messages : [], floorId, olderMessages);
  activeWaRef.current = selected ? sessionWaUser(selected) : "";

  async function loadOlder() {
    if (!selected || historyLock.current || historyDone || historyBusy) return;
    const waUser = sessionWaUser(selected);
    const beforeId = oldestMessageId(threadMessages);
    if (!waUser || beforeId == null) {
      setHistoryDone(true);
      return;
    }
    const forCompany = company;
    historyLock.current = true;
    setHistoryBusy(true);
    try {
      const body = await api("/api/inbox/" + forCompany
        + "?waUser=" + encodeURIComponent(waUser)
        + "&beforeId=" + encodeURIComponent(String(beforeId))
        + "&limit=" + HISTORY_PAGE);
      if (companyRef.current !== forCompany || activeWaRef.current !== waUser) return;
      const rows = Array.isArray(body.messages) ? body.messages : [];
      const fresh = rows.filter((row: any) => {
        const owner = String(row && row.waUser || "");
        return owner === "" || owner === waUser;
      });
      if (fresh.length === 0 || body.hasMore !== true) setHistoryDone(true);
      if (fresh.length > 0) {
        const el = threadScrollRef.current;
        if (el) pendingAnchor.current = { height: el.scrollHeight, top: el.scrollTop };
        scrollMode.current = "anchor";
        setOlderMessages((currentRows) => fresh.concat(currentRows));
      }
    } catch (err) {
      if (companyRef.current === forCompany && activeWaRef.current === waUser) {
        setThreadError(err instanceof Error ? err.message : String(err));
      }
    } finally {
      historyLock.current = false;
      if (companyRef.current === forCompany && activeWaRef.current === waUser) setHistoryBusy(false);
    }
  }

  function onThreadScroll() {
    const el = threadScrollRef.current;
    if (!el || adjustingScroll.current || !readyForHistory.current) return;
    const fromBottom = el.scrollHeight - el.scrollTop - el.clientHeight;
    if (fromBottom > 80) scrollMode.current = "hold";
    if (el.scrollHeight <= el.clientHeight + 1 || el.scrollTop > 48) return;
    void loadOlder();
  }

  function onThreadWheel(event: { deltaY: number }) {
    if (event.deltaY >= 0) return;
    const el = threadScrollRef.current;
    if (!el || !readyForHistory.current || el.scrollTop > 48) return;
    void loadOlder();
  }

  useLayoutEffect(() => {
    const el = threadScrollRef.current;
    if (!el) return;
    adjustingScroll.current = true;
    if (scrollMode.current === "anchor" && pendingAnchor.current) {
      const anchor = pendingAnchor.current;
      pendingAnchor.current = null;
      el.scrollTop = Math.max(0, el.scrollHeight - anchor.height + anchor.top);
      scrollMode.current = "hold";
      readyForHistory.current = true;
    } else if (scrollMode.current === "bottom") {
      el.scrollTop = el.scrollHeight;
      scrollMode.current = "hold";
      readyForHistory.current = true;
    }
    adjustingScroll.current = false;
  });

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
    setAssignCreated(false);
  }

  async function reloadConversation(keepKey: string, forCompany: string) {
    const next = await loadDashboard(forCompany);
    if (!next || companyRef.current !== forCompany) return;
    setSessionKey(keepKey);
    applyDashboard(next);
  }

  function patchMessageRating(messageId: number, rating: string | null, ratingReason: string | null = null) {
    const touch = (row: any) => (Number(row.id) === messageId
      ? { ...row, rating, ratingReason: rating ? ratingReason : null }
      : row);
    setOlderMessages((rows) => rows.map(touch));
    setActivity((current: any) => {
      if (!current || !Array.isArray(current.activity)) return current;
      return { ...current, activity: current.activity.map(touch) };
    });
  }

  async function rateBotReply(messageId: number, next: "up" | "down" | "", reason?: "model" | "knowledge") {
    const forCompany = company;
    setThreadError("");
    setDownReasonFor(null);
    const sendReason = next === "up" ? "model" : next === "down" ? (reason || "model") : "";
    patchMessageRating(messageId, next === "" ? null : next, next === "" ? null : sendReason);
    try {
      const payload: { id: number; rating: string; reason?: string } = { id: messageId, rating: next };
      if (next !== "") payload.reason = sendReason;
      const body = await api("/api/inbox/" + forCompany + "/rate", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      if (companyRef.current !== forCompany) return;
      const saved = body && (body.rating === "up" || body.rating === "down") ? body.rating : null;
      const savedReason = body && (body.ratingReason === "model" || body.ratingReason === "knowledge")
        ? body.ratingReason
        : null;
      patchMessageRating(messageId, saved, savedReason);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      await reloadConversation(sessionKey, forCompany);
      setThreadError(err instanceof Error ? err.message : String(err));
    }
  }

  function onThumbDown(bubble: ThreadBubble) {
    if (bubble.id == null) return;
    if (bubble.rating === "down") {
      rateBotReply(bubble.id, "");
      return;
    }
    setDownReasonFor(bubble.id);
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
      scrollMode.current = "bottom";
      readyForHistory.current = false;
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
      setActivity((current: any) => stampActivityAgent(current, waUser, value, until));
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
        setActivity((current: any) => stampActivityAgent(current, waUser, String(body.agentId), until));
      }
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
  const tabClass = (on: boolean) => "rounded-full px-3 py-1 text-sm " + (on ? "bg-teal-800 text-white " + hoverTealChip : "text-slate-300 " + hoverSlate);
  const pageName = t.child || "Chatbot Agent";

  const conversationLayout = panel === "conversation";

  return (
    <section className={conversationLayout ? "flex h-[calc(100vh-2rem)] min-h-0 flex-col gap-6 overflow-hidden md:h-[calc(100vh-3rem)]" : "space-y-6"}>
      <div className="shrink-0">
        <h1 className="text-3xl font-semibold text-white">{pageName}</h1>
        <p className="mt-2 max-w-3xl text-sm text-slate-400">{name ? fill(t.chatHi, { name }) : t.chatHiPlain}</p>
        <p className="mt-2 max-w-3xl text-sm text-slate-400">{t.chatIsolated}</p>
      </div>
      <div className="flex shrink-0 flex-wrap gap-2 border-b border-slate-800 pb-3" role="tablist">
        <button type="button" role="tab" aria-selected={panel === "conversation"} className={tabClass(panel === "conversation")} onClick={() => setPanel("conversation")}>{conversationTabLabel(t)}</button>
        <button type="button" role="tab" aria-selected={panel === "chatbot"} className={tabClass(panel === "chatbot")} onClick={() => setPanel("chatbot")}>{pageName}</button>
      </div>
      {panel === "chatbot" && (
      <div role="tabpanel" className="space-y-6">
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
        {error && !creating && <p className="mt-2 text-sm text-red-300">{error}</p>}
        <div className="mt-3 grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
          {(agents || []).map((agent) => {
            const channels = storedCount(agent.channelCount != null ? agent.channelCount : agent.channels);
            const channelLabel = shown(agent.channelLabel);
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
                  <span className="rounded-full border border-amber-800 px-2 py-0.5 text-[11px] font-medium tracking-wide text-amber-200/90">{channelLabel !== "" ? channelLabel : fill(t.chatChannelCount, { n: channels })}</span>
                  <span className="rounded-full border border-amber-800 px-2 py-0.5 text-[11px] font-medium uppercase tracking-wide text-amber-200/90">{fill(t.chatUnanswered, { n: unanswered })}</span>
                </div>
                {agent.channelShared === true && (
                  <p className="mt-2 text-[11px] text-slate-500">{t.chatChannelShared || "Shared company number"}</p>
                )}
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
              setAssignCreated(false);
              setError("");
              setCreating(true);
            }}
          >
            <span className="text-2xl leading-none" aria-hidden="true">+</span>
            <span>Create new chatbot agent</span>
          </button>
        </div>
      </div>
      </div>
      )}
      {panel === "conversation" && (
      <div role="tabpanel" className="flex min-h-0 flex-1 flex-col overflow-hidden">
      {!activity && !threadError && <p className="text-sm text-slate-400">Loading…</p>}
      {!activity && threadError && <p className="text-sm text-red-300">{threadError}</p>}
      {sessions.length === 0 && activity && <p className="text-sm text-slate-500">{t.noConversations}</p>}
      {sessions.length > 0 && selected && (
        <div className="grid h-full min-h-0 grid-cols-1 grid-rows-[minmax(0,14rem)_minmax(0,1fr)] gap-3 lg:grid-cols-[18rem_minmax(0,1fr)] lg:grid-rows-1">
          <div className="min-h-0 overflow-y-auto rounded-xl border border-slate-800 bg-[#101624] p-3">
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
                  <div className="mt-1 text-xs text-slate-400">{sessionChannel(row)} · {sessionStatus(row, t)} · {activityTime(row.time)}</div>
                  {row.handover && row.facts?.handoverReason && (
                    <div className="mt-1 truncate rounded bg-amber-500/10 px-1.5 py-0.5 text-[10px] text-amber-300">{row.facts.handoverReason}</div>
                  )}
                </button>
              ))}
            </div>
          </div>
          <div className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-slate-800 bg-[#0c1220]">
            <CapturedFacts session={selected} t={t} />
            {selected.handover && selected.facts?.handoverReason && (
              <div className="shrink-0 px-4 pt-2">
                <div className="flex items-center gap-2 rounded-xl border border-amber-700/40 bg-amber-500/10 px-3 py-2">
                  <span className="text-xs font-semibold uppercase tracking-wide text-amber-400">{t.handoverBadge}</span>
                  <span className="text-sm text-amber-200">{selected.facts.handoverReason}</span>
                </div>
              </div>
            )}
            <div
              ref={threadScrollRef}
              className="min-h-0 flex-1 overflow-y-auto p-4"
              onScroll={onThreadScroll}
              onWheel={onThreadWheel}
            >
              {historyBusy && <p className="mb-3 text-center text-[11px] text-slate-500">Loading…</p>}
              <div className="space-y-3">
                {threadPieces(threadMessages).map((piece) => piece.kind === "date" ? (
                  <div key={piece.key} className="flex justify-center py-1">
                    <span className="rounded-lg bg-slate-800 px-3 py-1 text-xs text-slate-200">{piece.label}</span>
                  </div>
                ) : (
                  <div key={piece.key} className={piece.bubble.side === "user" ? "flex justify-start" : "flex justify-end"}>
                    <div
                      className={piece.bubble.side === "user" ? "max-w-[80%] rounded-2xl bg-orange-500 px-3 py-2 text-sm text-white" : "max-w-[80%] rounded-2xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-slate-100"}
                      title={piece.bubble.hover || undefined}
                    >
                      {piece.bubble.cacheHit && <div className={"mb-1 text-[10px] font-medium uppercase tracking-wide " + (piece.bubble.side === "user" ? "text-orange-100" : "text-emerald-300")}>{t.cacheHit}</div>}
                      {piece.bubble.agentName !== "" && <div className={"mb-1 text-[11px] " + (piece.bubble.side === "user" ? "text-orange-100" : "text-slate-400")}>{piece.bubble.agentName}</div>}
                      <div className="whitespace-pre-wrap">{piece.bubble.text}</div>
                      {piece.bubble.side !== "user" && piece.bubble.tokens > 0 && <div className="mt-1 text-[10px] text-slate-500">{piece.bubble.tokens} tok</div>}
                      {piece.bubble.side === "bot" && piece.bubble.rateable && piece.bubble.id != null && (
                        <div className="mt-2 space-y-1">
                          <div className="flex items-center justify-end gap-1">
                            <button
                              type="button"
                              className={"inline-flex h-7 w-7 items-center justify-center rounded border " + (piece.bubble.rating === "up" ? "border-emerald-600 bg-emerald-950 text-emerald-300" : "border-slate-700 bg-slate-950 text-slate-400 hover:border-slate-500 hover:text-slate-200")}
                              title={t.rateGood || "Good reply"}
                              aria-label={t.rateGood || "Good reply"}
                              aria-pressed={piece.bubble.rating === "up"}
                              onClick={() => rateBotReply(piece.bubble.id!, piece.bubble.rating === "up" ? "" : "up")}
                            >
                              <ThumbIcon kind="up" />
                            </button>
                            <button
                              type="button"
                              className={"inline-flex h-7 w-7 items-center justify-center rounded border " + (piece.bubble.rating === "down" ? "border-rose-600 bg-rose-950 text-rose-300" : "border-slate-700 bg-slate-950 text-slate-400 hover:border-slate-500 hover:text-slate-200")}
                              title={t.rateBad || "Bad reply"}
                              aria-label={t.rateBad || "Bad reply"}
                              aria-pressed={piece.bubble.rating === "down"}
                              onClick={() => onThumbDown(piece.bubble)}
                            >
                              <ThumbIcon kind="down" />
                            </button>
                          </div>
                          {downReasonFor === piece.bubble.id && (
                            <div className="flex flex-wrap justify-end gap-1">
                              <button
                                type="button"
                                className="rounded border border-slate-600 bg-slate-950 px-2 py-1 text-[10px] text-slate-200 hover:border-slate-400"
                                onClick={() => rateBotReply(piece.bubble.id!, "down", "model")}
                              >
                                {t.rateReasonModel || "Model issue"}
                              </button>
                              <button
                                type="button"
                                className="rounded border border-slate-600 bg-slate-950 px-2 py-1 text-[10px] text-slate-200 hover:border-slate-400"
                                onClick={() => rateBotReply(piece.bubble.id!, "down", "knowledge")}
                              >
                                {t.rateReasonKnowledge || "Knowledge / RAG"}
                              </button>
                            </div>
                          )}
                          {piece.bubble.rating === "down" && piece.bubble.ratingReason === "knowledge" && (
                            <p className="text-right text-[10px] text-amber-300/90">{t.rateKnowledgeOnly || "Saved as knowledge issue — model route not changed"}</p>
                          )}
                          {piece.bubble.rating === "down" && piece.bubble.ratingReason === "model" && (
                            <p className="text-right text-[10px] text-slate-500">{t.rateModelScored || "Counts toward model route"}</p>
                          )}
                        </div>
                      )}
                      {piece.bubble.time !== "" && (
                        <div className={"mt-1 text-right text-[11px] " + (piece.bubble.side === "user" ? "text-orange-100" : "text-slate-400")} title={piece.bubble.hover}>{piece.bubble.time}</div>
                      )}
                    </div>
                  </div>
                ))}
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
                      setAssignCreated(true);
                      setError("");
                      setCreating(true);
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
                  {agents != null && <option value={NEW_AGENT}>+ Add new agent</option>}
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
        open={creating}
        onClose={() => {
          setCreating(false);
          setAssignCreated(false);
        }}
        onFailed={setError}
        onCreated={(saved) => {
          const createdId = saved.agent && saved.agent.id != null ? String(saved.agent.id) : "";
          const assign = assignCreated;
          applySaved(saved);
          if (assign && createdId) void chooseAgent(createdId);
        }}
      />
    </section>
  );
}
