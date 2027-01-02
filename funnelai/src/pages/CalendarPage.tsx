import { useEffect, useMemo, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
import { SkeletonCards } from "../components/Skeleton";

const DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const card = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-card sm:p-5";
const input = "rounded-lg border border-slate-700 bg-[#0d1424] px-3 py-2 text-sm text-slate-100";
const timeInput = "w-full min-w-0 rounded-lg border border-slate-700 bg-[#0d1424] px-1.5 py-1.5 text-[13px] text-slate-100";
const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold disabled:opacity-50";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-amber-100 disabled:opacity-50";

function isoDate(d: Date) {
  return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-" + String(d.getDate()).padStart(2, "0");
}
function fmtTime(iso: string) {
  return new Date(iso).toLocaleTimeString("en-MY", { hour: "numeric", minute: "2-digit", timeZone: "Asia/Kuala_Lumpur" });
}
function fmtDay(iso: string) {
  return new Date(iso + "T00:00:00").toLocaleDateString("en-MY", { weekday: "short", day: "numeric", month: "short" });
}


function Popout({ title, onClose, wide, children }: { title: string; onClose: () => void; wide?: boolean; children: any }) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") onClose(); };
    document.addEventListener("keydown", onKey);
    const prev = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => { document.removeEventListener("keydown", onKey); document.body.style.overflow = prev; };
  }, [onClose]);
  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-slate-950/70 p-0 backdrop-blur-sm sm:items-center sm:p-4" onClick={onClose}>
      <div role="dialog" aria-modal="true" aria-label={title}
        className={"relative max-h-[92vh] w-full overflow-y-auto rounded-t-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-4 shadow-lift sm:rounded-[20px] sm:p-5 " + (wide ? "max-w-3xl" : "max-w-lg")}
        onClick={(e) => e.stopPropagation()}>
        <button aria-label="Close" className="absolute right-4 top-4 flex h-8 w-8 items-center justify-center rounded-full border border-[rgba(216,180,106,.45)] text-amber-100" onClick={onClose}>×</button>
        <h3 className="font-display pr-10 text-xl text-ivory">{title}</h3>
        <div className="mt-3">{children}</div>
      </div>
    </div>
  );
}

