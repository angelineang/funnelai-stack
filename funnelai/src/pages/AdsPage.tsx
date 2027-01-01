import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { SkeletonRows } from "../components/Skeleton";

export function AdsPage({ company, t, onNavigate }: { company: string; t: Record<string, string>; onNavigate?: (target: string) => void }) {
  return (
    <div className="grid gap-4">
      <div>
        <h2 className="font-serif text-2xl text-white">{t.adsPageTitle || "Manage ads"}</h2>
        <p className="mt-1 text-sm leading-6 text-slate-400">{t.adsPageIntro || "Create, edit, pause and resume your Facebook and Instagram ads. New ads start paused — nothing spends until you confirm."}</p>
      </div>
      <AdsManager company={company} t={t} onNavigate={onNavigate} />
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
const num = (v: any) => v == null || v === "" || isNaN(Number(v)) ? "—" : Number(v).toLocaleString("en-MY");
const money = (v: any) => v == null || v === "" || isNaN(Number(v)) ? "—" : "RM" + Number(v).toFixed(2);

function AdsManager({ company, t, onNavigate }: { company: string; t: Record<string, string>; onNavigate?: (target: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [tab, setTab] = useState<"campaigns" | "adsets" | "ads">("campaigns");
  const [creating, setCreating] = useState(false);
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
    finally { setBusy(false); setConfirm(null); setEditing(null); setCreating(false); }
  };
  const connected = data && data.status === "ok";
  const items: any[] = data && Array.isArray(data[tab]) ? data[tab] : [];
  const statusLabel = (item: any) => item.scheduleStatus === "SCHEDULED" ? (t.analyticsAdsScheduled || "Scheduled")
    : item.scheduleStatus === "ENDED" ? (t.analyticsAdsEnded || "Ended")
    : item.scheduleStatus === "RUNNING" || item.status === "ACTIVE" ? (t.analyticsAdsRunning || "Running")
    : (t.analyticsAdsPaused || "Paused");
  const tabs = [
    { id: "campaigns" as const, label: t.analyticsAdsCampaigns || "Campaigns" },
    { id: "adsets" as const, label: t.analyticsAdsAdsets || "Ad sets" },
    { id: "ads" as const, label: t.analyticsAdsAds || "Ads" },
  ];
  const inputCls = "w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-white";
  return (
    <div className="rounded-xl bg-[#0f1a31] px-4 py-4">
      <div className="flex flex-wrap items-center gap-3">
        <div className="min-w-0 flex-1">
          <h4 className="text-sm font-medium text-white">{t.analyticsAdsManageTitle || "Manage ads"}</h4>
          <p className="mt-1 text-xs leading-5 text-slate-400">
            {connected
              ? (t.analyticsAdsManageNote || "New ads start paused. Nothing spends until you confirm.")
              : (t.adsConnectNote || "Connect Facebook to manage ads here.")}
          </p>
        </div>
        {connected
          ? <button type="button" disabled={busy} onClick={() => setCreating(true)}
              className="rounded-full bg-gold-grad px-5 py-2 text-sm font-semibold text-[#1a1206] disabled:opacity-40">+ {t.adsCreateButton || "Create ads"}</button>
          : data && <button type="button" onClick={() => {
                // SPA page state is not in the URL, so a plain ?page= link can
                // match the current URL and do nothing. Navigate in-app and
                // set the hash Dashboard scrolls to once its data loads.
                window.history.pushState({}, "", window.location.pathname + "?page=dashboard#platform-connections");
                if (onNavigate) onNavigate("dashboard");
                else window.location.assign("?page=dashboard#platform-connections");
              }}
              className="rounded-full bg-gold-grad px-5 py-2 text-sm font-semibold text-[#1a1206]">{t.adsConnectButton || "Connect Facebook"}</button>}
      </div>
      {error && <p className="mt-2 text-xs text-rose-300">{error}</p>}
      {!data && !error && <SkeletonRows count={3} />}
      {data && <>
        <div className="mt-4 flex flex-wrap gap-1" role="tablist" aria-label={t.analyticsAdsManageTitle || "Manage ads"}>
          {tabs.map((x) => (
            <button key={x.id} type="button" role="tab" aria-selected={tab === x.id} onClick={() => setTab(x.id)}
              className={"rounded-full px-4 py-1.5 text-xs font-medium " + (tab === x.id ? "bg-gold-grad font-semibold text-[#1a1206]" : "border border-slate-700 text-slate-300")}>{x.label}</button>
          ))}
          <span className="ml-auto self-center text-[11px] text-slate-500">{t.adsResultsNote || "Results: last 30 days"}</span>
        </div>
        <div className="mt-3 overflow-x-auto rounded-lg border border-slate-800">
          <table className="w-full min-w-[980px] text-left text-xs">
            <thead className="bg-[#0b1020] text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-3 py-2.5 font-medium">{t.adsColName || "Name"}</th>
                <th className="px-3 py-2.5 font-medium">{t.adsColStatus || "Status"}</th>
                <th className="px-3 py-2.5 font-medium">{t.adsColBudget || "Budget"}</th>
                <th className="px-3 py-2.5 font-medium">{t.adsColSchedule || "Schedule"}</th>
                <th className="px-3 py-2.5 text-right font-medium">{t.adsColResults || "Results"}</th>
                <th className="px-3 py-2.5 text-right font-medium">{t.adsColSpend || "Spend"}</th>
                <th className="px-3 py-2.5 text-right font-medium">{t.adsColImpressions || "Impressions"}</th>
                <th className="px-3 py-2.5 text-right font-medium">{t.adsColClicks || "Clicks"}</th>
                <th className="px-3 py-2.5 text-right font-medium">{t.adsColActions || "Actions"}</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item: any) => (
                <tr key={tab + item.id} className="border-t border-slate-800/80 hover:bg-white/[0.02]">
                  <td className="max-w-[280px] px-3 py-3">
                    <span className="block truncate font-medium text-slate-100" title={String(item.name || "")}>{String(item.name || item.id)}</span>
                    {item.sample && <span className="mt-1 inline-block rounded bg-amber-500/20 px-1.5 py-0.5 text-[10px] text-amber-200">{t.analyticsAdsSample || "Sample"}</span>}
                  </td>
                  <td className="px-3 py-3"><span className={"rounded-full px-2 py-0.5 text-[11px] " + (statusLabel(item) === (t.analyticsAdsRunning || "Running") ? "bg-emerald-500/15 text-emerald-300" : "bg-slate-800 text-slate-300")}>{statusLabel(item)}</span></td>
                  <td className="whitespace-nowrap px-3 py-3 text-slate-300">{item.dailyBudget != null ? "RM" + (Number(item.dailyBudget) / 100).toFixed(2) + (t.adsPerDay || "/day") : item.lifetimeBudget != null ? "RM" + (Number(item.lifetimeBudget) / 100).toFixed(2) : "—"}</td>
                  <td className="whitespace-nowrap px-3 py-3 text-slate-400">{(item.startTime || item.endTime) ? fmtSchedule(item.startTime) + (item.endTime ? " → " + fmtSchedule(item.endTime) : "") : "—"}</td>
                  <td className="px-3 py-3 text-right text-slate-200">{num(item.results)}</td>
                  <td className="px-3 py-3 text-right text-slate-200">{money(item.spend)}</td>
                  <td className="px-3 py-3 text-right text-slate-200">{num(item.impressions)}</td>
                  <td className="px-3 py-3 text-right text-slate-200">{num(item.clicks)}</td>
                  <td className="whitespace-nowrap px-3 py-3 text-right">
                    {!item.sample && <span className="inline-flex gap-1.5">
                      <button type="button" disabled={busy} className="rounded border border-slate-700 px-2 py-1 text-slate-200 disabled:opacity-40"
                        onClick={() => setEditing({ kind: tab, id: item.id, name: String(item.name || ""), budget: item.dailyBudget != null ? String(Number(item.dailyBudget) / 100) : "", startTime: toLocalInput(item.startTime), endTime: toLocalInput(item.endTime), activateOnSchedule: false })}>{t.analyticsAdsEdit || "Edit"}</button>
                      <button type="button" disabled={busy} className="rounded border border-slate-700 px-2 py-1 text-slate-200 disabled:opacity-40"
                        onClick={() => void act(() => api(base + "/" + tab + "/" + item.id + "/duplicate", { method: "POST" }))}>{t.adsDuplicate || "Duplicate"}</button>
                      {item.status === "ACTIVE"
                        ? <button type="button" disabled={busy} className="rounded border border-slate-700 px-2 py-1 text-slate-200 disabled:opacity-40"
                            onClick={() => void act(() => api(base + "/" + tab + "/" + item.id + "/pause", { method: "POST" }))}>{t.analyticsAdsPause || "Pause"}</button>
                        : <button type="button" disabled={busy} className="rounded bg-gold-grad px-2 py-1 font-semibold text-[#1a1206] disabled:opacity-40"
                            onClick={() => setConfirm({ kind: tab, id: item.id, name: String(item.name || "") })}>{t.analyticsAdsResume || "Resume"}</button>}
                    </span>}
                  </td>
                </tr>
              ))}
              {items.length === 0 && (
                <tr className="border-t border-slate-800/80"><td colSpan={9} className="px-3 py-8 text-center text-slate-500">{t.adsEmpty || "Nothing here yet."}</td></tr>
              )}
            </tbody>
          </table>
        </div>
      </>}
      {creating && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
          <div className="w-full max-w-md rounded-2xl bg-[#0f1a31] p-5">
            <h3 className="text-base font-medium text-white">{t.adsCreateButton || "Create ads"}</h3>
            <p className="mt-1 text-xs leading-5 text-slate-400">{t.adsCreateNote || "Your new campaign starts paused. Nothing spends until you confirm."}</p>
            <label className="mt-4 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsObjective || "Goal"}</label>
            <select value={objective} onChange={(e) => setObjective(e.target.value)} className={"mt-1 " + inputCls}>
              <option value="OUTCOME_LEADS">Leads / WhatsApp</option>
              <option value="OUTCOME_TRAFFIC">Traffic</option>
              <option value="OUTCOME_ENGAGEMENT">Engagement</option>
              <option value="OUTCOME_SALES">Sales</option>
              <option value="OUTCOME_AWARENESS">Awareness</option>
            </select>
            <label className="mt-3 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsName || "Campaign name"}</label>
            <input value={name} onChange={(e) => setName(e.target.value)} className={"mt-1 " + inputCls} />
            <label className="mt-3 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsDailyBudget || "Daily budget (RM)"}</label>
            <input value={budget} onChange={(e) => setBudget(e.target.value)} inputMode="decimal" className={"mt-1 " + inputCls} />
            <div className="mt-5 flex justify-end gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200" onClick={() => setCreating(false)}>{t.analyticsAdsCancel || "Cancel"}</button>
              <button type="button" disabled={busy || !name.trim()} className="rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => void act(async () => {
                  await api(base + "/campaigns", { method: "POST", body: JSON.stringify({ name: name.trim(), objective, dailyBudget: Number(budget) || undefined }) });
                  setName(""); setTab("campaigns");
                })}>{t.analyticsAdsCreate || "Create campaign (paused)"}</button>
            </div>
          </div>
        </div>
      )}
      {editing && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
          <div className="w-full max-w-sm rounded-2xl bg-[#0f1a31] p-5">
            <h3 className="text-base font-medium text-white">{t.analyticsAdsEdit || "Edit"}</h3>
            <input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} className={"mt-3 " + inputCls} />
            {editing.kind !== "ads" && <input value={editing.budget} onChange={(e) => setEditing({ ...editing, budget: e.target.value })} inputMode="decimal"
              aria-label={t.analyticsAdsDailyBudget || "Daily budget (RM)"} className={"mt-2 " + inputCls} />}
            {editing.kind === "adsets" && <>
              <p className="mt-3 text-xs leading-5 text-slate-400">{t.analyticsAdsScheduleNote || "Schedule (Malaysia time). The ad stops automatically at the end time."}</p>
              <label className="mt-2 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsScheduleStart || "Start"}</label>
              <input type="datetime-local" value={editing.startTime || ""} onChange={(e) => setEditing({ ...editing, startTime: e.target.value })} className={"mt-1 " + inputCls} />
              <label className="mt-2 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsScheduleEnd || "End (auto-pause)"}</label>
              <input type="datetime-local" value={editing.endTime || ""} onChange={(e) => setEditing({ ...editing, endTime: e.target.value })} className={"mt-1 " + inputCls} />
              <label className="mt-3 flex items-center gap-2 text-xs text-slate-300">
                <input type="checkbox" checked={!!editing.activateOnSchedule} onChange={(e) => setEditing({ ...editing, activateOnSchedule: e.target.checked })} />
                {t.analyticsAdsActivateOnSchedule || "Start on schedule (can spend — confirmation required)"}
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
            <p className="mt-2 text-sm leading-6 text-slate-300">{confirm.name} — {t.analyticsAdsConfirmBody || "This will start the ad and Facebook may charge your ad account. Continue only if you approve the budget."}</p>
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200" onClick={() => setConfirm(null)}>{t.analyticsAdsCancel || "Cancel"}</button>
              <button type="button" disabled={busy} className="rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => void act(() => confirm.payload
                  ? api(base + "/" + confirm.kind + "/" + confirm.id, { method: "PATCH", body: JSON.stringify({ ...confirm.payload, confirmed: true }) })
                  : api(base + "/" + confirm.kind + "/" + confirm.id + "/resume", { method: "POST", body: JSON.stringify({ confirmed: true }) }))}>{t.analyticsAdsConfirmYes || "Yes, start"}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
