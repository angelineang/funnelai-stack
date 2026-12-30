import { useEffect, useMemo, useRef, useState } from "react";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
import { SkeletonCards } from "../components/Skeleton";
import { BusyLine, BusySpinner } from "../components/Busy";

const DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const card = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-card";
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

export function CalendarPage({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [events, setEvents] = useState<any[]>([]);
  const [slots, setSlots] = useState<string[]>([]);
  const [view, setView] = useState<"day" | "week">("week");
  const [anchor, setAnchor] = useState(isoDate(new Date()));
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [googleConnecting, setGoogleConnecting] = useState(false);
  const [googleConnectError, setGoogleConnectError] = useState("");
  const [selected, setSelected] = useState<any>(null);
  const [rescheduleAt, setRescheduleAt] = useState("");
  const [svcForm, setSvcForm] = useState({ name: "", durationMinutes: 60, bufferMinutes: 0, priceRm: "" });
  const [resForm, setResForm] = useState({ name: "", kind: "staff" });
  const [blackout, setBlackout] = useState({ startAt: "", endAt: "", reason: "" });
  const [manual, setManual] = useState({ name: "", phone: "", treatment: "", startAt: "", serviceId: "", resourceId: "" });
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
          breakStartTime: h.breakStartTime || "", breakEndTime: h.breakEndTime || "" }));
      setHoursDraft(bizRows);
      setHoursSaved(JSON.parse(JSON.stringify(bizRows)));
      const settings = { slotMinutes: overview.slotMinutes, bufferMinutes: overview.bufferMinutes,
        reminderHours: overview.reminderHours, holdHours: overview.holdHours };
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
        + (slotService ? "&serviceId=" + slotService : "") + (slotResource ? "&resourceId=" + slotResource : ""));
      setSlots(sl.slots || []);
    } catch (e: any) {
      setError(e.message || "Failed to load calendar");
    }
  }
  useEffect(() => { load(); }, [company, anchor, view, slotService, slotResource]);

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
      await load();
    } catch (e: any) {
      setError(e.message || "Failed");
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  async function connectGoogle() {
    if (googleConnecting) return;
    setGoogleConnecting(true);
    setGoogleConnectError("");
    try {
      const r = await api("/api/oauth/google/connect-url?company=" + company + "&features=calendar,gsc,gbp");
      if (!r.url) {
        setGoogleConnectError(t.connectPopupBlocked || "Popup blocked — allow popups for antcore.ai, then try again.");
        setGoogleConnecting(false);
        return;
      }
      const popup = window.open(r.url, "google_calendar_oauth", "width=600,height=700,left=200,top=100");
      if (!popup) {
        setGoogleConnectError(t.connectPopupBlocked || "Popup blocked — allow popups for antcore.ai, then try again.");
        setGoogleConnecting(false);
        return;
      }
      const timer = setInterval(() => {
        if (popup.closed) {
          clearInterval(timer);
          setGoogleConnecting(false);
          void load();
        }
      }, 1000);
    } catch (e: any) {
      setGoogleConnectError(e.message || "Cannot open the Google login.");
      setGoogleConnecting(false);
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
            ? "Bot offers real free slots; a chosen slot is held until your team confirms."
            : "Calendar is off — bot collects preferred day/time and your team confirms. Turn it on to offer real slots."}
        </p>
      </div>
      {error && <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}</div>}
      {note && <div className="rounded-xl border border-[rgba(216,180,106,.4)] bg-[#171204] px-4 py-3 text-sm text-amber-100">{note}</div>}

      <div className={card}>
        <div className="flex flex-wrap items-center gap-3">
          <button className={view === "day" ? goldBtn : ghostBtn} onClick={() => setView("day")}>Day</button>
          <button className={view === "week" ? goldBtn : ghostBtn} onClick={() => setView("week")}>Week</button>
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
        <div className={"mt-4 grid gap-3 " + (view === "week" ? "md:grid-cols-7" : "md:grid-cols-1")}>
          {range.map((day) => (
            <div key={day} className="min-h-[120px] rounded-xl border border-slate-800 bg-[#0d1424] p-3">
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
          {slots.length === 0
            ? <span className="text-slate-500">{data.enabled ? "No free slots" : "Calendar off"}</span>
            : slots.map((s) => <span key={s} className="rounded-full border border-emerald-500/40 px-2 py-1 text-xs text-emerald-200">{fmtTime(s)}</span>)}
        </div>
      </div>

      <div className="grid gap-5 xl:grid-cols-[1.2fr_1fr]">
        <div className={card}>
          <h2 className="font-display text-xl text-ivory">Settings</h2>
          <label className="mt-3 flex items-center gap-2 text-sm text-slate-200">
            <input type="checkbox" checked={!!data.enabled}
              onChange={(e) => run(() => api("/api/calendar/" + company + "/settings", { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ enabled: e.target.checked }) }), "Calendar " + (e.target.checked ? "on" : "off"))} />
            Calendar enabled (bot offers real slots)
          </label>
          <label className="mt-2 flex items-center gap-2 text-sm text-slate-200">
            <input type="checkbox" checked={!!data.autoConfirm}
              onChange={(e) => run(() => api("/api/calendar/" + company + "/settings", { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ autoConfirm: e.target.checked }) }), "Auto-confirm " + (e.target.checked ? "on" : "off — team confirms"))} />
            Auto-confirm free slots (off = team confirms every booking)
          </label>
          <div className="mt-4 grid grid-cols-2 gap-3 text-sm text-slate-300">
            {([["slotMinutes", "Slot step (min)"], ["bufferMinutes", "Default buffer (min)"], ["reminderHours", "Reminder before (hours)"], ["holdHours", "Hold slot for team (hours)"]] as const).map(([key, label]) => (
              <label key={key}>{label}
                <input type="number" min={0} className={input + " mt-1 w-full"}
                  value={settingsDraft ? settingsDraft[key] : ""}
                  onChange={(e) => setSettingsDraft({ ...settingsDraft, [key]: e.target.value === "" ? "" : Number(e.target.value) })} />
              </label>
            ))}
          </div>
          <button className={goldBtn + " mt-3"} title={!isDirty(settingsSaved, settingsDraft) ? "No changes" : undefined}
            disabled={submitDisabled({ busy, dirty: isDirty(settingsSaved, settingsDraft),
              valid: !!settingsDraft && ["slotMinutes", "bufferMinutes", "reminderHours", "holdHours"]
                .every((k) => settingsDraft[k] !== "" && Number(settingsDraft[k]) >= 0) })}
            onClick={() => run(() => api("/api/calendar/" + company + "/settings", {
              method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(settingsDraft)
            }), "Settings saved")}>Save settings</button>
          <h3 className="mt-5 font-semibold text-amber-100">Working hours</h3>
          <p className="mt-1 text-xs text-slate-400">Rest hour is optional per day — leave both empty for no break. The bot will not offer slots during rest; team manual bookings can still be added then.</p>
          <div className="mt-2 space-y-2">
            {hoursDraft.map((h: any, i: number) => (
              <div key={h.dayOfWeek} className="grid grid-cols-[32px_minmax(0,1fr)_auto_minmax(0,1fr)_auto_minmax(0,1fr)_auto_minmax(0,1fr)_14px_auto] items-center gap-1.5 text-[13px] text-slate-200">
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
                <label className="flex items-center gap-1 whitespace-nowrap"><input type="checkbox" checked={!!h.closed}
                  onChange={(e) => setHoursDraft(hoursDraft.map((x, j) => j === i ? { ...x, closed: e.target.checked } : x))} /> Closed</label>
              </div>
            ))}
          </div>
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
        </div>

        <div className={card}>
          <h2 className="font-display text-xl text-ivory">Google Calendar</h2>
          {!google.configured && <p className="mt-2 text-sm text-amber-200">{google.note}</p>}
          {google.configured && !google.connected && <p className="mt-2 text-sm text-slate-300">Connect to push confirmed bookings to Google and block slots when you're busy there.</p>}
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
          {googleConnecting && <BusyLine label={t.connectingGoogle || "Connecting to Google"} />}
          {googleConnecting && <p className="mt-2 text-xs text-slate-400">{t.googleConnectingHint || "Finish sign-in in the Google popup — this updates automatically when it closes."}</p>}
          {googleConnectError && <p role="alert" className="mt-2 text-sm text-rose-300">{googleConnectError}</p>}
          <div className="mt-4 flex flex-wrap gap-2">
            {google.configured && (!google.connected || google.needsReconnect) && (
              <button className={goldBtn + " inline-flex items-center gap-2"} disabled={busy || googleConnecting} aria-busy={googleConnecting} onClick={connectGoogle}>
                {googleConnecting && <BusySpinner />}
                {googleConnecting
                  ? (t.connectingGoogle || "Connecting to Google") + "\u2026"
                  : google.needsReconnect
                    ? (t.reconnectGoogleCalendar || "Reconnect Google Calendar")
                    : "Connect Google Calendar"}
              </button>
            )}
            {google.connected && <>
              {!google.needsReconnect && (
                <button className={goldBtn} disabled={busy} onClick={() => run(() => api("/api/calendar/" + company + "/google/sync", { method: "POST" }), "Google busy times synced")}>Sync now</button>
              )}
              <button className={ghostBtn} disabled={busy} onClick={() => run(() => api("/api/calendar/" + company + "/google/disconnect", { method: "POST" }), "Google Calendar disconnected")}>Disconnect</button>
            </>}
          </div>

          <h3 className="mt-6 font-semibold text-amber-100">Add booking (team)</h3>
          <div className="mt-2 grid grid-cols-2 gap-2">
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
          </div>
          <button className={goldBtn + " mt-3"} disabled={submitDisabled({ busy, dirty: isDirty({ name: "", phone: "", treatment: "", startAt: "", serviceId: "", resourceId: "" }, manual), valid: !!manual.startAt && (!!manual.name.trim() || !!manual.phone.trim()) })} onClick={() => run(() => api("/api/calendar/" + company + "/bookings", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ ...manual, startAt: new Date(manual.startAt + "+08:00").toISOString(),
              serviceId: manual.serviceId ? Number(manual.serviceId) : null,
              resourceId: manual.resourceId ? Number(manual.resourceId) : null })
          }), "Booking added")}>Add confirmed booking</button>
        </div>

        <div className={card}>
          <h2 className="font-display text-xl text-ivory">Services</h2>
          {(data.services || []).map((s: any) => (
            <div key={s.id} className="mt-2 flex items-center justify-between text-sm text-slate-200">
              <span>{s.name} · {s.durationMinutes}m{s.bufferMinutes ? " + " + s.bufferMinutes + "m buffer" : ""}{s.priceRm ? " · RM" + Number(s.priceRm).toFixed(2) : ""}</span>
              <button className="text-rose-300" onClick={() => run(() => api("/api/calendar/" + company + "/services/" + s.id, { method: "DELETE" }), "Service removed")}>Remove</button>
            </div>
          ))}
          <div className="mt-3 flex flex-wrap gap-2">
            <input className={input} placeholder="Service name" value={svcForm.name} onChange={(e) => setSvcForm({ ...svcForm, name: e.target.value })} />
            <input type="number" className={input + " w-24"} title="Duration minutes" value={svcForm.durationMinutes} onChange={(e) => setSvcForm({ ...svcForm, durationMinutes: Number(e.target.value) })} />
            <input type="number" className={input + " w-24"} title="Buffer minutes" value={svcForm.bufferMinutes} onChange={(e) => setSvcForm({ ...svcForm, bufferMinutes: Number(e.target.value) })} />
            <input type="number" min={0} step="0.01" className={input + " w-28"} placeholder="Price RM" title="Service price RM (for % deposit)" value={svcForm.priceRm} onChange={(e) => setSvcForm({ ...svcForm, priceRm: e.target.value })} />
            <button className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ name: "", durationMinutes: 60, bufferMinutes: 0, priceRm: "" }, svcForm), valid: !!svcForm.name.trim() && svcForm.durationMinutes > 0 && svcForm.bufferMinutes >= 0 })} onClick={() => run(async () => {
              await api("/api/calendar/" + company + "/services", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(svcForm) });
              setSvcForm({ name: "", durationMinutes: 60, bufferMinutes: 0, priceRm: "" });
            }, "Service saved")}>Add</button>
          </div>
          <h2 className="mt-6 font-display text-xl text-ivory">Staff / rooms</h2>
          {(data.resources || []).map((r: any) => (
            <div key={r.id} className="mt-2 flex items-center justify-between text-sm text-slate-200">
              <span>{r.name} · {r.kind}</span>
              <button className="text-rose-300" onClick={() => run(() => api("/api/calendar/" + company + "/resources/" + r.id, { method: "DELETE" }), "Removed")}>Remove</button>
            </div>
          ))}
          <div className="mt-3 flex flex-wrap gap-2">
            <input className={input} placeholder="Name" value={resForm.name} onChange={(e) => setResForm({ ...resForm, name: e.target.value })} />
            <select className={input} value={resForm.kind} onChange={(e) => setResForm({ ...resForm, kind: e.target.value })}>
              <option value="staff">Staff</option><option value="room">Room</option>
            </select>
            <button className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ name: "", kind: "staff" }, resForm), valid: !!resForm.name.trim() })} onClick={() => run(async () => {
              await api("/api/calendar/" + company + "/resources", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(resForm) });
              setResForm({ name: "", kind: "staff" });
            }, "Saved")}>Add</button>
          </div>
        </div>

        <div className={card}>
          <h2 className="font-display text-xl text-ivory">Blackout / holiday</h2>
          {(data.blackouts || []).map((b: any) => (
            <div key={b.id} className="mt-2 flex items-center justify-between text-sm text-slate-200">
              <span>{new Date(b.startAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" })} → {new Date(b.endAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" })}{b.reason ? " · " + b.reason : ""}</span>
              <button className="text-rose-300" onClick={() => run(() => api("/api/calendar/" + company + "/blackouts/" + b.id, { method: "DELETE" }), "Blackout removed")}>Remove</button>
            </div>
          ))}
          <div className="mt-3 grid grid-cols-2 gap-2">
            <input type="datetime-local" className={input} value={blackout.startAt} onChange={(e) => setBlackout({ ...blackout, startAt: e.target.value })} />
            <input type="datetime-local" className={input} value={blackout.endAt} onChange={(e) => setBlackout({ ...blackout, endAt: e.target.value })} />
            <input className={input + " col-span-2"} placeholder="Reason (optional)" value={blackout.reason} onChange={(e) => setBlackout({ ...blackout, reason: e.target.value })} />
          </div>
          <button className={goldBtn + " mt-3"} disabled={submitDisabled({ busy, dirty: isDirty({ startAt: "", endAt: "", reason: "" }, blackout), valid: !!blackout.startAt && !!blackout.endAt && blackout.endAt > blackout.startAt })} onClick={() => run(() => api("/api/calendar/" + company + "/blackouts", {
            method: "POST", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ startAt: new Date(blackout.startAt + "+08:00").toISOString(), endAt: new Date(blackout.endAt + "+08:00").toISOString(), reason: blackout.reason })
          }), "Blackout added")}>Add blackout</button>
        </div>
      </div>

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
            <div className="mt-4 flex gap-2">
              <input type="datetime-local" className={input + " flex-1"} value={rescheduleAt} onChange={(e) => setRescheduleAt(e.target.value)} />
              <button className={ghostBtn} disabled={submitDisabled({ busy, dirty: !!rescheduleAt, valid: !!rescheduleAt })} onClick={() => run(() => api("/api/calendar/" + company + "/bookings/" + selected.id + "/reschedule", {
                method: "POST", headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ startAt: new Date(rescheduleAt + "+08:00").toISOString() })
              }), "Booking rescheduled")}>Reschedule</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
