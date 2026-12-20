import { type FormEvent, useEffect, useLayoutEffect, useRef, useState } from "react";
import { AwaitingBotBubble, SavingDots } from "../components/Busy";
import { PERSONALITIES } from "../components/CreateChatbotDialog";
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

function personalityIds(value: unknown) {
  const known = PERSONALITIES.map((item) => item.id);
  const picked = String(value || "")
    .split(",")
    .map((part) => part.trim())
    .filter((part) => known.indexOf(part) >= 0);
  return known.filter((id) => picked.indexOf(id) >= 0);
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

/** Handover thread still waiting on staff — keep it bold until a staff reply lands. */
function sessionAwaitingStaff(session: any) {
  if (!session || session.handover !== true) return false;
  const messages = Array.isArray(session.messages) ? session.messages : [];
  for (let i = messages.length - 1; i >= 0; i--) {
    const row = messages[i];
    const question = shown(row && row.question).trim();
    const answer = shown(row && row.answer).trim();
    const staff = row && row.staff === true
      || question === "[staff]"
      || answer.indexOf("[staff]") === 0;
    if (staff) return false;
    if (!question || question === "[promo]" || question === "[reminder]") continue;
    if (row && row.unanswered === true) return true;
    return answer === "" || answer === "[held]";
  }
  return false;
}

const HISTORY_PAGE = 30;
/** Keep Conversation snappy so an open (empty-answer) turn shows typing dots before the bot finishes. */
const INBOX_POLL_MS = 1000;

function isPendingBotAnswer(row: any) {
  if (!row) return false;
  if (row.pending === true) return true;
  const question = shown(row.question).trim();
  if (!question || question === "[staff]") return false;
  const answer = shown(row.answer).trim();
  // Held for staff during handover — not waiting on the bot until handback answers it.
  if (answer === "[held]") return false;
  return answer === "";
}

function threadWaitingForBot(messages: any[] | null | undefined, handover: boolean) {
  if (handover || !Array.isArray(messages) || messages.length === 0) return false;
  return isPendingBotAnswer(messages[messages.length - 1]);
}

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

function serverDelay(untilIso: string, serverNowIso: unknown, nowMs: number, receivedAt: number) {
  const until = Date.parse(untilIso);
  if (!Number.isFinite(until)) return null;
  const serverNow = Date.parse(String(serverNowIso || ""));
  if (!Number.isFinite(serverNow)) return until - nowMs;
  return until - (nowMs + (serverNow - receivedAt));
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
  unanswered: boolean;
};

function conversationBubbles(row: any): ThreadBubble[] {
  const bubbles: ThreadBubble[] = [];
  const instant = messageInstant(row);
  const time = instant ? shortClock(instant) : "";
  const hover = instant ? hoverStamp(instant) : "";
  const day = instant ? dayKey(instant) : "";
  const label = instant ? dayLabel(instant) : "";
  const emptyMeta = { id: null as number | null, rating: "", ratingReason: "", lowConfidence: false, rateable: false, unanswered: false };
  const question = shown(row.question);
  const rawAnswer = shown(row.answer).trim();
  const questionUnanswered = !!question && question !== "[staff]" && (
    row.unanswered === true || rawAnswer === "" || rawAnswer === "[held]"
  );
  if (question && question !== "[staff]" && question !== "[promo]" && question !== "[reminder]") {
    bubbles.push({
      side: "user",
      text: question,
      agentName: "",
      cacheHit: false,
      tokens: 0,
      time,
      hover,
      day,
      dayLabel: label,
      ...emptyMeta,
      unanswered: questionUnanswered
    });
  }
  const answer = shown(row.answer).replace(/^\[staff\]\s*/, "");
  if (answer && answer !== "[held]") {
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
      rateable: bot && row.rateable === true,
      unanswered: false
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
  const extra = Array.isArray(session.facts.answers) ? session.facts.answers : [];
  extra.forEach((row: any) => {
    const label = shown(row.question || row.field);
    const value = shown(row.answer);
    if (!label || !value) return;
    if (facts.some((pair) => pair[0] === label)) return;
    facts.push([label, value]);
  });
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
  const [usage, setUsage] = useState({ tokensMonth: 0, messagesMonth: 0, cacheHitsMonth: 0 });
  const [characters, setCharacters] = useState<string[]>([]);
  const [savedCharacters, setSavedCharacters] = useState<string[]>([]);
  const [characterBusy, setCharacterBusy] = useState(false);
  const [characterNote, setCharacterNote] = useState("");
  const [stampOpen, setStampOpen] = useState(false);
  const [stampAdding, setStampAdding] = useState(false);
  const [stampEvents, setStampEvents] = useState<any[]>([]);
  const [stampCards, setStampCards] = useState<any[]>([]);
  const [stampHistory, setStampHistory] = useState<any[]>([]);
  const [stampPromos, setStampPromos] = useState<any[]>([]);
  const [stampEventId, setStampEventId] = useState("");
  const [stampPromoId, setStampPromoId] = useState("");
  const [stampGoal, setStampGoal] = useState("10");
  const [stampBusy, setStampBusy] = useState(false);
  const [stampNote, setStampNote] = useState("");
  const [error, setError] = useState("");
  const [panel, setPanel] = useState<"chatbot" | "conversation">(storedChatbotPanel);
  const [activity, setActivity] = useState<any>(null);
  const [sessionKey, setSessionKey] = useState(() => storedChatbotSession(company));
  const [replyText, setReplyText] = useState("");
  const [threadBusy, setThreadBusy] = useState<"" | "reply" | "handover" | "handback" | "suggest">("");
  const [threadError, setThreadError] = useState("");
  const [downReasonFor, setDownReasonFor] = useState<number | null>(null);
  const [olderMessages, setOlderMessages] = useState<any[]>([]);
  const [floorId, setFloorId] = useState<number | null>(null);
  const [historyBusy, setHistoryBusy] = useState(false);
  const [historyDone, setHistoryDone] = useState(false);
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
      const body = await api("/api/inbox/" + forCompany
        + "?waUser=" + encodeURIComponent(waUser)
        + "&limit=" + HISTORY_PAGE);
      if (companyRef.current !== forCompany || seq !== inboxSeq.current || activeWaRef.current !== waUser) return null;
      return {
        rows: inboxMessages(body, waUser),
        hasMore: body.hasMore === true
      };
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
  const characterDirty = characters.join(",") !== savedCharacters.join(",");

  useEffect(() => {
    let stopped = false;
    api("/api/child/" + company + "/agents")
      .then((body) => {
        if (stopped || companyRef.current !== company) return;
        const month = body.usage || {};
        const rows = Array.isArray(body.agents) ? body.agents : [];
        setUsage({
          tokensMonth: storedCount(month.tokensMonth),
          messagesMonth: storedCount(month.messagesMonth),
          cacheHitsMonth: storedCount(month.cacheHitsMonth)
        });
        const next = rows[0];
        const saved = personalityIds(next ? next.personality : "");
        setCharacters(saved);
        setSavedCharacters(saved);
        setCharacterNote("");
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
    if (!activity) return;
    const sessions = conversationSessions(activity.activity || []);
    const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
    if (!selected) return;
    const untilRaw = selected.facts ? selected.facts.chatbotAgentUntil : null;
    if (untilRaw == null || String(untilRaw).trim() === "") return;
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
        if (thread && activeWaRef.current === waUser) {
          applyInbox(thread.rows);
          setHistoryDone(!thread.hasMore);
        }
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
      .then((thread) => {
        if (stopped || !thread || companyRef.current !== forCompany || activeWaRef.current !== waUser) return;
        applyInbox(thread.rows);
        setHistoryDone(!thread.hasMore);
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
    // Inbox hasMore (from loadOpenThread) is authoritative; length is only a fallback before inbox returns.
    if (all.length < HISTORY_PAGE) setHistoryDone(true);
  }, [activity, sessionKey, company, floorId]);

  const sessions = conversationSessions((activity && activity.activity) || []);
  const selected = sessions.find((row) => row.key === sessionKey) || sessions[0] || null;
  const threadMessages = visibleThread(selected ? selected.messages : [], floorId, olderMessages);
  const waitingForBot = threadWaitingForBot(threadMessages, selected ? selected.handover === true : false);
  activeWaRef.current = selected ? sessionWaUser(selected) : "";

  useEffect(() => {
    if (!waitingForBot) return;
    scrollMode.current = "bottom";
    const el = threadScrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [waitingForBot, threadMessages.length]);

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

  async function generateReply() {
    if (!selected || threadBusy) return;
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
        body: JSON.stringify({ waUser })
      });
      if (companyRef.current !== forCompany) return;
      const text = shown(body.text).trim();
      if (!text) {
        setThreadError("No reply was generated.");
        return;
      }
      setReplyText(text);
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
      : threadBusy === "handover"
        ? t.conversationHandOver
        : threadBusy === "handback"
          ? t.conversationHandBack
          : "";
  const tabClass = (on: boolean) => "rounded-full px-3 py-1 text-sm " + (on ? "bg-teal-800 text-white " + hoverTealChip : "text-slate-300 " + hoverSlate);
  const pageName = t.child || "Chatbot";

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
        {error && <p className="text-sm text-red-300">{error}</p>}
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
        <section className="rounded-xl border border-slate-800 bg-[#101624] p-4">
          <h2 className="text-sm font-medium text-white">{t.chatCharacter || "Character"}</h2>
          <p className="mt-1 text-sm text-slate-400">{t.chatCharacterLead || "Pick any combination. Customers hear this voice."}</p>
          <div className="mt-3 grid grid-cols-2 gap-2 md:grid-cols-3" role="group" aria-label={t.chatCharacter || "Character"}>
            {PERSONALITIES.map((item) => {
              const selected = characters.indexOf(item.id) >= 0;
              const key = "bot" + item.id.charAt(0).toUpperCase() + item.id.slice(1);
              return (
                <button
                  key={item.id}
                  type="button"
                  aria-pressed={selected}
                  className={`rounded-xl border-2 px-3 py-3 text-left ${selected ? "border-[#d8b46a] bg-[#0c1222]" : "border-slate-800 bg-[#0c1222] hover:border-slate-600"}`}
                  onClick={() => {
                    setCharacters((current) => {
                      const on = current.indexOf(item.id) >= 0;
                      const next = on ? current.filter((id) => id !== item.id) : current.concat(item.id);
                      return PERSONALITIES.map((row) => row.id).filter((id) => next.indexOf(id) >= 0);
                    });
                    setCharacterNote("");
                  }}
                >
                  <span className="block text-2xl leading-none" style={{ fontFamily: '"Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji", emoji, sans-serif' }} aria-hidden="true">{item.emoji}</span>
                  <span className="mt-2 block text-sm font-medium text-slate-100">{t[key] || item.id}</span>
                  <span className="mt-1 block text-xs leading-snug text-slate-400">{t[key + "Detail"] || ""}</span>
                </button>
              );
            })}
          </div>
          <div className="mt-3 flex items-center gap-3">
            <button
              type="button"
              className="rounded bg-teal-600 px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
              disabled={characterBusy || !characterDirty || characters.length === 0}
              onClick={() => {
                if (characterBusy || !characterDirty || characters.length === 0) return;
                setCharacterBusy(true);
                setCharacterNote("");
                setError("");
                api("/api/child/" + company + "/agents/personality", {
                  method: "PUT",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ personalities: characters })
                })
                  .then((body) => {
                    const rows = Array.isArray(body.agents) ? body.agents : [];
                    const next = rows[0];
                    const saved = personalityIds(next ? next.personality : characters.join(","));
                    setCharacters(saved);
                    setSavedCharacters(saved);
                    setCharacterNote(t.chatCharacterSaved || "Character saved. New replies use it.");
                  })
                  .catch((err) => setError(String(err.message || err)))
                  .finally(() => setCharacterBusy(false));
              }}
            >
              {characterBusy ? (t.actionWorking || "Working") : (t.chatCharacterSave || "Save character")}
            </button>
            {characterNote && <p className="text-sm text-emerald-300">{characterNote}</p>}
          </div>
        </section>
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
              {sessions.map((row) => {
                const awaitingStaff = sessionAwaitingStaff(row);
                return (
                <button
                  key={row.key}
                  type="button"
                  className={`w-full rounded-xl border px-3 py-2 text-left ${selected.key === row.key ? `border-[#d8b46a] bg-slate-950 ${hoverActive}` : `border-slate-800 bg-slate-950/40 ${hoverSlate}`}`}
                  onClick={() => {
                    if (row.key !== selected.key) {
                      setReplyText("");
                      setThreadError("");
                    }
                    setSessionKey(row.key);
                  }}
                >
                  <div className={awaitingStaff ? "font-bold text-white" : "font-medium text-slate-100"}>
                    {shown(row.name) || shown(row.contact) || shown(row.key)}
                  </div>
                  <div className={"mt-1 text-xs " + (awaitingStaff ? "font-bold text-amber-200" : "text-slate-400")}>
                    {sessionChannel(row)} · {sessionStatus(row, t)} · {activityTime(row.time)}
                  </div>
                  {row.handover && row.facts?.handoverReason && (
                    <div className="mt-1 truncate rounded bg-amber-500/10 px-1.5 py-0.5 text-[10px] text-amber-300">{row.facts.handoverReason}</div>
                  )}
                  {row.facts?.bookingStatus === "CONFIRMED" && row.facts?.bookedSlot && (
                    <div className="mt-1 inline-block rounded bg-emerald-500/15 px-1.5 py-0.5 text-[10px] text-emerald-300">{t.bookedChip} · {row.facts.bookedSlot}</div>
                  )}
                </button>
                );
              })}
            </div>
          </div>
          <div className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-slate-800 bg-[#0c1220]">
            {sessionChannel(selected) === "WhatsApp" && (
              <div className="flex shrink-0 items-center justify-end px-4 pt-3">
                <button
                  type="button"
                  className="rounded bg-teal-600 px-3 py-1.5 text-xs font-medium text-white disabled:opacity-60"
                  onClick={() => {
                    const waUser = sessionWaUser(selected);
                    setStampOpen(true);
                    setStampAdding(false);
                    setStampNote("");
                    if (!waUser) return;
                    setStampBusy(true);
                    Promise.all([
                      api("/api/loyalty/" + company + "?waUser=" + encodeURIComponent(waUser)),
                      api("/api/promotions/" + company)
                    ])
                      .then(([loyalty, promoBody]) => {
                        const events = Array.isArray(loyalty.events) ? loyalty.events : [];
                        setStampEvents(events);
                        setStampCards(Array.isArray(loyalty.cards) ? loyalty.cards : []);
                        setStampHistory(Array.isArray(loyalty.history) ? loyalty.history : []);
                        setStampPromos(Array.isArray(promoBody.promotions) ? promoBody.promotions : []);
                        setStampEventId(events[0] ? String(events[0].id) : "");
                      })
                      .catch((err) => setStampNote(String(err.message || err)))
                      .finally(() => setStampBusy(false));
                  }}
                >
                  {t.applyStamp || "Apply stamp card"}
                </button>
              </div>
            )}
            <CapturedFacts session={selected} t={t} />
            {selected.facts?.bookingStatus === "CONFIRMED" && selected.facts?.bookedSlot && (
              <div className="shrink-0 px-4 pt-2">
                <span className="inline-flex rounded-full bg-emerald-500/15 px-2 py-1 text-xs text-emerald-300">{t.bookedChip} · {selected.facts.bookedSlot}</span>
              </div>
            )}
            {selected.handover && selected.facts?.handoverReason && (
              <div className="shrink-0 px-4 pt-2">
                <div className="rounded-xl border border-amber-700/40 bg-amber-500/10 px-3 py-2">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold uppercase tracking-wide text-amber-400">{t.handoverBadge}</span>
                    <span className="text-sm text-amber-200">{selected.facts.handoverReason}</span>
                  </div>
                  <p className="mt-1 text-xs text-amber-100/80">{t.handoverStays}</p>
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
                      className={piece.bubble.side === "user" ? "max-w-[80%] rounded-2xl bg-gradient-to-br from-[#f6e2ad] via-[#d8b46a] to-[#9c7838] px-3 py-2 text-sm text-[#1a1206]" : "max-w-[80%] rounded-2xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm text-slate-100"}
                      title={piece.bubble.hover || undefined}
                    >
                      {piece.bubble.cacheHit && <div className={"mb-1 text-[10px] font-medium uppercase tracking-wide " + (piece.bubble.side === "user" ? "text-[#5c4518]" : "text-emerald-300")}>{t.cacheHit}</div>}
                      {piece.bubble.agentName !== "" && <div className={"mb-1 text-[11px] " + (piece.bubble.side === "user" ? "text-[#5c4518]" : "text-slate-400")}>{piece.bubble.agentName}</div>}
                      <div className={"whitespace-pre-wrap" + (piece.bubble.unanswered ? " font-bold" : "")}>{piece.bubble.text}</div>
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
                        <div className={"mt-1 text-right text-[11px] " + (piece.bubble.side === "user" ? "text-[#5c4518]" : "text-slate-400")} title={piece.bubble.hover}>{piece.bubble.time}</div>
                      )}
                    </div>
                  </div>
                ))}
                {waitingForBot && <AwaitingBotBubble label={t.conversationGenerating || "Thinking"} />}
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
              {selected.handover ? (
                <div className="space-y-2">
                  <button
                    type="button"
                    className={"inline-flex items-center gap-2 rounded bg-slate-800 px-3 py-2 text-sm text-slate-100 disabled:opacity-70 " + hoverSlate}
                    disabled={threadBusy !== ""}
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
      {stampOpen && selected && sessionChannel(selected) === "WhatsApp" && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => { setStampOpen(false); setStampAdding(false); }}
        >
        <div
          role="dialog"
          aria-modal="true"
          className="max-h-[min(40rem,78vh)] w-full max-w-md overflow-y-auto rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl"
          onClick={(event) => event.stopPropagation()}
        >
          <div className="flex items-start justify-between gap-3">
            <h2 className="text-sm font-medium text-white">{t.applyStamp || "Apply stamp card"}</h2>
            <button type="button" className="text-xs text-slate-400" onClick={() => { setStampOpen(false); setStampAdding(false); }}>
              {t.usersCancel || "Cancel"}
            </button>
          </div>
          <div className="mt-3 space-y-2">
            {stampCards.filter((row) => !row.status || row.status === "active" || row.status === "expired").length === 0 && <p className="text-xs text-slate-500">{t.stampCustomerEmpty || "This customer has no stamp event."}</p>}
            {stampCards.filter((row) => !row.status || row.status === "active" || row.status === "expired").map((row) => {
              const promo = stampPromos.find((item) => String(item.id) === String(row.promotionId || ""));
              const expired = row.status === "expired" || (promo && promo.expired);
              return (
                <div key={row.id} className="rounded-lg border border-slate-800 bg-[#101624] px-3 py-2">
                  <div className="text-sm text-slate-100">{row.event || row.name}</div>
                  {(!row.status || row.status === "active") && !expired && (
                    <div className="mt-1 flex flex-wrap gap-1">
                      {Array.from({ length: Math.max(0, Number(row.goal) || 0) }, (_, index) => (
                        <span key={index} className={"inline-block h-3 w-3 rounded-full border " + (index < Math.min(Number(row.stamps) || 0, Number(row.goal) || 0) ? "border-[#d8b46a] bg-[#d8b46a]" : "border-slate-600")} />
                      ))}
                    </div>
                  )}
                  {expired && (
                    <div className="text-xs text-slate-400">{t.promoExpired || "Expired"}</div>
                  )}
                </div>
              );
            })}
            {(stampHistory.some((row) => row && row.kind === "redeem") || stampCards.some((row) => row.status === "claimed")) && (
              <div className="pt-2">
                <div className="text-xs text-slate-400">{t.stampClaimHistory || "Claim history"}</div>
                <ul className="mt-1 space-y-1 text-xs text-slate-300">
                  {stampHistory.filter((row) => row && row.kind === "redeem").map((row) => (
                    <li key={row.id}>{(t.stampClaimed || "Claimed") + " · " + (row.event || t.stampCard || "Stamp card")}</li>
                  ))}
                  {stampCards.filter((row) => row.status === "claimed" && !stampHistory.some((item) => item && item.kind === "redeem" && String(item.programId || "") === String(row.id))).map((row) => (
                    <li key={"claimed-" + row.id}>{(t.stampClaimed || "Claimed") + " · " + (row.event || row.name || t.stampCard || "Stamp card")}</li>
                  ))}
                </ul>
              </div>
            )}
          </div>
          {stampEvents.length > 0 && (
            <div className="mt-3 flex gap-2">
              <select
                className="min-w-0 flex-1 rounded border border-slate-700 bg-[#101624] px-2 py-1.5 text-xs text-slate-100"
                value={stampEventId}
                onChange={(event) => setStampEventId(event.target.value)}
              >
                {stampEvents.map((row) => (
                  <option key={row.id} value={row.id}>{row.event || row.name}</option>
                ))}
              </select>
              <button
                type="button"
                className="rounded bg-teal-600 px-3 py-1.5 text-xs font-medium text-white disabled:opacity-60"
                disabled={stampBusy || stampEventId === ""}
                onClick={() => {
                  const waUser = sessionWaUser(selected);
                  if (!waUser || stampBusy || stampEventId === "") return;
                  setStampBusy(true);
                  setStampNote("");
                  api("/api/loyalty/" + company + "/apply", {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({ waUser, programId: stampEventId })
                  })
                    .then((body) => {
                      setStampCards(Array.isArray(body.cards) ? body.cards : []);
                      if (Array.isArray(body.events)) setStampEvents(body.events);
                      setStampNote(t.saved || "Saved");
                    })
                    .catch((err) => setStampNote(String(err.message || err)))
                    .finally(() => setStampBusy(false));
                }}
              >
                {stampBusy ? (t.actionWorking || "Working") : (t.applyStamp || "Apply stamp card")}
              </button>
            </div>
          )}
          <button
            type="button"
            className="mt-3 text-xs text-slate-300"
            onClick={() => setStampAdding((open) => !open)}
          >
            {t.stampAddCard || "Add stamp card"}
          </button>
          {stampAdding && (
            <div className="mt-2 space-y-2">
              {stampPromos.some((promo) => promo.category === "stamp") && (
                <select
                  className="w-full rounded border border-slate-700 bg-[#101624] px-2 py-1.5 text-xs text-slate-100"
                  value={stampPromoId}
                  onChange={(event) => {
                    const id = event.target.value;
                    setStampPromoId(id);
                    const promo = stampPromos.find((row) => String(row.id) === id);
                    if (promo && promo.stampGoal) setStampGoal(String(promo.stampGoal));
                  }}
                >
                  <option value="">{t.stampEvent || "Event"}</option>
                  {stampPromos.filter((promo) => promo.category === "stamp").map((promo) => (
                    <option key={promo.id} value={promo.id}>
                      {promo.title}{promo.stampGoal ? " · " + promo.stampGoal : ""}{promo.expired ? " · " + (t.promoExpired || "Expired") : ""}
                    </option>
                  ))}
                </select>
              )}
              <input
                className="w-full rounded border border-slate-700 bg-[#101624] px-2 py-1.5 text-xs text-slate-100"
                placeholder={t.stampGoal || "Stamps"}
                value={stampGoal}
                onChange={(event) => setStampGoal(event.target.value)}
              />
              <button
                type="button"
                className="rounded bg-slate-800 px-2 py-1 text-xs text-slate-100 disabled:opacity-60"
                disabled={stampBusy || stampPromoId === ""}
                onClick={() => {
                  const promo = stampPromos.find((row) => String(row.id) === stampPromoId);
                  const waUser = sessionWaUser(selected);
                  if (!promo || !waUser || stampBusy) return;
                  const goal = Number(stampGoal);
                  const kept = stampEvents.filter((row) => row.id && row.id !== "default");
                  setStampBusy(true);
                  setStampNote("");
                  api("/api/loyalty/" + company, {
                    method: "PUT",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({
                      programs: kept.concat([{
                        id: "",
                        name: promo.title,
                        event: promo.title,
                        goal: Number.isFinite(goal) ? goal : 10,
                        reward: "",
                        month: "",
                        promotionId: String(promo.id)
                      }]).map((row) => ({
                        id: row.id || "",
                        name: row.name || row.event,
                        event: row.event || row.name,
                        goal: row.goal,
                        reward: row.reward || "",
                        month: row.month || "",
                        promotionId: row.promotionId || ""
                      }))
                    })
                  })
                    .then(() => api("/api/loyalty/" + company + "?waUser=" + encodeURIComponent(waUser)))
                    .then((loyalty) => {
                      const events = Array.isArray(loyalty.events) ? loyalty.events : [];
                      setStampEvents(events);
                      setStampCards(Array.isArray(loyalty.cards) ? loyalty.cards : []);
                      setStampHistory(Array.isArray(loyalty.history) ? loyalty.history : []);
                      setStampEventId(events[0] ? String(events[0].id) : "");
                      setStampAdding(false);
                      setStampPromoId("");
                      setStampNote(t.saved || "Saved");
                    })
                    .catch((err) => setStampNote(String(err.message || err)))
                    .finally(() => setStampBusy(false));
                }}
              >
                {t.stampAdd || "Add collection"}
              </button>
            </div>
          )}
          {stampNote && <p className="mt-2 text-xs text-slate-300">{stampNote}</p>}
        </div>
        </div>
      )}
      </div>
      )}
    </section>
  );
}
