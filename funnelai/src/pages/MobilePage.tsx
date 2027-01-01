import { useCallback, useEffect, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { PwaPanel } from "../components/PwaPanel";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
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

/**
 * Mobile home for the installed PWA: badge counts, quick-reply inbox
 * (handover first, one-tap canned replies + free text via the existing
 * staff-reply endpoint) and bookings today with team-confirm actions.
 */
export function MobilePage({ company, lang }: { company: string; lang: Lang }) {
  const c = pwaCopy(lang);
  const [tab, setTab] = useRememberedTab("mobileTab",
    (() => { try { return new URLSearchParams(window.location.search).get("tab") === "bookings" ? "bookings" : "inbox"; } catch { return "inbox"; } })(),
    ["inbox", "bookings"] as const);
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

  const badgeCards = [
    { label: c.handover, count: Number(badges.handover || 0), target: "inbox" as const },
    { label: c.pendingTitle, count: Number(badges.pendingBookings || 0), target: "bookings" as const },
    { label: c.bookingsTab, count: Number(badges.bookingsToday || 0), target: "bookings" as const }
  ];

  return (
    <section className="mx-auto w-full max-w-3xl">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="font-display text-4xl leading-none text-[#f4eee2] sm:text-5xl">{c.mobile}</h1>
          <div className="mt-3 h-px w-24 bg-gold-grad" aria-hidden="true" />
        </div>
        <button type="button" className={ghostBtn} onClick={() => { void refresh(); }}>
          {c.refresh}
        </button>
      </div>

      {initialLoading && !data ? (
        <SkeletonCards count={3} gridClassName="mt-4 grid grid-cols-3 gap-2 sm:gap-3" />
      ) : (
      <div className="mt-4 grid grid-cols-3 gap-2 sm:gap-3">
        {badgeCards.map((card) => (
          <button key={card.label} type="button" onClick={() => setTab(card.target)}
            className="rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-3 text-left shadow-card transition hover:border-[rgba(216,180,106,.55)] sm:p-4">
            <span className="block font-display text-3xl text-[#f1dba4]">
              {badgeLabel(card.count) || "0"}
            </span>
            <span className="mt-1 block text-xs font-semibold text-slate-300">{card.label}</span>
          </button>
        ))}
      </div>
      )}

      <div className="mt-4 flex gap-2" role="tablist" aria-label={c.mobile}>
        <button type="button" role="tab" aria-selected={tab === "inbox"}
          className={tab === "inbox" ? goldBtn : ghostBtn + " px-4 py-2 text-sm"}
          onClick={() => setTab("inbox")}>
          {c.inboxTab}
          {Number(badges.handover || 0) > 0 && (
            <span className="ml-2 rounded-full bg-[#1a1206]/15 px-1.5 text-xs font-bold">
              {badgeLabel(Number(badges.handover))}
            </span>
          )}
        </button>
        <button type="button" role="tab" aria-selected={tab === "bookings"}
          className={tab === "bookings" ? goldBtn : ghostBtn + " px-4 py-2 text-sm"}
          onClick={() => setTab("bookings")}>
          {c.bookingsTab}
          {Number(badges.pendingBookings || 0) > 0 && (
            <span className="ml-2 rounded-full bg-[#1a1206]/15 px-1.5 text-xs font-bold">
              {badgeLabel(Number(badges.pendingBookings))}
            </span>
          )}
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
        <div className="mt-4 space-y-2">
          {inbox.length === 0 && (
            <div className="rounded-[20px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-6 text-center text-sm text-slate-400">
              {c.noInbox}
            </div>
          )}
          {inbox.map((row) => {
            const open = selected === row.waUser;
            return (
              <div key={row.waUser}
                className={"rounded-[20px] border bg-card-grad shadow-card " + (row.handover
                  ? "border-[rgba(216,180,106,.6)]" : "border-[rgba(216,180,106,.18)]")}>
                <button type="button" className="flex w-full items-start gap-3 p-4 text-left"
                  aria-expanded={open}
                  onClick={() => { setSelected(open ? "" : row.waUser); setReply(""); }}>
                  <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-[rgba(216,180,106,.4)] bg-[#0b1426] font-display text-lg text-[#f1dba4]">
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
                  <div className="border-t border-slate-800 p-4 pt-3">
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
        <div className="mt-4 space-y-5">
          <div>
            <h2 className="text-sm font-bold uppercase tracking-[0.14em] text-[#d8b46a]">{c.todayTitle}</h2>
            <div className="mt-2 space-y-2">
              {today.length === 0 && (
                <div className="rounded-[20px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-6 text-center text-sm text-slate-400">
                  {c.noBookings}
                </div>
              )}
              {today.map((row) => (
                <BookingRow key={"today-" + row.id} row={row} c={c} busy={busy}
                  onAction={(kind) => setAction({ row, kind })} />
              ))}
            </div>
          </div>
          <div>
            <h2 className="text-sm font-bold uppercase tracking-[0.14em] text-[#d8b46a]">{c.pendingTitle}</h2>
            <div className="mt-2 space-y-2">
              {pending.length === 0 && (
                <div className="rounded-[20px] border border-dashed border-[rgba(216,180,106,.3)] bg-card-grad p-6 text-center text-sm text-slate-400">
                  {c.noPending}
                </div>
              )}
              {pending.map((row) => (
                <BookingRow key={"pending-" + row.id} row={row} c={c} busy={busy}
                  onAction={(kind) => setAction({ row, kind })} />
              ))}
            </div>
          </div>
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

      <div className="mt-6">
        <PwaPanel company={company} lang={lang} />
      </div>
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
    <div className={"flex flex-wrap items-center gap-3 rounded-[20px] border bg-card-grad p-4 shadow-card "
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
