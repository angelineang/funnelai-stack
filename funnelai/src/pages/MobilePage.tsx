import { useCallback, useEffect, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { PwaPanel } from "../components/PwaPanel";
import { WalletPanel } from "../components/WalletPanel";
import type { Page } from "../lib/types";
import { SkeletonRows } from "../components/Skeleton";
import { api } from "../lib/api";
import { badgeLabel, pwaCopy, setAppBadge } from "../lib/pwa";
import type { Lang } from "../lib/types";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.55)] px-3 py-1.5 text-xs font-bold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)] disabled:opacity-50";
const rejectBtn = "rounded-full border border-rose-400/60 px-4 py-2 text-sm font-bold text-rose-200 transition hover:bg-rose-500/15 disabled:opacity-50";

type BookingAction = { row: any; kind: "approve" | "reject" };

function timeLabel(value: unknown): string {
  if (!value) return "";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString(undefined, {
    day: "numeric", month: "short", hour: "numeric", minute: "2-digit"
  });
}

function slotLabel(row: any): string {
  if (row.slotStart) return timeLabel(row.slotStart);
  const preferred = [row.preferredDate, row.preferredTime].filter(Boolean).join(" ");
  return preferred || timeLabel(row.createdAt);
}


const mobileLabels: Record<string, Record<string, string>> = {
  en: { inbox: "Inbox", bookings: "Bookings", scan: "Scan", more: "More", all: "All", handoverOnly: "Needs human", today: "Today", pending: "Pending", dashboard: "Dashboard", chatbot: "Chatbot", calendar: "Booking calendar", crm: "CRM", promo: "Promo event", wallet: "Wallet", payments: "Payments", social: "Social Publisher", analytics: "Analytics", settings: "Settings & Billing", openFull: "Open full page" },
  ms: { inbox: "Inbox", bookings: "Tempahan", scan: "Imbas", more: "Lagi", all: "Semua", handoverOnly: "Perlu manusia", today: "Hari ini", pending: "Menunggu", dashboard: "Dashboard", chatbot: "Chatbot", calendar: "Kalendar tempahan", crm: "CRM", promo: "Promo", wallet: "Wallet", payments: "Pembayaran", social: "Social Publisher", analytics: "Analitik", settings: "Tetapan & Bil", openFull: "Buka halaman penuh" },
  zh: { inbox: "收件箱", bookings: "预约", scan: "扫码", more: "更多", all: "全部", handoverOnly: "需人工", today: "今天", pending: "待确认", dashboard: "仪表板", chatbot: "聊天机器人", calendar: "预约日历", crm: "CRM", promo: "促销活动", wallet: "钱包", payments: "付款", social: "社交发布", analytics: "数据分析", settings: "设置与账单", openFull: "打开完整页面" }
};

function NavIcon({ tab }: { tab: string }) {
  const path = tab === "inbox"
    ? "M4 5h16v11H8l-4 4V5z"
    : tab === "bookings"
      ? "M5 5h14v15H5zM5 10h14M9 3v4M15 3v4"
      : tab === "scan"
        ? "M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M4 12h16"
        : "M5 12h.01M12 12h.01M19 12h.01";
  return (
    <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={path} />
    </svg>
  );
}

function FilterDropdown({ value, options, onChange, label }: {
  value: string;
  options: Array<{ id: string; label: string; count?: number }>;
  onChange: (id: string) => void;
  label: string;
}) {
  const [open, setOpen] = useState(false);
  const active = options.find((o) => o.id === value) || options[0];
  return (
    <div className="relative">
      <button type="button" aria-label={label} aria-haspopup="listbox" aria-expanded={open}
        onClick={() => setOpen(!open)}
        className="flex h-9 w-full items-center justify-between gap-2 rounded-full border border-[rgba(216,180,106,.35)] bg-[#0f1a31] px-3 text-xs font-semibold text-slate-200">
        <span className="truncate">{active.label}{active.count != null ? " " + active.count : ""}</span>
        <span aria-hidden="true">▾</span>
      </button>
      {open && (
        <>
          <button type="button" aria-label="Close" className="fixed inset-0 z-20 cursor-default" onClick={() => setOpen(false)} />
          <div role="listbox" className="absolute left-0 z-30 mt-1 w-full overflow-hidden rounded-xl border border-[rgba(216,180,106,.35)] bg-[#0b1220] p-1 shadow-xl">
            {options.map((option) => (
              <button key={option.id} type="button" role="option" aria-selected={value === option.id}
                onClick={() => { onChange(option.id); setOpen(false); }}
                className={"flex w-full items-center justify-between rounded-lg px-2.5 py-2 text-left text-xs hover:bg-[rgba(216,180,106,.12)] "
                  + (value === option.id ? "bg-[rgba(216,180,106,.16)] font-bold text-[#f1dba4]" : "text-slate-200")}>
                <span className="truncate">{option.label}</span>
                <span className="flex shrink-0 items-center gap-2 text-slate-400">
                  {option.count != null ? option.count : ""}
                  {value === option.id && <span aria-hidden="true" className="text-[#f1dba4]">✓</span>}
                </span>
              </button>
            ))}
          </div>
        </>
      )}
    </div>
  );
}

