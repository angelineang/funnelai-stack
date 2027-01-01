import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { SkeletonRows } from "../components/Skeleton";

export function AdsPage({ company, t }: { company: string; t: Record<string, string> }) {
  return (
    <div className="grid gap-4">
      <div>
        <h2 className="font-serif text-2xl text-white">{t.adsPageTitle || "Manage ads"}</h2>
        <p className="mt-1 text-sm leading-6 text-slate-400">{t.adsPageIntro || "Create, edit, pause and resume Meta ads. New campaigns start paused — nothing spends until you confirm activation. Results and numbers stay in Analytics."}</p>
      </div>
      <AdsManager company={company} t={t} />
    </div>
  );
}

const fmtSchedule = (v: any) => v ? new Date(v).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur", day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" }) : "";
const toLocalInput = (v: any) => {
  if (!v) return "";
  const d = new Date(v); if (isNaN(d.getTime())) return "";
  const kl = new Date(d.toLocaleString("en-US", { timeZone: "Asia/Kuala_Lumpur" }));
  const pad = (n: number) => String(n).padStart(2, "0");
  return kl.getFullYear() + "-" + pad(kl.getMonth() + 1) + "-" + pad(kl.getDate()) + "T" + pad(kl.getHours()) + ":" + pad(kl.getMinutes());
};

