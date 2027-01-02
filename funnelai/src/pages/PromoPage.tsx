import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { SkeletonRows } from "../components/Skeleton";
import { WalletPanel } from "../components/WalletPanel";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import type { Lang } from "../lib/types";

function todayIso() {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return now.getFullYear() + "-" + month + "-" + day;
}

function nextDay(iso: string) {
  const date = new Date(iso + "T00:00:00");
  if (Number.isNaN(date.getTime())) return "";
  date.setDate(date.getDate() + 1);
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return date.getFullYear() + "-" + month + "-" + day;
}

function tomorrowIso() {
  return nextDay(todayIso());
}

export function PromoSchedulePage({ company, t, lang, onCreateCampaign }: { company: string; t: Record<string, string>; lang: Lang; onCreateCampaign?: (promoId: number) => void }) {
  const [promos, setPromos] = useState<any[]>([]);
  const [rows, setRows] = useState<any[]>([]);
  const emptyEvent = { title: "", details: "", remarks: "", startsOn: "", endsOn: "", category: "general", stampGoal: "10", stampReward: "", schedule: false, mode: "monthly", dayOfMonth: "1", intervalDays: "7", runOn: "" };
  const [eventForm, setEventForm] = useState(emptyEvent);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [initialForm, setInitialForm] = useState(emptyEvent);
  const [detailPromo, setDetailPromo] = useState<any | null>(null);
  const [toggleConfirm, setToggleConfirm] = useState<{ promo: any; activate: boolean } | null>(null);
  const formChanged = JSON.stringify(eventForm) !== JSON.stringify(initialForm);
  const stampValid = eventForm.category !== "stamp" || (Number(eventForm.stampGoal) >= 2 && Number(eventForm.stampGoal) <= 24);
  const scheduleValid = !eventForm.schedule || (
    (eventForm.mode !== "monthly" || (Number(eventForm.dayOfMonth) >= 1 && Number(eventForm.dayOfMonth) <= 31)) &&
    (eventForm.mode !== "every-n-days" || (Number(eventForm.intervalDays) >= 1 && Number(eventForm.intervalDays) <= 366)) &&
    (eventForm.mode !== "once" || eventForm.runOn !== "")
  );
  const datesValid = !eventForm.endsOn || eventForm.endsOn > eventForm.startsOn;
  const eventValid = eventForm.title.trim() !== "" && eventForm.startsOn !== "" && stampValid && scheduleValid && datesValid;
  const eventDirty = formChanged && eventValid;
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [formError, setFormError] = useState("");
  const [note, setNote] = useState("");
  const action = useActionLock();
  const [walletDesign, setWalletDesign] = useState({ cardColor: "navy", sendEnabled: true, pushEnabled: true, nearbyEnabled: false });
  const [walletPrograms, setWalletPrograms] = useState<any[]>([]);
  const deepLinkOpened = useState(() => ({ done: false }))[0];
  const WALLET_COLORS: Record<string, string> = {
    navy: "linear-gradient(150deg,#16294f,#0a1630)", emerald: "linear-gradient(150deg,#0a5c46,#063c2e)",
    rose: "linear-gradient(150deg,#7a1f3d,#4a1224)", charcoal: "linear-gradient(150deg,#2c2c32,#18181c)"
  };
  async function loadWalletDesign() {
    try {
      const out = await api("/api/wallet/" + company + "/overview");
      setWalletPrograms(Array.isArray(out.programs) ? out.programs : []);
      const st = out.settings || {};
      setWalletDesign({ cardColor: st.cardColor || "navy", sendEnabled: st.sendEnabled !== false,
        pushEnabled: st.pushEnabled !== false, nearbyEnabled: st.nearbyEnabled === true });
    } catch { /* Wallet design is optional in promo edit */ }
  }
  useEffect(() => { void loadWalletDesign(); /* eslint-disable-next-line */ }, [company]);
  // Deep link ?page=promoSchedule&promo=<id> preselects that promo for editing.
  useEffect(() => {
    if (deepLinkOpened.done || promos.length === 0) return;
    const wanted = new URLSearchParams(window.location.search).get("promo");
    if (!wanted) { deepLinkOpened.done = true; return; }
    const match = promos.find((row) => String(row.id) === wanted);
    if (match) { deepLinkOpened.done = true; openEdit(match); }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [promos]);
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
    if (!eventForm.startsOn) return t.promoStartRequired || "Choose a start date.";
    const today = todayIso();
    const creating = editingId == null;
    if (creating && eventForm.startsOn <= today) return t.promoStartFuture || "Start date must be a future date.";
    if (eventForm.schedule && !eventForm.endsOn) return t.promoDateRequired || "Choose a start date and an end date.";
    if (eventForm.endsOn && creating && eventForm.endsOn <= today) return t.promoEndFuture || "End date must be a future date.";
    if (eventForm.endsOn && eventForm.endsOn <= eventForm.startsOn) return t.promoDateOrder || "End date must be after the start date.";
    return "";
  }

  async function reloadInitial() {
    setError("");
    if (promos.length === 0) setInitialLoading(true);
    try {
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    void reloadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
    setEditingId(null);
    setFormError("");
    setEventForm(emptyEvent);
    setInitialForm(emptyEvent);
  }

  function openEdit(promo: any) {
    const linked = rows.filter((row) => String(row.promotionId) === String(promo.id) && row.enabled !== false);
    const schedule = linked[0];
    const form = {
      title: promo.title || "",
      details: promo.details || "",
      remarks: promo.remarks || "",
      startsOn: promo.startsOn || "",
      endsOn: promo.endsOn || "",
      category: promo.category || "general",
      stampGoal: promo.stampGoal ? String(promo.stampGoal) : "10",
      stampReward: promo.stampReward || "",
      schedule: !!schedule,
      mode: schedule && schedule.mode ? String(schedule.mode) : "monthly",
      dayOfMonth: schedule && schedule.dayOfMonth ? String(schedule.dayOfMonth) : "1",
      intervalDays: schedule && schedule.intervalDays ? String(schedule.intervalDays) : "7",
      runOn: schedule && schedule.runOn ? String(schedule.runOn).slice(0, 10) : ""
    };
    setEventForm(form);
    setInitialForm(form);
    setDetailPromo(null);
    setFormError("");
    setEditingId(Number(promo.id));
    setAdding(true);
  }

  async function saveSchedule(promotionId: number) {
    const linked = rows.filter((row) => String(row.promotionId) === String(promotionId));
    const current = linked.find((row) => row.enabled !== false) || linked[0];
    if (!eventForm.schedule) {
      if (current && current.enabled !== false) {
        await api("/api/promo-schedules/" + company + "/" + current.id, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ enabled: false })
        });
      }
      return;
    }
    const body = {
      promotionId,
      mode: eventForm.mode,
      dayOfMonth: eventForm.mode === "monthly" ? Number(eventForm.dayOfMonth) : null,
      intervalDays: eventForm.mode === "every-n-days" ? Number(eventForm.intervalDays) : null,
      runOn: eventForm.mode === "once" ? eventForm.runOn : null,
      enabled: true
    };
    if (current) {
      await api("/api/promo-schedules/" + company + "/" + current.id, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body)
      });
      return;
    }
    await api("/api/promo-schedules/" + company, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body)
    });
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
      const payload = {
        title: eventForm.title,
        details: eventForm.details,
        remarks: eventForm.remarks,
        category: eventForm.category,
        stampGoal: eventForm.category === "stamp" ? eventForm.stampGoal : "",
        stampReward: eventForm.category === "stamp" ? eventForm.stampReward : "",
        startsOn: eventForm.startsOn,
        endsOn: eventForm.endsOn
      };
      const saved = editingId == null
        ? await api("/api/promotions/" + company, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload)
        })
        : await api("/api/promotions/" + company + "/" + editingId, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload)
        });
      const promotionId = editingId != null ? editingId : (saved && saved.id != null ? Number(saved.id) : null);
      if (promotionId != null && (eventForm.schedule || editingId != null)) {
        try {
          await saveSchedule(promotionId);
        } catch (scheduleErr) {
          setEventForm(emptyEvent);
          setInitialForm(emptyEvent);
          setEditingId(null);
          setAdding(false);
          await load();
          throw scheduleErr;
        }
      }
      if (eventForm.category === "stamp" && promotionId != null) {
        try {
          const out = await api("/api/wallet/" + company + "/overview");
          const programs = Array.isArray(out.programs) ? out.programs : [];
          const program = programs.find((row: any) => String(row.promotionId) === String(promotionId))
            || programs.find((row: any) => String(row.name || row.event || "") === eventForm.title);
          await api("/api/wallet/" + company + "/settings", {
            method: "PUT", headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ ...walletDesign, nearbyText: "", nearbyLat: null, nearbyLng: null,
              programId: program ? String(program.id) : "", cardName: eventForm.title,
              goal: Number(eventForm.stampGoal) || null, reward: eventForm.stampReward })
          });
        } catch { /* promo saved; wallet design can be retried from promo edit */ }
      }
      setEventForm(emptyEvent);
      setInitialForm(emptyEvent);
      setEditingId(null);
      setAdding(false);
      setNote(t.saved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  function requestDeactivate(promo: any) { if (!action.held()) setToggleConfirm({ promo, activate: false }); }
  function requestActivate(promo: any) { if (!action.held()) setToggleConfirm({ promo, activate: true }); }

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
      setDetailPromo(null);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function activate(id: number): Promise<boolean> {
    if (!action.start("on:" + id)) return false;
    setError("");
    setNote("");
    try {
      await api("/api/promotions/" + company + "/" + id, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ active: true })
      });
      await load();
      return true;
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
      return false;
    } finally {
      action.finish();
    }
  }

  const activateFirstCopy = lang === "zh"
    ? { title: "先启用这个 promo？", message: "这个 promo 未启用。现在启用并继续创建活动？", confirm: "启用并创建" }
    : lang === "ms"
      ? { title: "Aktifkan promo ini dahulu?", message: "Promo ini tidak aktif. Aktifkan sekarang dan teruskan untuk cipta kempen?", confirm: "Aktifkan & cipta" }
      : { title: "Activate this promo first?", message: "This promo is inactive. Activate it now and continue to create the campaign?", confirm: "Activate & create" };

  function requestCreateCampaign(promo: any) {
    if (!onCreateCampaign || action.held()) return;
    if (promo.active) {
      onCreateCampaign(promo.id);
      return;
    }
    confirmGate.ask({
      kind: "deactivate",
      title: activateFirstCopy.title,
      message: activateFirstCopy.message,
      confirmLabel: activateFirstCopy.confirm,
      run: async () => {
        if (await activate(promo.id)) onCreateCampaign(promo.id);
      }
    });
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
  // Fixed widths so every row's actions line up: Create campaign / Edit / Deactivate-or-Activate.
  const actCreate = "inline-flex w-[140px] shrink-0 items-center justify-center gap-1.5 whitespace-nowrap overflow-hidden rounded-full bg-gold-grad px-2 py-1 text-xs font-bold text-[#1a1206] disabled:opacity-60";
  const actEdit = "inline-flex w-[68px] shrink-0 items-center justify-center whitespace-nowrap overflow-hidden rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-60 " + hoverSlate;
  const actToggle = "inline-flex w-[112px] shrink-0 items-center justify-center gap-1.5 whitespace-nowrap overflow-hidden rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-60 " + hoverSlate;

  return (
    <section>
      <div className="flex items-start justify-between gap-4">
        <div>
          <h1 className="text-4xl leading-none text-[#f4eee2]">{t.promoSchedule}</h1>
          <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.promoScheduleIntro}</p>
        </div>
        <button
          type="button"
          className={"shrink-0 inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] "}
          onClick={() => {
            setEventForm(emptyEvent);
            setInitialForm(emptyEvent);
            setEditingId(null);
            setFormError("");
            setAdding(true);
          }}
        >
          {t.addPromo || "Add promo event"}
        </button>
      </div>
      <p className="mt-2 max-w-3xl text-sm text-slate-500">{t.promoScheduleHint}</p>
      {error && <p className="mt-2 text-sm text-red-300">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>{t.retry || "Retry"}</button></p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}
      {adding && (
      <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4">
      <div className="mt-8 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl" role="dialog" aria-label={editingId == null ? (t.addPromo || "Add promo event") : (t.promoEditTitle || "Edit promo event")}>
        <div className="flex items-start justify-between gap-3">
          <h2 className="text-sm font-medium text-white">{editingId == null ? (t.addPromo || "Add promo event") : (t.promoEditTitle || "Edit promo event")}</h2>
          <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate} aria-label={t.close || "Close"} onClick={closeAdd}>×</button>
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
              <input className={field} type="number" min={2} max={24} value={eventForm.stampGoal} onChange={(e) => {
                const goal = e.target.value;
                const title = /B\d+F1/i.test(eventForm.title) && Number(goal) >= 2
                  ? eventForm.title.replace(/B\d+F1/i, "B" + goal + "F1") : eventForm.title;
                setEventForm({ ...eventForm, stampGoal: goal, title });
              }} />
              <span className="mt-1 block text-xs text-slate-500">{t.stampSyncHint || "Card name, goal and reward sync to Wallet, Chatbot and staff scan."}</span>
            </label>
          )}
          {eventForm.category === "stamp" && (
            <label className="block text-sm text-slate-300">
              {t.stampReward || "Reward when full"}
              <input className={field} value={eventForm.stampReward} placeholder={t.stampRewardPh || "e.g. 1 free Skin Booster session"} onChange={(e) => setEventForm({ ...eventForm, stampReward: e.target.value })} />
            </label>
          )}
          {eventForm.category === "stamp" && (
            <div className="md:col-span-2 rounded-2xl border border-[rgba(216,180,106,.3)] p-3">
              <div className="text-sm font-semibold text-slate-100">Wallet design</div>
              <p className="mt-0.5 text-xs text-slate-500">Promo is the single source: card name, goal and reward above sync to Wallet. Colour and toggles save with this promo.</p>
              <div className="mt-3 rounded-[20px] border border-[rgba(216,180,106,.35)] p-4" style={{ background: WALLET_COLORS[walletDesign.cardColor] || WALLET_COLORS.navy }}>
                <div className="flex items-start justify-between gap-3">
                  <div className="text-xs uppercase tracking-wide text-[#d8b46a]">{eventForm.title || "Stamp card"}</div>
                  <div className="text-xl font-bold text-[#f4eee2]">0 / {Math.max(1, Number(eventForm.stampGoal) || 0)}</div>
                </div>
                <div className="mt-2 flex flex-wrap gap-1.5">
                  {Array.from({ length: Math.min(Math.max(1, Number(eventForm.stampGoal) || 1), 20) }).map((_, i) => (
                    <span key={i} className="inline-block h-4 w-4 rounded-full border border-slate-500" />))}
                </div>
                {eventForm.stampReward && <div className="mt-3 text-sm text-[#f4eee2]">Reward: {eventForm.stampReward}</div>}
              </div>
              <div className="mt-3 flex flex-wrap gap-2">
                {Object.keys(WALLET_COLORS).map((color) => (
                  <button key={color} type="button" aria-label={color} title={color}
                    onClick={() => setWalletDesign({ ...walletDesign, cardColor: color })}
                    className={"h-9 w-14 rounded-lg border-2 " + (walletDesign.cardColor === color ? "border-[#d8b46a]" : "border-slate-700")}
                    style={{ background: WALLET_COLORS[color] }} />))}
              </div>
              {([["sendEnabled", "Send Add to Wallet link in chat"], ["pushEnabled", "Push pass balance updates"], ["nearbyEnabled", "Nearby reminder (Apple)"]] as const).map(([key, label]) => (
                <label key={key} className="mt-2 flex items-center justify-between gap-3 text-sm text-slate-300">
                  {label}
                  <input type="checkbox" checked={walletDesign[key]}
                    onChange={(e) => setWalletDesign({ ...walletDesign, [key]: e.target.checked })} />
                </label>
              ))}
              {editingId != null ? (
                <>
                  <WalletPanel company={company} lang={lang} />
                  <a className="mt-2 inline-block text-xs text-[#d8b46a] underline"
                    href={"?page=wallet&promo=" + editingId}>Open Wallet tab (scan / status)</a>
                </>
              ) : (
                <p className="mt-2 text-xs text-slate-500">Save this promo first, then scan / manual code appears here.</p>
              )}
            </div>
          )}
          <label className="block text-sm text-slate-300">
            {t.promoStarts || "Starts"}
            <input className={field} type="date" required value={eventForm.startsOn} min={editingId == null ? tomorrowIso() : undefined} onChange={(e) => setEventForm({ ...eventForm, startsOn: e.target.value })} />
          </label>
          <label className="block text-sm text-slate-300">
            {t.promoEnds || "Ends"}
            <input className={field} type="date" value={eventForm.endsOn} min={editingId == null && eventForm.startsOn ? nextDay(eventForm.startsOn) : undefined} onChange={(e) => setEventForm({ ...eventForm, endsOn: e.target.value })} />
          </label>
          <label className="flex items-center gap-2 text-sm text-slate-300 md:col-span-2">
            <input type="checkbox" checked={eventForm.schedule} onChange={(e) => setEventForm({ ...eventForm, schedule: e.target.checked })} />
            {t.promoScheduleBox || "Schedule?"}
          </label>
          {eventForm.schedule && (
            <>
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
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-40 disabled:cursor-not-allowed "} title={!formChanged ? (t.noChanges || "No changes") : undefined} disabled={!eventDirty || action.busy !== ""} onClick={() => { void createEvent(); }}>
          {action.busy === "event" && <BusySpinner />}
          {action.busy === "event" ? t.actionWorking : (editingId != null ? (t.save || "Save") : (eventForm.schedule ? (t.promoAddSchedule || "Add promo event and schedule") : (t.addPromo || "Add promo event")))}
          {action.busy === "event" && <SavingDots />}
        </button>
        {action.busy === "event" && <BusyLine label={t.actionWorking} />}
      </div>
      </div>
      )}

      {detailPromo && (
      <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setDetailPromo(null)}>
      <div className="mt-8 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl" role="dialog" aria-label={detailPromo.title || "Promo event"} onClick={(e) => e.stopPropagation()}>
        <div className="flex items-start justify-between gap-3">
          <h2 className="text-base font-medium text-white">{detailPromo.title}</h2>
          <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate} aria-label={t.close || "Close"} onClick={() => setDetailPromo(null)}>×</button>
        </div>
        <dl className="mt-3 grid gap-3 text-sm md:grid-cols-2">
          <div><dt className="text-xs text-slate-500">{t.promoCategory || "Category"}</dt><dd className="mt-1 text-slate-200">{categoryLabel(detailPromo.category)}{detailPromo.category === "stamp" && detailPromo.stampGoal ? " · " + detailPromo.stampGoal + " " + (t.stampGoal || "Stamps") : ""}</dd></div>
          <div><dt className="text-xs text-slate-500">{t.status || "Status"}</dt><dd className="mt-1 text-slate-200">{detailPromo.expired ? (t.promoExpired || "Expired") : detailPromo.active ? (t.active || "Active") : t.inactive}</dd></div>
          <div className="md:col-span-2"><dt className="text-xs text-slate-500">{t.promoDescription || "Description"}</dt><dd className="mt-1 whitespace-pre-wrap text-slate-200">{detailPromo.details || "—"}</dd></div>
          <div className="md:col-span-2"><dt className="text-xs text-slate-500">{t.promoRemarks || "Remarks"}</dt><dd className="mt-1 whitespace-pre-wrap text-slate-400">{detailPromo.remarks || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{t.promoStarts || "Starts"}</dt><dd className="mt-1 text-slate-200">{detailPromo.startsOn || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{t.promoEnds || "Ends"}</dt><dd className="mt-1 text-slate-200">{detailPromo.endsOn || "—"}</dd></div>
          <div className="md:col-span-2"><dt className="text-xs text-slate-500">{t.promoScheduleBox || "Schedule?"}</dt><dd className="mt-1 text-slate-200">{(() => { const linked = rows.filter((row) => String(row.promotionId) === String(detailPromo.id)); return linked.length === 0 ? "—" : linked.map((row) => modeLabel(row.mode) + " · " + periodText(row) + (row.enabled === false ? " · " + t.inactive : "")).join(", "); })()}</dd></div>
        </dl>
        <div className="mt-4 flex flex-wrap items-center gap-2">
          {onCreateCampaign && (
            <button type="button" className={actCreate} disabled={action.busy !== ""} onClick={() => requestCreateCampaign(detailPromo)}>
              {action.busy === "on:" + detailPromo.id && <BusySpinner />}
              {t.createCampaign || "Create campaign"}
            </button>
          )}
          <button type="button" className={actEdit} disabled={action.busy !== ""} onClick={() => openEdit(detailPromo)}>
            {t.promoEdit || "Edit"}
          </button>
          {detailPromo.active ? (
            <button type="button" className={actToggle} disabled={action.busy !== ""} onClick={() => requestDeactivate(detailPromo)}>
              {action.busy === "off:" + detailPromo.id && <BusySpinner onDark />}
              {action.busy === "off:" + detailPromo.id ? t.actionWorking : (t.deactivate || "Deactivate")}
            </button>
          ) : (
            <button type="button" className={actToggle} disabled={action.busy !== ""} onClick={() => requestActivate(detailPromo)}>
              {action.busy === "on:" + detailPromo.id && <BusySpinner onDark />}
              {action.busy === "on:" + detailPromo.id ? t.actionWorking : (t.usersActivate || "Activate")}
            </button>
          )}
        </div>
      </div>
      </div>
      )}

      <div className="mt-4 overflow-x-auto rounded-xl border border-slate-800 bg-slate-950">
        <h2 className="px-4 pt-4 text-sm text-slate-300">{t.promotions || "Promo events"}</h2>
        {(action.busy.indexOf("off:") === 0 || action.busy.indexOf("on:") === 0 || action.busy.indexOf("cancel:") === 0) && <div className="px-4"><BusyLine label={t.actionWorking} /></div>}
        {initialLoading && promos.length === 0
          ? <div className="px-4 pb-4"><SkeletonRows count={4} className="mt-3" /></div>
          : promos.length === 0 && <p className="px-4 py-3 text-sm text-slate-500">{t.promoScheduleNone || "No promo events yet."}</p>}
        {promos.length > 0 && (
          <table className="mt-3 w-full min-w-[1080px] text-left text-sm">
            <thead>
              <tr className="border-y border-slate-800 text-xs text-slate-400">
                <th className="px-4 py-2 font-medium">{t.promoTitle || "Title"}</th>
                <th className="px-4 py-2 font-medium">{t.promoCategory || "Category"}</th>
                <th className="px-4 py-2 font-medium">{t.promoDescription || "Description"}</th>
                <th className="px-4 py-2 font-medium">{t.promoRemarks || "Remarks"}</th>
                <th className="px-4 py-2 font-medium">{t.promoStarts || "Starts"}</th>
                <th className="px-4 py-2 font-medium">{t.promoEnds || "Ends"}</th>
                <th className="px-4 py-2 font-medium">{t.promoScheduleBox || "Schedule?"}</th>
                <th className="w-[368px] px-4 py-2 font-medium"></th>
              </tr>
            </thead>
            <tbody>
              {promos.map((promo) => {
                const linked = rows.filter((row) => String(row.promotionId) === String(promo.id));
                return (
                  <tr key={promo.id} className="cursor-pointer border-b border-slate-800 align-top hover:bg-slate-900" onClick={() => setDetailPromo(promo)}>
                    <td className="px-4 py-2 font-medium">{promo.title}</td>
                    <td className="px-4 py-2 text-slate-300">{categoryLabel(promo.category)}{promo.category === "stamp" && promo.stampGoal ? " · " + promo.stampGoal : ""}</td>
                    <td className="max-w-xs px-4 py-2 text-slate-400">{promo.details || "—"}</td>
                    <td className="max-w-xs px-4 py-2 text-slate-500">{promo.remarks || "—"}</td>
                    <td className="px-4 py-2 text-slate-300">{promo.startsOn || "—"}</td>
                    <td className="px-4 py-2 text-slate-300">{promo.endsOn || "—"}{promo.expired ? " · " + (t.promoExpired || "Expired") : ""}{!promo.active ? " · " + t.inactive : ""}</td>
                    <td className="px-4 py-2 text-slate-300">{linked.length === 0 ? "—" : linked.map((row) => modeLabel(row.mode) + " · " + periodText(row) + (row.enabled === false ? " · " + t.inactive : "")).join(", ")}</td>
                    <td className="w-[368px] px-4 py-2">
                      <div className="flex flex-col items-end gap-2">
                        <div className="flex items-center justify-end gap-2">
                          {onCreateCampaign ? (
                            <button type="button" className={actCreate} disabled={action.busy !== ""} onClick={(e) => { e.stopPropagation(); requestCreateCampaign(promo); }}>
                              {action.busy === "on:" + promo.id && <BusySpinner />}
                              {t.createCampaign || "Create campaign"}
                            </button>
                          ) : (
                            <span className="w-[140px] shrink-0" />
                          )}
                          <button type="button" className={actEdit} disabled={action.busy !== ""} onClick={(e) => { e.stopPropagation(); openEdit(promo); }}>
                            {t.promoEdit || "Edit"}
                          </button>
                          {promo.active ? (
                            <button type="button" className={actToggle} disabled={action.busy !== ""} onClick={(e) => { e.stopPropagation(); requestDeactivate(promo); }}>
                              {action.busy === "off:" + promo.id && <BusySpinner onDark />}
                              {action.busy === "off:" + promo.id ? t.actionWorking : (t.deactivate || "Deactivate")}
                              {action.busy === "off:" + promo.id && <SavingDots />}
                            </button>
                          ) : (
                            <button type="button" className={actToggle} disabled={action.busy !== ""} onClick={(e) => { e.stopPropagation(); requestActivate(promo); }}>
                              {action.busy === "on:" + promo.id && <BusySpinner onDark />}
                              {action.busy === "on:" + promo.id ? t.actionWorking : (t.usersActivate || "Activate")}
                              {action.busy === "on:" + promo.id && <SavingDots />}
                            </button>
                          )}
                        </div>
                        {linked.some((row) => row.enabled !== false) && (
                          <button type="button" className={actToggle} disabled={action.busy !== ""} onClick={(e) => { e.stopPropagation(); void cancelSchedule(promo.id); }}>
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
            {toggleConfirm && (
      <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setToggleConfirm(null)}>
      <div className="mt-16 w-full max-w-md rounded-[20px] border border-[rgba(216,180,106,.3)] bg-card-grad p-5 shadow-2xl" role="dialog" aria-modal="true"
        aria-label={toggleConfirm.activate ? "Activate promo" : "Deactivate promo"} onClick={(e) => e.stopPropagation()}>
        <h2 className="text-base font-semibold text-white">{toggleConfirm.activate ? "Activate" : "Deactivate"}: {toggleConfirm.promo.title}</h2>
        <dl className="mt-3 grid gap-2 text-sm">
          <div className="flex justify-between gap-3"><dt className="text-slate-500">Category</dt><dd className="text-slate-200">{categoryLabel(toggleConfirm.promo.category)}{toggleConfirm.promo.category === "stamp" && toggleConfirm.promo.stampGoal ? " · " + toggleConfirm.promo.stampGoal + " stamps" : ""}</dd></div>
          <div className="flex justify-between gap-3"><dt className="text-slate-500">Dates</dt><dd className="text-slate-200">{toggleConfirm.promo.startsOn || "—"} → {toggleConfirm.promo.endsOn || "—"}</dd></div>
          <div className="flex justify-between gap-3"><dt className="text-slate-500">Audience</dt><dd className="text-slate-200">Opt-in customers only, when a campaign is created</dd></div>
          <div className="flex justify-between gap-3"><dt className="text-slate-500">Schedule</dt><dd className="text-slate-200">{(() => { const linked = rows.filter((row) => String(row.promotionId) === String(toggleConfirm.promo.id) && row.enabled !== false); return linked.length ? linked.map((row) => modeLabel(row.mode) + " · " + periodText(row)).join(", ") : "None"; })()}</dd></div>
        </dl>
        <p className="mt-3 rounded-xl border border-[rgba(216,180,106,.25)] px-3 py-2 text-sm text-slate-300">
          {toggleConfirm.activate
            ? "Activating only makes this promo available. Nothing is sent to customers until you create and send a campaign."
            : "Deactivating stops this promo and its schedule. Customers already joined keep their stamp card; nothing new is sent."}
        </p>
        <div className="mt-4 flex justify-end gap-2">
          <button type="button" className="rounded-full border border-slate-600 px-4 py-2 text-sm text-slate-200" onClick={() => setToggleConfirm(null)}>{t.usersCancel || "Cancel"}</button>
          <button type="button" disabled={action.busy !== ""}
            className="rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] disabled:opacity-50"
            onClick={() => { const c = toggleConfirm; setToggleConfirm(null);
              if (c.activate) { void activate(c.promo.id).then((ok) => { if (ok && detailPromo && String(detailPromo.id) === String(c.promo.id)) setDetailPromo({ ...detailPromo, active: true }); }); }
              else { void deactivate(c.promo.id); } }}>
            Confirm {toggleConfirm.activate ? "activate" : "deactivate"}
          </button>
        </div>
      </div>
      </div>
      )}
      {confirmGate.dialog}
    </section>
  );
}
