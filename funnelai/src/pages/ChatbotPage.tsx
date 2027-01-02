import { type FormEvent, useEffect, useLayoutEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { AwaitingBotBubble, SavingDots } from "../components/Busy";
import { SkeletonBlock, SkeletonCards, SkeletonRows } from "../components/Skeleton";
import { PERSONALITIES } from "../components/CreateChatbotDialog";
import { tonePreview } from "../lib/botTone";
import { api } from "../lib/api";
import { colonyCode, colonyTokenQuota } from "../lib/colony";
import { firstSessionKey, inboxMessages, mergeNewestFirst } from "../lib/inboxRefresh";
import { conversationSessions, mergeLeadSessions, stampIdentitySession, usernameHandle } from "../lib/sessionSync";
import { hoverActive, hoverSlate } from "../lib/hover";
import { MaskedIc, isSensitiveLabel, maskIc } from "../components/SensitiveId";
import { LearningReviewButton } from "../components/LearningDigest";
import { AnswerTraceModal } from "../components/AnswerTrace";
import { CustomerMemoryPanel } from "../components/CustomerMemoryPanel";
import { channelIdText, maskChannelId, realContact } from "../lib/channelId";
import { WalletCardButtons } from "../components/WalletPanel";
import { PaymentHistory } from "../components/PaymentHistory";
import { BotVoiceSettings, StaffVoiceComposer, VoiceBubble } from "../components/VoiceNotes";
import { CannedPicker, TeamInboxPanel, slaChipText, teamLabels } from "../components/TeamInbox";
import type { Lang } from "../lib/types";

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


function sessionStatus(session: any, t: Record<string, string>) {
  if (session.handover) return t.handedToHuman;
  const status = String(session.status || "NEW").toLowerCase().replace(/_/g, " ");
  return status;
}

function sessionChannel(session: any) {
  const raw = String(session && session.facts ? session.facts.channel || "" : "").toLowerCase();
  if (raw === "facebook" || raw === "messenger") return "Facebook";
  if (raw === "instagram") return "Instagram";
  if (raw === "website" || raw === "web" || raw === "widget") return "Website";
  return "WhatsApp";
}

function sessionMatches(session: any, channelFilter: string, query: string) {
  if (channelFilter !== "All" && sessionChannel(session) !== channelFilter) return false;
  const q = query.trim().toLowerCase();
  if (!q) return true;
  const hay = [session.name, session.contact, session.key, usernameHandle(session.facts)]
    .map((v) => String(v || "").toLowerCase()).join(" ");
  return hay.indexOf(q) >= 0;
}

function initialsOf(value: unknown) {
  const text = shown(value).trim();
  if (!text) return "?";
  const parts = text.split(/\s+/).filter(Boolean);
  if (parts.length >= 2) return (parts[0][0] + parts[1][0]).toUpperCase();
  return text.slice(0, 2).toUpperCase();
}

function Avatar({ label, tone, small }: { label: string; tone: "customer" | "bot" | "staff"; small?: boolean }) {
  const toneClass = tone === "bot"
    ? "bg-gold-grad text-[#1a1206] shadow-gold"
    : tone === "staff"
      ? "border border-emerald-400/50 bg-emerald-500/15 text-emerald-200"
      : "border border-[rgba(216,180,106,.35)] bg-[#16233f] text-[#f1dba4]";
  return (
    <span aria-hidden="true" className={`inline-flex shrink-0 items-center justify-center rounded-full font-bold ${small ? "h-7 w-7 text-[10px]" : "h-10 w-10 text-xs"} ${toneClass}`}>
      {label}
    </span>
  );
}

// Channel brand colours for filter pills + session badges (Angeline
// 2027-01-01): selected = brand fill + white text, unselected = subtle
// brand tint/dot/border on dark navy. All = gold, Website = neutral.
const CHANNEL_BRAND: Record<string, { selected: string; unselected: string; badge: string; dot: string }> = {
  All: {
    selected: "border-[#d8b46a] bg-gold-grad text-[#1a1206] shadow-gold",
    unselected: "border-[rgba(216,180,106,.35)] bg-[rgba(216,180,106,.06)] text-[#f1dba4] hover:bg-[rgba(216,180,106,.14)]",
    badge: "border-[rgba(216,180,106,.4)] bg-[rgba(216,180,106,.1)] text-[#f1dba4]",
    dot: "bg-[#d8b46a]"
  },
  Facebook: {
    selected: "border-white/70 bg-[linear-gradient(90deg,#00b2ff,#006aff_55%,#a033ff)] text-white shadow-[0_2px_10px_rgba(0,106,255,.45)]",
    unselected: "border-sky-400/40 bg-sky-500/10 text-sky-200 hover:bg-sky-500/20",
    badge: "border-sky-400/40 bg-[linear-gradient(90deg,rgba(0,178,255,.16),rgba(160,51,255,.16))] text-sky-200",
    dot: "bg-[#00b2ff]"
  },
  Instagram: {
    selected: "border-white/70 bg-[linear-gradient(90deg,#fa7e1e,#d62976_45%,#962fbf_75%,#4f5bd5)] text-white shadow-[0_2px_10px_rgba(214,41,118,.45)]",
    unselected: "border-pink-400/40 bg-pink-500/10 text-pink-200 hover:bg-pink-500/20",
    badge: "border-pink-400/40 bg-[linear-gradient(90deg,rgba(250,126,30,.16),rgba(214,41,118,.16),rgba(79,91,213,.16))] text-pink-200",
    dot: "bg-[#d62976]"
  },
  WhatsApp: {
    selected: "border-white/70 bg-[linear-gradient(90deg,#25d366,#128c7e)] text-white shadow-[0_2px_10px_rgba(37,211,102,.4)]",
    unselected: "border-emerald-400/40 bg-emerald-500/10 text-emerald-200 hover:bg-emerald-500/20",
    badge: "border-emerald-400/40 bg-emerald-500/10 text-emerald-300",
    dot: "bg-[#25d366]"
  },
  Website: {
    selected: "border-white/70 bg-[linear-gradient(90deg,#64748b,#475569)] text-white shadow-[0_2px_10px_rgba(100,116,139,.45)]",
    unselected: "border-slate-500/40 bg-slate-500/10 text-slate-200 hover:bg-slate-500/20",
    badge: "border-slate-500/40 bg-slate-500/10 text-slate-300",
    dot: "bg-slate-400"
  }
};

function channelBrand(channel: string) {
  return CHANNEL_BRAND[channel] || CHANNEL_BRAND.Website;
}

function ChannelBadge({ channel }: { channel: string }) {
  const brand = channelBrand(channel);
  return (
    <span className={`inline-flex shrink-0 items-center gap-1 rounded-full border px-2 py-0.5 text-[10px] font-semibold ${brand.badge}`}>
      <span className={`h-1.5 w-1.5 rounded-full ${brand.dot}`} aria-hidden="true" />
      {channel === "Facebook" ? "Messenger" : channel}
    </span>
  );
}

function InstagramSyncStatus({ socialCounts, sessionCount, t }: {
  socialCounts: any;
  sessionCount: number;
  t: Record<string, string>;
}) {
  const job = socialCounts?.instagramSyncJob || {};
  const last = socialCounts?.instagramLastSync || {};
  const permission = String(socialCounts?.instagramDmPermission
    || (socialCounts?.instagramDmPermissionMissing ? "missing" : "unknown"));
  const raw = shown(socialCounts?.instagramSyncError || socialCounts?.instagramLastSyncNote).trim();
  const jobErrorText = (Array.isArray(job.errors) ? job.errors.map((e: unknown) => shown(e)).join(" ") : "")
    + " " + raw;
  const storageFailed = /DataException|org\.hibernate|SQL \[|could not execute statement/i.test(jobErrorText);
  const summary = job.status === "running"
    ? (t.instagramSyncRunningPlain || "Instagram connected. DM sync is running now.")
    : storageFailed
      ? (t.instagramSyncStorageFailedPlain
        || "Instagram sync hit a storage error on our side, so some messages may not have imported. Please sync again; if it repeats, contact support.")
    : permission === "missing"
      ? (t.instagramDmPermissionMissingPlain || "Instagram connected, but message access was not granted during reconnect. Reconnect Facebook on Dashboard and allow Instagram message access. Posts/comments can still sync.")
      : sessionCount === 0
        ? (t.instagramDmNotSharedYet || "Instagram connected, but Meta is not sharing customer DM content yet. This usually needs Meta App Review approval. Posts/comments can still sync.")
        : (t.instagramDmPartiallyShared || "Instagram connected, but Meta may not be sharing all customer DM content yet. This usually needs Meta App Review approval. Posts/comments can still sync.");
  const syncedAt = last.syncedAt || socialCounts?.instagramLastSyncedAt || job.finishedAt;
  const fetched = last.conversationsFetched ?? job.conversationsFetched;
  const imported = last.conversationsImported ?? job.conversations;
  const messages = last.messagesImported ?? job.messagesImported;
  const hasCounts = fetched != null && imported != null && messages != null;
  const accessLabel = permission === "granted"
    ? (t.instagramAccessGranted || "Granted")
    : permission === "missing"
      ? (t.instagramAccessNotGranted || "Not granted")
      : (t.instagramAccessUnknown || "Unknown");
  const technicalCounts: Array<[string, unknown]> = [
    ["conversationsFetched", fetched],
    ["conversationsImported", imported],
    ["messagesImported", messages],
    ["conversationsSkipped", last.conversationsSkipped ?? job.conversationsSkipped],
    ["messagesFetched", last.messagesFetched ?? job.messagesFetched],
    ["messagesSkippedEmpty", last.messagesSkippedEmpty ?? job.messagesSkippedEmpty],
    ["messagesSkippedDedupe", last.messagesSkippedDedupe ?? job.messagesSkippedDedupe],
    ["messagesSkippedIdenticalReply", last.messagesSkippedIdenticalReply ?? job.messagesSkippedIdenticalReply],
    ["leadOnlyConversations", last.leadOnlyConversations ?? job.leadOnlyConversations],
    ["messagesFailed", last.messagesFailed ?? job.messagesFailed],
    ["conversationVariantsTried", last.conversationVariantsTried ?? job.conversationVariantsTried],
    ["conversationPagesFollowed", last.conversationPagesFollowed ?? job.conversationPagesFollowed],
    ["commentsSeen", last.commentsSeen ?? job.commentsSeen],
    ["commentLeads", last.commentLeads ?? job.commentLeads]
  ];
  const jobErrors = Array.from(new Set(
    (Array.isArray(job.errors) ? job.errors.map((e: unknown) => shown(e)) : []).filter(Boolean)
  ));
  const rawShown = raw && !jobErrors.some((e: string) => raw.indexOf(e) >= 0) ? raw : "";

  return (
    <div className="mt-3 rounded-2xl border border-pink-400/40 bg-pink-500/10 p-3 text-xs leading-5 text-pink-100">
      <p>{summary}</p>
      {(syncedAt || hasCounts) && (
        <p className="mt-1 text-pink-100/75">
          {syncedAt && fill(t.instagramLastSyncPlain || "Last sync: {time}", {
            time: new Date(String(syncedAt)).toLocaleString()
          })}
          {syncedAt && hasCounts ? " · " : ""}
          {hasCounts && fill(t.instagramMetaSharedCounts
            || "Meta shared {fetched} conversation(s); imported {imported} conversation(s) / {messages} message(s).", {
            fetched: String(fetched),
            imported: String(imported),
            messages: String(messages)
          })}
        </p>
      )}
      <details className="mt-2 text-[11px] leading-4 text-pink-100/70">
        <summary className="cursor-pointer font-semibold text-pink-100/85">
          {t.technicalDetails || "Technical details"}
        </summary>
        <div className="mt-1.5 space-y-1 break-words">
          <p>
            {(t.instagramMessageAccess || "Message access") + ": " + accessLabel}
            {" (instagram_manage_messages)"}
          </p>
          {technicalCounts.filter(([, value]) => value != null).length > 0 && (
            <p>{technicalCounts
              .filter(([, value]) => value != null)
              .map(([key, value]) => key + "=" + String(value))
              .join(" · ")}</p>
          )}
          {jobErrors.map((error: string, index: number) => (
            <p key={index} className="whitespace-pre-wrap">{error}</p>
          ))}
          {rawShown && <p className="whitespace-pre-wrap">{rawShown}</p>}
        </div>
      </details>
    </div>
  );
}

function isSystemRow(row: any) {
  if (!row) return false;
  if (row.system === true || row.outcome === "system") return true;
  const question = shown(row.question).trim();
  if (question === "[system]") return true;
  // Legacy rows imported before classification stored Meta's notice as the
  // customer question (sometimes with a bot answer attached).
  return /\b(missed\s+(audio\s+|video\s+)?call|you missed a call|missed call from)\b/i.test(question)
    || /\byou can call\b.+\bwithin the next\s+\d+\s+days?\b/i.test(question)
    || /\bcall prompt was sent\b/i.test(question);
}

function lastPreview(session: any) {
  const messages = Array.isArray(session && session.messages) ? session.messages : [];
  for (let i = messages.length - 1; i >= 0; i--) {
    const answer = shown(messages[i] && messages[i].answer).replace(/^\[staff\]\s*/, "").trim();
    if (answer && answer !== "[held]") return answer;
    const question = shown(messages[i] && messages[i].question).trim();
    if (question && question !== "[staff]" && question !== "[promo]" && question !== "[reminder]") return question;
  }
  return "";
}

function listTime(value: unknown) {
  const date = storedInstant(value);
  if (!date) return activityTime(value);
  const now = new Date();
  if (dayKey(date) === dayKey(now)) return shortClock(date);
  const yesterday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1);
  if (dayKey(date) === dayKey(yesterday)) return "Yesterday";
  return date.toLocaleDateString(undefined, { day: "numeric", month: "short" });
}

function sessionWaUser(session: any) {
  const fromFacts = session && session.facts ? session.facts.waUser : "";
  if (fromFacts != null && String(fromFacts).trim() !== "") return String(fromFacts).trim();
  const key = String((session && session.key) || "").trim();
  // Synthetic lead:{id} keys are list identity only; their chat rows are
  // the orphan bucket the inbox endpoint serves as orphan:unknown.
  return key.startsWith("lead:") ? "orphan:unknown" : key;
}

/** Handover thread still waiting on staff — keep it bold until a staff reply lands. */
function sessionAwaitingStaff(session: any) {
  if (!session || session.handover !== true) return false;
  const messages = Array.isArray(session.messages) ? session.messages : [];
  for (let i = messages.length - 1; i >= 0; i--) {
    const row = messages[i];
    if (isSystemRow(row)) continue;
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

function sessionPending(session: any) {
  if (sessionAwaitingStaff(session)) return true;
  const messages = Array.isArray(session && session.messages) ? session.messages : [];
  for (let i = messages.length - 1; i >= 0; i--) {
    const row = messages[i];
    if (isSystemRow(row)) continue;
    const question = shown(row && row.question).trim();
    const answer = shown(row && row.answer).trim();
    if (!question || question === "[staff]" || question === "[promo]" || question === "[reminder]") {
      if (answer.indexOf("[staff]") === 0) return false;
      continue;
    }
    if (row && row.unanswered === true) return true;
    return answer === "" || answer === "[held]";
  }
  return false;
}

const HISTORY_PAGE = 30;
/** Keep Conversation snappy so an open (empty-answer) turn shows typing dots before the bot finishes. */
const INBOX_POLL_MS = 1000;

function isPendingBotAnswer(row: any) {
  if (!row || isSystemRow(row)) return false;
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

const KL_TZ = "Asia/Kuala_Lumpur";

// Same reward-design gradients as the Wallet tab pass preview, per promo.
const STAMP_COLORS: Record<string, string> = {
  navy: "linear-gradient(150deg,#16294f,#0a1630)",
  emerald: "linear-gradient(150deg,#0a5c46,#063c2e)",
  rose: "linear-gradient(150deg,#7a1f3d,#4a1224)",
  charcoal: "linear-gradient(150deg,#2c2c32,#18181c)"
};

function shortClock(date: Date) {
  return date.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit", timeZone: KL_TZ });
}

function hoverStamp(date: Date) {
  const day = date.toLocaleDateString("en-US", {
    weekday: "long",
    month: "long",
    day: "numeric",
    year: "numeric",
    timeZone: KL_TZ
  });
  const clock = date.toLocaleTimeString("en-US", { hour: "numeric", minute: "2-digit", timeZone: KL_TZ });
  return day + " at " + clock;
}

function dayKey(date: Date) {
  return new Intl.DateTimeFormat("en-CA", { timeZone: KL_TZ }).format(date);
}

function dayLabel(date: Date) {
  return date.toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric", timeZone: KL_TZ });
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
  deliveryStatus: string;
  deliveryError: string;
  outcome: string;
  voice?: { chatId: number | null; side: "question" | "answer"; transcript?: string; detectedLanguage?: string; fromTranscript?: boolean };
};

function conversationBubbles(row: any): ThreadBubble[] {
  const bubbles: ThreadBubble[] = [];
  const instant = messageInstant(row);
  const time = instant ? shortClock(instant) : "";
  const hover = instant ? hoverStamp(instant) : "";
  const day = instant ? dayKey(instant) : "";
  const label = instant ? dayLabel(instant) : "";
  const emptyMeta = { id: null as number | null, rating: "", ratingReason: "", lowConfidence: false, rateable: false, unanswered: false, deliveryStatus: "", deliveryError: "", outcome: shown(row.outcome) };
  const question = shown(row.question);
  const rawAnswer = shown(row.answer).trim();
  if (isSystemRow(row)) {
    const text = question.trim() === "[system]" ? rawAnswer : question.trim();
    if (text) {
      bubbles.push({
        side: "system", text, agentName: "", cacheHit: false, tokens: 0,
        time, hover, day, dayLabel: label, ...emptyMeta
      });
    }
    return bubbles;
  }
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
      unanswered: questionUnanswered,
      voice: row.questionMediaKind === "voice" ? {
        chatId: Number(row.id) || null, side: "question" as const,
        transcript: shown(row.questionTranscript) || question,
        detectedLanguage: shown(row.detectedLanguage)
      } : undefined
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
      id: Number.isFinite(idNum) && idNum > 0 ? idNum : null,
      rating: bot && (row.rating === "up" || row.rating === "down") ? row.rating : "",
      ratingReason: bot && (row.ratingReason === "model" || row.ratingReason === "knowledge") ? row.ratingReason : "",
      lowConfidence: bot && row.lowConfidence === true,
      rateable: bot && row.rateable === true,
      unanswered: false,
      deliveryStatus: shown(row.deliveryStatus),
      deliveryError: shown(row.deliveryError),
      outcome: shown(row.outcome),
      voice: row.answerMediaKind === "voice" ? {
        chatId: Number(row.id) || null, side: "answer" as const,
        transcript: shown(row.answerTranscript) || answer,
        detectedLanguage: shown(row.detectedLanguage),
        fromTranscript: row.questionMediaKind === "voice"
      } : (bot && row.questionMediaKind === "voice" ? {
        chatId: null, side: "answer" as const, fromTranscript: true
      } : undefined)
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
  // Occurrence-aware collapse: one recorded bot/staff bubble hides ONE
  // imported copy at the same minute. Genuine repeats sent 3x in Business
  // Suite (all imported, or extra copies beyond the recorded twin) stay.
  const twinCounts = new Map<string, number>();
  messages.forEach((row) => {
    conversationBubbles(row).forEach((bubble) => {
      if ((bubble.side === "bot" || bubble.side === "staff") && bubble.outcome !== "imported") {
        const key = bubble.text.replace(/\s+/g, " ").trim() + "|" + bubble.time;
        twinCounts.set(key, (twinCounts.get(key) || 0) + 1);
      }
    });
  });
  const hiddenCounts = new Map<string, number>();
  messages.forEach((row, index) => {
    conversationBubbles(row).forEach((bubble, bubbleIndex) => {
      const norm = bubble.text.replace(/\s+/g, " ").trim();
      if ((bubble.side === "bot" || bubble.side === "staff") && bubble.outcome === "imported" && norm) {
        const key = norm + "|" + bubble.time;
        const hidden = hiddenCounts.get(key) || 0;
        if ((twinCounts.get(key) || 0) > hidden) {
          hiddenCounts.set(key, hidden + 1);
          return;
        }
      }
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

function CapturedFacts({ session, t, company }: { session: any; t: Record<string, string>; company: string }) {
  const handle = usernameHandle(session.facts);
  const contact = realContact(session.facts);
  const facts = [
    [t.bookingName, session.facts.name],
    // No phone shared: @username is the contact, shown once.
    handle && contact === handle
      ? ["WhatsApp username", handle]
      : [t.bookingContact, contact],
    [session.facts.channelIdLabel || "Channel ID",
      session.facts.channelIdMasked === handle ? "" : session.facts.channelIdMasked],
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
    const value = isSensitiveLabel(row.field) || isSensitiveLabel(label) ? maskIc(row.answer) : shown(row.answer);
    if (!label || !value) return;
    if (facts.some((pair) => pair[0] === label)) return;
    facts.push([label, value]);
  });
  const leadId = session.facts.leadId || session.facts.id;
  if (facts.length === 0 && !leadId) return null;
  return (
    <div className="shrink-0 px-4 pt-4">
      <div className="rounded-2xl border border-[rgba(216,180,106,.18)] bg-[rgba(6,11,22,.55)] p-3">
        <div className="text-[11px] font-semibold uppercase tracking-[0.14em] text-[#d8b46a]">{t.capturedData} ({facts.length})</div>
        <div className="mt-2 flex flex-wrap gap-2">
          {facts.map((pair) => (
            <div key={pair[0]} className="min-w-[8rem] rounded-xl border border-[rgba(216,180,106,.14)] bg-[#0f1a31] px-2.5 py-1.5">
              <div className="text-[10px] uppercase tracking-wide text-slate-500">{pair[0]}</div>
              <div className="text-sm text-slate-100">{pair[0] === t.bookingIc || isSensitiveLabel(pair[0]) ? <MaskedIc company={company} waUser={shown(session.facts.waUser || session.waUser)} masked={pair[1]} t={t} /> : shown(pair[1])}</div>
            </div>
          ))}
        </div>
        <PaymentHistory company={company} leadId={leadId} t={t} />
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
  t,
  lang,
  canDeleteContact
}: {
  company: string;
  colony: string;
  displayName: string;
  t: Record<string, string>;
  lang: Lang;
  canDeleteContact?: boolean;
}) {
  const [usage, setUsage] = useState({ tokensMonth: 0, messagesMonth: 0, cacheHitsMonth: 0 });
  const [characters, setCharacters] = useState<string[]>([]);
  const [savedCharacters, setSavedCharacters] = useState<string[]>([]);
  const [characterBusy, setCharacterBusy] = useState(false);
  const [characterNote, setCharacterNote] = useState("");
  const [toneSample, setToneSample] = useState("How much is it? I need to think first.");
  const [tonePreviewText, setTonePreviewText] = useState("");
  const [stampOpen, setStampOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [profileData, setProfileData] = useState<any>(null);
  const [profileLoading, setProfileLoading] = useState(false);
  const [profileNote, setProfileNote] = useState("");
  const [stampAdding, setStampAdding] = useState(false);
  const [stampRemoving, setStampRemoving] = useState<any | null>(null);
  const [stampEvents, setStampEvents] = useState<any[]>([]);
  const [stampCards, setStampCards] = useState<any[]>([]);
  const [stampPromos, setStampPromos] = useState<any[]>([]);
  const [stampPromoId, setStampPromoId] = useState("");
  const [stampBusy, setStampBusy] = useState(false);
  const [stampNote, setStampNote] = useState("");
  const stampTrackRef = useRef<HTMLDivElement | null>(null);
  const openStampAdd = () => setStampAdding(true);
  const [stampArrows, setStampArrows] = useState({ prev: false, next: false });
  const syncStampArrows = () => {
    const track = stampTrackRef.current;
    if (!track) return;
    const max = track.scrollWidth - track.clientWidth;
    setStampArrows({ prev: track.scrollLeft > 4, next: track.scrollLeft < max - 4 });
  };
  const scrollStampCards = (direction: number) => {
    const track = stampTrackRef.current;
    if (!track) return;
    const card = track.firstElementChild as HTMLElement | null;
    const step = card ? card.offsetWidth + 12 : track.clientWidth;
    track.scrollBy({ left: direction * step, behavior: "smooth" });
  };
  const scrollStampTo = (key: string) => {
    window.setTimeout(() => {
      const track = stampTrackRef.current;
      if (!track) return;
      const el = track.querySelector('[data-stamp-key="' + key + '"]') as HTMLElement | null;
      if (el) track.scrollTo({ left: el.offsetLeft - track.offsetLeft, behavior: "smooth" });
      syncStampArrows();
    }, 60);
  };
  const stampCardKey = (row: any) => String(row.id) + "|" + String(row.month || "");
  const activeStampCardFor = (programId: string, promotionId: string) => stampCards.find((row) =>
    row.status !== "redeemed" && row.status !== "claimed" && row.status !== "expired"
    && ((programId && String(row.id) === programId)
      || (promotionId && String(row.promotionId || "") === promotionId)));
  useEffect(() => {
    if (!stampOpen) return;
    const frame = requestAnimationFrame(syncStampArrows);
    return () => cancelAnimationFrame(frame);
  }, [stampOpen, stampCards]);
  const [error, setError] = useState("");
  const [panel, setPanel] = useRememberedTab("chatbotPanel", storedChatbotPanel(), ["chatbot", "conversation"] as const);
  const [activity, setActivity] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [agentsLoading, setAgentsLoading] = useState(true);
  const [sessionKey, setSessionKey] = useState(() => storedChatbotSession(company));
  const [channelFilter, setChannelFilter] = useRememberedTab("chatbotChannel", "All", ["All", "Facebook", "Instagram", "WhatsApp", "Website"] as const);
  const [socialCounts, setSocialCounts] = useState<any>(null);
  const [crmLeads, setCrmLeads] = useState<any[]>([]);
  const [messengerStatus, setMessengerStatus] = useState<any>(null);
  const [sessionSearch, setSessionSearch] = useState("");
  const [customerInfo, setCustomerInfo] = useState<any>(null);
  const [mergeBusy, setMergeBusy] = useState(false);
  const [mergeSearch, setMergeSearch] = useState("");
  const [mergeOpen, setMergeOpen] = useState(false);
  useEffect(() => {
    if (!mergeOpen) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setMergeOpen(false); };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [mergeOpen]);
  const [mergeResults, setMergeResults] = useState<any[]>([]);
  const [mergeNote, setMergeNote] = useState("");
  const [mergeTarget, setMergeTarget] = useState<any | null>(null);
  const [mergePreview, setMergePreview] = useState<any | null>(null);
  const [mergePreviewBusy, setMergePreviewBusy] = useState(false);
  const [mergePrimaryLeadId, setMergePrimaryLeadId] = useState<number | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<any | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [deleteNote, setDeleteNote] = useState("");
  const [replyText, setReplyText] = useState("");
  const [teamOverview, setTeamOverview] = useState<any>(null);
  const [assignFilter, setAssignFilter] = useState<string>("all");
  const [channelMenuOpen, setChannelMenuOpen] = useState(false);
  const channelMenuRef = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    if (!channelMenuOpen) return;
    const onDown = (e: MouseEvent) => { if (channelMenuRef.current && !channelMenuRef.current.contains(e.target as Node)) setChannelMenuOpen(false); };
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setChannelMenuOpen(false); };
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    return () => { document.removeEventListener("mousedown", onDown); document.removeEventListener("keydown", onKey); };
  }, [channelMenuOpen]);
  const [assignMenuOpen, setAssignMenuOpen] = useState(false);
  const assignMenuRef = useRef<HTMLDivElement | null>(null);
  useEffect(() => {
    if (!assignMenuOpen) return;
    const onDown = (e: MouseEvent) => { if (assignMenuRef.current && !assignMenuRef.current.contains(e.target as Node)) setAssignMenuOpen(false); };
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setAssignMenuOpen(false); };
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    return () => { document.removeEventListener("mousedown", onDown); document.removeEventListener("keydown", onKey); };
  }, [assignMenuOpen]);
  const [presenceOthers, setPresenceOthers] = useState<any[]>([]);
  const [assignBusy, setAssignBusy] = useState(false);
  const [threadBusy, setThreadBusy] = useState<"" | "reply" | "handover" | "handback" | "suggest">("");
  const [threadError, setThreadError] = useState("");
  const [downReasonFor, setDownReasonFor] = useState<number | null>(null);
  const [traceFor, setTraceFor] = useState<number | null>(null);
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
    // Selection is reconciled against the active channel/search filter
    // below; auto-picking the first overall session here resurrected a
    // filtered-out conversation in the right pane.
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

  function refreshTeam() {
    const forCompany = companyRef.current;
    api("/api/team-inbox/" + forCompany)
      .then((body: any) => { if (companyRef.current === forCompany) setTeamOverview(body); })
      .catch(() => {});
  }

  useEffect(() => {
    if (panel !== "conversation") return;
    refreshTeam();
    const timer = window.setInterval(refreshTeam, 20000);
    return () => window.clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, panel]);

  function assignedIdOf(session: any): number | null {
    const waUser = sessionWaUser(session);
    const row = teamOverview && teamOverview.assignments ? teamOverview.assignments[waUser] : null;
    const raw = row ? row.assignedUserId : (session && session.facts ? session.facts.assignedUserId : null);
    return raw == null || raw === "" ? null : Number(raw);
  }
  function assignedNameOf(session: any): string {
    const waUser = sessionWaUser(session);
    const row = teamOverview && teamOverview.assignments ? teamOverview.assignments[waUser] : null;
    if (row && row.assignedName) return String(row.assignedName);
    const id = assignedIdOf(session);
    if (id == null) return "";
    const staff = teamOverview && Array.isArray(teamOverview.staff)
      ? teamOverview.staff.find((item: any) => Number(item.id) === id) : null;
    return staff ? String(staff.name || "") : "";
  }
  function slaOf(session: any): any {
    const waUser = sessionWaUser(session);
    const row = teamOverview && teamOverview.assignments ? teamOverview.assignments[waUser] : null;
    return row ? row.sla : null;
  }
  function matchesAssignFilter(session: any): boolean {
    if (assignFilter === "all") return true;
    const id = assignedIdOf(session);
    if (assignFilter === "unassigned") return id == null;
    if (assignFilter === "mine") {
      const me = teamOverview && teamOverview.me ? teamOverview.me.id : null;
      return me != null && id === Number(me);
    }
    if (assignFilter.indexOf("user:") === 0) return id === Number(assignFilter.slice(5));
    return true;
  }

  function openProfile(waUser: string) {
    setProfileOpen(true);
    setProfileData(null);
    setProfileNote("");
    if (!waUser) { setProfileLoading(false); return; }
    setProfileLoading(true);
    api("/api/leads/" + company + "/" + encodeURIComponent(waUser) + "/profile")
      .then((body: any) => setProfileData(body))
      .catch((err: any) => setProfileNote(String(err.message || err)))
      .finally(() => setProfileLoading(false));
  }

  function retryConversation() {
    setInitialLoading(true);
    setThreadError("");
    loadDashboard(company)
      .then((body) => { if (body && companyRef.current === company) applyDashboard(body); })
      .catch((err) => { if (companyRef.current === company) setThreadError(err instanceof Error ? err.message : String(err)); })
      .finally(() => { if (companyRef.current === company) setInitialLoading(false); });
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
    setAgentsLoading(true);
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
      })
      .finally(() => { if (!stopped && companyRef.current === company) setAgentsLoading(false); });
    return () => {
      stopped = true;
    };
  }, [company]);

  useEffect(() => {
    let stopped = false;
    setInitialLoading(true);
    setActivity(null);
    setChannelFilter("All");
    setSessionSearch("");
    setSessionKey(storedChatbotSession(company));
    setReplyText("");
    setTeamOverview(null);
    setAssignFilter("all");
    setPresenceOthers([]);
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
      })
      .finally(() => { if (!stopped && companyRef.current === company) setInitialLoading(false); });
    return () => {
      stopped = true;
    };
  }, [company]);

  useEffect(() => {
    sessionStorage.setItem("chatbotPanel", panel);
  }, [panel]);

  useEffect(() => {
    if (sessionKey) sessionStorage.setItem("chatbotSession:" + company, sessionKey);
    else sessionStorage.removeItem("chatbotSession:" + company);
  }, [sessionKey, company]);

  useEffect(() => {
    let stopped = false;
    // Same lead list as CRM prospects: merged into sessions so a prospect
    // conversation can never be missing from Chatbot.
    const loadLeads = () => {
      api("/api/leads/" + company)
        .then((body: any) => { if (!stopped) setCrmLeads(body && Array.isArray(body.leads) ? body.leads : []); })
        .catch(() => {});
    };
    loadLeads();
    const leadsTimer = window.setInterval(loadLeads, 30000);
    const loadSocial = () => {
      api("/api/social/" + company)
        .then((body: any) => { if (!stopped) setSocialCounts(body); })
        .catch(() => { if (!stopped) setSocialCounts(null); });
    };
    loadSocial();
    // Poll like Messenger status: an IG sync finishing (or failing) while
    // Chatbot is open must surface its banner without a page reload.
    const socialTimer = window.setInterval(loadSocial, 30000);
    const loadMessengerStatus = () => {
      api("/api/social/" + company + "/facebook-leads")
        .then((body: any) => { if (!stopped) setMessengerStatus(body); })
        .catch(() => { if (!stopped) setMessengerStatus(null); });
    };
    loadMessengerStatus();
    const timer = window.setInterval(loadMessengerStatus, 30000);
    return () => { stopped = true; window.clearInterval(timer); window.clearInterval(leadsTimer); window.clearInterval(socialTimer); };
  }, [company]);

  useEffect(() => {
    const sessions = mergeLeadSessions(conversationSessions((activity && activity.activity) || []), crmLeads)
      .filter((row) => sessionMatches(row, channelFilter, sessionSearch));
    if (sessions.length === 0 || sessions.some((row) => row.key === sessionKey)) return;
    setSessionKey(sessions[0].key);
  }, [activity, sessionKey, crmLeads, channelFilter, sessionSearch]);

  useEffect(() => {
    if (!activity) return;
    const sessions = mergeLeadSessions(conversationSessions(activity.activity || []), crmLeads);
    const selected = sessions.find((row) => row.key === sessionKey) || null;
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
    const sessions = mergeLeadSessions(conversationSessions(activity.activity || []), crmLeads);
    const current = sessions.find((row) => row.key === sessionKey) || null;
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

  const sessions = mergeLeadSessions(conversationSessions((activity && activity.activity) || []), crmLeads);
  const visibleSessions = sessions
    .filter((row) => sessionMatches(row, channelFilter, sessionSearch) && matchesAssignFilter(row))
    .sort((a, b) => {
      const pa = sessionPending(a) ? 0 : 1;
      const pb = sessionPending(b) ? 0 : 1;
      if (pa !== pb) return pa - pb;
      return String(b.time || "").localeCompare(String(a.time || ""));
    });
  // Merged customer: one list row per person in All view, channel badges for
  // every linked channel; channel tabs in the header switch conversations.
  const groupedSessions = (() => {
    if (channelFilter !== "All") return visibleSessions;
    const seenCustomer = new Set<string>();
    const out: any[] = [];
    visibleSessions.forEach((row) => {
      const cid = row.facts && row.facts.customerId != null ? String(row.facts.customerId) : "";
      if (cid && seenCustomer.has(cid)) return;
      if (cid) seenCustomer.add(cid);
      const siblings = cid
        ? sessions.filter((s) => s.facts && String(s.facts.customerId) === cid)
        : [row];
      out.push({ ...row, channels: siblings.map((s) => sessionChannel(s)), siblingKeys: siblings.map((s) => s.key) });
    });
    return out;
  })();
  // Selection must belong to the current channel/search filter. Falling
  // back to all sessions left the previous channel's chat and captured
  // data in the right pane when the filtered list was empty.
  const selected = visibleSessions.find((row) => row.key === sessionKey) || visibleSessions[0] || null;
  const selectedSiblings = selected && selected.facts && selected.facts.customerId != null
    ? sessions.filter((s) => s.facts && String(s.facts.customerId) === String(selected.facts.customerId))
    : selected ? [selected] : [];
  // Stamp cards belong to the merged customer, not to one channel: every
  // linked tab (WhatsApp/Facebook/Instagram/Website) shows View stamp card
  // and opens the same shared card through one canonical identity.
  const stampSession = stampIdentitySession(selectedSiblings, selected);
  const stampWaUser = stampSession ? sessionWaUser(stampSession) : "";
  const channelCounts: Record<string, number> = { All: sessions.length, WhatsApp: 0, Facebook: 0, Instagram: 0, Website: 0 };
  const pendingCounts: Record<string, number> = { All: 0, WhatsApp: 0, Facebook: 0, Instagram: 0, Website: 0 };
  sessions.forEach((row) => {
    channelCounts[sessionChannel(row)] += 1;
    if (sessionPending(row)) {
      pendingCounts[sessionChannel(row)] += 1;
      pendingCounts.All += 1;
    }
  });
  const instagramConnected = socialCounts?.instagramConnected === true;
  const channelChips = [
    { id: "All", label: t.allMessages || "All messages", count: channelCounts.All, pending: pendingCounts.All },
    { id: "Facebook", label: "Messenger", count: channelCounts.Facebook, pending: pendingCounts.Facebook },
    { id: "Instagram", label: "Instagram", count: channelCounts.Instagram, pending: pendingCounts.Instagram },
    { id: "WhatsApp", label: "WhatsApp", count: channelCounts.WhatsApp, pending: pendingCounts.WhatsApp },
    { id: "Website", label: "Website", count: channelCounts.Website, pending: pendingCounts.Website }
  ];

  const activeChannelLabel = channelChips.find((chip) => chip.id === channelFilter)?.label || channelFilter;
  const emptyFilterLabel = sessionSearch
    ? (t.noSessionsMatch || "No sessions match this filter.")
    : channelFilter === "All"
      ? (t.noConversations || t.noSessionsMatch || "No conversations yet.")
      : fill(t.noChannelSessions || "No {channel} conversations yet.", { channel: activeChannelLabel });

  useEffect(() => {
    if (initialLoading && !activity) return;
    const nextKey = visibleSessions.some((row) => row.key === sessionKey)
      ? sessionKey
      : (visibleSessions[0]?.key || "");
    if (nextKey === sessionKey) return;
    setSessionKey(nextKey);
    setReplyText("");
    setThreadError("");
    setCustomerInfo(null);
    setMergeSearch("");
    setMergeResults([]);
    setMergeNote("");
    setDeleteTarget(null);
    setProfileOpen(false);
    setProfileData(null);
    setProfileNote("");
    setStampOpen(false);
    setStampCards([]);
    setStampEvents([]);
    setStampPromos([]);
    setStampNote("");
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [channelFilter, sessionSearch, assignFilter, teamOverview, activity, crmLeads, sessionKey, initialLoading]);
  const selectedLeadId = selected && selected.facts
    ? (selected.facts.leadId || selected.facts.id || null) : null;
  useEffect(() => {
    if (!selectedLeadId || !company) { setCustomerInfo(null); return; }
    let cancelled = false;
    api("/api/customers/" + company + "/for-lead?leadId=" + encodeURIComponent(String(selectedLeadId)))
      .then((body: any) => { if (!cancelled) setCustomerInfo(body); })
      .catch(() => { if (!cancelled) setCustomerInfo(null); });
    return () => { cancelled = true; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, selectedLeadId]);
  async function customerAction(path: string, body: any) {
    setMergeBusy(true); setMergeNote("");
    try {
      const result = await api("/api/customers/" + company + path, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body)
      });
      if (result && result.customerId) setCustomerInfo(result);
      setMergeResults([]); setMergeSearch("");
      const fresh = await loadDashboard(company).catch(() => null);
      if (fresh) applyDashboard(fresh);
    } catch (err: any) {
      setMergeNote(String((err && err.message) || err));
    } finally { setMergeBusy(false); }
  }
  async function openMergePreview(row: any) {
    if (!selectedLeadId || mergeBusy) return;
    const otherIds = Array.isArray(row.leadIds) && row.leadIds.length > 0 ? row.leadIds : [row.leadId];
    setMergeTarget({ ...row, leadIds: otherIds });
    setMergePreview(null); setMergeNote("");
    setMergePrimaryLeadId(Number(selectedLeadId));
    setMergePreviewBusy(true);
    try {
      const body = await api("/api/customers/" + company + "/merge-preview?leadId="
        + encodeURIComponent(String(selectedLeadId))
        + "&otherLeadIds=" + encodeURIComponent(otherIds.join(",")));
      setMergePreview(body);
    } catch (err: any) {
      setMergeNote(String((err && err.message) || err));
      setMergeTarget(null);
    } finally { setMergePreviewBusy(false); }
  }
  async function confirmMerge() {
    if (!mergeTarget || !selectedLeadId || mergeBusy) return;
    const otherIds = (mergeTarget.leadIds || [mergeTarget.leadId]).map(Number);
    const primaryId = Number(mergePrimaryLeadId || selectedLeadId);
    const body = primaryId === Number(selectedLeadId)
      ? { leadId: selectedLeadId, otherLeadId: otherIds[0], otherLeadIds: otherIds }
      : { leadId: primaryId, otherLeadId: selectedLeadId, otherLeadIds: [selectedLeadId, ...otherIds.filter((id: number) => id !== primaryId)] };
    await customerAction("/merge", body);
    setMergeTarget(null); setMergePreview(null);
  }
  const mergeLabels: Record<string, Record<string, string>> = {
    en: { same: "Possible same person?", merge: "Merge", mergeAll: "Merge all", notSame: "Not same", linked: "Linked channels", unmerge: "Unmerge", mergeWith: "Merge with\u2026", search: "Search name or phone", oneCard: "One stamp card, shared memory", select: "Select", title: "Merge these accounts?", keepPrimary: "Keep as main account", accounts: "accounts", messages: "messages", bookings: "bookings", payments: "payments", stamps: "stamps", confirm: "Confirm merge", cancel: "Cancel", loading: "Loading preview\u2026", preserved: "Conversations, bookings, payments, stamps and memory are kept and shared. You can unmerge later.", already: "These accounts are already linked as one person." },
    ms: { same: "Mungkin orang yang sama?", merge: "Gabung", mergeAll: "Gabung semua", notSame: "Bukan orang sama", linked: "Saluran terhubung", unmerge: "Pisahkan", mergeWith: "Gabung dengan\u2026", search: "Cari nama atau telefon", oneCard: "Satu kad setem, memori dikongsi", select: "Pilih", title: "Gabung akaun ini?", keepPrimary: "Kekal sebagai akaun utama", accounts: "akaun", messages: "mesej", bookings: "tempahan", payments: "bayaran", stamps: "setem", confirm: "Sahkan gabungan", cancel: "Batal", loading: "Memuat pratonton\u2026", preserved: "Perbualan, tempahan, bayaran, setem dan memori dikekalkan dan dikongsi. Boleh pisahkan kemudian.", already: "Akaun ini sudah terhubung sebagai seorang." },
    zh: { same: "可能是同一个人？", merge: "合并", mergeAll: "全部合并", notSame: "不是同一人", linked: "已关联渠道", unmerge: "拆分", mergeWith: "合并到\u2026", search: "搜索姓名或电话", oneCard: "一张印章卡，共享记忆", select: "选择", title: "合并这些账号？", keepPrimary: "保留为主要账号", accounts: "个账号", messages: "条消息", bookings: "个预约", payments: "笔付款", stamps: "个印章", confirm: "确认合并", cancel: "取消", loading: "加载预览\u2026", preserved: "对话、预约、付款、印章和记忆都会保留并共享，之后可以拆分。", already: "这些账号已经关联为同一个人。" }
  };
  const ml = mergeLabels[String(lang || "en")] || mergeLabels.en;
  const deleteLabels: Record<string, Record<string, string>> = {
    en: { button: "Delete contact", title: "Delete this contact permanently?", body: "This permanently deletes {name} ({channel}) — conversation, captured data, bookings, payments and stamp/memory for this contact. This cannot be undone.", siblings: "Other linked channels for this person stay; the shared stamp card and memory move to them.", cancel: "Cancel", confirm: "Delete permanently", working: "Deleting\u2026" },
    ms: { button: "Padam kenalan", title: "Padam kenalan ini selama-lamanya?", body: "Ini memadam {name} ({channel}) selama-lamanya — perbualan, data ditangkap, tempahan, pembayaran dan setem/memori kenalan ini. Tidak boleh dibatalkan.", siblings: "Saluran lain yang terhubung kekal; kad setem dan memori dikongsi berpindah kepadanya.", cancel: "Batal", confirm: "Padam selama-lamanya", working: "Memadam\u2026" },
    zh: { button: "删除联系人", title: "永久删除这个联系人？", body: "将永久删除 {name}（{channel}）的对话、已捕获数据、预约、付款和印章/记忆，无法撤销。", siblings: "此人其他已关联渠道会保留；共享印章卡和记忆会移到那边。", cancel: "取消", confirm: "永久删除", working: "删除中\u2026" }
  };
  const dl = deleteLabels[String(lang || "en")] || deleteLabels.en;
  async function deleteContact() {
    if (!deleteTarget || deleteBusy) return;
    setDeleteBusy(true); setDeleteNote("");
    try {
      await api("/api/customers/" + company + "/lead/" + encodeURIComponent(String(deleteTarget.leadId)), { method: "DELETE" });
      const goneId = String(deleteTarget.leadId);
      const goneKey = String(deleteTarget.key || "");
      setDeleteTarget(null);
      setCustomerInfo(null); setMergeResults([]); setMergeSearch("");
      setOlderMessages([]); setFloorId(null);
      setCrmLeads((rows) => rows.filter((row: any) => String(row && (row.leadId || row.id) || "") !== goneId));
      const fresh = await loadDashboard(company).catch(() => null);
      if (fresh) {
        // Replace, not merge: merging would resurrect the deleted session.
        setActivity(fresh);
        setSessionKey(firstSessionKey(fresh.activity) || "");
      } else {
        setSessionKey("");
      }
      api("/api/leads/" + company)
        .then((body: any) => setCrmLeads(body && Array.isArray(body.leads) ? body.leads : []))
        .catch(() => {});
      if (goneKey) sessionStorage.removeItem("chatbotSession:" + company);
    } catch (err: any) {
      setDeleteNote(String((err && err.message) || err));
    } finally { setDeleteBusy(false); }
  }
  const threadMessages = visibleThread(selected ? selected.messages : [], floorId, olderMessages);
  const waitingForBot = threadWaitingForBot(threadMessages, selected ? selected.handover === true : false);
  activeWaRef.current = selected ? sessionWaUser(selected) : "";
  const team = teamLabels(lang);
  const selectedWaUser = selected ? sessionWaUser(selected) : "";

  async function assignSelected(assignedUserId: number | null) {
    if (!selectedWaUser || assignBusy) return;
    setAssignBusy(true);
    setThreadError("");
    try {
      await api("/api/team-inbox/" + company + "/assign", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selectedWaUser, assignedUserId })
      });
      refreshTeam();
      const fresh = await loadDashboard(company).catch(() => null);
      if (fresh) applyDashboard(fresh);
    } catch (err) {
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally { setAssignBusy(false); }
  }

  // Collision presence: viewing heartbeat while a chat is open; typing
  // heartbeat while the reply box has text. Server expires both, so a
  // closed tab never leaves a stale warning.
  useEffect(() => {
    if (panel !== "conversation" || !selectedWaUser) { setPresenceOthers([]); return; }
    let stopped = false;
    const beat = () => {
      api("/api/team-inbox/" + company + "/presence", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selectedWaUser, state: "viewing" })
      }).then((body: any) => {
        if (!stopped && activeWaRef.current === selectedWaUser) {
          setPresenceOthers(Array.isArray(body.presence) ? body.presence : []);
        }
      }).catch(() => {});
    };
    beat();
    const timer = window.setInterval(beat, 10000);
    return () => {
      stopped = true;
      window.clearInterval(timer);
      api("/api/team-inbox/" + company + "/presence/leave", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selectedWaUser })
      }).catch(() => {});
    };
  }, [company, panel, selectedWaUser]);

  useEffect(() => {
    if (panel !== "conversation" || !selectedWaUser || replyText.trim() === "") return;
    const timer = window.setTimeout(() => {
      api("/api/team-inbox/" + company + "/presence", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selectedWaUser, state: "typing" })
      }).then((body: any) => {
        if (activeWaRef.current === selectedWaUser) {
          setPresenceOthers(Array.isArray(body.presence) ? body.presence : []);
        }
      }).catch(() => {});
    }, 600);
    return () => window.clearTimeout(timer);
  }, [company, panel, selectedWaUser, replyText]);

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

  async function retryDelivery(messageId: number) {
    const forCompany = company;
    setThreadError("");
    setThreadBusy("reply");
    try {
      await api("/api/inbox/" + forCompany + "/retry-delivery", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ chatLogId: messageId })
      });
      if (companyRef.current !== forCompany) return;
      await reloadConversation(sessionKey, forCompany);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      await reloadConversation(sessionKey, forCompany);
      setThreadError(err instanceof Error ? err.message : String(err));
    } finally {
      if (companyRef.current === forCompany) setThreadBusy("");
    }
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
      refreshTeam();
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
  const tabClass = (on: boolean) => "rounded-full px-4 py-1.5 text-sm font-semibold " + (on ? "bg-gold-grad text-[#1a1206] shadow-gold hover:brightness-105" : "border border-[rgba(216,180,106,.22)] text-slate-300 hover:border-[#d8b46a] hover:text-[#f1dba4]");
  const pageName = t.child || "Chatbot";

  const conversationLayout = panel === "conversation";

  return (
    <section className={conversationLayout ? "flex h-[calc(100vh-2rem)] min-h-0 flex-col gap-6 overflow-hidden md:h-[calc(100vh-3rem)]" : "space-y-6"}>
      <div className="shrink-0">
        <h1 className="text-4xl leading-none text-[#f4eee2]">{pageName}</h1>
        <div className="mt-3 h-px w-24 bg-gold-grad" aria-hidden="true" />
        <p className="mt-2 max-w-3xl text-sm text-slate-400">{name ? fill(t.chatHi, { name }) : t.chatHiPlain}</p>
        <p className="mt-2 max-w-3xl text-sm text-slate-400">{t.chatIsolated}</p>
      </div>
      <div className="flex shrink-0 flex-wrap gap-2 border-b border-[rgba(216,180,106,.18)] pb-3" role="tablist">
        <button type="button" role="tab" aria-selected={panel === "conversation"} className={tabClass(panel === "conversation")} onClick={() => setPanel("conversation")}>{conversationTabLabel(t)}</button>
        <button type="button" role="tab" aria-selected={panel === "chatbot"} className={tabClass(panel === "chatbot")} onClick={() => setPanel("chatbot")}>{pageName}</button>
        <LearningReviewButton company={company} t={t} />
      </div>
      {panel === "chatbot" && (
      <div role="tabpanel" className="space-y-6">
        {error && <p className="text-sm text-red-300">{error}</p>}
        <article className="flex flex-col justify-between gap-4 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-5 shadow-card sm:flex-row sm:items-center">
          <div className="min-w-0 flex-1">
            <div className="text-xs text-slate-500">{t.chatThisMonth} · {t.chatTokensUsed}</div>
            {agentsLoading ? (
              <SkeletonBlock className="mt-2 h-9 w-40" />
            ) : (
            <div className="mt-2">
              <span className="text-3xl font-semibold text-white">{tokens.toLocaleString("en-US")}</span>
              <span className="text-lg text-slate-400"> / {quota.toLocaleString("en-US")}</span>
            </div>
            )}
            <div className="mt-3 h-1.5 max-w-md overflow-hidden rounded-full bg-slate-800">
              <div className="h-full bg-gold-grad" style={{ width: Math.min(100, Math.max(0, pct)) + "%" }} />
            </div>
            {agentsLoading
              ? <SkeletonBlock className="mt-2 h-3 w-48 max-w-full" />
              : <p className="mt-2 text-xs text-slate-500">{fill(t.chatQuotaLine, { pct, colony: planColony(colony, company) })}</p>}
          </div>
          <div className="shrink-0 sm:text-right">
            <div className="text-xs text-slate-500">{t.chatCacheRate}</div>
            {agentsLoading ? (
              <SkeletonBlock className="mt-1 h-9 w-20 sm:ml-auto" />
            ) : (
              <>
                <div className="mt-1 text-3xl font-semibold text-[#f1dba4]">{rate}%</div>
                <p className="mt-1 text-xs text-slate-500">{fill(t.chatServed, { n: cacheHits.toLocaleString("en-US") })}</p>
              </>
            )}
          </div>
        </article>
        <section className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-5 shadow-card">
          <h2 className="text-sm font-medium text-white">{t.chatCharacter || "Character"}</h2>
          <p className="mt-1 text-sm text-slate-400">{t.chatCharacterLead || "Pick any combination. Customers hear this voice."}</p>
          {agentsLoading && characters.length === 0 ? (
            <SkeletonCards count={6} gridClassName="mt-3 grid grid-cols-2 gap-2 md:grid-cols-3" />
          ) : (
          <div className="mt-3 grid grid-cols-2 gap-2 md:grid-cols-3" role="group" aria-label={t.chatCharacter || "Character"}>
            {PERSONALITIES.map((item) => {
              const selected = characters.indexOf(item.id) >= 0;
              const key = "bot" + item.id.charAt(0).toUpperCase() + item.id.slice(1);
              return (
                <button
                  key={item.id}
                  type="button"
                  aria-pressed={selected}
                  className={`rounded-2xl border px-3 py-3 text-left ${selected ? "border-[#d8b46a] bg-[rgba(216,180,106,.1)] shadow-gold" : "border-slate-800 bg-[#0c1222] hover:border-[rgba(216,180,106,.45)]"}`}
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
          )}
          <div className="mt-4 rounded-2xl border border-slate-800 bg-[#0c1222] p-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3 className="text-sm font-medium text-white">{t.chatTonePreview || "Tone preview / test"}</h3>
              <span className="text-xs text-slate-500">{t.chatTonePreviewNote || "Sample only — not sent to customers. Uses the modes selected above, even before saving."}</span>
            </div>
            <div className="mt-3 flex flex-col gap-2 sm:flex-row">
              <input
                className="min-w-0 flex-1 rounded-full border border-slate-700 bg-[#0d1424] px-4 py-2.5 text-sm text-slate-100"
                value={toneSample}
                onChange={(e) => setToneSample(e.target.value)}
                placeholder={t.chatToneSamplePlaceholder || "Type a sample customer message"}
                aria-label={t.chatToneSamplePlaceholder || "Type a sample customer message"}
              />
              <button type="button" disabled={characters.length === 0}
                className="rounded-full border border-[rgba(216,180,106,.45)] px-5 py-2.5 text-sm font-semibold text-amber-100 disabled:opacity-50"
                onClick={() => setTonePreviewText(tonePreview(characters, toneSample))}>
                {t.chatTonePreviewButton || "Preview reply"}
              </button>
            </div>
            {tonePreviewText && (
              <div className="mt-3 max-w-2xl rounded-2xl rounded-bl-md border border-[rgba(216,180,106,.3)] bg-[rgba(216,180,106,.08)] px-4 py-3 text-sm leading-relaxed text-slate-100">
                {tonePreviewText}
              </div>
            )}
          </div>
          <div className="mt-3 flex items-center gap-3">
            <button
              type="button"
              className="rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60 disabled:shadow-none"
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
      <TeamInboxPanel company={company} lang={lang} overview={teamOverview}
        refresh={refreshTeam} selectedWaUser={selectedWaUser} />
      {initialLoading && sessions.length === 0 && (
        <div className="grid min-h-0 flex-1 grid-cols-1 grid-rows-[minmax(0,14rem)_minmax(0,1fr)] gap-3 lg:grid-cols-[18rem_minmax(0,1fr)] lg:grid-rows-1">
          <div className="min-h-0 overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-3 shadow-card">
            <div className="px-1 pb-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-[#d8b46a]">{t.recentSessions}</div>
            <SkeletonRows count={5} className="mt-2" />
          </div>
          <div className="min-h-0 overflow-hidden rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-4 shadow-card">
            <SkeletonRows count={5} />
          </div>
        </div>
      )}
      {!initialLoading && !activity && threadError && sessions.length === 0 && (
        <div className="flex flex-1 flex-col items-center justify-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-8 text-center">
          <p className="max-w-sm text-sm text-red-300">{threadError}</p>
          <button type="button" onClick={retryConversation}
            className="rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105">
            {lang === "zh" ? "重试" : lang === "ms" ? "Cuba lagi" : "Retry"}
          </button>
        </div>
      )}
      {sessions.length === 0 && activity && !initialLoading && <div className="flex flex-1 flex-col items-center justify-center gap-2 rounded-[20px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-8 text-center"><span className="font-display text-2xl text-[#f1dba4]">{conversationTabLabel(t)}</span><p className="max-w-sm text-sm text-slate-400">{t.noConversations}</p><p className="max-w-sm text-sm text-slate-500">{lang === "zh" ? "给您自己的业务号码/主页发一条测试私信，然后回到这里查看。没有出现时，先在 Dashboard 检查渠道是否已连接、上次同步时间。" : lang === "ms" ? "Hantar DM ujian ke nombor/page perniagaan anda sendiri, kemudian semak di sini. Jika tidak muncul, semak di Dashboard sama ada saluran disambung dan masa segerak terakhir." : "Send a test DM to your own business number/page, then check back here. If it does not appear, check Dashboard: is the channel connected, and when did it last sync?"}</p></div>}
      {(sessions.length > 0 || socialCounts) && (
        <div className="grid min-h-0 flex-1 grid-cols-1 grid-rows-[minmax(0,14rem)_minmax(0,1fr)] gap-3 lg:grid-cols-[18rem_minmax(0,1fr)] lg:grid-rows-1">
          <div className="min-h-0 overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-3 shadow-card">
            <div className="flex items-center justify-between px-1 pb-1"><span className="text-[11px] font-semibold uppercase tracking-[0.14em] text-[#d8b46a]">{t.recentSessions}</span>{initialLoading && sessions.length === 0
                ? <SkeletonBlock className="h-5 w-10" />
                : <span className="rounded-full border border-[rgba(216,180,106,.3)] px-2 py-0.5 text-[10px] font-semibold text-[#f1dba4]">{visibleSessions.length}/{sessions.length}</span>}</div>
            {messengerStatus?.facebookConnected && (<div className="px-1 pb-1 text-[10px] text-slate-400">Messenger sync fallback every 1 min{messengerStatus.messengerLastSyncAt ? " · last " + new Date(messengerStatus.messengerLastSyncAt).toLocaleTimeString([], {hour: "2-digit", minute: "2-digit"}) : ""}{messengerStatus.messengerLastSyncError ? " · error: " + messengerStatus.messengerLastSyncError : ""}</div>)}
            <div className="relative mt-2">
              <input
                type="search"
                value={sessionSearch}
                onChange={(e) => setSessionSearch(e.target.value)}
                placeholder={t.searchUsername || "Search username"}
                aria-label={t.searchUsername || "Search username"}
                className="w-full rounded-full border border-[rgba(216,180,106,.3)] bg-[rgba(6,11,22,.55)] px-3.5 py-2 pr-9 text-sm text-slate-100 placeholder:text-slate-500 focus:border-[#d8b46a] focus:outline-none"
              />
              {sessionSearch && (
                <button type="button" aria-label={t.clearFilter || "Clear"} onClick={() => setSessionSearch("")}
                  className="absolute right-2 top-1/2 flex h-6 w-6 -translate-y-1/2 items-center justify-center rounded-full text-slate-400 hover:bg-[rgba(216,180,106,.15)] hover:text-[#f1dba4]">×</button>
              )}
            </div>
            <div ref={channelMenuRef} className="relative mt-2">
              <button type="button" aria-label={t.allMessages || "Platform"} aria-haspopup="listbox" aria-expanded={channelMenuOpen}
                onClick={() => setChannelMenuOpen(!channelMenuOpen)}
                className={`flex h-9 w-full items-center justify-between gap-2 rounded-full border px-3 text-xs font-semibold focus:outline-none focus-visible:ring-2 focus-visible:ring-white/80 focus-visible:ring-offset-1 focus-visible:ring-offset-[#0b1220] ${channelBrand(channelFilter).unselected}`}>
                <span className="flex min-w-0 items-center gap-2">
                  <span className={`h-2 w-2 shrink-0 rounded-full ${channelBrand(channelFilter).dot}`} aria-hidden="true" />
                  <span className="truncate">{activeChannelLabel}{initialLoading ? "" : " " + (channelChips.find((chip) => chip.id === channelFilter)?.count ?? 0)}</span>
                  {(pendingCounts[channelFilter] || 0) > 0 && (
                    <span className="rounded-full bg-red-600 px-1.5 py-px text-[10px] font-bold text-white">
                      {pendingCounts[channelFilter] > 9 ? "9+" : pendingCounts[channelFilter]}
                    </span>
                  )}
                </span>
                <span aria-hidden="true">▾</span>
              </button>
              {channelMenuOpen && (
                <div role="listbox" className="absolute left-0 z-30 mt-1 w-full overflow-hidden rounded-xl border border-[rgba(216,180,106,.35)] bg-[#0b1220] p-1 shadow-xl">
                  {channelChips.map((chip) => (
                    <button key={chip.id} type="button" role="option" aria-selected={channelFilter === chip.id}
                      onClick={() => { setChannelFilter(chip.id as typeof channelFilter); setChannelMenuOpen(false); }}
                      className={"flex w-full items-center justify-between gap-2 rounded-lg px-2.5 py-2 text-left text-xs hover:bg-[rgba(216,180,106,.12)] "
                        + (channelFilter === chip.id ? "bg-[rgba(216,180,106,.16)] font-bold text-[#f1dba4]" : "text-slate-200")}>
                      <span className="flex min-w-0 items-center gap-2">
                        <span className={`h-2 w-2 shrink-0 rounded-full ${channelBrand(chip.id).dot}`} aria-hidden="true" />
                        <span className="truncate">{chip.label}</span>
                        {chip.pending > 0 && (
                          <span className="rounded-full bg-red-600 px-1.5 py-px text-[10px] font-bold text-white">
                            {chip.pending > 9 ? "9+" : chip.pending}
                          </span>
                        )}
                      </span>
                      <span className="flex shrink-0 items-center gap-2 text-slate-400">
                        {initialLoading ? "" : chip.count}
                        {channelFilter === chip.id && <span aria-hidden="true" className="text-[#f1dba4]">✓</span>}
                      </span>
                    </button>
                  ))}
                </div>
              )}
              {(channelFilter !== "All" || sessionSearch) && (
                <button type="button" onClick={() => { setChannelFilter("All"); setSessionSearch(""); }}
                  className="mt-1 rounded-full border border-transparent px-2.5 py-1 text-[11px] font-semibold text-slate-400 underline hover:text-[#f1dba4]">
                  {t.clearFilter || "Clear"}
                </button>
              )}
            </div>
            <div className="mt-2 flex flex-wrap items-center gap-1.5" aria-label={team.teamInbox}>
              {[
                { id: "all", label: team.all },
                { id: "mine", label: team.mine + (teamOverview?.counts ? " " + Number(teamOverview.counts.mine || 0) : "") },
                { id: "unassigned", label: team.unassigned + (teamOverview?.counts ? " " + Number(teamOverview.counts.unassigned || 0) : "") }
              ].map((chip) => (
                <button key={chip.id} type="button" aria-pressed={assignFilter === chip.id}
                  onClick={() => setAssignFilter(chip.id)}
                  className={"rounded-full border px-2.5 py-1 text-[11px] font-semibold "
                    + (assignFilter === chip.id
                      ? "border-[#d8b46a] bg-gold-grad text-[#1a1206]"
                      : "border-[rgba(216,180,106,.35)] text-slate-300 hover:border-[#d8b46a] hover:text-[#f1dba4]")}>
                  {chip.label}
                </button>
              ))}
              <div ref={assignMenuRef} className="relative h-7 w-full shrink-0 sm:w-56">
                <button type="button" aria-label={team.assignedTo} aria-expanded={assignMenuOpen}
                  onClick={() => setAssignMenuOpen(!assignMenuOpen)}
                  className="flex h-7 w-full items-center justify-between gap-2 rounded-full border border-[rgba(216,180,106,.35)] bg-[#0f1a31] px-2.5 text-[11px] font-semibold text-slate-200">
                  <span className="min-w-0 truncate">
                    {assignFilter.indexOf("user:") === 0
                      ? ((teamOverview && Array.isArray(teamOverview.staff) ? teamOverview.staff : [])
                          .find((staff: any) => "user:" + staff.id === assignFilter)?.name || team.assignedTo)
                      : team.assignedTo + "…"}
                  </span>
                  <span aria-hidden="true">▾</span>
                </button>
                {assignMenuOpen && (
                  <div className="absolute left-0 z-30 mt-1 max-h-56 w-full overflow-y-auto rounded-xl border border-[rgba(216,180,106,.35)] bg-[#0b1220] p-1 shadow-xl">
                    <button type="button" className="block w-full rounded-lg px-2.5 py-1.5 text-left text-xs text-slate-200 hover:bg-[rgba(216,180,106,.12)]"
                      onClick={() => { setAssignFilter("all"); setAssignMenuOpen(false); }}>{team.all}</button>
                    {(teamOverview && Array.isArray(teamOverview.staff) ? teamOverview.staff : []).map((staff: any) => (
                      <button key={String(staff.id)} type="button"
                        className={"block w-full truncate rounded-lg px-2.5 py-1.5 text-left text-xs hover:bg-[rgba(216,180,106,.12)] "
                          + (assignFilter === "user:" + staff.id ? "bg-[rgba(216,180,106,.16)] font-bold text-[#f1dba4]" : "text-slate-200")}
                        onClick={() => { setAssignFilter("user:" + staff.id); setAssignMenuOpen(false); }}>{staff.name}</button>
                    ))}
                  </div>
                )}
              </div>
            </div>
            {channelFilter === "Instagram" && socialCounts && !instagramConnected && (
              <div className="mt-3 rounded-2xl border border-pink-400/40 bg-pink-500/10 p-3 text-xs leading-5 text-pink-100">
                {socialCounts?.instagramConnectionNote || t.connectInstagramPrompt || "Instagram is not connected. Connect Facebook as the Page admin (Darryl for Nuvo Clinic) from Dashboard / Social Publisher — Instagram connects together automatically and DMs/comments auto-sync."}
                {channelCounts.Instagram > 0 && <span className="block text-pink-100/70">{channelCounts.Instagram} historical Instagram session(s) kept{socialCounts?.instagramLastSyncedAt ? " · last synced " + new Date(socialCounts.instagramLastSyncedAt).toLocaleString() : ""}.</span>}
              </div>
            )}
            {channelFilter === "Instagram" && instagramConnected && (socialCounts?.instagramSyncError
              || socialCounts?.instagramSyncJob?.status === "running"
              || (channelCounts.Instagram === 0 && socialCounts?.instagramLastSyncNote)) && (
              <InstagramSyncStatus
                socialCounts={socialCounts}
                sessionCount={channelCounts.Instagram}
                t={t}
              />
            )}
            {initialLoading && groupedSessions.length === 0 && (
              <SkeletonRows count={5} className="mt-3" />
            )}
            {!initialLoading && groupedSessions.length === 0 && (
              <div className="mt-3 rounded-2xl border border-dashed border-[rgba(216,180,106,.3)] p-4 text-center text-sm text-slate-400">
                {emptyFilterLabel}
              </div>
            )}
            {<div className="mt-2 space-y-2">
              {groupedSessions.map((row) => {
                const awaitingStaff = sessionAwaitingStaff(row);
                return (
                <button
                  key={row.key}
                  type="button"
                  className={`w-full rounded-2xl border px-3 py-2.5 text-left ${selected && (selected.key === row.key || (row.siblingKeys || []).indexOf(selected.key) >= 0) ? `border-[#d8b46a] bg-[rgba(216,180,106,.09)] shadow-[inset_2px_0_0_#d8b46a] ${hoverActive}` : `border-transparent bg-[rgba(6,11,22,.35)] hover:border-[rgba(216,180,106,.3)] ${hoverSlate}`}`}
                  onClick={() => {
                    if (!selected || row.key !== selected.key) {
                      setReplyText("");
                      setThreadError("");
                    }
                    setSessionKey(row.key);
                  }}
                >
                  <div className="flex items-start gap-2.5">
                    <span className="relative">
                      <Avatar label={initialsOf(row.name || row.contact || row.key)} tone="customer" />
                      {awaitingStaff && <span className="absolute -right-0.5 -top-0.5 h-2.5 w-2.5 rounded-full border-2 border-[#0b1426] bg-amber-400" aria-hidden="true" />}
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="flex items-baseline justify-between gap-2">
                        <span className={"min-w-0 truncate " + (awaitingStaff ? "font-bold text-white" : "font-semibold text-slate-100")}>
                          {shown(row.name) || shown(row.contact) || shown(row.key)}
                        </span>
                        <span className={"shrink-0 text-[11px] " + (awaitingStaff ? "font-bold text-amber-200" : "text-slate-500")}>{listTime(row.time)}</span>
                      </span>
                      {lastPreview(row) !== "" && (
                        <span className={"mt-0.5 block truncate text-xs " + (awaitingStaff ? "font-semibold text-amber-100" : "text-slate-400")}>{lastPreview(row)}</span>
                      )}
                      <span className="mt-1.5 flex flex-wrap items-center gap-1.5">
                        {(row.channels && row.channels.length > 1
                          ? Array.from(new Set(row.channels as string[]))
                          : [sessionChannel(row)]).map((ch: string) => (
                          <ChannelBadge key={ch} channel={ch} />
                        ))}
                        {usernameHandle(row.facts) && usernameHandle(row.facts) !== shown(row.name) && (
                          <span className="truncate text-[10px] text-slate-400">{usernameHandle(row.facts)}</span>
                        )}
                        <span className={"inline-flex rounded-full px-2 py-0.5 text-[10px] font-semibold " + (row.handover ? "bg-amber-500/15 text-amber-300" : "bg-slate-800 text-slate-300")}>{sessionStatus(row, t)}</span>
                        <span className="inline-flex rounded-full bg-slate-800 px-2 py-0.5 text-[10px] font-semibold text-slate-300">
                          {assignedNameOf(row) ? team.assignedTo + ": " + assignedNameOf(row) : team.unassigned}
                        </span>
                        {slaOf(row) && slaOf(row).state !== "none" && (
                          <span className={"inline-flex rounded-full px-2 py-0.5 text-[10px] font-bold "
                            + (slaOf(row).state === "breached" ? "bg-rose-500/20 text-rose-200"
                              : slaOf(row).state === "warning" ? "bg-amber-500/20 text-amber-200"
                              : "bg-emerald-500/15 text-emerald-200")}>
                            {slaChipText(slaOf(row), lang)}
                          </span>
                        )}
                      </span>
                    </span>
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
            </div>}
          </div>
          {!selected && initialLoading && (
            <div className="min-h-0 overflow-hidden rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-4 shadow-card">
              <SkeletonRows count={5} />
            </div>
          )}
          {!selected && !initialLoading && (
            <div className="flex min-h-0 flex-col items-center justify-center gap-2 rounded-[20px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-8 text-center">
              <p className="max-w-sm text-sm text-slate-400">{emptyFilterLabel}</p>
              <button type="button" onClick={() => { setChannelFilter("All"); setSessionSearch(""); }}
                className="rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105">
                {t.clearFilter || "Clear"}
              </button>
            </div>
          )}
          {selected && (
          <div className="flex min-h-0 flex-col overflow-hidden rounded-[20px] border border-[rgba(216,180,106,.18)] bg-[linear-gradient(180deg,#0d1830_0%,#060b16_100%)] shadow-card">
            <div className="flex shrink-0 flex-wrap items-center gap-3 border-b border-[rgba(216,180,106,.16)] bg-[rgba(6,11,22,.45)] px-4 py-3">
              <button type="button" title="View profile" className="shrink-0 rounded-full hover:opacity-85"
                onClick={() => openProfile(sessionWaUser(selected))}>
                <Avatar label={initialsOf(selected.name || selected.contact || selected.key)} tone="customer" />
              </button>
              <div className="min-w-0 flex-1">
                <button type="button" title="View profile" className="block max-w-full truncate text-left font-semibold text-[#f4eee2] hover:underline"
                  onClick={() => openProfile(sessionWaUser(selected))}>{shown(selected.name) || realContact(selected.facts) || maskChannelId(selected.key)}</button>
                <div className="mt-1 flex flex-wrap items-center gap-1.5">
                  <ChannelBadge channel={sessionChannel(selected)} />
                  <span className={"inline-flex rounded-full px-2 py-0.5 text-[10px] font-semibold " + (selected.handover ? "bg-amber-500/15 text-amber-300" : "bg-emerald-500/12 text-emerald-300")}>{sessionStatus(selected, t)}</span>
                  {(realContact(selected.facts) || channelIdText(selected.facts)) !== "" && (
                    <span className="truncate text-[11px] text-slate-500">{realContact(selected.facts) || channelIdText(selected.facts)}</span>
                  )}
                  {slaOf(selected) && slaOf(selected).state !== "none" && (
                    <span className={"inline-flex rounded-full px-2 py-0.5 text-[10px] font-bold "
                      + (slaOf(selected).state === "breached" ? "bg-rose-500/20 text-rose-200"
                        : slaOf(selected).state === "warning" ? "bg-amber-500/20 text-amber-200"
                        : "bg-emerald-500/15 text-emerald-200")}>
                      {slaChipText(slaOf(selected), lang)}
                    </span>
                  )}
                </div>
              </div>
            <div className="flex shrink-0 flex-wrap items-center gap-1.5">
              <select aria-label={team.assignedTo} disabled={assignBusy}
                value={assignedIdOf(selected) == null ? "" : String(assignedIdOf(selected))}
                onChange={(e) => { void assignSelected(e.target.value === "" ? null : Number(e.target.value)); }}
                className="rounded-full border border-[rgba(216,180,106,.45)] bg-[#0f1a31] px-3 py-1.5 text-xs font-semibold text-[#f1dba4] disabled:opacity-60">
                <option value="">{team.unassigned}</option>
                {(teamOverview && Array.isArray(teamOverview.staff) ? teamOverview.staff : []).map((staff: any) => (
                  <option key={String(staff.id)} value={String(staff.id)}>{team.assignedTo}: {staff.name}</option>
                ))}
              </select>
              {teamOverview?.me?.id != null && assignedIdOf(selected) !== Number(teamOverview.me.id) && (
                <button type="button" disabled={assignBusy}
                  className="shrink-0 rounded-full border border-[rgba(216,180,106,.45)] px-3.5 py-1.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)] disabled:opacity-60"
                  onClick={() => { void assignSelected(Number(teamOverview.me.id)); }}>
                  {team.assignMe}
                </button>
              )}
            </div>
            {stampWaUser && (
                <button
                  type="button"
                  className="shrink-0 rounded-full border border-[rgba(216,180,106,.45)] px-3.5 py-1.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)] disabled:opacity-60"
                  onClick={() => {
                    const waUser = stampWaUser;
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
                        setStampPromos(Array.isArray(promoBody.promotions) ? promoBody.promotions : []);
                      })
                      .catch((err) => setStampNote(String(err.message || err)))
                      .finally(() => setStampBusy(false));
                  }}
                >
                  {t.viewStamp || "View stamp card"}
                </button>
            )}
            {canDeleteContact && selectedLeadId && (
                <button
                  type="button"
                  className="shrink-0 rounded-full border border-rose-400/50 px-3.5 py-1.5 text-xs font-semibold text-rose-300 hover:bg-rose-500/10 disabled:opacity-60"
                  disabled={deleteBusy}
                  onClick={() => {
                    setDeleteNote("");
                    setDeleteTarget({
                      leadId: selectedLeadId,
                      key: selected.key,
                      name: shown(selected.name) || realContact(selected.facts) || shown(selected.contact) || sessionWaUser(selected),
                      channel: sessionChannel(selected),
                      siblings: selectedSiblings.length
                    });
                  }}
                >
                  {dl.button}
                </button>
            )}
            </div>
            {presenceOthers.length > 0 && (
              <div className="shrink-0 border-b border-amber-500/30 bg-amber-500/10 px-4 py-2 text-xs font-semibold text-amber-100" role="alert">
                {presenceOthers.map((row: any) => String(row.name || "") + " "
                  + (row.state === "typing" ? team.typing : team.viewing)).join(" · ")}
                {" — "}{team.collision}
              </div>
            )}
            <CapturedFacts session={selected} t={t} company={company} />
            {selectedSiblings.length > 1 && (
              <div className="flex shrink-0 flex-wrap items-center gap-1.5 px-4 pt-2">
                <span className="text-[11px] font-semibold uppercase tracking-wide text-[#d8b46a]">{ml.linked}</span>
                {selectedSiblings.map((sib) => (
                  <button key={sib.key} type="button"
                    className={"rounded-full border px-2.5 py-1 text-xs font-semibold " + (sib.key === selected.key
                      ? "border-[#d8b46a] bg-[rgba(216,180,106,.15)] text-[#f1dba4]"
                      : "border-slate-700 text-slate-300 hover:border-[#d8b46a]")}
                    onClick={() => setSessionKey(sib.key)}>
                    {sessionChannel(sib)}
                  </button>
                ))}
                <span className="text-[11px] text-slate-500">{ml.oneCard}</span>
              </div>
            )}
            {customerInfo && Array.isArray(customerInfo.suggestions) && customerInfo.suggestions.length > 0 && (
              <div className="shrink-0 px-4 pt-2">
                {customerInfo.suggestions.map((sug: any) => (
                  <div key={String(sug.leadId)} className="mb-1.5 flex flex-wrap items-center gap-2 rounded-2xl border border-[rgba(216,180,106,.4)] bg-[rgba(216,180,106,.07)] px-3.5 py-2.5">
                    <span className="text-sm text-amber-100">{ml.same} <b>{shown(sug.name) || shown(sug.username) || ""}</b> ({Array.isArray(sug.channels) && sug.channels.length > 0 ? sug.channels.join(" + ") : shown(sug.channel)}{Number(sug.count) > 1 ? " \u00d7" + sug.count : ""})</span>
                    <button type="button" disabled={mergeBusy}
                      className="rounded-full bg-gold-grad px-3 py-1 text-xs font-bold text-[#1a1206] disabled:opacity-60"
                      onClick={() => { void openMergePreview(sug); }}>{Number(sug.count) > 1 ? ml.mergeAll : ml.merge}</button>
                    <button type="button" disabled={mergeBusy}
                      className="rounded-full border border-slate-600 px-3 py-1 text-xs font-semibold text-slate-300 disabled:opacity-60"
                      onClick={() => customerAction("/dismiss", { leadId: selectedLeadId, otherLeadId: sug.leadId, otherLeadIds: Array.isArray(sug.leadIds) ? sug.leadIds : [sug.leadId] })
                        .then(() => setCustomerInfo((cur: any) => cur ? { ...cur, suggestions: (cur.suggestions || []).filter((x: any) => x.leadId !== sug.leadId) } : cur))}>{ml.notSame}</button>
                  </div>
                ))}
              </div>
            )}
            <div className="shrink-0 px-4 pt-2">
              <div className="flex flex-wrap items-center gap-2 rounded-2xl border border-slate-800 bg-[rgba(6,11,22,.45)] px-3.5 py-2.5">
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold text-slate-100">{ml.linked}: {selectedSiblings.length > 0
                    ? selectedSiblings.map((sib) => sessionChannel(sib)).join(" + ")
                    : sessionChannel(selected)}</div>
                  <div className="text-[11px] leading-4 text-slate-400">
                    Same customer on another channel? Merge accounts so chats, bookings and stamps stay together.
                  </div>
                </div>
                <button type="button" className="shrink-0 rounded-full border border-[rgba(216,180,106,.45)] px-3 py-1.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]"
                  onClick={() => setMergeOpen(true)}>Merge another account</button>
                {customerInfo && customerInfo.merged && customerInfo.lastMergeAuditId && (
                  <button type="button" disabled={mergeBusy}
                    className="shrink-0 rounded-full border border-slate-600 px-3 py-1.5 text-xs font-semibold text-slate-300 disabled:opacity-60"
                    onClick={() => customerAction("/unmerge", { auditId: customerInfo.lastMergeAuditId, leadId: selectedLeadId })}>{ml.unmerge}</button>
                )}
              </div>
              {mergeNote && !mergeOpen && <p className="mt-1 text-xs text-rose-300">{mergeNote}</p>}
            </div>
            {mergeOpen && (
              <div className="fixed inset-0 z-[70] flex items-center justify-center bg-slate-950/75 p-3 sm:p-6"
                onClick={() => setMergeOpen(false)}>
                <div role="dialog" aria-modal="true" aria-label="Merge another account"
                  className="max-h-[92dvh] w-full max-w-lg overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.35)] bg-[#0f1a31] p-4 shadow-2xl sm:p-5"
                  onClick={(e) => e.stopPropagation()}>
                  <div className="flex items-start justify-between gap-3">
                    <div>
                      <h3 className="text-base font-bold text-[#f4eee2]">Merge another account</h3>
                      <p className="mt-1 text-xs leading-5 text-slate-400">
                        For the same customer who contacted you on a different channel
                        (e.g. WhatsApp + Facebook). Search, select, then preview before merging.
                      </p>
                    </div>
                    <button type="button" aria-label="Close" className="rounded-full border border-slate-600 px-2.5 py-1 text-xs text-slate-200"
                      onClick={() => setMergeOpen(false)}>✕</button>
                  </div>
                  <label className="mt-4 block text-xs font-semibold text-[#f1dba4]">{ml.search}</label>
                  <input value={mergeSearch} placeholder={ml.search} autoFocus
                    className="mt-1 w-full rounded-full border border-slate-700 bg-[rgba(6,11,22,.6)] px-3 py-2 text-sm text-slate-100 outline-none focus:border-[#d8b46a]"
                    onChange={(e) => {
                      const q = e.target.value; setMergeSearch(q);
                      if (q.trim().length < 2) { setMergeResults([]); return; }
                      api("/api/customers/" + company + "/search?q=" + encodeURIComponent(q)
                        + (selectedLeadId ? "&excludeLeadId=" + encodeURIComponent(String(selectedLeadId)) : ""))
                        .then((body: any) => setMergeResults(Array.isArray(body.customers) ? body.customers : []))
                        .catch(() => setMergeResults([]));
                    }} />
                  {mergeSearch.trim().length >= 2 && mergeResults.length === 0 && (
                    <p className="mt-3 text-sm text-slate-500">No matching account found.</p>
                  )}
                  <div className="mt-3 space-y-1.5">
                    {mergeResults.map((r: any) => (
                      <div key={String(r.leadId)} className="flex flex-wrap items-center gap-2 rounded-xl border border-slate-800 bg-[rgba(6,11,22,.5)] px-3 py-2">
                        <span className="min-w-0 flex-1 text-sm text-slate-100">{shown(r.name) || shown(r.username) || shown(r.phone)}{r.phone ? <span className="ml-2 text-xs text-slate-400">{shown(r.phone)}</span> : null}</span>
                        <ChannelBadge channel={r.channel === "facebook" ? "Facebook" : r.channel === "instagram" ? "Instagram" : r.channel === "website" ? "Website" : "WhatsApp"} />
                        <button type="button" disabled={mergeBusy}
                          className="rounded-full bg-gold-grad px-3 py-1 text-xs font-bold text-[#1a1206] disabled:opacity-60"
                          onClick={() => { setMergeOpen(false); void openMergePreview(r); }}>{ml.select}{Number(r.count) > 1 ? " ×" + r.count : ""}</button>
                      </div>
                    ))}
                  </div>
                  {mergeNote && <p className="mt-3 text-xs text-rose-300">{mergeNote}</p>}
                </div>
              </div>
            )}
            {selected.facts?.bookingStatus === "CONFIRMED" && selected.facts?.bookedSlot && (
              <div className="shrink-0 px-4 pt-2">
                <span className="inline-flex rounded-full border border-emerald-400/40 bg-emerald-500/12 px-2.5 py-1 text-xs font-semibold text-emerald-300">{t.bookedChip} · {selected.facts.bookedSlot}</span>
              </div>
            )}
            {selected.handover && selected.facts?.handoverReason && (
              <div className="shrink-0 px-4 pt-2">
                <div className="rounded-2xl border border-amber-500/40 bg-amber-500/10 px-3.5 py-2.5">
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
              {historyBusy && <SkeletonRows count={2} className="mb-3" />}
              {initialLoading && threadMessages.length === 0 && <SkeletonRows count={5} />}
              <div className="space-y-3">
                {threadPieces(threadMessages).map((piece) => piece.kind === "date" ? (
                  <div key={piece.key} className="flex justify-center py-1">
                    <span className="rounded-full border border-[rgba(216,180,106,.3)] bg-[rgba(6,11,22,.7)] px-3 py-1 text-[11px] font-semibold tracking-wide text-[#f1dba4]">{piece.label}</span>
                  </div>
                ) : (
                  <div key={piece.key} className={piece.bubble.side === "system" ? "flex justify-center" : piece.bubble.side === "user" ? "flex items-end justify-start gap-2" : "flex items-end justify-end gap-2"}>
                    {piece.bubble.side === "user" && <Avatar small label={initialsOf(selected.name || selected.contact || selected.key)} tone="customer" />}
                    <div
                      className={piece.bubble.side === "system"
                        ? "max-w-[85%] rounded-full border border-slate-500/30 bg-slate-500/10 px-3.5 py-1.5 text-center text-xs leading-relaxed text-slate-300"
                        : piece.bubble.side === "user"
                        ? "max-w-[80%] rounded-2xl rounded-bl-md border border-[rgba(216,180,106,.16)] bg-[#16233f] px-3.5 py-2.5 text-sm leading-relaxed text-[#f4eee2] shadow-card sm:max-w-[72%]"
                        : piece.bubble.side === "staff"
                          ? "max-w-[80%] rounded-2xl rounded-br-md border border-emerald-400/40 bg-[linear-gradient(135deg,#0c2b26,#0a1f2e)] px-3.5 py-2.5 text-sm leading-relaxed text-emerald-50 shadow-card sm:max-w-[72%]"
                          : "max-w-[80%] rounded-2xl rounded-br-md bg-gold-grad px-3.5 py-2.5 text-sm leading-relaxed text-[#1a1206] shadow-gold sm:max-w-[72%]"}
                      title={piece.bubble.hover || undefined}
                    >
                      {piece.bubble.cacheHit && <div className={"mb-1 text-[10px] font-bold uppercase tracking-[0.12em] " + (piece.bubble.side === "bot" ? "text-[#5c4518]" : "text-emerald-300")}>{t.cacheHit}</div>}
                      {piece.bubble.agentName !== "" && <div className={"mb-1 text-[11px] font-bold " + (piece.bubble.side === "bot" ? "text-[#5c4518]" : "text-slate-400")}>{piece.bubble.agentName}</div>}
                      {piece.bubble.voice?.fromTranscript && piece.bubble.side === "bot" && (
                        <div className="mb-1 text-[10px] font-bold uppercase tracking-[0.12em] text-[#5c4518]">BOT · FROM TRANSCRIPT</div>
                      )}
                      {piece.bubble.voice && piece.bubble.voice.chatId && (
                        <VoiceBubble company={company} chatId={piece.bubble.voice.chatId} side={piece.bubble.voice.side}
                          transcript={piece.bubble.voice.transcript} detectedLanguage={piece.bubble.voice.detectedLanguage}
                          channelLabel={sessionChannel(selected) + " voice note"} />
                      )}
                      <div className={"whitespace-pre-wrap break-words" + (piece.bubble.unanswered ? " font-bold" : "")}>{piece.bubble.text}</div>
                      {piece.bubble.side !== "user" && piece.bubble.tokens > 0 && <div className={"mt-1 text-[10px] " + (piece.bubble.side === "bot" ? "text-[#7a5c2a]" : "text-slate-500")}>{piece.bubble.tokens} tok</div>}
                      {(piece.bubble.deliveryStatus === "delivered" || piece.bubble.deliveryStatus === "read") && (
                        <div className={"mt-1 text-right text-[10px] font-semibold " + (piece.bubble.side === "bot" ? "text-[#7a5c2a]" : "text-emerald-300/80")}>
                          {piece.bubble.deliveryStatus === "read" ? (t.deliveryRead || "Read ✓✓") : (t.deliveryDelivered || "Delivered ✓")}
                        </div>
                      )}
                      {(piece.bubble.deliveryStatus === "failed" || piece.bubble.deliveryStatus === "mock") && (
                        <div className="mt-1.5 rounded-lg border border-rose-900/50 bg-rose-950/30 px-2 py-1.5 text-[11px] font-semibold text-rose-800">
                          <span>{piece.bubble.deliveryStatus === "mock" ? (t.deliveryMock || "Not delivered — mock Meta is on") : (t.deliveryFailed || "Not delivered")}</span>
                          {piece.bubble.deliveryError && <span className="block font-normal">{piece.bubble.deliveryError}</span>}
                          {piece.bubble.id != null && (
                            <button type="button" className="mt-1 rounded-full border border-rose-800/50 px-2.5 py-0.5 text-[10px] font-bold hover:bg-rose-100/40" onClick={() => retryDelivery(piece.bubble.id!)}>
                              {t.deliveryRetry || "Retry send"}
                            </button>
                          )}
                        </div>
                      )}
                      {piece.bubble.side === "bot" && piece.bubble.rateable && piece.bubble.id != null && (
                        <div className="mt-2 space-y-1">
                          <div className="flex items-center justify-end gap-1">
                            <button
                              type="button"
                              className={"inline-flex h-7 w-7 items-center justify-center rounded-full border " + (piece.bubble.rating === "up" ? "border-emerald-700 bg-emerald-900 text-emerald-200" : "border-[rgba(26,18,6,.35)] bg-[rgba(26,18,6,.08)] text-[#4d3a1a] hover:bg-[rgba(26,18,6,.16)]")}
                              title={t.rateGood || "Good reply"}
                              aria-label={t.rateGood || "Good reply"}
                              aria-pressed={piece.bubble.rating === "up"}
                              onClick={() => rateBotReply(piece.bubble.id!, piece.bubble.rating === "up" ? "" : "up")}
                            >
                              <ThumbIcon kind="up" />
                            </button>
                            <button
                              type="button"
                              className={"inline-flex h-7 w-7 items-center justify-center rounded-full border " + (piece.bubble.rating === "down" ? "border-rose-700 bg-rose-900 text-rose-200" : "border-[rgba(26,18,6,.35)] bg-[rgba(26,18,6,.08)] text-[#4d3a1a] hover:bg-[rgba(26,18,6,.16)]")}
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
                                className="rounded-full border border-[rgba(26,18,6,.4)] bg-[rgba(26,18,6,.08)] px-2.5 py-1 text-[10px] font-semibold text-[#4d3a1a] hover:bg-[rgba(26,18,6,.16)]"
                                onClick={() => rateBotReply(piece.bubble.id!, "down", "model")}
                              >
                                {t.rateReasonModel || "Model issue"}
                              </button>
                              <button
                                type="button"
                                className="rounded-full border border-[rgba(26,18,6,.4)] bg-[rgba(26,18,6,.08)] px-2.5 py-1 text-[10px] font-semibold text-[#4d3a1a] hover:bg-[rgba(26,18,6,.16)]"
                                onClick={() => rateBotReply(piece.bubble.id!, "down", "knowledge")}
                              >
                                {t.rateReasonKnowledge || "Knowledge / RAG"}
                              </button>
                            </div>
                          )}
                          {piece.bubble.rating === "down" && piece.bubble.ratingReason === "knowledge" && (
                            <p className="text-right text-[10px] font-medium text-[#5c4518]">{t.rateKnowledgeOnly || "Saved as knowledge issue — model route not changed"}</p>
                          )}
                          {piece.bubble.rating === "down" && piece.bubble.ratingReason === "model" && (
                            <p className="text-right text-[10px] font-medium text-[#5c4518]">{t.rateModelScored || "Counts toward model route"}</p>
                          )}
                        </div>
                      )}
                      {piece.bubble.side === "bot" && piece.bubble.id != null && (
                        <div className="mt-1.5 flex justify-end">
                          <button
                            type="button"
                            className="rounded-full border border-[rgba(26,18,6,.35)] bg-[rgba(26,18,6,.08)] px-2.5 py-0.5 text-[10px] font-semibold text-[#4d3a1a] hover:bg-[rgba(26,18,6,.16)]"
                            onClick={() => setTraceFor(piece.bubble.id)}
                          >
                            {t.traceWhy || "Why this answer"}
                          </button>
                        </div>
                      )}
                      {piece.bubble.time !== "" && (
                        <div className={"mt-1 text-right text-[11px] " + (piece.bubble.side === "bot" ? "font-medium text-[#5c4518]" : "text-slate-400")} title={piece.bubble.hover}>{piece.bubble.time}</div>
                      )}
                    </div>
                    {piece.bubble.side !== "user" && piece.bubble.side !== "system" && <Avatar small label={piece.bubble.side === "staff" ? "S" : "A"} tone={piece.bubble.side === "staff" ? "staff" : "bot"} />}
                  </div>
                ))}
                {waitingForBot && <AwaitingBotBubble label={t.conversationGenerating || "Thinking"} />}
              </div>
            </div>
            <div className="shrink-0 border-t border-[rgba(216,180,106,.16)] bg-[rgba(6,11,22,.5)] p-3">
              {threadError && <p className="mb-2 text-sm text-red-300">{threadError}</p>}
              {threadBusy !== "" && (
                <div className="mb-2 flex items-center gap-2 rounded-2xl border border-[rgba(216,180,106,.35)] bg-[rgba(216,180,106,.1)] px-3 py-2 text-sm text-[#f1dba4]" role="status">
                  <span className="h-4 w-4 animate-spin rounded-full border-2 border-[#f1dba4] border-t-transparent" aria-hidden="true" />
                  <span>{threadStatus}<SavingDots /></span>
                </div>
              )}
              {selected.handover ? (
                <div className="space-y-2">
                  <button
                    type="button"
                    className={"inline-flex items-center gap-2 rounded-full border border-[rgba(216,180,106,.35)] bg-transparent px-4 py-2 text-sm font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)] disabled:opacity-70"}
                    disabled={threadBusy !== ""}
                    onClick={() => { void generateReply(); }}
                  >
                    {threadBusy === "suggest" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                    {threadBusy === "suggest" ? (t.conversationGenerating || "Generating") : (t.conversationGenerate || "Generate reply")}
                    {threadBusy === "suggest" && <SavingDots />}
                  </button>
                  <CannedPicker canned={teamOverview && Array.isArray(teamOverview.canned) ? teamOverview.canned : []}
                    lang={lang}
                    onPick={(text) => setReplyText((current) => current.trim() ? current.replace(/\s+$/, "") + " " + text : text)} />
                  <form className="flex gap-2" onSubmit={sendStaffReply}>
                    <input
                      className="min-w-0 flex-1 rounded-full border border-[rgba(216,180,106,.25)] bg-[#0f1a31] px-4 py-2.5 text-sm text-[#f4eee2] disabled:opacity-70"
                      placeholder={t.conversationReply}
                      value={replyText}
                      disabled={threadBusy !== ""}
                      onChange={(e) => setReplyText(e.target.value)}
                    />
                    <button
                      type="submit"
                      className="inline-flex shrink-0 items-center gap-2 rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-70 disabled:shadow-none"
                      disabled={threadBusy !== "" || replyText.trim() === ""}
                    >
                      {threadBusy === "reply" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
                      {threadBusy === "reply" ? t.conversationReplying : t.conversationSend}
                      {threadBusy === "reply" && <SavingDots />}
                    </button>
                  </form>
                  <StaffVoiceComposer company={company} waUser={selected.key} onSent={() => { void loadOpenThread(company, selected.key); }} />
                  <BotVoiceSettings company={company} />
                  {selected.handover && (
                  <button
                    type="button"
                    className={"inline-flex items-center gap-2 rounded-full border border-[rgba(216,180,106,.35)] bg-transparent px-4 py-2 text-sm font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)] disabled:opacity-70"}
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
                  className="inline-flex shrink-0 items-center gap-2 rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-70 disabled:shadow-none"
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
          )}
        </div>
      )}
      {profileOpen && selected && (
        <div className="fixed inset-0 z-[65] flex items-center justify-center bg-slate-950/75 p-4"
          onClick={() => setProfileOpen(false)}>
          <div className="max-h-[90vh] w-full max-w-lg overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.3)] bg-[#0d1830] p-5 shadow-card"
            onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-3">
                {profileData && profileData.avatarUrl
                  ? <img src={profileData.avatarUrl} alt="" referrerPolicy="no-referrer"
                      className="h-14 w-14 rounded-full border border-[rgba(216,180,106,.35)] object-cover"
                      onError={(e: any) => { e.currentTarget.style.display = "none"; }} />
                  : <Avatar label={initialsOf(selected.name || selected.contact || selected.key)} tone="customer" />}
                <div>
                  <div className="font-semibold text-[#f4eee2]">{shown((profileData && profileData.name) || selected.name) || maskChannelId(selected.key)}</div>
                  <div className="mt-1"><ChannelBadge channel={sessionChannel(selected)} /></div>
                </div>
              </div>
              <button type="button" aria-label="Close" onClick={() => setProfileOpen(false)}
                className="rounded-full border border-[rgba(216,180,106,.4)] px-2.5 py-1 text-sm text-[#f1dba4] hover:bg-white/10">×</button>
            </div>
            <div className="mt-4 space-y-2 text-sm">
              {profileData && profileData.contact && (
                <div className="flex justify-between gap-3"><span className="text-slate-400">Contact</span><span className="text-slate-100">{profileData.contact}</span></div>
              )}
              {profileData && profileData.channelIdMasked && (
                <div className="flex items-center justify-between gap-3">
                  <span className="text-slate-400">{profileData.channelIdLabel || "Channel ID"}</span>
                  <span className="flex items-center gap-2 text-slate-100">{profileData.channelIdMasked}
                    {profileData.canCopyChannelId && (
                      <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-2.5 py-0.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]"
                        onClick={() => {
                          const waUser = sessionWaUser(selected);
                          api("/api/leads/" + company + "/" + encodeURIComponent(waUser) + "/channel-id/reveal", { method: "POST" })
                            .then((body: any) => {
                              const id = String(body.channelId || "");
                              if (id && navigator.clipboard) return navigator.clipboard.writeText(id);
                              return null;
                            })
                            .then(() => setProfileNote("Full ID copied."))
                            .catch((err: any) => setProfileNote(String(err.message || err)));
                        }}>Copy full ID</button>
                    )}
                  </span>
                </div>
              )}
              {usernameHandle(profileData || selected.facts) && (
                <div className="flex justify-between gap-3"><span className="text-slate-400">WhatsApp username</span><span className="text-slate-100">{usernameHandle(profileData || selected.facts)}</span></div>
              )}
              {profileLoading && !profileData && <SkeletonRows count={3} />}
              {profileNote && (
                <div className="flex flex-wrap items-center gap-2 text-amber-300">
                  {profileNote}
                  {!profileData && !profileLoading && (
                    <button type="button" onClick={() => openProfile(sessionWaUser(selected))}
                      className="rounded-full border border-[rgba(216,180,106,.45)] px-2.5 py-0.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]">
                      {lang === "zh" ? "重试" : lang === "ms" ? "Cuba lagi" : "Retry"}
                    </button>
                  )}
                </div>
              )}
            </div>
            <CustomerMemoryPanel company={company} t={t} waUser={sessionWaUser(selected)} />
            <PaymentHistory company={company} t={t}
              leadId={(profileData && profileData.leadId) || selected.facts.leadId || selected.facts.id} />
            {sessionChannel(selected) === "Facebook" && (
              <p className="mt-4 text-xs leading-relaxed text-slate-400">
                Meta does not expose the public Facebook profile from a Messenger ID — it is Page-scoped.
                Open the Page inbox in Business Suite to see this conversation there.
              </p>
            )}
            {profileData && profileData.businessSuiteUrl && (
              <a href={profileData.businessSuiteUrl} target="_blank" rel="noreferrer"
                className="mt-4 inline-block rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105">
                View in Business Suite
              </a>
            )}
          </div>
        </div>
      )}
      {stampOpen && selected && stampWaUser && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => { setStampOpen(false); setStampAdding(false); setStampRemoving(null); }}
        >
        <div
          role="dialog"
          aria-modal="true"
          className="max-h-[min(44rem,86vh)] w-full min-w-0 max-w-2xl overflow-x-hidden overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-lift sm:p-5"
          onClick={(event) => event.stopPropagation()}
        >
          <div className="flex items-start justify-between gap-3">
            <h2 className="text-sm font-medium text-white">{t.viewStamp || "View stamp card"}</h2>
            <button
              type="button"
              aria-label={t.close || "Close"}
              title={t.close || "Close"}
              className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-base leading-none text-slate-400 transition hover:bg-[rgba(216,180,106,.14)] hover:text-[#f1dba4]"
              onClick={() => { setStampOpen(false); setStampAdding(false); setStampRemoving(null); }}
            >
              ✕
            </button>
          </div>
          {(() => {
            const isHistory = (row: any) => row.status === "redeemed" || row.status === "claimed" || row.status === "expired";
            const seenActive = new Set<string>();
            const activeCards = stampCards.filter((row) => {
              if (isHistory(row)) return false;
              const key = row.promotionId ? "promo:" + row.promotionId
                : "name:" + String(row.event || row.name || "").trim().toLowerCase();
              if (seenActive.has(key)) return false;
              seenActive.add(key);
              return true;
            });
            const historyCards = stampCards.filter(isHistory);
            const statusLabel = (row: any) => row.status === "expired"
              ? (t.promoExpired || "Expired")
              : (t.stampRedeemed || "Redeemed");
            const dots = (row: any) => (
              <div className="mt-2 flex flex-wrap gap-1.5">
                {Array.from({ length: Math.max(0, Number(row.goal) || 0) }, (_, index) => (
                  <span key={index} className={"inline-block h-3.5 w-3.5 rounded-full border " + (index < Math.min(Number(row.stamps) || 0, Number(row.goal) || 0) ? "border-[#d8b46a] bg-[#d8b46a]" : "border-slate-600")} />
                ))}
              </div>
            );
            const historyDate = (row: any) => {
              const raw = row.redeemedAt || row.expiredAt || row.updatedAt || "";
              const date = raw ? new Date(String(raw)) : null;
              return date && !Number.isNaN(date.getTime()) ? date : null;
            };
            const historyTimestamp = (row: any) => {
              const date = historyDate(row);
              if (!date) return row.month ? String(row.month) + " --:--" : "--:--";
              const parts = new Intl.DateTimeFormat("en-GB", {
                timeZone: "Asia/Kuala_Lumpur", year: "numeric", month: "2-digit", day: "2-digit",
                hour: "2-digit", minute: "2-digit", hour12: false
              }).formatToParts(date);
              const part = (type: string) => (parts.find((item) => item.type === type) || {}).value || "";
              return part("year") + "-" + part("month") + "-" + part("day") + " " + part("hour") + ":" + part("minute");
            };
            const historyGroups: { label: string; rows: any[] }[] = [];
            historyCards.forEach((row) => {
              const date = historyDate(row);
              const label = date
                ? date.toLocaleDateString(undefined, { timeZone: "Asia/Kuala_Lumpur", weekday: "long", day: "numeric", month: "long", year: "numeric" })
                : (row.month ? (t.stampMonth || "Month") + ": " + row.month : (t.stampCardHistory || "Stamp card history"));
              const group = historyGroups.find((item) => item.label === label);
              if (group) group.rows.push(row);
              else historyGroups.push({ label, rows: [row] });
            });
            const customerLine = (() => {
              const name = String(selected.name || selected.contact || "").trim();
              const wa = stampWaUser;
              const masked = wa && stampSession && sessionChannel(stampSession) === "WhatsApp"
                ? "•••• " + wa.slice(-4) : "";
              return [name, masked].filter(Boolean).join("  ·  ");
            })();
            const arrowButton = (direction: number, enabled: boolean, label: string, glyph: string) => (
              <button
                type="button"
                aria-label={label}
                disabled={!enabled}
                onClick={() => scrollStampCards(direction)}
                className="flex h-7 w-7 items-center justify-center rounded-full text-base leading-none text-[#d8b46a] transition hover:bg-[rgba(216,180,106,.14)] disabled:cursor-default disabled:text-slate-600 disabled:hover:bg-transparent"
              >
                {glyph}
              </button>
            );
            return (
              <div className="mt-4">
                <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
                  <h3 className="min-w-0 text-xs font-semibold uppercase tracking-wide text-[#d8b46a]">{t.stampActive || "Active stamp card"}</h3>
                  <div className="flex min-w-0 flex-wrap items-center gap-1">
                    <button
                      type="button"
                      onClick={openStampAdd}
                      className="mr-1 shrink-0 whitespace-nowrap rounded-full border border-[rgba(216,180,106,.45)] px-3 py-1 text-[11px] font-bold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.14)]"
                    >
                      + {t.stampAddCard || "Add stamp card"}
                    </button>
                    {activeCards.length > 1 && (
                      <>
                        <span className="mr-1 text-[11px] font-semibold uppercase tracking-wider text-[#d8b46a]">{t.stampMoreCards || "More cards"}</span>
                        {arrowButton(-1, stampArrows.prev, t.stampPrevCard || "Previous stamp card", "‹")}
                        {arrowButton(1, stampArrows.next, t.stampNextCard || "Next stamp card", "›")}
                      </>
                    )}
                  </div>
                </div>
                {stampBusy && stampCards.length === 0 && <SkeletonRows count={3} className="mt-2" />}
                {!stampBusy && activeCards.length === 0 && (
                  <div className="mt-3 w-[92%] rounded-2xl border border-dashed border-[rgba(216,180,106,.35)] bg-[linear-gradient(160deg,rgba(28,44,78,.55),rgba(11,20,38,.55))] p-5 sm:w-[78%]">
                    <div className="text-[11px] font-semibold uppercase tracking-[0.18em] text-slate-500">{t.stampCard || "Stamp card"}</div>
                    <div className="mt-1.5 text-lg font-bold leading-snug text-slate-300">{t.stampNoActive || "No active stamp card."}</div>
                    <div className="mt-4 flex items-baseline gap-2 opacity-50">
                      <span className="text-4xl font-bold leading-none text-slate-400">0</span>
                      <span className="text-sm font-medium text-slate-500">/ 0 {t.stampGoal || "Stamps"}</span>
                    </div>
                    <div className="mt-3 flex gap-1.5 opacity-50">
                      {Array.from({ length: 5 }, (_, index) => (
                        <span key={index} className="inline-block h-3.5 w-3.5 rounded-full border border-dashed border-slate-600" />
                      ))}
                    </div>
                    <p className="mt-5 text-xs text-slate-500">{t.stampNoActiveHint || "Add a stamp card below and it will appear here."}</p>
                  </div>
                )}
                {activeCards.length > 0 && (
                  <div
                    ref={stampTrackRef}
                    onScroll={syncStampArrows}
                    className="mt-3 flex snap-x snap-mandatory gap-3 overflow-x-auto pb-2 [scrollbar-width:thin]"
                  >
                    {activeCards.map((row) => {
                      const stamps = Number(row.stamps) || 0;
                      const goal = Number(row.goal) || 0;
                      const full = goal > 0 && stamps >= goal;
                      return (
                        <div key={String(row.id) + "-" + String(row.month || "")} data-stamp-key={stampCardKey(row)} className="w-[92%] min-w-0 shrink-0 snap-start rounded-[24px] border border-[rgba(216,180,106,.35)] p-4 shadow-lift sm:w-[78%] sm:p-5" style={{ background: STAMP_COLORS[String(row.color || "navy")] || STAMP_COLORS.navy }}>
                          <div className="flex items-start justify-between gap-3">
                            <div className="text-[11px] font-semibold uppercase tracking-[0.18em] text-slate-400">{t.stampCard || "Stamp card"}</div>
                            <button
                              type="button"
                              aria-label={(t.stampRemoveCard || "Remove card") + ": " + String(row.event || row.name || "")}
                              title={t.stampRemoveCard || "Remove card"}
                              disabled={stampBusy}
                              onClick={() => setStampRemoving(row)}
                              className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-sm leading-none text-slate-400 transition hover:bg-rose-500/15 hover:text-rose-300 disabled:opacity-50"
                            >
                              🗑
                            </button>
                          </div>
                          <div className="mt-1.5 truncate text-lg font-bold leading-snug text-[#f4eee2]">{row.event || row.name}</div>
                          {customerLine && <div className="mt-0.5 truncate text-xs tracking-wide text-slate-400">{customerLine}</div>}
                          <div className="mt-4 flex items-baseline gap-2">
                            <span className="text-4xl font-bold leading-none text-[#f4eee2]">{stamps}</span>
                            <span className="text-sm font-medium text-slate-400">/ {goal} {t.stampGoal || "Stamps"}</span>
                          </div>
                          {dots(row)}
                          <div className="mt-4 space-y-1.5 text-sm">
                            {row.reward && (
                              <div className="flex items-baseline justify-between gap-4">
                                <span className="shrink-0 text-slate-400">{t.stampReward || "Reward"}</span>
                                <span className="truncate text-right font-medium text-emerald-300">{row.reward}</span>
                              </div>
                            )}
                            {row.month && (
                              <div className="flex items-baseline justify-between gap-4">
                                <span className="shrink-0 text-slate-400">{t.stampMonth || "Month"}</span>
                                <span className="text-right font-medium text-slate-200">{row.month}</span>
                              </div>
                            )}
                            <div className="flex items-baseline justify-between gap-4">
                              <span className="shrink-0 text-slate-400">{t.stampStatus || "Status"}</span>
                              <span className="text-right font-medium text-emerald-300">{t.active || "Active"}</span>
                            </div>
                          </div>
                          <div className="mt-5 flex flex-wrap items-center justify-between gap-2">
                            <button
                              type="button"
                              disabled={stampBusy || full}
                              onClick={() => {
                                // Notify on the channel staff is viewing, while
                                // the backend credits the merged customer's
                                // one shared card.
                                const requestedWaUser = sessionWaUser(selected);
                                const waUser = requestedWaUser && requestedWaUser !== "orphan:unknown"
                                  ? requestedWaUser : stampWaUser;
                                if (!waUser || stampBusy || full) return;
                                setStampBusy(true);
                                setStampNote("");
                                api("/api/loyalty/" + company + "/stamp", {
                                  method: "POST",
                                  headers: { "Content-Type": "application/json" },
                                  body: JSON.stringify({ waUser, programId: String(row.id), notify: true })
                                })
                                  .then((body) => api("/api/loyalty/" + company + "?waUser=" + encodeURIComponent(stampWaUser))
                                    .then((loyalty) => {
                                      setStampCards(Array.isArray(loyalty.cards) ? loyalty.cards : []);
                                      if (Array.isArray(loyalty.events)) setStampEvents(loyalty.events);
                                      setStampNote(body.notifyError ? String(body.notifyError)
                                        : (t.stampStampAdded || "Stamp added") + " · " + String(body.stamps ?? (stamps + 1)) + "/" + goal);
                                    }))
                                  .catch((err) => setStampNote(String(err.message || err)))
                                  .finally(() => setStampBusy(false));
                              }}
                              className="rounded-full bg-gold-grad px-4 py-2 text-xs font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:cursor-default disabled:opacity-50 disabled:shadow-none"
                            >
                              + {t.addStamp || "Add stamp"}
                            </button>
                            <span className={"rounded-full px-5 py-2 text-xs font-bold uppercase tracking-wide " + (full ? "bg-gold-grad text-[#1a1206] shadow-gold" : "border border-[rgba(216,180,106,.45)] text-[#f1dba4]")}>
                              {full ? (t.stampReadyToRedeem || "Ready to redeem") : fill(t.stampToGo || "{n} stamps to go", { n: Math.max(0, goal - stamps) })}
                            </span>
                          </div>
                          <div className="mt-4 min-w-0 border-t border-[rgba(216,180,106,.2)] pt-3">
                            <WalletCardButtons company={company} lang={lang} waUser={stampWaUser} programId={String(row.id)} />
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
                <h3 className="mt-6 text-xs font-semibold uppercase tracking-wide text-[#d8b46a]">{t.stampCardHistory || "Stamp card history"}</h3>
                {historyCards.length === 0 && (
                  <div className="mt-3 overflow-hidden rounded-2xl border border-dashed border-[rgba(216,180,106,.25)] bg-[rgba(6,11,22,.35)]">
                    <div className="bg-[rgba(216,180,106,.06)] px-4 py-2.5 text-sm font-medium text-slate-500">{t.stampCardHistory || "Stamp card history"}</div>
                    <p className="px-4 py-4 text-xs text-slate-500">{t.stampNoHistory || "No stamp card history yet."}</p>
                  </div>
                )}
                {historyGroups.length > 0 && (
                  <div className="mt-3 overflow-hidden rounded-2xl border border-[rgba(216,180,106,.18)] bg-[rgba(6,11,22,.45)]">
                    {historyGroups.map((group) => (
                      <div key={group.label}>
                        <div className="bg-[rgba(216,180,106,.09)] px-4 py-2.5 text-sm font-medium text-slate-300">{group.label}</div>
                        <div className="divide-y divide-[rgba(244,238,226,.07)]">
                          {group.rows.map((row) => {
                            const expired = row.status === "expired";
                            const tone = expired ? "text-rose-300" : "text-emerald-300";
                            return (
                              <div key={String(row.id) + "-" + String(row.month || "") + "-" + String(row.status || "")} className="flex items-center justify-between gap-4 px-4 py-4">
                                <div className="min-w-0">
                                  <div className="truncate text-sm font-medium uppercase tracking-wide text-slate-100">
                                    {statusLabel(row)}: {row.event || row.name}
                                  </div>
                                  <div className="mt-1 truncate text-xs tabular-nums text-slate-500">
                                    {[row.reward, row.month ? (t.stampMonth || "Month") + ": " + row.month : "", historyTimestamp(row)].filter(Boolean).join(" · ")}
                                  </div>
                                </div>
                                <div className="shrink-0 text-right">
                                  <div className={"text-sm font-semibold " + tone}>{expired ? "−" : "+"}{Number(row.stamps) || 0}/{Number(row.goal) || 0}</div>
                                  <div className={"mt-0.5 text-[11px] font-medium uppercase tracking-wide " + tone}>{statusLabel(row)}</div>
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            );
          })()}
          {stampAdding && (
            <div
              className="fixed inset-0 z-[70] flex items-center justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
              onClick={() => setStampAdding(false)}
            >
              <div
                role="dialog"
                aria-modal="true"
                aria-label={t.stampAddCard || "Add stamp card"}
                className="max-h-[min(40rem,86vh)] w-full max-w-lg overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-5 shadow-lift"
                onClick={(event) => event.stopPropagation()}
              >
                <div className="flex items-start justify-between gap-3">
                  <h2 className="text-sm font-medium text-white">{t.stampAddCard || "Add stamp card"}</h2>
                  <button
                    type="button"
                    aria-label={t.close || "Close"}
                    title={t.close || "Close"}
                    className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-base leading-none text-slate-400 transition hover:bg-[rgba(216,180,106,.14)] hover:text-[#f1dba4]"
                    onClick={() => setStampAdding(false)}
                  >
                    ✕
                  </button>
                </div>
                <div className="mt-4 space-y-2">
                  {stampPromos.filter((promo, index, rows) => promo.category === "stamp"
                    && rows.findIndex((item) => String(item.id) === String(promo.id)
                      || String(item.title || "").trim().toLowerCase() === String(promo.title || "").trim().toLowerCase()) === index)
                    .map((promo) => {
                      const already = Boolean(activeStampCardFor("", String(promo.id)));
                      const disabled = already || Boolean(promo.expired);
                      const chosen = stampPromoId === String(promo.id);
                      return (
                        <button
                          key={promo.id}
                          type="button"
                          disabled={disabled}
                          onClick={() => setStampPromoId(String(promo.id))}
                          className={"flex w-full items-center justify-between gap-4 rounded-2xl border px-4 py-3.5 text-left transition "
                            + (chosen
                              ? "border-[rgba(216,180,106,.8)] bg-[linear-gradient(135deg,rgba(216,180,106,.22),rgba(6,11,22,.5))]"
                              : "border-[rgba(216,180,106,.2)] bg-[rgba(6,11,22,.45)] hover:border-[rgba(216,180,106,.45)]")
                            + (disabled ? " cursor-default opacity-60" : "")}
                        >
                          <span className="min-w-0">
                            <span className="block truncate text-sm font-semibold text-[#f4eee2]">{promo.title}</span>
                            {promo.details && <span className="mt-0.5 block truncate text-xs text-slate-400">{promo.details}</span>}
                            <span className="mt-1 block text-[11px] text-slate-500">
                              {promo.stampGoal ? promo.stampGoal + " " + (t.stampGoal || "Stamps") : ""}
                              {promo.endsOn ? " · " + promo.endsOn : ""}
                            </span>
                          </span>
                          {already
                            ? <span className="shrink-0 rounded-full border border-emerald-400/40 bg-emerald-500/10 px-2.5 py-1 text-[10px] font-semibold text-emerald-300">{t.stampAlreadyActive || "Already active"}</span>
                            : promo.expired
                              ? <span className="shrink-0 rounded-full border border-rose-400/40 bg-rose-500/10 px-2.5 py-1 text-[10px] font-semibold text-rose-300">{t.promoExpired || "Expired"}</span>
                              : <span className={"flex h-5 w-5 shrink-0 items-center justify-center rounded-full border " + (chosen ? "border-[#d8b46a] bg-[#d8b46a] text-[#1a1206]" : "border-slate-600 text-transparent")}>✓</span>}
                        </button>
                      );
                    })}
                  {!stampPromos.some((promo) => promo.category === "stamp") && (
                    <p className="rounded-2xl border border-dashed border-[rgba(216,180,106,.3)] px-4 py-6 text-center text-xs text-slate-500">
                      {t.stampNoEvent || "No stamp event yet."}
                    </p>
                  )}
                </div>
                <div className="mt-5 flex justify-end gap-2">
                  <button
                    type="button"
                    className="rounded-full border border-[rgba(216,180,106,.35)] px-4 py-2 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]"
                    onClick={() => setStampAdding(false)}
                  >
                    {t.usersCancel || "Cancel"}
                  </button>
                  <button
                    type="button"
                    className="rounded-full bg-gold-grad px-5 py-2 text-xs font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60 disabled:shadow-none"
                    disabled={stampBusy || stampPromoId === ""}
                onClick={() => {
                  const promo = stampPromos.find((row) => String(row.id) === stampPromoId);
                  const waUser = stampWaUser;
                  if (!promo || !waUser || stampBusy) return;
                  const existing = activeStampCardFor("", String(promo.id));
                  if (existing) {
                    setStampAdding(false);
                    setStampNote(t.stampAlreadyActive || "Already active");
                    scrollStampTo(stampCardKey(existing));
                    return;
                  }
                  const seenKept = new Set<string>();
                  const kept = stampEvents.filter((row) => {
                    if (!row.id || row.id === "default") return false;
                    const key = row.promotionId ? "promo:" + row.promotionId
                      : "name:" + String(row.event || row.name || "").trim().toLowerCase();
                    if (seenKept.has(key)) return false;
                    seenKept.add(key);
                    return true;
                  });
                  setStampBusy(true);
                  setStampNote("");
                  api("/api/loyalty/" + company, {
                    method: "PUT",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({
                      programs: kept.map((row) => ({
                        id: row.id || "",
                        name: row.name || row.event,
                        event: row.event || row.name,
                        goal: row.goal,
                        reward: row.reward || "",
                        month: row.month || "",
                        promotionId: row.promotionId || ""
                      })).concat([{
                        id: "",
                        name: promo.title,
                        event: promo.title,
                        reward: "",
                        month: "",
                        promotionId: String(promo.id)
                      } as any])
                    })
                  })
                    .then(() => api("/api/loyalty/" + company + "?waUser=" + encodeURIComponent(waUser)))
                    .then((loyalty) => {
                      const events = Array.isArray(loyalty.events) ? loyalty.events : [];
                      const program = events.find((row: any) => String(row.promotionId || "") === String(promo.id));
                      if (!program) {
                        setStampEvents(events);
                        setStampCards(Array.isArray(loyalty.cards) ? loyalty.cards : []);
                        setStampAdding(false);
                        setStampPromoId("");
                        setStampNote(t.saved || "Saved");
                        return null;
                      }
                      return api("/api/loyalty/" + company + "/apply", {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ waUser, programId: String(program.id) })
                      }).then((body) => {
                        const cards = Array.isArray(body.cards) ? body.cards : [];
                        setStampEvents(Array.isArray(body.events) ? body.events : events);
                        setStampCards(cards);
                        setStampAdding(false);
                        setStampPromoId("");
                        setStampNote(body.alreadyActive ? (t.stampAlreadyActive || "Already active") : (t.stampCardAdded || "Stamp card added"));
                        const shown = cards.find((row: any) => row.status !== "redeemed" && row.status !== "claimed"
                          && row.status !== "expired" && String(row.promotionId || "") === String(promo.id));
                        if (shown) scrollStampTo(stampCardKey(shown));
                      });
                    })
                    .catch((err) => setStampNote(String(err.message || err)))
                    .finally(() => setStampBusy(false));
                }}
                  >
                    {stampBusy ? (t.actionWorking || "Working") : (t.stampAdd || "Add")}
                  </button>
                </div>
              </div>
            </div>
          )}
          {stampRemoving && (
            <div
              className="fixed inset-0 z-[80] flex items-center justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
              onClick={() => setStampRemoving(null)}
            >
              <div
                role="alertdialog"
                aria-modal="true"
                aria-label={t.stampRemoveCard || "Remove card"}
                className="w-full max-w-sm rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-5 shadow-lift"
                onClick={(event) => event.stopPropagation()}
              >
                <h2 className="text-sm font-semibold text-white">{t.stampRemoveCard || "Remove card"}</h2>
                <p className="mt-2 text-sm leading-relaxed text-slate-300">
                  {fill(t.stampRemoveConfirm || "Remove the {name} stamp card for this customer? It will disappear from active cards. Stamp card history cannot be deleted.", { name: String(stampRemoving.event || stampRemoving.name || "") })}
                </p>
                <div className="mt-5 flex justify-end gap-2">
                  <button
                    type="button"
                    className="rounded-full border border-[rgba(216,180,106,.35)] px-4 py-2 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]"
                    onClick={() => setStampRemoving(null)}
                  >
                    {t.usersCancel || "Cancel"}
                  </button>
                  <button
                    type="button"
                    className="rounded-full bg-rose-500 px-5 py-2 text-xs font-bold text-white transition hover:bg-rose-400 disabled:opacity-60"
                    disabled={stampBusy}
                    onClick={() => {
                      const waUser = stampWaUser;
                      const row = stampRemoving;
                      if (!waUser || !row || stampBusy) return;
                      setStampBusy(true);
                      setStampNote("");
                      api("/api/loyalty/" + company + "/card", {
                        method: "DELETE",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ waUser, cardId: row.cardId ?? null, programId: String(row.id || ""), month: String(row.month || "") })
                      })
                        .then((body) => {
                          setStampCards(Array.isArray(body.cards) ? body.cards : []);
                          if (Array.isArray(body.events)) setStampEvents(body.events);
                          setStampRemoving(null);
                          setStampNote(t.stampCardRemoved || "Stamp card removed");
                        })
                        .catch((err) => setStampNote(String(err.message || err)))
                        .finally(() => setStampBusy(false));
                    }}
                  >
                    {stampBusy ? (t.actionWorking || "Working") : (t.stampRemove || "Remove")}
                  </button>
                </div>
              </div>
            </div>
          )}
          {stampNote && <p className="mt-2 text-xs text-slate-300">{stampNote}</p>}
        </div>
        </div>
      )}
      </div>
      )}
      {traceFor != null && (
        <AnswerTraceModal company={company} chatLogId={traceFor} t={t} onClose={() => setTraceFor(null)} />
      )}
      {mergeTarget && (
        <div className="fixed inset-0 z-[80] flex items-center justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={() => { if (!mergeBusy) { setMergeTarget(null); setMergePreview(null); } }}>
          <div role="dialog" aria-modal="true" aria-label={ml.title}
            className="w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.4)] bg-card-grad p-5 shadow-lift"
            onClick={(event) => event.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <h2 className="text-sm font-semibold text-white">{ml.title}</h2>
              <button type="button" aria-label={ml.cancel} disabled={mergeBusy}
                className="rounded-full border border-slate-600 px-2 py-0.5 text-xs text-slate-300 disabled:opacity-60"
                onClick={() => { setMergeTarget(null); setMergePreview(null); }}>✕</button>
            </div>
            {mergePreviewBusy && <p className="mt-4 text-sm text-slate-300">{ml.loading}</p>}
            {!mergePreviewBusy && mergePreview && (
              <>
                <div className="mt-4 grid gap-2 sm:grid-cols-2">
                  {[mergePreview.primary, ...((mergePreview.secondary || []) as any[])].filter(Boolean).map((person: any, idx: number) => (
                    <label key={String(person.customerId) + "-" + idx}
                      className={"cursor-pointer rounded-2xl border p-3 " + (Number(mergePrimaryLeadId) === Number(person.leadId)
                        ? "border-[#d8b46a] bg-[rgba(216,180,106,.1)]" : "border-slate-700 bg-[rgba(6,11,22,.5)]")}>
                      <span className="flex items-center gap-2 text-sm font-semibold text-white">
                        <input type="radio" name="mergePrimary" checked={Number(mergePrimaryLeadId) === Number(person.leadId)}
                          onChange={() => setMergePrimaryLeadId(Number(person.leadId))} />
                        {shown(person.name) || shown(person.username) || shown(person.phone)}
                      </span>
                      <span className="mt-1 block text-xs capitalize text-slate-300">{(person.channels || []).join(" + ")}{person.phone ? " \u00b7 " + shown(person.phone) : ""}</span>
                      <span className="mt-1 block text-xs text-slate-400">
                        {person.accounts} {ml.accounts} · {person.messages} {ml.messages} · {person.bookings} {ml.bookings} · {person.payments} {ml.payments} · {person.loyaltyStamps} {ml.stamps}
                      </span>
                      <span className="mt-1 block text-[11px] font-semibold uppercase tracking-wide text-[#d8b46a]">{ml.keepPrimary}</span>
                    </label>
                  ))}
                </div>
                <p className="mt-3 text-xs leading-relaxed text-slate-400">{mergePreview.canMerge ? ml.preserved : (mergePreview.reason || ml.already)}</p>
              </>
            )}
            {mergeNote && <p className="mt-2 text-xs text-rose-300">{mergeNote}</p>}
            <div className="mt-5 flex justify-end gap-2">
              <button type="button" disabled={mergeBusy}
                className="rounded-full border border-[rgba(216,180,106,.35)] px-4 py-2 text-xs font-semibold text-[#f1dba4] disabled:opacity-60"
                onClick={() => { setMergeTarget(null); setMergePreview(null); }}>{ml.cancel}</button>
              <button type="button" disabled={mergeBusy || mergePreviewBusy || !mergePreview || !mergePreview.canMerge}
                className="rounded-full bg-gold-grad px-5 py-2 text-xs font-bold text-[#1a1206] disabled:opacity-60"
                onClick={() => { void confirmMerge(); }}>
                {mergeBusy ? ml.loading : ml.confirm}
              </button>
            </div>
          </div>
        </div>
      )}
      {deleteTarget && (
        <div className="fixed inset-0 z-[80] flex items-center justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={() => { if (!deleteBusy) setDeleteTarget(null); }}>
          <div role="alertdialog" aria-modal="true" aria-label={dl.title}
            className="w-full max-w-sm rounded-[20px] border border-rose-400/40 bg-card-grad p-5 shadow-lift"
            onClick={(event) => event.stopPropagation()}>
            <h2 className="text-sm font-semibold text-white">{dl.title}</h2>
            <p className="mt-2 text-sm leading-relaxed text-slate-300">
              {fill(dl.body, { name: String(deleteTarget.name || ""), channel: String(deleteTarget.channel || "") })}
            </p>
            {Number(deleteTarget.siblings) > 1 && (
              <p className="mt-2 text-sm leading-relaxed text-slate-400">{dl.siblings}</p>
            )}
            {deleteNote && <p className="mt-2 text-xs text-rose-300">{deleteNote}</p>}
            <div className="mt-5 flex justify-end gap-2">
              <button type="button" disabled={deleteBusy}
                className="rounded-full border border-[rgba(216,180,106,.35)] px-4 py-2 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)] disabled:opacity-60"
                onClick={() => setDeleteTarget(null)}>{dl.cancel}</button>
              <button type="button" disabled={deleteBusy}
                className="rounded-full bg-rose-500 px-5 py-2 text-xs font-bold text-white transition hover:bg-rose-400 disabled:opacity-60"
                onClick={() => { void deleteContact(); }}>
                {deleteBusy ? dl.working : dl.confirm}
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}