export function CalendarPage({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [events, setEvents] = useState<any[]>([]);
  const [slots, setSlots] = useState<string[]>([]);
  const [slotDetails, setSlotDetails] = useState<any[]>([]);
  const [slotBranch, setSlotBranch] = useState("");
  const [roster, setRoster] = useState<any>(null);
  const [shiftEdit, setShiftEdit] = useState<any>(null);
  const [capacityOverride, setCapacityOverride] = useState({ date: "", capacity: 1, branchId: "", serviceId: "", note: "" });
  const [monthOpen, setMonthOpen] = useState(false);
  const [monthCursor, setMonthCursor] = useState(() => isoDate(new Date()).slice(0, 7));
  const [monthData, setMonthData] = useState<any>(null);
  const [monthBusy, setMonthBusy] = useState(false);
  const [view, setView] = useRememberedTab("calendarView", "week", ["day", "week"] as const);
  const [section, setSection] = useRememberedTab("calendarSection", "calendar", ["calendar", "settings", "services", "roster"] as const);
  const [popout, setPopout] = useState<string | null>(null);
  const [anchor, setAnchor] = useState(isoDate(new Date()));
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [selected, setSelected] = useState<any>(null);
  const [rescheduleAt, setRescheduleAt] = useState("");
  const [svcForm, setSvcForm] = useState({ name: "", durationMinutes: 60, bufferMinutes: 0, priceRm: "", capacityPerSlot: "", branchId: "" });
  const [resForm, setResForm] = useState({ name: "", kind: "staff", branchId: "", serviceIds: [] as number[] });
  const [blackout, setBlackout] = useState({ startAt: "", endAt: "", reason: "" });
  const [manual, setManual] = useState({ name: "", phone: "", treatment: "", startAt: "", serviceId: "", resourceId: "", branchId: "", overrideCapacity: false });
  const [rescheduleOverride, setRescheduleOverride] = useState(false);
  const [slotService, setSlotService] = useState("");
  const [slotResource, setSlotResource] = useState("");
  const [hoursDraft, setHoursDraft] = useState<any[]>([]);
  const [hoursSaved, setHoursSaved] = useState<any[]>([]);
  const [settingsDraft, setSettingsDraft] = useState<any>(null);
  const [settingsSaved, setSettingsSaved] = useState<any>(null);
  const busyRef = useRef(false);
  const draftCompanyRef = useRef("");
  const forceDraftRef = useRef(true);

  const range = useMemo(() => {
    const start = new Date(anchor + "T00:00:00");
    if (view === "week") {
      const dow = (start.getDay() + 6) % 7;
      start.setDate(start.getDate() - dow);
    }
    const days = view === "week" ? 7 : 1;
    const list: string[] = [];
    for (let i = 0; i < days; i++) {
      const d = new Date(start);
      d.setDate(start.getDate() + i);
      list.push(isoDate(d));
    }
    return list;
  }, [anchor, view]);

  async function load() {
    try {
      const overview = await api("/api/calendar/" + company);
      setData(overview);
      const biz = (draftCompanyRef.current !== company || forceDraftRef.current)
        ? (overview.hours || []) : null;
      if (biz) {
      const bizRows = biz.filter((h: any) => !h.resourceId)
        .map((h: any) => ({ dayOfWeek: h.dayOfWeek, openTime: h.openTime, closeTime: h.closeTime, closed: !!h.closed,
          breakStartTime: h.breakStartTime || "", breakEndTime: h.breakEndTime || "",
          capacityPerSlot: h.capacityPerSlot == null ? "" : h.capacityPerSlot }));
      setHoursDraft(bizRows);
      setHoursSaved(JSON.parse(JSON.stringify(bizRows)));
      const branchCapacities: Record<string, string> = {};
      (overview.branches || []).forEach((b: any) => { branchCapacities[String(b.id)] = b.capacityPerSlot == null ? "" : String(b.capacityPerSlot); });
      const settings = { slotMinutes: overview.slotMinutes, bufferMinutes: overview.bufferMinutes,
        reminderHours: overview.reminderHours, holdHours: overview.holdHours,
        capacityPerSlot: overview.capacityPerSlot == null ? "" : overview.capacityPerSlot,
        bookingFlowMode: overview.enabled ? (overview.bookingFlowMode || "AUTO_BOOK_IF_AVAILABLE") : "OFF",
        branchCapacities };
      setSettingsDraft(settings);
      setSettingsSaved(JSON.parse(JSON.stringify(settings)));
      draftCompanyRef.current = company;
      forceDraftRef.current = false;
      }
      const from = new Date(range[0] + "T00:00:00+08:00").toISOString();
      const toDate = new Date(range[range.length - 1] + "T00:00:00+08:00");
      toDate.setDate(toDate.getDate() + 1);
      const ev = await api("/api/calendar/" + company + "/events?from=" + encodeURIComponent(from) + "&to=" + encodeURIComponent(toDate.toISOString()));
      setEvents(ev.events || []);
      const sl = await api("/api/calendar/" + company + "/slots?date=" + anchor
        + (slotService ? "&serviceId=" + slotService : "") + (slotResource ? "&resourceId=" + slotResource : "")
        + (slotBranch ? "&branchId=" + slotBranch : ""));
      setSlots(sl.slots || []);
      setSlotDetails(sl.slotDetails || []);
      const monday = new Date(anchor + "T00:00:00");
      monday.setDate(monday.getDate() - ((monday.getDay() + 6) % 7));
      const ro = await api("/api/calendar/" + company + "/roster?weekStart=" + isoDate(monday)
        + (slotBranch ? "&branchId=" + slotBranch : ""));
      setRoster(ro);
    } catch (e: any) {
      setError(e.message || "Failed to load calendar");
    }
  }
  useEffect(() => { load(); }, [company, anchor, view, slotService, slotResource, slotBranch]);

  async function loadMonth(month: string) {
    setMonthBusy(true);
    try {
      const data = await api("/api/calendar/" + company + "/month?month=" + month
        + (slotService ? "&serviceId=" + slotService : "")
        + (slotBranch ? "&branchId=" + slotBranch : ""));
      setMonthData(data);
    } catch (e: any) {
      setError(e.message || "Failed to load month");
    } finally {
      setMonthBusy(false);
    }
  }
  useEffect(() => {
    if (monthOpen) loadMonth(monthCursor);
  }, [monthOpen, monthCursor, company, slotService, slotBranch]);

  function shiftPeriod(dir: 1 | -1) {
    const d = new Date(anchor + "T00:00:00");
    d.setDate(d.getDate() + dir * (view === "week" ? 7 : 1));
    setAnchor(isoDate(d));
  }

  async function run(fn: () => Promise<any>, okMsg: string) {
    if (busyRef.current) return;
    busyRef.current = true;
    setBusy(true); setError("");
    try {
      await fn();
      forceDraftRef.current = true;
      setNote(okMsg);
      setSelected(null);
      setPopout(null);
      await load();
    } catch (e: any) {
      setError(e.message || "Failed");
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  if (!data) {
    return (
      <div className="mx-auto max-w-7xl space-y-5">
        <div>
          <h1 className="font-display text-3xl text-ivory">{t.calendar || "Booking calendar"}</h1>
        </div>
        {error
          ? <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}</div>
          : <SkeletonCards count={7} gridClassName="grid gap-3 md:grid-cols-7" />}
      </div>
    );
  }
  const google = data.google || {};

  return (
    <div className="mx-auto max-w-7xl space-y-5">
      <div>
        <h1 className="font-display text-3xl text-ivory">{t.calendar || "Booking calendar"}</h1>
        <p className="mt-1 text-sm text-slate-400">
          {data.enabled
            ? (data.bookingFlowMode === "TEAM_CONFIRM_FIRST"
              ? "Bot offers real slots with capacity left; a chosen slot is held until your team confirms. Full slots go to your team for an alternative."
              : "Bot auto-books when capacity is available. If the slot is full or clashes, the request goes to your team to confirm an alternative.")
            : "Calendar is off — bot collects preferred day/time and your team confirms. Turn it on to offer real slots."}
        </p>
      </div>
      {error && <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}</div>}
      {note && <div className="rounded-xl border border-[rgba(216,180,106,.4)] bg-[#171204] px-4 py-3 text-sm text-amber-100">{note}</div>}


      <div className="flex flex-wrap items-center gap-2 text-xs">
        <span className={"rounded-full border px-2.5 py-1 font-semibold " + (data.enabled ? "border-emerald-500/40 text-emerald-200" : "border-slate-600 text-slate-300")}>{data.enabled ? "Calendar on" : "Calendar off"}</span>
        <span className="rounded-full border border-slate-700 px-2.5 py-1 text-slate-300">{!data.enabled ? "Off — collect preference only" : data.bookingFlowMode === "TEAM_CONFIRM_FIRST" ? "Team confirm first" : "Auto-book if available"}</span>
        <span className="rounded-full border border-slate-700 px-2.5 py-1 text-slate-300">Google Calendar: {google.connected ? (google.needsReconnect ? "reconnect needed" : "connected") : "not connected"}</span>
        <span className="rounded-full border border-slate-700 px-2.5 py-1 text-slate-300">{(data.services || []).length} service(s) · {(data.resources || []).length} staff/room(s)</span>
        {events.filter((e) => e.status !== "CONFIRMED").length > 0 && (
          <span className="rounded-full border border-amber-500/50 px-2.5 py-1 font-semibold text-amber-200">{events.filter((e) => e.status !== "CONFIRMED").length} held — waiting team</span>
        )}
      </div>

      <div className="flex items-center gap-2 overflow-x-auto pb-1" role="tablist" aria-label="Booking calendar sections">
        {([["calendar", "Calendar"], ["settings", "Settings"], ["services", "Services & staff"], ["roster", "Roster"]] as const).map(([key, label]) => (
          <button key={key} role="tab" aria-selected={section === key}
            className={(section === key ? goldBtn : ghostBtn) + " shrink-0"}
            onClick={() => setSection(key)}>{label}</button>
        ))}
        <button className={goldBtn + " ml-auto shrink-0"} onClick={() => setPopout("manual")}>+ Add booking</button>
      </div>

      {section === "calendar" && (
      <div className={card}>
        <div className="flex flex-wrap items-center gap-3">
          <button className={view === "day" ? goldBtn : ghostBtn} onClick={() => setView("day")}>Day</button>
          <button className={view === "week" ? goldBtn : ghostBtn} onClick={() => setView("week")}>Week</button>
          <button className={ghostBtn} onClick={() => { setMonthCursor(anchor.slice(0, 7)); setMonthOpen(true); }}>Month</button>
          <input type="date" className={input} value={anchor} onChange={(e) => setAnchor(e.target.value)} />
          <button className={ghostBtn} onClick={() => setAnchor(isoDate(new Date()))}>Today</button>
          <span className="ml-auto flex items-center gap-2">
            <button className={ghostBtn + " px-3"} aria-label={view === "week" ? "Previous week" : "Previous day"}
              title={view === "week" ? "Previous week" : "Previous day"} onClick={() => shiftPeriod(-1)}>‹</button>
            <button className={ghostBtn + " px-3"} aria-label={view === "week" ? "Next week" : "Next day"}
              title={view === "week" ? "Next week" : "Next day"} onClick={() => shiftPeriod(1)}>›</button>
            <span className="text-sm text-slate-400">{events.length} booking(s) · amber = held, waiting team confirm</span>
          </span>
        </div>
        <div className={"mt-4 grid gap-2 sm:gap-3 " + (view === "week" ? "grid-cols-2 sm:grid-cols-4 md:grid-cols-7" : "grid-cols-1")}>
          {range.map((day) => (
            <div key={day} className="min-h-[84px] rounded-xl border border-slate-800 bg-[#0d1424] p-2.5 sm:min-h-[120px] sm:p-3">
              <div className="mb-2 text-xs font-bold uppercase tracking-wide text-amber-200">{fmtDay(day)}</div>
              {events.filter((e) => e.startAt && isoDate(new Date(new Date(e.startAt).toLocaleString("en-US", { timeZone: "Asia/Kuala_Lumpur" }))) === day).map((e) => (
                <button key={e.id} onClick={() => { setSelected(e); setRescheduleAt(""); }}
                  className={"mb-2 block w-full rounded-lg border px-2 py-2 text-left text-xs " + (e.status === "CONFIRMED"
                    ? "border-emerald-500/40 bg-emerald-950/40 text-emerald-100"
                    : "border-amber-500/50 bg-amber-950/40 text-amber-100")}>
                  <b>{fmtTime(e.startAt)}</b> {e.treatment || "Appointment"}
                  <span className="block opacity-80">{e.name || e.phone || ""}{e.resourceName ? " · " + e.resourceName : ""}</span>
                  <span className="block opacity-70">{e.status === "CONFIRMED" ? "Confirmed" : "Held — waiting team"}</span>
                </button>
              ))}
            </div>
          ))}
        </div>
        <div className="mt-4 flex flex-wrap items-center gap-2 text-sm">
          <span className="text-slate-400">Free slots {fmtDay(anchor)}:</span>
          <select className={input} value={slotService} onChange={(e) => setSlotService(e.target.value)}>
            <option value="">Any service</option>
            {(data.services || []).map((s: any) => <option key={s.id} value={s.id}>{s.name} ({s.durationMinutes}m)</option>)}
          </select>
          <select className={input} value={slotResource} onChange={(e) => setSlotResource(e.target.value)}>
            <option value="">Any staff/room</option>
            {(data.resources || []).map((r: any) => <option key={r.id} value={r.id}>{r.name}</option>)}
          </select>
          {(data.branches || []).length > 1 && (
            <select className={input} value={slotBranch} onChange={(e) => setSlotBranch(e.target.value)}>
              <option value="">All branches</option>
              {(data.branches || []).map((b: any) => <option key={b.id} value={b.id}>{b.name}</option>)}
            </select>
          )}
          {slots.length === 0
            ? <span className="text-slate-500">{data.enabled ? "No free slots" : "Calendar off"}</span>
            : (slotDetails.length ? slotDetails : slots.map((s) => ({ start: s }))).map((s: any) => (
              <span key={s.start} className="rounded-full border border-emerald-500/40 px-2 py-1 text-xs text-emerald-200">
                {fmtTime(s.start)}{s.remaining != null ? " · " + s.remaining + "/" + s.capacity + " left" : ""}
              </span>))}
        </div>
      </div>

      )}

      {section === "settings" && (
        <div className="grid gap-5 lg:grid-cols-2">
          <div className={card}>
            <h2 className="font-display text-xl text-ivory">Booking settings</h2>
            <p className="mt-2 text-sm text-slate-300">
              {data.enabled ? "Calendar is on — bot offers real slots." : "Calendar is off — bot collects preferred day/time."}
              <span className="block text-slate-400">{!data.enabled ? "Off — collect preference only" : data.bookingFlowMode === "TEAM_CONFIRM_FIRST" ? "Team confirm first" : "Auto-book if capacity is available"} · start every {data.slotMinutes} min · reminder {data.reminderHours}h before · hold {data.holdHours}h</span>
            </p>
            <button className={goldBtn + " mt-3"} onClick={() => setPopout("settings")}>Edit settings</button>
          </div>
          <div className={card}>
            <h2 className="font-display text-xl text-ivory">Working hours</h2>
            <div className="mt-2 space-y-1 text-sm text-slate-300">
              {hoursDraft.map((h: any) => (
                <div key={h.dayOfWeek} className="flex justify-between gap-3">
                  <span className="text-slate-400">{DAYS[h.dayOfWeek - 1]}</span>
                  <span>{h.closed ? "Closed" : (h.openTime || "") + "–" + (h.closeTime || "") + (h.breakStartTime && h.breakEndTime ? " · rest " + h.breakStartTime + "–" + h.breakEndTime : "") + (h.capacityPerSlot !== "" && h.capacityPerSlot != null ? " · cap " + h.capacityPerSlot : "")}</span>
                </div>
              ))}
            </div>
            <button className={goldBtn + " mt-3"} onClick={() => setPopout("hours")}>Edit working hours</button>
          </div>
          <div className={card + " lg:col-span-2"}>
          <h2 className="font-display text-xl text-ivory">Google Calendar</h2>
          {!google.configured && <p className="mt-2 text-sm text-amber-200">{google.note}</p>}
          {google.configured && !google.connected && <p className="mt-2 text-sm text-slate-300">Not connected. Connect Google on Dashboard to push confirmed bookings to Google and block slots when you're busy there.</p>}
          {google.connected && google.needsReconnect && (
            <div role="alert" className="mt-2 rounded-xl border border-amber-500/40 bg-amber-950/40 px-4 py-3 text-sm text-amber-100">
              <p className="font-semibold">{t.googleCalendarExpired || "Google Calendar connection expired \u2014 reconnect Google Calendar to resume sync."}</p>
              <p className="mt-1 text-amber-200/80">
                {google.connectedEmail ? google.connectedEmail + " \u00b7 " : ""}
                {google.lastSyncAt ? (t.googleCalendarLastSync || "Last synced") + " " + new Date(google.lastSyncAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" }) + " \u00b7 " : ""}
                {t.googleCalendarTestingNote || "While Google verification is pending (Testing mode), Google expires connections after about 7 days. Reconnecting restores sync; bookings in AntcoreAI are not affected."}
              </p>
            </div>
          )}
          {google.connected && !google.needsReconnect && (
            <p className="mt-2 text-sm text-emerald-200">Connected{google.connectedEmail ? " as " + (google.connectedName ? google.connectedName + " \u00b7 " : "") + google.connectedEmail : " \u2014 account unknown, reconnect to show which Google account this is"}{google.calendarId ? " \u00b7 " + google.calendarId : ""}
              {google.lastSyncAt ? " \u00b7 last sync " + new Date(google.lastSyncAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" }) : ""}</p>
          )}
          {google.syncError && !google.needsReconnect && (
            <p className="mt-2 text-sm text-rose-300">
              {String(google.syncError).includes("{") || String(google.syncError).includes("<EOL>")
                ? (t.googleCalendarSyncFailed || "Google Calendar sync failed \u2014 try Sync now, or reconnect Google Calendar if it keeps failing.")
                : google.syncError}
            </p>
          )}
          <div className="mt-4 flex flex-wrap gap-2">
            <a href="?page=dashboard#google-calendar-connection" className={ghostBtn + " inline-flex items-center"}>{t.googleManageInDashboard || "Manage in Dashboard"} →</a>
            {google.connected && <>
              {!google.needsReconnect && (
                <button className={goldBtn} disabled={busy} onClick={() => run(() => api("/api/calendar/" + company + "/google/sync", { method: "POST" }), "Google busy times synced")}>Sync now</button>
              )}

            </>}
          </div>

          </div>
        </div>
      )}

      {section === "services" && (
        <div className="grid gap-5 lg:grid-cols-2">
          <div className={card}>
          <h2 className="font-display text-xl text-ivory">Services</h2>
          {(data.services || []).map((s: any) => (
            <div key={s.id} className="mt-2 flex items-center justify-between text-sm text-slate-200">
              <span>{s.name} · {s.durationMinutes}m treatment{s.bufferMinutes ? " + " + s.bufferMinutes + "m buffer" : ""}{s.capacityPerSlot != null ? " · capacity " + s.capacityPerSlot : ""}{s.priceRm ? " · RM" + Number(s.priceRm).toFixed(2) : ""}</span>
              <button className="text-rose-300" onClick={() => run(() => api("/api/calendar/" + company + "/services/" + s.id, { method: "DELETE" }), "Service removed")}>Remove</button>
            </div>
          ))}
            <button className={goldBtn + " mt-3"} onClick={() => setPopout("service")}>+ Add service</button>
          </div>
          <div className={card}>
          <h2 className="font-display text-xl text-ivory">Staff / rooms</h2>
          {(data.resources || []).map((r: any) => (
            <div key={r.id} className="mt-2 flex items-center justify-between text-sm text-slate-200">
              <span>{r.name} · {r.kind}
                {r.branchId ? " · " + ((data.branches || []).find((b: any) => b.id === r.branchId)?.name || "branch") : ""}
                {r.serviceIds?.length ? " · skills: " + r.serviceIds.map((id: number) => (data.services || []).find((x: any) => x.id === id)?.name || id).join(", ") : " · all services"}
              </span>
              <button className="text-rose-300" onClick={() => run(() => api("/api/calendar/" + company + "/resources/" + r.id, { method: "DELETE" }), "Removed")}>Remove</button>
            </div>
          ))}
            <button className={goldBtn + " mt-3"} onClick={() => setPopout("staff")}>+ Add staff / room</button>
          </div>
          <div className={card + " lg:col-span-2"}>
          <h2 className="font-display text-xl text-ivory">Blackout / holiday</h2>
          {(data.blackouts || []).map((b: any) => (
            <div key={b.id} className="mt-2 flex items-center justify-between text-sm text-slate-200">
              <span>{new Date(b.startAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" })} → {new Date(b.endAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" })}{b.reason ? " · " + b.reason : ""}</span>
              <button className="text-rose-300" onClick={() => run(() => api("/api/calendar/" + company + "/blackouts/" + b.id, { method: "DELETE" }), "Blackout removed")}>Remove</button>
            </div>
          ))}
            <button className={goldBtn + " mt-3"} onClick={() => setPopout("blackout")}>+ Add blackout / holiday</button>
          </div>
        </div>
      )}

      {section === "roster" && (<>
      <div className={card}>
        <div className="flex flex-wrap items-center gap-3">
          <div>
            <h2 className="font-display text-xl text-ivory">Staff roster organiser</h2>
            <p className="mt-1 text-sm text-slate-400">
              Week view by staff and branch. Booking capacity is auto-derived from who is rostered,
              skilled for the service, not on leave/break, plus weekday/branch/service/date capacity settings.
            </p>
          </div>
          <span className="ml-auto flex gap-2">
            <button className={ghostBtn} disabled={busy || !roster?.weekStart} onClick={() => {
              const next = new Date(roster.weekStart + "T00:00:00");
              next.setDate(next.getDate() + 7);
              run(() => api("/api/calendar/" + company + "/roster/copy-week", {
                method: "POST", headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ fromWeekStart: roster.weekStart, toWeekStart: isoDate(next) })
              }), "Roster copied to next week");
            }}>Copy week → next week</button>
          </span>
        </div>
        {(roster?.warnings || []).length > 0 && (
          <div className="mt-3 rounded-xl border border-amber-500/40 bg-amber-950/30 px-4 py-3 text-sm text-amber-100">
            <b>Conflict warnings</b>
            <ul className="mt-1 list-disc pl-5">
              {(roster.warnings || []).map((w: string) => <li key={w}>{w}</li>)}
            </ul>
          </div>
        )}
        <div className="mt-4 overflow-x-auto">
          <table className="min-w-[900px] w-full text-sm">
            <thead>
              <tr className="text-left text-xs uppercase tracking-wide text-slate-400">
                <th className="p-2">Staff / room</th>
                {(roster?.capacities || []).map((c: any) => (
                  <th key={c.date} className="p-2">{fmtDay(c.date)}<span className="block normal-case text-amber-200">capacity noon: {c.capacityAtNoon}</span></th>
                ))}
              </tr>
            </thead>
            <tbody>
              {(data.resources || []).filter((r: any) => !slotBranch || !r.branchId || String(r.branchId) === slotBranch).map((r: any) => (
                <tr key={r.id} className="border-t border-slate-800">
                  <td className="p-2 align-top">
                    <b className="text-slate-100">{r.name}</b>
                    <span className="block text-xs text-slate-400">
                      {r.branchId ? ((data.branches || []).find((b: any) => b.id === r.branchId)?.name || "Branch") : "All branches"}
                      {r.serviceIds?.length ? " · " + r.serviceIds.map((id: number) => (data.services || []).find((x: any) => x.id === id)?.name || id).join(", ") : " · all services"}
                    </span>
                  </td>
                  {(roster?.capacities || []).map((c: any) => {
                    const shift = (roster.shifts || []).find((x: any) => x.resourceId === r.id && x.date === c.date);
                    const dow = ((new Date(c.date + "T00:00:00").getDay() + 6) % 7) + 1;
                    const weekly = (data.hours || []).find((h: any) => h.resourceId === r.id && h.dayOfWeek === dow)
                      || (data.hours || []).find((h: any) => !h.resourceId && !h.branchId && h.dayOfWeek === dow);
                    const closed = shift ? shift.closed : weekly?.closed;
                    const open = shift?.openTime || weekly?.openTime || "10:00";
                    const close = shift?.closeTime || weekly?.closeTime || "18:00";
                    const breakStart = shift?.breakStartTime || weekly?.breakStartTime || "";
                    const breakEnd = shift?.breakEndTime || weekly?.breakEndTime || "";
                    return (
                      <td key={c.date} className="p-1 align-top">
                        <button type="button" className={"w-full rounded-xl border px-2 py-2 text-left text-xs " + (closed
                          ? "border-rose-500/40 bg-rose-950/30 text-rose-100"
                          : "border-emerald-500/30 bg-emerald-950/20 text-emerald-100")}
                          onClick={() => setShiftEdit({
                            id: shift?.id || null, resourceId: r.id, resourceName: r.name, date: c.date,
                            branchId: shift?.branchId || r.branchId || "", closed: !!closed,
                            openTime: open, closeTime: close, breakStartTime: breakStart, breakEndTime: breakEnd,
                            note: shift?.note || ""
                          })}>
                          {closed ? (shift ? "Leave / off" : "Off") : open + "–" + close}
                          {!closed && breakStart && breakEnd ? <span className="block opacity-75">Rest {breakStart}–{breakEnd}</span> : null}
                          {shift?.note ? <span className="block opacity-75">{shift.note}</span> : null}
                          <span className="block opacity-60">{shift ? "Date override" : "Weekly roster"}</span>
                        </button>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
          {(data.resources || []).length === 0 && <p className="mt-3 text-sm text-slate-400">Add staff/rooms in Services & staff first. Their roster and skills will drive capacity.</p>}
        </div>

      </div>
      <div className={card}>
        <h3 className="font-display text-xl text-ivory">Date capacity overrides</h3>
        <p className="mt-1 text-xs text-slate-400">For public holidays, events or extra staff on one date. This wins over weekday/branch/service/default capacity.</p>
        {(data.capacityOverrides || []).map((row: any) => (
          <div key={row.id} className="mt-2 flex items-center justify-between text-sm text-slate-200">
            <span>{row.date} · capacity {row.capacity}
              {row.branchId ? " · " + ((data.branches || []).find((b: any) => b.id === row.branchId)?.name || "branch") : ""}
              {row.serviceId ? " · " + ((data.services || []).find((x: any) => x.id === row.serviceId)?.name || "service") : ""}
              {row.note ? " · " + row.note : ""}</span>
            <button className="text-rose-300" onClick={() => run(() => api("/api/calendar/" + company + "/capacity-overrides/" + row.id, { method: "DELETE" }), "Capacity override removed")}>Remove</button>
          </div>
        ))}
        <button className={goldBtn + " mt-3"} onClick={() => setPopout("override")}>+ Add date override</button>
      </div>
      </>)}

      {popout === "settings" && (
        <Popout title="Booking settings" onClose={() => { setSettingsDraft(settingsSaved ? JSON.parse(JSON.stringify(settingsSaved)) : settingsDraft); setPopout(null); }}>
          <div className="rounded-xl border border-slate-800 bg-[#0d1424] p-3">
            <div className="text-sm font-semibold text-amber-100">Booking flow</div>
            {([
              ["OFF", "Off — collect preference only", "Bot does not offer real slots. It collects the customer's preferred day/time and your team confirms manually."],
              ["AUTO_BOOK_IF_AVAILABLE", "Auto-book if capacity is available", "Recommended: if Google Calendar + Antcore bookings leave capacity, the slot is booked straight away. If full/clash, your team confirms an alternative."],
              ["TEAM_CONFIRM_FIRST", "Team confirm first", "Bot offers real slots. A chosen slot is held as a request; nothing is confirmed until your team confirms."]
            ] as const).map(([mode, label, hint]) => (
              <label key={mode} className="mt-2 flex items-start gap-2 text-sm text-slate-200">
                <input type="radio" name="bookingFlowMode" className="mt-1"
                  checked={(settingsDraft?.bookingFlowMode || "OFF") === mode}
                  onChange={() => setSettingsDraft({ ...settingsDraft, bookingFlowMode: mode })} />
                <span><b>{label}</b><span className="block text-xs text-slate-400">{hint}</span></span>
              </label>
            ))}
          </div>
          <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 text-sm text-slate-300">
            {([["slotMinutes", "Start-time step (min)"], ["bufferMinutes", "Default buffer after treatment (min)"], ["reminderHours", "Reminder before (hours)"], ["holdHours", "Hold request for team (hours)"]] as const).map(([key, label]) => (
              <label key={key}>{label}
                <input type="number" min={0} className={input + " mt-1 w-full"}
                  value={settingsDraft ? settingsDraft[key] : ""}
                  onChange={(e) => setSettingsDraft({ ...settingsDraft, [key]: e.target.value === "" ? "" : Number(e.target.value) })} />
              </label>
            ))}
          </div>
          <p className="mt-2 text-xs leading-relaxed text-slate-400">
            Start-time step only controls offered start times (for example every 30 min: 10:00, 10:30).
            Treatment length is separate per service (Services & staff). A booking ends at start + treatment duration + buffer,
            and capacity overlap is checked for that full time.
          </p>
          <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2 text-sm text-slate-300">
            <label>Default capacity per slot
              <input type="number" min={0} max={100} placeholder="Auto from roster" className={input + " mt-1 w-full"}
                value={settingsDraft ? settingsDraft.capacityPerSlot : ""}
                onChange={(e) => setSettingsDraft({ ...settingsDraft, capacityPerSlot: e.target.value })} />
              <span className="mt-1 block text-xs text-slate-500">Empty = use staff roster. Weekday, branch, service and date settings can override this.</span>
            </label>
            {(data.branches || []).map((b: any) => (
              <label key={b.id}>{b.name} capacity
                <input type="number" min={0} max={100} placeholder="Use default/roster" className={input + " mt-1 w-full"}
                  value={settingsDraft?.branchCapacities?.[String(b.id)] ?? ""}
                  onChange={(e) => setSettingsDraft({ ...settingsDraft,
                    branchCapacities: { ...(settingsDraft.branchCapacities || {}), [String(b.id)]: e.target.value } })} />
              </label>
            ))}
          </div>
          <div className="mt-3 flex flex-wrap items-center gap-2">
            <button className={goldBtn} title={!isDirty(settingsSaved, settingsDraft) ? "No changes" : undefined}
              disabled={submitDisabled({ busy, dirty: isDirty(settingsSaved, settingsDraft),
                valid: !!settingsDraft && ["slotMinutes", "bufferMinutes", "reminderHours", "holdHours"]
                  .every((k) => settingsDraft[k] !== "" && Number(settingsDraft[k]) >= 0) })}
              onClick={() => run(() => api("/api/calendar/" + company + "/settings", {
                method: "PUT", headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ ...settingsDraft,
                  enabled: settingsDraft.bookingFlowMode !== "OFF",
                  bookingFlowMode: settingsDraft.bookingFlowMode === "OFF"
                    ? (data.bookingFlowMode || "AUTO_BOOK_IF_AVAILABLE") : settingsDraft.bookingFlowMode })
              }), "Settings saved")}>Save settings</button>
            <button className={ghostBtn} disabled={busy}
              onClick={() => { setSettingsDraft(settingsSaved ? JSON.parse(JSON.stringify(settingsSaved)) : settingsDraft); setPopout(null); }}>Cancel</button>
            {isDirty(settingsSaved, settingsDraft)
              ? <span className="text-xs font-semibold text-amber-200">● Unsaved changes</span>
              : <span className="text-xs text-slate-500">✓ Saved</span>}
          </div>
        </Popout>
      )}
      {popout === "hours" && (
        <Popout title="Working hours" onClose={() => setPopout(null)} wide>
          <h3 className="font-semibold text-amber-100">Working hours</h3>
          <p className="mt-1 text-xs text-slate-400">Rest hour is optional per day — leave both empty for no break. The bot will not offer slots during rest; team manual bookings can still be added then. Cap = how many customers can book the same time that weekday (empty = default/staff roster).</p>
          <div className="mt-2 overflow-x-auto"><div className="min-w-[680px] space-y-2">
            {hoursDraft.map((h: any, i: number) => (
              <div key={h.dayOfWeek} className="grid grid-cols-[32px_minmax(0,1fr)_auto_minmax(0,1fr)_auto_minmax(0,1fr)_auto_minmax(0,1fr)_14px_64px_auto] items-center gap-1.5 text-[13px] text-slate-200">
                <span>{DAYS[h.dayOfWeek - 1]}</span>
                <input type="time" className={timeInput} value={h.openTime || ""} disabled={h.closed}
                  onChange={(e) => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, openTime: e.target.value } : x))} />
                <span className="text-slate-500">–</span>
                <input type="time" className={timeInput} value={h.closeTime || ""} disabled={h.closed}
                  onChange={(e) => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, closeTime: e.target.value } : x))} />
                <span className="pl-1 text-slate-400">Rest</span>
                <input type="time" className={timeInput} value={h.breakStartTime || ""} disabled={h.closed} title="Rest start (empty = no break)"
                  onChange={(e) => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, breakStartTime: e.target.value } : x))} />
                <span className="text-slate-500">–</span>
                <input type="time" className={timeInput} value={h.breakEndTime || ""} disabled={h.closed} title="Rest end"
                  onChange={(e) => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, breakEndTime: e.target.value } : x))} />
                {(h.breakStartTime || h.breakEndTime) && !h.closed ? (
                  <button type="button" className="text-slate-400 hover:text-amber-100" title="Clear rest hour"
                    onClick={() => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, breakStartTime: "", breakEndTime: "" } : x))}>×</button>
                ) : <span />}
                <input type="number" min={0} max={100} placeholder="Cap" title="Capacity this weekday (empty = default/roster)"
                  className={timeInput} value={h.capacityPerSlot ?? ""} disabled={h.closed}
                  onChange={(e) => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, capacityPerSlot: e.target.value } : x))} />
                <label className="flex items-center gap-1 whitespace-nowrap"><input type="checkbox" checked={!!h.closed}
                  onChange={(e) => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, closed: e.target.checked } : x))} /> Closed</label>
              </div>
            ))}
          </div></div>
          <button className={goldBtn + " mt-3"} title={!isDirty(hoursSaved, hoursDraft) ? "No changes" : undefined}
            disabled={submitDisabled({ busy, dirty: isDirty(hoursSaved, hoursDraft),
              valid: hoursDraft.length > 0 && hoursDraft.every((h: any) => h.closed || (h.openTime && h.closeTime && h.openTime < h.closeTime
                && ((!h.breakStartTime && !h.breakEndTime)
                  || (h.breakStartTime && h.breakEndTime && h.openTime <= h.breakStartTime
                    && h.breakStartTime < h.breakEndTime && h.breakEndTime <= h.closeTime)))) })}
            onClick={() => run(() => api("/api/calendar/" + company + "/hours", {
              method: "PUT", headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ hours: hoursDraft })
            }), "Working hours saved")}>Save hours</button>
        </Popout>
      )}
      {popout === "manual" && (
        <Popout title="Add booking (team)" onClose={() => setPopout(null)}>
          <div className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2">
            <input className={input} placeholder="Customer name" value={manual.name} onChange={(e) => setManual({ ...manual, name: e.target.value })} />
            <input className={input} placeholder="Phone" value={manual.phone} onChange={(e) => setManual({ ...manual, phone: e.target.value })} />
            <input className={input} placeholder="Treatment / service" value={manual.treatment} onChange={(e) => setManual({ ...manual, treatment: e.target.value })} />
            <input type="datetime-local" className={input} value={manual.startAt} onChange={(e) => setManual({ ...manual, startAt: e.target.value })} />
            <select className={input} value={manual.serviceId} onChange={(e) => setManual({ ...manual, serviceId: e.target.value })}>
              <option value="">Service…</option>
              {(data.services || []).map((s: any) => <option key={s.id} value={s.id}>{s.name}</option>)}
            </select>
            <select className={input} value={manual.resourceId} onChange={(e) => setManual({ ...manual, resourceId: e.target.value })}>
              <option value="">Staff/room…</option>
              {(data.resources || []).map((r: any) => <option key={r.id} value={r.id}>{r.name}</option>)}
            </select>
            {(data.branches || []).length > 1 && (
              <select className={input} value={manual.branchId} onChange={(e) => setManual({ ...manual, branchId: e.target.value })}>
                <option value="">Branch…</option>
                {(data.branches || []).map((b: any) => <option key={b.id} value={b.id}>{b.name}</option>)}
              </select>
            )}
          </div>
          <label className="mt-2 flex items-start gap-2 text-sm text-slate-300">
            <input type="checkbox" className="mt-1" checked={manual.overrideCapacity}
              onChange={(e) => setManual({ ...manual, overrideCapacity: e.target.checked })} />
            <span>Team override — book even if full, rest hour, leave or Google busy
              <span className="block text-xs text-slate-500">Use only when your team has agreed an alternative/manual arrangement.</span></span>
          </label>
          <button className={goldBtn + " mt-3"} disabled={submitDisabled({ busy, dirty: isDirty({ name: "", phone: "", treatment: "", startAt: "", serviceId: "", resourceId: "", branchId: "", overrideCapacity: false }, manual), valid: !!manual.startAt && (!!manual.name.trim() || !!manual.phone.trim()) })} onClick={() => run(() => api("/api/calendar/" + company + "/bookings", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ ...manual, startAt: new Date(manual.startAt + "+08:00").toISOString(),
              serviceId: manual.serviceId ? Number(manual.serviceId) : null,
              resourceId: manual.resourceId ? Number(manual.resourceId) : null,
              branchId: manual.branchId ? Number(manual.branchId) : null,
              overrideCapacity: manual.overrideCapacity })
          }), "Booking added")}>Add confirmed booking</button>
        </Popout>
      )}
      {popout === "service" && (
        <Popout title="Add service" onClose={() => setPopout(null)}>
          <div className="mt-3 flex flex-wrap gap-2">
            <input className={input} placeholder="Service name" value={svcForm.name} onChange={(e) => setSvcForm({ ...svcForm, name: e.target.value })} />
            <label className="text-xs text-slate-400">Treatment duration (min)
              <input type="number" className={input + " mt-1 block w-28"} value={svcForm.durationMinutes} onChange={(e) => setSvcForm({ ...svcForm, durationMinutes: Number(e.target.value) })} /></label>
            <label className="text-xs text-slate-400">Buffer after (min)
              <input type="number" className={input + " mt-1 block w-24"} value={svcForm.bufferMinutes} onChange={(e) => setSvcForm({ ...svcForm, bufferMinutes: Number(e.target.value) })} /></label>
            <label className="text-xs text-slate-400">Service capacity
              <input type="number" min={0} max={100} placeholder="Auto" className={input + " mt-1 block w-24"} value={svcForm.capacityPerSlot} onChange={(e) => setSvcForm({ ...svcForm, capacityPerSlot: e.target.value })} /></label>
            {(data.branches || []).length > 1 && (
              <select className={input} value={svcForm.branchId} onChange={(e) => setSvcForm({ ...svcForm, branchId: e.target.value })}>
                <option value="">All branches</option>
                {(data.branches || []).map((b: any) => <option key={b.id} value={b.id}>{b.name}</option>)}
              </select>
            )}
            <input type="number" min={0} step="0.01" className={input + " w-28"} placeholder="Price RM" title="Service price RM (for % deposit)" value={svcForm.priceRm} onChange={(e) => setSvcForm({ ...svcForm, priceRm: e.target.value })} />
            <button className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ name: "", durationMinutes: 60, bufferMinutes: 0, priceRm: "", capacityPerSlot: "", branchId: "" }, svcForm), valid: !!svcForm.name.trim() && svcForm.durationMinutes > 0 && svcForm.bufferMinutes >= 0 })} onClick={() => run(async () => {
              await api("/api/calendar/" + company + "/services", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ ...svcForm, capacityPerSlot: svcForm.capacityPerSlot === "" ? null : Number(svcForm.capacityPerSlot), branchId: svcForm.branchId ? Number(svcForm.branchId) : null }) });
              setSvcForm({ name: "", durationMinutes: 60, bufferMinutes: 0, priceRm: "", capacityPerSlot: "", branchId: "" });
            }, "Service saved")}>Add</button>
          </div>
        </Popout>
      )}
      {popout === "staff" && (
        <Popout title="Add staff / room" onClose={() => setPopout(null)}>
          <div className="mt-3 flex flex-wrap gap-2">
            <input className={input} placeholder="Name" value={resForm.name} onChange={(e) => setResForm({ ...resForm, name: e.target.value })} />
            <select className={input} value={resForm.kind} onChange={(e) => setResForm({ ...resForm, kind: e.target.value })}>
              <option value="staff">Staff</option><option value="room">Room</option>
            </select>
            {(data.branches || []).length > 1 && (
              <select className={input} value={resForm.branchId} onChange={(e) => setResForm({ ...resForm, branchId: e.target.value })}>
                <option value="">All branches</option>
                {(data.branches || []).map((b: any) => <option key={b.id} value={b.id}>{b.name}</option>)}
              </select>
            )}
            <div className="w-full text-xs text-slate-400">Service skills (none ticked = can do all services)
              <div className="mt-1 flex flex-wrap gap-2">
                {(data.services || []).map((svc: any) => (
                  <label key={svc.id} className="flex items-center gap-1 rounded-full border border-slate-700 px-2 py-1 text-slate-200">
                    <input type="checkbox" checked={resForm.serviceIds.indexOf(svc.id) >= 0}
                      onChange={(e) => setResForm({ ...resForm, serviceIds: e.target.checked
                        ? resForm.serviceIds.concat(svc.id)
                        : resForm.serviceIds.filter((id) => id !== svc.id) })} />
                    {svc.name}
                  </label>
                ))}
              </div>
            </div>
            <button className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ name: "", kind: "staff", branchId: "", serviceIds: [] }, resForm), valid: !!resForm.name.trim() })} onClick={() => run(async () => {
              await api("/api/calendar/" + company + "/resources", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ ...resForm, branchId: resForm.branchId ? Number(resForm.branchId) : null }) });
              setResForm({ name: "", kind: "staff", branchId: "", serviceIds: [] });
            }, "Saved")}>Add</button>
          </div>
        </Popout>
      )}
      {popout === "blackout" && (
        <Popout title="Add blackout / holiday" onClose={() => setPopout(null)}>
          <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2">
            <input type="datetime-local" className={input} value={blackout.startAt} onChange={(e) => setBlackout({ ...blackout, startAt: e.target.value })} />
            <input type="datetime-local" className={input} value={blackout.endAt} onChange={(e) => setBlackout({ ...blackout, endAt: e.target.value })} />
            <input className={input + " col-span-2"} placeholder="Reason (optional)" value={blackout.reason} onChange={(e) => setBlackout({ ...blackout, reason: e.target.value })} />
          </div>
          <button className={goldBtn + " mt-3"} disabled={submitDisabled({ busy, dirty: isDirty({ startAt: "", endAt: "", reason: "" }, blackout), valid: !!blackout.startAt && !!blackout.endAt && blackout.endAt > blackout.startAt })} onClick={() => run(() => api("/api/calendar/" + company + "/blackouts", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ startAt: new Date(blackout.startAt + "+08:00").toISOString(), endAt: new Date(blackout.endAt + "+08:00").toISOString(), reason: blackout.reason })
          }), "Blackout added")}>Add blackout</button>
        </Popout>
      )}
      {popout === "override" && (
        <Popout title="Add date capacity override" onClose={() => setPopout(null)}>
        <div className="mt-3 flex flex-wrap gap-2">
          <input type="date" className={input} value={capacityOverride.date}
            onChange={(e) => setCapacityOverride({ ...capacityOverride, date: e.target.value })} />
          <input type="number" min={0} max={100} className={input + " w-28"} title="Capacity"
            value={capacityOverride.capacity}
            onChange={(e) => setCapacityOverride({ ...capacityOverride, capacity: Number(e.target.value) })} />
          {(data.branches || []).length > 1 && (
            <select className={input} value={capacityOverride.branchId}
              onChange={(e) => setCapacityOverride({ ...capacityOverride, branchId: e.target.value })}>
              <option value="">All branches</option>
              {(data.branches || []).map((b: any) => <option key={b.id} value={b.id}>{b.name}</option>)}
            </select>
          )}
          <select className={input} value={capacityOverride.serviceId}
            onChange={(e) => setCapacityOverride({ ...capacityOverride, serviceId: e.target.value })}>
            <option value="">All services</option>
            {(data.services || []).map((svc: any) => <option key={svc.id} value={svc.id}>{svc.name}</option>)}
          </select>
          <input className={input} placeholder="Note (optional)" value={capacityOverride.note}
            onChange={(e) => setCapacityOverride({ ...capacityOverride, note: e.target.value })} />
          <button className={goldBtn} disabled={busy || !capacityOverride.date}
            onClick={() => run(async () => {
              await api("/api/calendar/" + company + "/capacity-overrides", {
                method: "POST", headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ ...capacityOverride,
                  branchId: capacityOverride.branchId ? Number(capacityOverride.branchId) : null,
                  serviceId: capacityOverride.serviceId ? Number(capacityOverride.serviceId) : null })
              });
              setCapacityOverride({ date: "", capacity: 1, branchId: "", serviceId: "", note: "" });
            }, "Capacity override saved")}>Add override</button>
        </div>
        </Popout>
      )}

      {shiftEdit && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4" onClick={() => setShiftEdit(null)}>
          <div role="dialog" aria-modal="true" className="relative w-full max-w-md rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-5 shadow-lift" onClick={(e) => e.stopPropagation()}>
            <button aria-label="Close" className="absolute right-4 top-4 flex h-8 w-8 items-center justify-center rounded-full border border-[rgba(216,180,106,.45)] text-amber-100" onClick={() => setShiftEdit(null)}>×</button>
            <h3 className="font-display text-xl text-ivory">{shiftEdit.resourceName} · {fmtDay(shiftEdit.date)}</h3>
            <p className="mt-1 text-sm text-slate-400">Date shift / leave override. Booking uses this instead of the weekly roster for this date.</p>
            <label className="mt-4 flex items-center gap-2 text-sm text-slate-200">
              <input type="checkbox" checked={!!shiftEdit.closed}
                onChange={(e) => setShiftEdit({ ...shiftEdit, closed: e.target.checked })} />
              Leave / off this date
            </label>
            <div className="mt-3 grid grid-cols-2 gap-2">
              <label className="text-xs text-slate-400">Start<input type="time" disabled={shiftEdit.closed} className={input + " mt-1 w-full"} value={shiftEdit.openTime} onChange={(e) => setShiftEdit({ ...shiftEdit, openTime: e.target.value })} /></label>
              <label className="text-xs text-slate-400">End<input type="time" disabled={shiftEdit.closed} className={input + " mt-1 w-full"} value={shiftEdit.closeTime} onChange={(e) => setShiftEdit({ ...shiftEdit, closeTime: e.target.value })} /></label>
              <label className="text-xs text-slate-400">Rest start<input type="time" disabled={shiftEdit.closed} className={input + " mt-1 w-full"} value={shiftEdit.breakStartTime || ""} onChange={(e) => setShiftEdit({ ...shiftEdit, breakStartTime: e.target.value })} /></label>
              <label className="text-xs text-slate-400">Rest end<input type="time" disabled={shiftEdit.closed} className={input + " mt-1 w-full"} value={shiftEdit.breakEndTime || ""} onChange={(e) => setShiftEdit({ ...shiftEdit, breakEndTime: e.target.value })} /></label>
              {(data.branches || []).length > 1 && (
                <select className={input + " col-span-2"} value={shiftEdit.branchId || ""}
                  onChange={(e) => setShiftEdit({ ...shiftEdit, branchId: e.target.value })}>
                  <option value="">All branches</option>
                  {(data.branches || []).map((b: any) => <option key={b.id} value={b.id}>{b.name}</option>)}
                </select>
              )}
              <input className={input + " col-span-2"} placeholder="Note (optional)" value={shiftEdit.note || ""}
                onChange={(e) => setShiftEdit({ ...shiftEdit, note: e.target.value })} />
            </div>
            <div className="mt-4 flex flex-wrap gap-2">
              <button className={goldBtn} disabled={busy} onClick={() => run(async () => {
                await api("/api/calendar/" + company + "/roster/shifts", {
                  method: "POST", headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ ...shiftEdit, branchId: shiftEdit.branchId ? Number(shiftEdit.branchId) : null })
                });
                setShiftEdit(null);
              }, "Shift saved")}>Save shift</button>
              {shiftEdit.id && (
                <button className="rounded-full border border-rose-500/50 px-4 py-2 text-sm font-semibold text-rose-200" disabled={busy}
                  onClick={() => run(async () => {
                    await api("/api/calendar/" + company + "/roster/shifts/" + shiftEdit.id, { method: "DELETE" });
                    setShiftEdit(null);
                  }, "Date override removed")}>Remove override</button>
              )}
              <button className={ghostBtn} onClick={() => setShiftEdit(null)}>Cancel</button>
            </div>
          </div>
        </div>
      )}


      {monthOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-3 sm:p-4" onClick={() => setMonthOpen(false)}>
          <div role="dialog" aria-modal="true" aria-label="Monthly booking calendar"
            className="max-h-[92vh] w-full max-w-4xl overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-4 shadow-lift sm:p-5"
            onClick={(e) => e.stopPropagation()}>
            <div className="flex flex-wrap items-center gap-2">
              <button className={ghostBtn + " px-3"} aria-label="Previous month" onClick={() => {
                const d = new Date(monthCursor + "-01T00:00:00"); d.setMonth(d.getMonth() - 1);
                setMonthCursor(isoDate(d).slice(0, 7));
              }}>‹</button>
              <h3 className="font-display text-xl text-ivory">
                {new Date(monthCursor + "-01T00:00:00").toLocaleDateString("en-MY", { month: "long", year: "numeric" })}
              </h3>
              <button className={ghostBtn + " px-3"} aria-label="Next month" onClick={() => {
                const d = new Date(monthCursor + "-01T00:00:00"); d.setMonth(d.getMonth() + 1);
                setMonthCursor(isoDate(d).slice(0, 7));
              }}>›</button>
              <span className="text-xs text-slate-400">Tap a date to jump to Day view</span>
              <button aria-label="Close month calendar" className="ml-auto flex h-8 w-8 items-center justify-center rounded-full border border-[rgba(216,180,106,.45)] text-amber-100"
                onClick={() => setMonthOpen(false)}>×</button>
            </div>
            {monthBusy && !monthData ? <p className="mt-4 text-sm text-slate-400">Loading month…</p> : (
              <div className="mt-4 overflow-x-auto">
                <div className="grid min-w-[640px] grid-cols-7 gap-1.5">
                  {DAYS.map((day) => <div key={day} className="px-1 text-center text-[11px] font-bold uppercase tracking-wide text-amber-200">{day}</div>)}
                  {Array.from({ length: (new Date(monthCursor + "-01T00:00:00").getDay() + 6) % 7 }).map((_, i) => <div key={"blank-" + i} />)}
                  {(monthData?.days || []).map((day: any) => {
                    const isToday = day.date === isoDate(new Date());
                    const isAnchor = day.date === anchor;
                    return (
                      <button key={day.date} type="button"
                        className={"min-h-[92px] rounded-xl border p-2 text-left align-top " + (isAnchor
                          ? "border-[#d8b46a] bg-[rgba(216,180,106,.12)]"
                          : "border-slate-800 bg-[#0d1424] hover:border-[rgba(216,180,106,.45)]")}
                        onClick={() => { setAnchor(day.date); setView("day"); setMonthOpen(false); }}>
                        <span className={"text-sm font-bold " + (isToday ? "text-amber-200" : "text-slate-100")}>
                          {Number(day.date.slice(8, 10))}{isToday ? " · today" : ""}
                        </span>
                        <span className="mt-1 block text-[11px] leading-snug text-slate-300">
                          {day.bookings ? day.confirmed + " confirmed" + (day.pending ? " · " + day.pending + " pending" : "") : "No bookings"}
                        </span>
                        <span className={"mt-1 inline-block rounded-full border px-1.5 py-0.5 text-[10px] " + (day.freeSlots
                          ? "border-emerald-500/40 text-emerald-200"
                          : "border-rose-500/40 text-rose-200")}>
                          {monthData?.enabled
                            ? day.freeSlots ? day.freeSlots + " free starts · up to " + day.maxRemaining + " left" : "Full / closed"
                            : "Calendar off"}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            )}
            <p className="mt-3 text-xs text-slate-500">Free starts use the selected service/branch, treatment duration + buffer, roster and capacity settings.</p>
          </div>
        </div>
      )}

      {selected && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4" onClick={() => setSelected(null)}>
          <div className="relative w-full max-w-md rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-5 shadow-lift" onClick={(e) => e.stopPropagation()}>
            <button aria-label="Close" className="absolute right-4 top-4 flex h-8 w-8 items-center justify-center rounded-full border border-[rgba(216,180,106,.45)] text-amber-100" onClick={() => setSelected(null)}>×</button>
            <h3 className="font-display text-xl text-ivory">{selected.treatment || "Appointment"}</h3>
            <p className="mt-2 text-sm text-slate-300">
              {selected.name || ""}{selected.phone ? " · " + selected.phone : ""}<br />
              {selected.startAt ? fmtDay(isoDate(new Date(selected.startAt))) + " " + fmtTime(selected.startAt) : ""}
              {selected.endAt ? " – " + fmtTime(selected.endAt) : ""}<br />
              Status: {selected.status === "CONFIRMED" ? "Confirmed" : "Held — waiting team confirm"}
              {selected.holdExpiresAt ? " (hold until " + new Date(selected.holdExpiresAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" }) + ")" : ""}
              {selected.googleEventId ? <><br />Synced to Google Calendar</> : null}
            </p>
            <div className="mt-4 flex flex-wrap gap-2">
              {selected.status !== "CONFIRMED" && (
                <button className={goldBtn} disabled={busy} onClick={() => run(() => api("/api/calendar/" + company + "/bookings/" + selected.id + "/confirm", { method: "POST" }), "Booking confirmed")}>Confirm</button>
              )}
              <button className="rounded-full border border-rose-500/50 px-4 py-2 text-sm font-semibold text-rose-200" disabled={busy}
                onClick={() => run(() => api("/api/calendar/" + company + "/bookings/" + selected.id + "/cancel", { method: "POST" }), "Booking cancelled")}>Cancel booking</button>
            </div>
            <label className="mt-4 flex items-center gap-2 text-sm text-slate-300">
              <input type="checkbox" checked={rescheduleOverride} onChange={(e) => setRescheduleOverride(e.target.checked)} />
              Team override if full/unavailable
            </label>
            <div className="mt-2 flex gap-2">
              <input type="datetime-local" className={input + " flex-1"} value={rescheduleAt} onChange={(e) => setRescheduleAt(e.target.value)} />
              <button className={ghostBtn} disabled={submitDisabled({ busy, dirty: !!rescheduleAt, valid: !!rescheduleAt })} onClick={() => run(() => api("/api/calendar/" + company + "/bookings/" + selected.id + "/reschedule", {
                method: "POST", headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ startAt: new Date(rescheduleAt + "+08:00").toISOString(), overrideCapacity: rescheduleOverride })
              }), "Booking rescheduled")}>Reschedule</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