/**
 * Mobile home for the installed PWA: badge counts, quick-reply inbox
 * (handover first, one-tap canned replies + free text via the existing
 * staff-reply endpoint) and bookings today with team-confirm actions.
 */
export function MobilePage({ company, lang, onNavigate }: { company: string; lang: Lang; onNavigate?: (page: Page) => void }) {
  const m = mobileLabels[lang] || mobileLabels.en;
  const c = pwaCopy(lang);
  const [tab, setTab] = useRememberedTab("mobileTab",
    (() => { try { const t = new URLSearchParams(window.location.search).get("tab"); return t === "bookings" || t === "scan" || t === "more" ? t : "inbox"; } catch { return "inbox"; } })(),
    ["inbox", "bookings", "scan", "more"] as const);
  const [inboxFilter, setInboxFilter] = useState("all");
  const [bookingFilter, setBookingFilter] = useState("all");
  const [data, setData] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState("");
  const [selected, setSelected] = useState("");
  const [reply, setReply] = useState("");
  const [busy, setBusy] = useState("");
  const [message, setMessage] = useState("");
  const [action, setAction] = useState<BookingAction | null>(null);
  const [hiddenIds, setHiddenIds] = useState<number[]>([]);

  const refresh = useCallback(async () => {
    try {
      const body = await api("/api/pwa/" + company);
      setData(body);
      setError("");
      const total = Number(body && body.badges && body.badges.total || 0);
      setAppBadge(total);
    } catch (err) {
      setError(err instanceof Error ? err.message : c.loadError);
    } finally {
      setInitialLoading(false);
    }
  }, [company, c.loadError]);

  useEffect(() => {
    setData(null);
    setInitialLoading(true);
  }, [company]);

  useEffect(() => {
    void refresh();
    const timer = window.setInterval(() => { void refresh(); }, 30000);
    return () => window.clearInterval(timer);
  }, [refresh]);

  const badges = (data && data.badges) || {};
  const inbox: any[] = Array.isArray(data && data.inbox) ? data.inbox : [];
  const today: any[] = data && data.bookings && Array.isArray(data.bookings.today)
    ? data.bookings.today : [];
  const pending: any[] = (data && data.bookings && Array.isArray(data.bookings.pending)
    ? data.bookings.pending : []).filter((row: any) => !hiddenIds.includes(Number(row.id)));
  const channelOf = (row: any) => String(row.channel || "").toLowerCase();
  const inboxChannels = Array.from(new Set(inbox.map(channelOf).filter(Boolean)));
  const visibleInbox = inbox.filter((row) => inboxFilter === "all"
    || (inboxFilter === "handover" ? row.handover : channelOf(row) === inboxFilter));
  const selectedRow = inbox.find((row) => row.waUser === selected) || null;

  async function sendReply() {
    const text = reply.trim();
    if (!selectedRow || !text || busy) return;
    setBusy("reply");
    setError("");
    setMessage("");
    try {
      await api("/api/inbox/" + company + "/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selectedRow.waUser, text })
      });
      setReply("");
      setMessage(c.sent);
      void refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : c.loadError);
    } finally {
      setBusy("");
    }
  }

  async function actBooking() {
    if (!action || busy) return;
    const id = Number(action.row.id);
    const kind = action.kind;
    setBusy("booking-" + id);
    setError("");
    setMessage("");
    try {
      // Same endpoints as CRM: confirm/reject updates the booking (CRM +
      // calendar/Google sync in confirmByTeam) and messages the customer
      // in their own channel. Calendar-only confirm does not notify.
      await api("/api/bookings/" + company + "/" + id + "/" + (kind === "approve" ? "confirm" : "reject"),
        { method: "POST" });
      setHiddenIds((ids) => ids.includes(id) ? ids : [...ids, id]);
      setAction(null);
      setMessage(kind === "approve" ? c.confirmed : c.rejected);
      void refresh();
    } catch (err) {
      setAction(null);
      setError(err instanceof Error ? err.message : c.loadError);
      void refresh();
    } finally {
      setBusy("");
    }
  }

  const navTabs = [
    { id: "inbox" as const, label: m.inbox, badge: Number(badges.handover || 0) },
    { id: "bookings" as const, label: m.bookings, badge: Number(badges.pendingBookings || 0) },
    { id: "scan" as const, label: m.scan, badge: 0 },
    { id: "more" as const, label: m.more, badge: 0 }
  ];
  const tabTitle = navTabs.find((item) => item.id === tab)?.label || m.inbox;

  return (
    <section className="mx-auto w-full max-w-3xl pb-[calc(6rem+env(safe-area-inset-bottom,0px))]">
      <div className="flex items-center justify-between gap-3">
        <h1 className="font-display text-3xl leading-none text-[#f4eee2]">{tabTitle}</h1>
        <button type="button" className={ghostBtn} onClick={() => { void refresh(); }}>
          {c.refresh}
        </button>
      </div>

      {error && (
        <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-red-300">
          <span>{error}</span>
          <button type="button" className={ghostBtn} onClick={() => { if (!data) setInitialLoading(true); void refresh(); }}>
            {(c as any).retry || c.refresh}
          </button>
        </p>
      )}
      {message && <p className="mt-3 text-sm text-emerald-300">{message}</p>}
      {initialLoading && !data && !error && <SkeletonRows count={4} className="mt-4" />}

      {tab === "inbox" && data && (
        <div className="mt-3 space-y-2">
          <FilterDropdown label={m.inbox} value={inboxFilter} onChange={setInboxFilter}
            options={[
              { id: "all", label: m.all, count: inbox.length },
              { id: "handover", label: m.handoverOnly, count: inbox.filter((row) => row.handover).length },
              ...inboxChannels.map((channel) => ({
                id: channel,
                label: channel.charAt(0).toUpperCase() + channel.slice(1),
                count: inbox.filter((row) => channelOf(row) === channel).length
              }))
            ]} />
          {visibleInbox.length === 0 && (
            <div className="rounded-[16px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-4 text-center text-sm text-slate-400">
              {c.noInbox}
            </div>
          )}
          {visibleInbox.map((row) => {
            const open = selected === row.waUser;
            return (
              <div key={row.waUser}
                className={"rounded-[20px] border bg-card-grad shadow-card " + (row.handover
                  ? "border-[rgba(216,180,106,.6)]" : "border-[rgba(216,180,106,.18)]")}>
                <button type="button" className="flex w-full items-start gap-2.5 p-3 text-left"
                  aria-expanded={open}
                  onClick={() => { setSelected(open ? "" : row.waUser); setReply(""); }}>
                  <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full border border-[rgba(216,180,106,.4)] bg-[#0b1426] font-display text-base text-[#f1dba4]">
                    {String(row.name || "?").trim().charAt(0).toUpperCase() || "?"}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="flex flex-wrap items-center gap-2">
                      <span className="truncate text-sm font-bold text-slate-100">{row.name}</span>
                      <span className="rounded-full bg-slate-800 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-slate-300">
                        {row.channel}
                      </span>
                      {row.handover && (
                        <span className="rounded-full bg-gold-grad px-2 py-0.5 text-[10px] font-bold uppercase tracking-wide text-[#1a1206]">
                          {c.handoverBadge}
                        </span>
                      )}
                    </span>
                    {row.snippet && (
                      <span className="mt-0.5 block truncate text-sm text-slate-400">{row.snippet}</span>
                    )}
                    <span className="mt-0.5 block text-xs text-slate-500">{timeLabel(row.lastMessageAt)}</span>
                  </span>
                </button>
                {open && (
                  <div className="border-t border-slate-800 p-3 pt-2.5">
                    <p className="text-xs font-semibold uppercase tracking-[0.14em] text-[#d8b46a]">{c.quickReply}</p>
                    <div className="mt-2 flex flex-wrap gap-2">
                      {c.quickReplies.map((text) => (
                        <button key={text} type="button" className={ghostBtn}
                          onClick={() => setReply(text)}>
                          {text}
                        </button>
                      ))}
                    </div>
                    <div className="mt-3 flex items-end gap-2">
                      <textarea
                        value={reply}
                        onChange={(event) => setReply(event.target.value)}
                        placeholder={c.replyPlaceholder}
                        rows={2}
                        className="min-w-0 flex-1 rounded-2xl border border-slate-700 bg-[#0b1426] px-3 py-2 text-sm text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none"
                      />
                      <button type="button" className={goldBtn}
                        disabled={!reply.trim() || busy !== ""}
                        onClick={() => { void sendReply(); }}>
                        {c.send}
                      </button>
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      {tab === "bookings" && data && (
        <div className="mt-3 space-y-4">
          <FilterDropdown label={m.bookings} value={bookingFilter} onChange={setBookingFilter}
            options={[
              { id: "all", label: m.all, count: today.length + pending.length },
              { id: "pending", label: m.pending, count: pending.length },
              { id: "today", label: m.today, count: today.length }
            ]} />
          {(bookingFilter === "all" || bookingFilter === "today") && (
          <div>
            <h2 className="text-sm font-bold uppercase tracking-[0.14em] text-[#d8b46a]">{c.todayTitle}</h2>
            <div className="mt-2 space-y-2">
              {today.length === 0 && (
                <div className="rounded-[16px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-4 text-center text-sm text-slate-400">
                  {c.noBookings}
                </div>
              )}
              {today.map((row) => (
                <BookingRow key={"today-" + row.id} row={row} c={c} busy={busy}
                  onAction={(kind) => setAction({ row, kind })} />
              ))}
            </div>
          </div>
          )}
          {(bookingFilter === "all" || bookingFilter === "pending") && (
          <div>
            <h2 className="text-sm font-bold uppercase tracking-[0.14em] text-[#d8b46a]">{c.pendingTitle}</h2>
            <div className="mt-2 space-y-2">
              {pending.length === 0 && (
                <div className="rounded-[16px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-4 text-center text-sm text-slate-400">
                  {c.noPending}
                </div>
              )}
              {pending.map((row) => (
                <BookingRow key={"pending-" + row.id} row={row} c={c} busy={busy}
                  onAction={(kind) => setAction({ row, kind })} />
              ))}
            </div>
          </div>
          )}
        </div>
      )}

      {tab === "scan" && (
        <div className="mt-3">
          <WalletPanel company={company} lang={lang} compact />
        </div>
      )}

      {tab === "more" && (
        <div className="mt-3 space-y-4">
          <div className="grid grid-cols-2 gap-2">
            {([
              ["dashboard", m.dashboard], ["child", m.chatbot], ["calendar", m.calendar],
              ["crm", m.crm], ["promoSchedule", m.promo], ["wallet", m.wallet],
              ["payments", m.payments], ["social", m.social], ["analytics", m.analytics],
              ["billing", m.settings]
            ] as Array<[Page, string]>).map(([page, label]) => (
              <button key={page} type="button" disabled={!onNavigate}
                onClick={() => onNavigate && onNavigate(page)}
                className="rounded-[16px] border border-[rgba(216,180,106,.25)] bg-card-grad p-3 text-left shadow-card disabled:opacity-50">
                <span className="block text-sm font-bold text-slate-100">{label}</span>
                <span className="mt-0.5 block text-[11px] text-slate-500">{m.openFull} ›</span>
              </button>
            ))}
          </div>
          <PwaPanel company={company} lang={lang} />
        </div>
      )}

      {action && (
        <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/70 p-4 sm:items-center"
          role="dialog" aria-modal="true"
          aria-label={action.kind === "approve" ? c.approveTitle : c.rejectTitle}
          onClick={() => { if (!busy) setAction(null); }}>
          <div className="w-full max-w-md rounded-[24px] border border-[rgba(216,180,106,.45)] bg-[#0b1426] p-5 shadow-card"
            onClick={(event) => event.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <h2 className="font-display text-2xl text-[#f4eee2]">
                {action.kind === "approve" ? c.approveTitle : c.rejectTitle}
              </h2>
              <button type="button" aria-label={c.cancel} disabled={busy !== ""}
                className="rounded-full border border-[rgba(216,180,106,.55)] px-2.5 py-1 text-sm font-bold text-[#f1dba4] disabled:opacity-50"
                onClick={() => setAction(null)}>×</button>
            </div>
            <p className="mt-3 text-sm font-bold text-slate-100">
              {action.row.name || action.row.phone || action.row.waUser}
              {action.row.treatment ? <span className="font-semibold text-slate-300"> · {action.row.treatment}</span> : null}
            </p>
            <p className="mt-1 text-sm text-[#f1dba4]">{slotLabel(action.row)}</p>
            <p className="mt-3 text-sm text-slate-400">
              {action.kind === "approve" ? c.approveNote : c.rejectNote}
            </p>
            <div className="mt-5 flex flex-wrap justify-end gap-2">
              <button type="button" className={ghostBtn + " px-4 py-2 text-sm"} disabled={busy !== ""}
                onClick={() => setAction(null)}>{c.cancel}</button>
              <button type="button" disabled={busy !== ""}
                className={action.kind === "approve" ? goldBtn : rejectBtn}
                onClick={() => { void actBooking(); }}>
                {busy ? c.working : action.kind === "approve" ? c.approve : c.reject}
              </button>
            </div>
          </div>
        </div>
      )}

      <nav aria-label={c.mobile}
        className="fixed inset-x-0 bottom-0 z-40 border-t border-[rgba(216,180,106,.25)] bg-[rgba(6,11,22,.96)] pb-[env(safe-area-inset-bottom,0px)] backdrop-blur">
        <div className="mx-auto grid max-w-3xl grid-cols-4">
          {navTabs.map((item) => (
            <button key={item.id} type="button" aria-current={tab === item.id ? "page" : undefined}
              onClick={() => setTab(item.id)}
              className={"relative flex min-h-[3.5rem] flex-col items-center justify-center gap-0.5 px-1 py-2 text-[11px] font-semibold "
                + (tab === item.id ? "text-[#f1dba4]" : "text-slate-400")}>
              <NavIcon tab={item.id} />
              <span>{item.label}</span>
              {item.badge > 0 && (
                <span className="absolute right-[calc(50%-1.4rem)] top-1 rounded-full bg-red-600 px-1.5 py-px text-[10px] font-bold text-white">
                  {badgeLabel(item.badge)}
                </span>
              )}
              {tab === item.id && <span aria-hidden="true" className="absolute inset-x-6 top-0 h-0.5 rounded-full bg-gold-grad" />}
            </button>
          ))}
        </div>
      </nav>
    </section>
  );
}

function BookingRow({ row, c, busy, onAction }: {
  row: any;
  c: ReturnType<typeof pwaCopy>;
  busy: string;
  onAction: (kind: "approve" | "reject") => void;
}) {
  const pending = row.status === "SENT_TO_RECEPTIONIST";
  return (
    <div className={"flex flex-wrap items-center gap-2 rounded-[16px] border bg-card-grad p-3 shadow-card "
      + (pending ? "border-[rgba(216,180,106,.6)]" : "border-[rgba(216,180,106,.18)]")}>
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-bold text-slate-100">
          {row.name || row.phone || row.waUser}
          {row.treatment ? <span className="font-semibold text-slate-300"> · {row.treatment}</span> : null}
        </p>
        <p className="mt-0.5 text-sm text-[#f1dba4]">{slotLabel(row)}</p>
        <p className="mt-0.5 text-xs text-slate-500">
          {pending ? c.pendingTitle : c.confirmed}
          {row.phone ? " · " + row.phone : ""}
        </p>
      </div>
      {pending && (
        <div className="flex shrink-0 flex-wrap gap-2">
          <button type="button" className={goldBtn} disabled={busy !== ""}
            onClick={() => onAction("approve")}>
            {c.approve}
          </button>
          <button type="button" className={rejectBtn} disabled={busy !== ""}
            onClick={() => onAction("reject")}>
            {c.reject}
          </button>
        </div>
      )}
    </div>
  );
}
