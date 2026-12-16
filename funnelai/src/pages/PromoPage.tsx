import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { fieldKey } from "../lib/fieldKey";
import { hoverEmerald, hoverSlate } from "../lib/hover";

function promoScheduleKey(form: { id: number | null; promotionId: string; mode: string; dayOfMonth: string; intervalDays: string; runOn: string; enabled: boolean }) {
  return fieldKey([form.id ?? "", form.promotionId, form.mode, form.dayOfMonth, form.intervalDays, form.runOn, form.enabled]);
}

export function PromoSchedulePage({ company, t }: { company: string; t: Record<string, string> }) {
  const empty = { id: null as number | null, promotionId: "", mode: "monthly", dayOfMonth: "1", intervalDays: "7", runOn: "", enabled: true };
  const [promos, setPromos] = useState<any[]>([]);
  const [rows, setRows] = useState<any[]>([]);
  const [form, setForm] = useState(empty);
  const [scheduleSnap, setScheduleSnap] = useState(() => promoScheduleKey(empty));
  const scheduleDirty = form.promotionId !== "" && promoScheduleKey(form) !== scheduleSnap;
  const emptyEvent = { title: "", details: "", startsOn: "", endsOn: "", category: "general", stampGoal: "10" };
  const [eventForm, setEventForm] = useState(emptyEvent);
  const eventDirty = eventForm.title.trim() !== "";
  const [error, setError] = useState("");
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

  async function createEvent() {
    if (!eventDirty) return;
    if (!action.start("event")) return;
    setError("");
    setNote("");
    try {
      const saved = await api("/api/promotions/" + company, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(eventForm)
      });
      setEventForm(emptyEvent);
      setNote(t.saved);
      await load();
      if (saved && saved.id != null) {
        setForm((current) => ({ ...current, promotionId: String(saved.id) }));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function save() {
    if (!scheduleDirty) return;
    if (!action.start("save")) return;
    setError("");
    setNote("");
    const body = {
      promotionId: Number(form.promotionId),
      mode: form.mode,
      dayOfMonth: form.mode === "monthly" ? Number(form.dayOfMonth) : null,
      intervalDays: form.mode === "every-n-days" ? Number(form.intervalDays) : null,
      runOn: form.mode === "once" ? form.runOn : null,
      enabled: form.enabled
    };
    try {
      if (form.id) {
        await api("/api/promo-schedules/" + company + "/" + form.id, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body)
        });
      } else {
        await api("/api/promo-schedules/" + company, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body)
        });
      }
      setForm(empty);
      setScheduleSnap(promoScheduleKey(empty));
      setNote(t.saved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  function requestRemove(id: number) {
    if (action.held()) return;
    confirmGate.ask({
      ...confirmCopy(t, "delete", 1),
      run: () => remove(id)
    });
  }

  async function remove(id: number) {
    if (!action.start("delete:" + id)) return;
    setError("");
    setNote("");
    try {
      await api("/api/promo-schedules/" + company + "/" + id, { method: "DELETE" });
      if (form.id === id) {
        setForm(empty);
        setScheduleSnap(promoScheduleKey(empty));
      }
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  function edit(row: any) {
    const next = {
      id: row.id,
      promotionId: String(row.promotionId || ""),
      mode: row.mode || "monthly",
      dayOfMonth: row.dayOfMonth ? String(row.dayOfMonth) : "1",
      intervalDays: row.intervalDays ? String(row.intervalDays) : "7",
      runOn: row.runOn || "",
      enabled: row.enabled !== false
    };
    setForm(next);
    setScheduleSnap(promoScheduleKey(next));
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.promoSchedule}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.promoScheduleIntro}</p>
      <p className="mt-2 max-w-3xl text-sm text-slate-500">{t.promoScheduleHint}</p>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <h2 className="text-sm text-slate-300">{t.promoSchedulePick}</h2>
        <div className="mt-3 grid gap-2 md:grid-cols-2 xl:grid-cols-5">
          <select className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100" aria-label={t.promoCategory || "Category"} value={eventForm.category} onChange={(e) => setEventForm({ ...eventForm, category: e.target.value })}>
            <option value="birthday">{t.promoBirthday || "Birthday promo"}</option>
            <option value="general">{t.promoGeneral || "General promo"}</option>
            <option value="stamp">{t.promoStamp || "Stamp card promo"}</option>
            <option value="other">{t.promoOther || "Other"}</option>
          </select>
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" placeholder={t.promoTitle} value={eventForm.title} onChange={(e) => setEventForm({ ...eventForm, title: e.target.value })} />
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" placeholder={t.promoDetails} value={eventForm.details} onChange={(e) => setEventForm({ ...eventForm, details: e.target.value })} />
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" type="date" title={t.promoStarts} value={eventForm.startsOn} onChange={(e) => setEventForm({ ...eventForm, startsOn: e.target.value })} />
          <input className="rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm" type="date" title={t.promoEnds} value={eventForm.endsOn} onChange={(e) => setEventForm({ ...eventForm, endsOn: e.target.value })} />
          {eventForm.category === "stamp" && (
            <label className="flex items-center gap-2 rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-300">
              <span className="shrink-0">{t.stampGoal || "Stamps"}</span>
              <input
                className="w-16 bg-transparent text-slate-100 outline-none"
                type="number"
                min={2}
                max={24}
                aria-label={t.stampGoal || "Stamps"}
                value={eventForm.stampGoal}
                onChange={(e) => setEventForm({ ...eventForm, stampGoal: e.target.value })}
              />
            </label>
          )}
        </div>
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!eventDirty || action.busy !== ""} onClick={() => { void createEvent(); }}>
          {action.busy === "event" && <BusySpinner />}
          {action.busy === "event" ? t.actionWorking : t.addPromo}
          {action.busy === "event" && <SavingDots />}
        </button>
        {action.busy === "event" && <BusyLine label={t.actionWorking} />}
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        {promos.length === 0 && <p className="mb-3 text-sm text-slate-500">{t.promoScheduleNone}</p>}
        <div className="grid gap-2 md:grid-cols-2">
          <label className="block text-sm text-slate-300">
            {t.promoSchedulePick}
            <select
              className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
              value={form.promotionId}
              onChange={(e) => setForm({ ...form, promotionId: e.target.value })}
            >
              <option value="">{t.promoSchedulePick}</option>
              {promos.map((promo) => (
                <option key={promo.id} value={promo.id}>
                  {promo.title}{" · " + (promo.category === "birthday" ? (t.promoBirthday || "Birthday promo") : promo.category === "stamp" ? (t.promoStamp || "Stamp card promo") + (promo.stampGoal ? " · " + promo.stampGoal : "") : promo.category === "other" ? (t.promoOther || "Other") : (t.promoGeneral || "General promo"))}{promo.active ? "" : " (" + t.inactive + ")"}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-sm text-slate-300">
            {t.promoScheduleMode}
            <select
              className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
              value={form.mode}
              onChange={(e) => setForm({ ...form, mode: e.target.value })}
            >
              <option value="monthly">{t.promoScheduleMonthly}</option>
              <option value="every-n-days">{t.promoScheduleEvery}</option>
              <option value="once">{t.promoScheduleOnce}</option>
              <option value="interest">{t.promoScheduleInterest}</option>
            </select>
          </label>
          {form.mode === "monthly" && (
            <label className="block text-sm text-slate-300">
              {t.promoScheduleDay}
              <input
                className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                type="number"
                min={1}
                max={31}
                value={form.dayOfMonth}
                onChange={(e) => setForm({ ...form, dayOfMonth: e.target.value })}
              />
            </label>
          )}
          {form.mode === "every-n-days" && (
            <label className="block text-sm text-slate-300">
              {t.promoScheduleInterval}
              <input
                className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                type="number"
                min={1}
                max={366}
                value={form.intervalDays}
                onChange={(e) => setForm({ ...form, intervalDays: e.target.value })}
              />
            </label>
          )}
          {form.mode === "once" && (
            <label className="block text-sm text-slate-300">
              {t.promoScheduleDate}
              <input
                className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                type="date"
                value={form.runOn}
                onChange={(e) => setForm({ ...form, runOn: e.target.value })}
              />
            </label>
          )}
          {form.mode === "interest" && (
            <p className="self-end text-sm text-slate-400">{t.promoScheduleInterestHint}</p>
          )}
        </div>
        <label className="mt-3 flex items-center gap-2 text-sm text-slate-300">
          <input type="checkbox" checked={form.enabled} onChange={(e) => setForm({ ...form, enabled: e.target.checked })} />
          {t.promoScheduleEnabled}
        </label>
        <div className="mt-3 flex gap-2">
          <button type="button" className={"inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!scheduleDirty || action.busy !== ""} onClick={save}>
            {action.busy === "save" && <BusySpinner />}
            {action.busy === "save" ? t.knowledgeSaving : t.promoScheduleSave}
            {action.busy === "save" && <SavingDots />}
          </button>
          {form.id && (
            <button type="button" className={"rounded bg-slate-800 px-3 py-2 text-sm " + hoverSlate} onClick={() => { setForm(empty); setScheduleSnap(promoScheduleKey(empty)); }}>
              {t.promoScheduleCancel}
            </button>
          )}
        </div>
        {action.busy === "save" && <BusyLine label={t.knowledgeSaving} />}
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <h2 className="text-sm text-slate-300">{t.promoScheduleSaved}</h2>
        {action.busy.indexOf("delete:") === 0 && <BusyLine label={t.knowledgeDeleting} />}
        <ul className="mt-3 space-y-2 text-sm">
          {rows.length === 0 && <li className="text-slate-500">{t.promoScheduleEmpty}</li>}
          {rows.map((row) => (
            <li key={row.id} className="rounded bg-slate-900 px-3 py-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="font-medium">{row.promotionTitle || t.promoSchedulePick}</div>
                  <div className="text-xs text-slate-400">{modeLabel(row.mode)} · {periodText(row)}</div>
                  <div className="text-xs text-slate-500">
                    {row.enabled ? t.active : t.inactive}
                    {row.lastRunAt ? " · " + t.promoScheduleLast + " " + row.lastRunAt : ""}
                  </div>
                </div>
                <div className="flex gap-2">
                  <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => edit(row)}>
                    {t.promoScheduleEdit}
                  </button>
                  <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => requestRemove(row.id)}>
                    {action.busy === "delete:" + row.id && <BusySpinner onDark />}
                    {action.busy === "delete:" + row.id ? t.knowledgeDeleting : t.promoScheduleDelete}
                    {action.busy === "delete:" + row.id && <SavingDots />}
                  </button>
                </div>
              </div>
            </li>
          ))}
        </ul>
      </div>
      {confirmGate.dialog}
    </section>
  );
}
