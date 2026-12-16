import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverEmerald, hoverSlate } from "../lib/hover";

function todayIso() {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return now.getFullYear() + "-" + month + "-" + day;
}

export function PromoSchedulePage({ company, t }: { company: string; t: Record<string, string> }) {
  const [promos, setPromos] = useState<any[]>([]);
  const [rows, setRows] = useState<any[]>([]);
  const emptyEvent = { title: "", details: "", remarks: "", startsOn: "", endsOn: "", category: "general", stampGoal: "10", schedule: false, mode: "monthly", dayOfMonth: "1", intervalDays: "7", runOn: "" };
  const [eventForm, setEventForm] = useState(emptyEvent);
  const [adding, setAdding] = useState(false);
  const eventDirty = eventForm.title.trim() !== "";
  const [error, setError] = useState("");
  const [formError, setFormError] = useState("");
  const [note, setNote] = useState("");
  const action = useActionLock();
  const confirmGate = useConfirm(t.usersCancel || "Cancel");

  async function load() {
    const [promoData, scheduleData] = await Promise.all([
      api("/api/promotions/" + company),
      api("/api/promo-schedules/" + company)
    ]);
    setPromos(promoData.promotions || []);
    setRows(scheduleData.schedules || []);
  }

  function categoryLabel(category: string) {
    if (category === "birthday") return t.promoBirthday || "Birthday promo";
    if (category === "stamp") return t.promoStamp || "Stamp card promo";
    if (category === "other") return t.promoOther || "Other";
    return t.promoGeneral || "General promo";
  }

  function scheduleDateError() {
    if (!eventForm.schedule) return "";
    if (!eventForm.startsOn || !eventForm.endsOn) return t.promoDateRequired || "Choose a start date and an end date.";
    const today = todayIso();
    if (eventForm.startsOn <= today || eventForm.endsOn <= today) return t.promoDateFuture || "Start and end must be future dates.";
    if (eventForm.endsOn <= eventForm.startsOn) return t.promoDateOrder || "End date must be after the start date.";
    return "";
  }

  useEffect(() => {
    load().catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

  function modeLabel(mode: string) {
    if (mode === "monthly") return t.promoScheduleMonthly;
    if (mode === "every-n-days") return t.promoScheduleEvery;
    if (mode === "once") return t.promoScheduleOnce;
    return t.promoScheduleInterest;
  }

  function periodText(row: any) {
    if (row.mode === "monthly") return t.promoScheduleDay + " " + (row.dayOfMonth || "—");
    if (row.mode === "every-n-days") return t.promoScheduleEvery.replace("N", String(row.intervalDays || "—"));
    if (row.mode === "once") return (row.runOn || "—");
    return t.promoScheduleInterestHint;
  }

  function closeAdd() {
    if (action.busy !== "") return;
    setAdding(false);
    setFormError("");
    setEventForm(emptyEvent);
  }

  async function createEvent() {
    if (!eventDirty) return;
    const dateError = scheduleDateError();
    if (dateError) {
      setFormError(dateError);
      return;
    }
    if (!action.start("event")) return;
    setError("");
    setFormError("");
    setNote("");
    try {
      const saved = await api("/api/promotions/" + company, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          title: eventForm.title,
          details: eventForm.details,
          remarks: eventForm.remarks,
          category: eventForm.category,
          stampGoal: eventForm.category === "stamp" ? eventForm.stampGoal : "",
          startsOn: eventForm.schedule ? eventForm.startsOn : "",
          endsOn: eventForm.schedule ? eventForm.endsOn : ""
        })
      });
      if (eventForm.schedule && saved && saved.id != null) {
        try {
          await api("/api/promo-schedules/" + company, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              promotionId: Number(saved.id),
              mode: eventForm.mode,
              dayOfMonth: eventForm.mode === "monthly" ? Number(eventForm.dayOfMonth) : null,
              intervalDays: eventForm.mode === "every-n-days" ? Number(eventForm.intervalDays) : null,
              runOn: eventForm.mode === "once" ? eventForm.runOn : null,
              enabled: true
            })
          });
        } catch (scheduleErr) {
          setEventForm(emptyEvent);
          setAdding(false);
          await load();
          throw scheduleErr;
        }
      }
      setEventForm(emptyEvent);
      setAdding(false);
      setNote(t.saved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  function requestDeactivate(id: number) {
    if (action.held()) return;
    confirmGate.ask({
      ...confirmCopy(t, "deactivate", 1),
      run: () => deactivate(id)
    });
  }

  async function deactivate(id: number) {
    if (!action.start("off:" + id)) return;
    setError("");
    setNote("");
    try {
      await api("/api/promotions/" + company + "/" + id, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ active: false })
      });
      const linked = rows.filter((row) => String(row.promotionId) === String(id) && row.enabled !== false);
      for (let i = 0; i < linked.length; i++) {
        await api("/api/promo-schedules/" + company + "/" + linked[i].id, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ enabled: false })
        });
      }
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function cancelSchedule(id: number) {
    if (!action.start("cancel:" + id)) return;
    setError("");
    setNote("");
    try {
      const linked = rows.filter((row) => String(row.promotionId) === String(id) && row.enabled !== false);
      for (let i = 0; i < linked.length; i++) {
        await api("/api/promo-schedules/" + company + "/" + linked[i].id, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ enabled: false })
        });
      }
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  const field = "mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";

  return (
    <section>
      <div className="flex items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold">{t.promoSchedule}</h1>
          <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.promoScheduleIntro}</p>
        </div>
        <button
          type="button"
          className={"shrink-0 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 " + hoverEmerald}
          onClick={() => {
            setEventForm(emptyEvent);
            setFormError("");
            setAdding(true);
          }}
        >
          {t.addPromo || "Add promo event"}
        </button>
      </div>
      <p className="mt-2 max-w-3xl text-sm text-slate-500">{t.promoScheduleHint}</p>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      {adding && (
      <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4">
      <div className="mt-8 w-full max-w-lg rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl" role="dialog" aria-label={t.addPromo || "Add promo event"}>
        <div className="flex items-start justify-between gap-3">
          <h2 className="text-sm font-medium text-white">{t.addPromo || "Add promo event"}</h2>
          <button type="button" className="text-xs text-slate-400" onClick={closeAdd}>{t.promoScheduleCancel || "Cancel"}</button>
        </div>
        {formError && <p className="mt-2 text-sm text-red-300">{formError}</p>}
        <div className="mt-3 grid gap-3 md:grid-cols-2">
          <label className="block text-sm text-slate-300">
            {t.promoCategory || "Category"}
            <select className={field} value={eventForm.category} onChange={(e) => setEventForm({ ...eventForm, category: e.target.value })}>
              <option value="birthday">{t.promoBirthday || "Birthday promo"}</option>
              <option value="general">{t.promoGeneral || "General promo"}</option>
              <option value="stamp">{t.promoStamp || "Stamp card promo"}</option>
              <option value="other">{t.promoOther || "Other"}</option>
            </select>
          </label>
          <label className="block text-sm text-slate-300">
            {t.promoTitle || "Title"}
            <input className={field} value={eventForm.title} onChange={(e) => setEventForm({ ...eventForm, title: e.target.value })} />
          </label>
          <label className="block text-sm text-slate-300 md:col-span-2">
            {t.promoDescription || "Description"}
            <textarea className={field} rows={3} value={eventForm.details} onChange={(e) => setEventForm({ ...eventForm, details: e.target.value })} />
          </label>
          <label className="block text-sm text-slate-300 md:col-span-2">
            {t.promoRemarks || "Remarks"}
            <textarea className={field} rows={2} value={eventForm.remarks} onChange={(e) => setEventForm({ ...eventForm, remarks: e.target.value })} />
            <span className="mt-1 block text-xs text-slate-500">{t.promoRemarksHint || "Kept on the promo. Not sent to the customer."}</span>
          </label>
          {eventForm.category === "stamp" && (
            <label className="block text-sm text-slate-300">
              {t.stampGoal || "Stamps"}
              <input className={field} type="number" min={2} max={24} value={eventForm.stampGoal} onChange={(e) => setEventForm({ ...eventForm, stampGoal: e.target.value })} />
            </label>
          )}
          <label className="flex items-center gap-2 text-sm text-slate-300 md:col-span-2">
            <input type="checkbox" checked={eventForm.schedule} onChange={(e) => setEventForm({ ...eventForm, schedule: e.target.checked })} />
            {t.promoScheduleBox || "Schedule?"}
          </label>
          {eventForm.schedule && (
            <>
              <label className="block text-sm text-slate-300">
                {t.promoStarts || "Starts"}
                <input className={field} type="date" value={eventForm.startsOn} onChange={(e) => setEventForm({ ...eventForm, startsOn: e.target.value })} />
              </label>
              <label className="block text-sm text-slate-300">
                {t.promoEnds || "Ends"}
                <input className={field} type="date" value={eventForm.endsOn} onChange={(e) => setEventForm({ ...eventForm, endsOn: e.target.value })} />
              </label>
              <label className="block text-sm text-slate-300">
                {t.promoScheduleMode || "When to send"}
                <select className={field} value={eventForm.mode} onChange={(e) => setEventForm({ ...eventForm, mode: e.target.value })}>
                  <option value="monthly">{t.promoScheduleMonthly}</option>
                  <option value="every-n-days">{t.promoScheduleEvery}</option>
                  <option value="once">{t.promoScheduleOnce}</option>
                  <option value="interest">{t.promoScheduleInterest}</option>
                </select>
              </label>
              {eventForm.mode === "monthly" && (
                <label className="block text-sm text-slate-300">
                  {t.promoScheduleDay}
                  <input className={field} type="number" min={1} max={31} value={eventForm.dayOfMonth} onChange={(e) => setEventForm({ ...eventForm, dayOfMonth: e.target.value })} />
                </label>
              )}
              {eventForm.mode === "every-n-days" && (
                <label className="block text-sm text-slate-300">
                  {t.promoScheduleInterval}
                  <input className={field} type="number" min={1} max={366} value={eventForm.intervalDays} onChange={(e) => setEventForm({ ...eventForm, intervalDays: e.target.value })} />
                </label>
              )}
              {eventForm.mode === "once" && (
                <label className="block text-sm text-slate-300">
                  {t.promoScheduleDate}
                  <input className={field} type="date" value={eventForm.runOn} onChange={(e) => setEventForm({ ...eventForm, runOn: e.target.value })} />
                </label>
              )}
              {eventForm.mode === "interest" && (
                <p className="self-end text-sm text-slate-400 md:col-span-2">{t.promoScheduleInterestHint}</p>
              )}
            </>
          )}
        </div>
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!eventDirty || action.busy !== ""} onClick={() => { void createEvent(); }}>
          {action.busy === "event" && <BusySpinner />}
          {action.busy === "event" ? t.actionWorking : (eventForm.schedule ? (t.promoAddSchedule || "Add promo event and schedule") : (t.addPromo || "Add promo event"))}
          {action.busy === "event" && <SavingDots />}
        </button>
        {action.busy === "event" && <BusyLine label={t.actionWorking} />}
      </div>
      </div>
      )}

      <div className="mt-4 overflow-x-auto rounded-xl border border-slate-800 bg-slate-950">
        <h2 className="px-4 pt-4 text-sm text-slate-300">{t.promotions || "Promo events"}</h2>
        {(action.busy.indexOf("off:") === 0 || action.busy.indexOf("cancel:") === 0) && <div className="px-4"><BusyLine label={t.actionWorking} /></div>}
        {promos.length === 0 && <p className="px-4 py-3 text-sm text-slate-500">{t.promoScheduleNone || "No promo events yet."}</p>}
        {promos.length > 0 && (
          <table className="mt-3 w-full min-w-[880px] text-left text-sm">
            <thead>
              <tr className="border-y border-slate-800 text-xs text-slate-400">
                <th className="px-4 py-2 font-medium">{t.promoTitle || "Title"}</th>
                <th className="px-4 py-2 font-medium">{t.promoCategory || "Category"}</th>
                <th className="px-4 py-2 font-medium">{t.promoDescription || "Description"}</th>
                <th className="px-4 py-2 font-medium">{t.promoRemarks || "Remarks"}</th>
                <th className="px-4 py-2 font-medium">{t.promoStarts || "Starts"}</th>
                <th className="px-4 py-2 font-medium">{t.promoEnds || "Ends"}</th>
                <th className="px-4 py-2 font-medium">{t.promoScheduleBox || "Schedule?"}</th>
                <th className="px-4 py-2 font-medium"></th>
              </tr>
            </thead>
            <tbody>
              {promos.map((promo) => {
                const linked = rows.filter((row) => String(row.promotionId) === String(promo.id));
                return (
                  <tr key={promo.id} className="border-b border-slate-800 align-top">
                    <td className="px-4 py-2 font-medium">{promo.title}</td>
                    <td className="px-4 py-2 text-slate-300">{categoryLabel(promo.category)}{promo.category === "stamp" && promo.stampGoal ? " · " + promo.stampGoal : ""}</td>
                    <td className="max-w-xs px-4 py-2 text-slate-400">{promo.details || "—"}</td>
                    <td className="max-w-xs px-4 py-2 text-slate-500">{promo.remarks || "—"}</td>
                    <td className="px-4 py-2 text-slate-300">{promo.startsOn || "—"}</td>
                    <td className="px-4 py-2 text-slate-300">{promo.endsOn || "—"}{promo.expired ? " · " + (t.promoExpired || "Expired") : ""}{!promo.active ? " · " + t.inactive : ""}</td>
                    <td className="px-4 py-2 text-slate-300">{linked.length === 0 ? "—" : linked.map((row) => modeLabel(row.mode) + " · " + periodText(row) + (row.enabled === false ? " · " + t.inactive : "")).join(", ")}</td>
                    <td className="px-4 py-2">
                      <div className="flex gap-2">
                        {promo.active && (
                          <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => requestDeactivate(promo.id)}>
                            {action.busy === "off:" + promo.id && <BusySpinner onDark />}
                            {action.busy === "off:" + promo.id ? t.actionWorking : (t.deactivate || "Deactivate")}
                            {action.busy === "off:" + promo.id && <SavingDots />}
                          </button>
                        )}
                        {linked.some((row) => row.enabled !== false) && (
                          <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => { void cancelSchedule(promo.id); }}>
                            {action.busy === "cancel:" + promo.id && <BusySpinner onDark />}
                            {action.busy === "cancel:" + promo.id ? t.actionWorking : (t.promoScheduleCancel || "Cancel")}
                            {action.busy === "cancel:" + promo.id && <SavingDots />}
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </div>
      {confirmGate.dialog}
    </section>
  );
}