function AdsManager({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [name, setName] = useState("");
  const [budget, setBudget] = useState("30");
  const [objective, setObjective] = useState("OUTCOME_LEADS");
  const [confirm, setConfirm] = useState<any>(null);
  const [editing, setEditing] = useState<any>(null);
  const base = "/api/analytics/" + company + "/ads";
  const load = () => api(base).then(setData).catch((e: any) => setError(String(e.message || e)));
  useEffect(() => { void load(); }, [company]);
  const act = async (fn: () => Promise<any>) => {
    setBusy(true); setError("");
    try { await fn(); await load(); }
    catch (e: any) { setError(String(e.message || e)); }
    finally { setBusy(false); setConfirm(null); setEditing(null); }
  };
  const row = (kind: string, item: any) => (
    <div key={kind + item.id} className="flex flex-wrap items-center gap-2 rounded-lg bg-[#0b1020] px-3 py-2 text-xs">
      <span className="min-w-0 flex-1 truncate text-slate-200">{String(item.name || item.id)}
        {item.sample && <span className="ml-2 rounded bg-amber-500/20 px-1.5 py-0.5 text-[10px] text-amber-200">{t.analyticsAdsSample || "Sample — preview only"}</span>}
      </span>
      <span className="text-slate-400">{item.scheduleStatus === "SCHEDULED" ? (t.analyticsAdsScheduled || "Scheduled")
        : item.scheduleStatus === "ENDED" ? (t.analyticsAdsEnded || "Ended")
        : item.scheduleStatus === "RUNNING" ? (t.analyticsAdsRunning || "Running")
        : item.status === "ACTIVE" ? (t.analyticsAdsActive || "Active") : (t.analyticsAdsPaused || "Paused")}</span>
      {(item.startTime || item.endTime) && <span className="text-slate-500">{fmtSchedule(item.startTime)}{item.endTime ? " → " + fmtSchedule(item.endTime) : ""} MYT</span>}
      {item.dailyBudget != null && <span className="text-slate-400">RM{(Number(item.dailyBudget) / 100).toFixed(2)}/day</span>}
      {!item.sample && <>
        <button type="button" disabled={busy} className="rounded border border-slate-700 px-2 py-1 text-slate-200 disabled:opacity-40"
          onClick={() => setEditing({ kind, id: item.id, name: String(item.name || ""), budget: item.dailyBudget != null ? String(Number(item.dailyBudget) / 100) : "", startTime: toLocalInput(item.startTime), endTime: toLocalInput(item.endTime), activateOnSchedule: false })}>{t.analyticsAdsEdit || "Edit"}</button>
        {item.status === "ACTIVE"
          ? <button type="button" disabled={busy} className="rounded border border-slate-700 px-2 py-1 text-slate-200 disabled:opacity-40"
              onClick={() => void act(() => api(base + "/" + kind + "/" + item.id + "/pause", { method: "POST" }))}>{t.analyticsAdsPause || "Pause"}</button>
          : <button type="button" disabled={busy} className="rounded bg-gold-grad px-2 py-1 font-semibold text-[#1a1206] disabled:opacity-40"
              onClick={() => setConfirm({ kind, id: item.id, name: String(item.name || "") })}>{t.analyticsAdsResume || "Resume"}</button>}
      </>}
    </div>
  );
  const section = (label: string, kind: string, items: any) => Array.isArray(items) && items.length > 0 ? (
    <div className="mt-2"><p className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</p>
      <div className="mt-1 grid gap-1.5">{items.map((item: any) => row(kind, item))}</div></div>
  ) : null;
  return (
    <div className="mt-3 rounded-lg bg-[#0f1a31] px-3 py-2.5">
      <h4 className="text-sm font-medium text-white">{t.analyticsAdsManageTitle || "Manage ads"}</h4>
      <p className="mt-1 text-xs leading-5 text-slate-400">{data?.note || t.analyticsAdsManageNote || "New campaigns start paused. Nothing spends until you confirm activation."}</p>
      {error && <p className="mt-2 text-xs text-rose-300">{error}</p>}
      {!data && !error && <SkeletonRows count={2} />}
      {data && <>
        {section(t.analyticsAdsCampaigns || "Campaigns", "campaigns", data.campaigns)}
        {section(t.analyticsAdsAdsets || "Ad sets", "adsets", data.adsets)}
        {section(t.analyticsAdsAds || "Ads", "ads", data.ads)}
        <div className="mt-3 grid gap-2 border-t border-slate-800 pt-3 sm:grid-cols-4">
          <input value={name} onChange={(e) => setName(e.target.value)} placeholder={t.analyticsAdsName || "Campaign name"}
            className="rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-xs text-white sm:col-span-2" />
          <input value={budget} onChange={(e) => setBudget(e.target.value)} inputMode="decimal" aria-label={t.analyticsAdsDailyBudget || "Daily budget (RM)"}
            className="rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-xs text-white" />
          <select value={objective} onChange={(e) => setObjective(e.target.value)} aria-label={t.analyticsAdsObjective || "Goal"}
            className="rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-xs text-white">
            <option value="OUTCOME_LEADS">Leads / WhatsApp</option>
            <option value="OUTCOME_TRAFFIC">Traffic</option>
            <option value="OUTCOME_ENGAGEMENT">Engagement</option>
            <option value="OUTCOME_SALES">Sales</option>
            <option value="OUTCOME_AWARENESS">Awareness</option>
          </select>
        </div>
        <button type="button" disabled={busy || !name.trim()}
          className="mt-2 rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
          onClick={() => void act(async () => {
            await api(base + "/campaigns", { method: "POST", body: JSON.stringify({ name: name.trim(), objective, dailyBudget: Number(budget) || undefined }) });
            setName("");
          })}>{t.analyticsAdsCreate || "Create campaign (paused)"}</button>
      </>}
      {editing && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
          <div className="w-full max-w-sm rounded-2xl bg-[#0f1a31] p-5">
            <h3 className="text-base font-medium text-white">{t.analyticsAdsEdit || "Edit"}</h3>
            <input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })}
              className="mt-3 w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-white" />
            {editing.kind !== "ads" && <input value={editing.budget} onChange={(e) => setEditing({ ...editing, budget: e.target.value })} inputMode="decimal"
              aria-label={t.analyticsAdsDailyBudget || "Daily budget (RM)"}
              className="mt-2 w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-white" />}
            {editing.kind === "adsets" && <>
              <p className="mt-3 text-xs leading-5 text-slate-400">{t.analyticsAdsScheduleNote || "Schedule (Malaysia time). Meta stops delivery automatically at the end time."}</p>
              <label className="mt-2 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsScheduleStart || "Start"}</label>
              <input type="datetime-local" value={editing.startTime || ""} onChange={(e) => setEditing({ ...editing, startTime: e.target.value })}
                className="mt-1 w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-white" />
              <label className="mt-2 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsScheduleEnd || "End (auto-pause)"}</label>
              <input type="datetime-local" value={editing.endTime || ""} onChange={(e) => setEditing({ ...editing, endTime: e.target.value })}
                className="mt-1 w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-white" />
              <label className="mt-3 flex items-center gap-2 text-xs text-slate-300">
                <input type="checkbox" checked={!!editing.activateOnSchedule} onChange={(e) => setEditing({ ...editing, activateOnSchedule: e.target.checked })} />
                {t.analyticsAdsActivateOnSchedule || "Activate on schedule (can spend — confirmation required)"}
              </label>
            </>}
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200" onClick={() => setEditing(null)}>{t.analyticsAdsCancel || "Cancel"}</button>
              <button type="button" disabled={busy} className="rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => {
                  const payload: any = { name: editing.name, dailyBudget: Number(editing.budget) || undefined };
                  if (editing.kind === "adsets") {
                    if (editing.startTime) payload.startTime = editing.startTime;
                    if (editing.endTime) payload.endTime = editing.endTime;
                    if (editing.activateOnSchedule) payload.activateOnSchedule = true;
                  }
                  if (payload.activateOnSchedule) setConfirm({ kind: editing.kind, id: editing.id, name: editing.name, payload });
                  else void act(() => api(base + "/" + editing.kind + "/" + editing.id, { method: "PATCH", body: JSON.stringify(payload) }));
                }}>{t.analyticsAdsSave || "Save"}</button>
            </div>
          </div>
        </div>
      )}
      {confirm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
          <div className="w-full max-w-sm rounded-2xl bg-[#0f1a31] p-5">
            <h3 className="text-base font-medium text-white">{t.analyticsAdsConfirmTitle || "Start spending?"}</h3>
            <p className="mt-2 text-sm leading-6 text-slate-300">{confirm.name} — {t.analyticsAdsConfirmBody || "This will activate the ad and Meta may charge your ad account. Continue only if you approve the budget."}</p>
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200" onClick={() => setConfirm(null)}>{t.analyticsAdsCancel || "Cancel"}</button>
              <button type="button" disabled={busy} className="rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => void act(() => confirm.payload
                  ? api(base + "/" + confirm.kind + "/" + confirm.id, { method: "PATCH", body: JSON.stringify({ ...confirm.payload, confirmed: true }) })
                  : api(base + "/" + confirm.kind + "/" + confirm.id + "/resume", { method: "POST", body: JSON.stringify({ confirmed: true }) }))}>{t.analyticsAdsConfirmYes || "Yes, activate"}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

