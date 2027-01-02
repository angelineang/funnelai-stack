import { useEffect, useMemo, useRef, useState } from "react";
import { api } from "../lib/api";
import { useRememberedTab } from "../lib/tabMemory";
import { SkeletonRows } from "../components/Skeleton";
import { ImageStudio } from "../components/ImageStudio";

export function AdsPage({ company, t, onNavigate }: { company: string; t: Record<string, string>; onNavigate?: (target: string) => void }) {
  return (
    <div className="grid min-w-0 max-w-full grid-cols-[minmax(0,1fr)] gap-4 overflow-x-clip">
      <div>
        <h2 className="font-serif text-2xl text-white">{t.adsPageTitle || "Manage ads"}</h2>
        <p className="mt-1 text-sm leading-6 text-slate-400">{t.adsPageIntro || "Create, edit, pause and resume your Facebook and Instagram ads. New ads start paused — nothing spends until you confirm."}</p>
      </div>
      <AdsManager company={company} t={t} onNavigate={onNavigate} />
    </div>
  );
}

const fmtSchedule = (v: any) => v ? new Date(v).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur", day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" }) : "";
const fmtDate = (v: any) => v ? new Date(v).toLocaleDateString("en-MY", { timeZone: "Asia/Kuala_Lumpur", day: "2-digit", month: "short", year: "numeric" }) : "";
const toLocalInput = (v: any) => {
  if (!v) return "";
  const d = new Date(v); if (isNaN(d.getTime())) return "";
  const kl = new Date(d.toLocaleString("en-US", { timeZone: "Asia/Kuala_Lumpur" }));
  const pad = (n: number) => String(n).padStart(2, "0");
  return kl.getFullYear() + "-" + pad(kl.getMonth() + 1) + "-" + pad(kl.getDate()) + "T" + pad(kl.getHours()) + ":" + pad(kl.getMinutes());
};
const num = (v: any) => v == null || v === "" || isNaN(Number(v)) ? "—" : Number(v).toLocaleString("en-MY");
const dec = (v: any) => v == null || v === "" || isNaN(Number(v)) ? "—" : Number(v).toFixed(2);
const money = (v: any) => v == null || v === "" || isNaN(Number(v)) ? "—" : "RM" + Number(v).toLocaleString("en-MY", { minimumFractionDigits: 2, maximumFractionDigits: 2 });

const ALL_COLUMNS = ["onoff", "name", "delivery", "results", "reach", "frequency", "costPerResult", "budget", "amountSpent", "ends", "schedule", "impressions", "cpm", "linkClicks", "shopClicks", "cpcLink", "ctrLink", "clicksAll", "costPerClick", "landingPageViews", "actions"] as const;
type ColumnId = typeof ALL_COLUMNS[number];
const DEFAULT_COLUMNS: ColumnId[] = ["onoff", "name", "delivery", "results", "reach", "frequency", "costPerResult", "budget", "amountSpent", "ends", "schedule", "impressions", "cpm", "linkClicks", "shopClicks", "cpcLink", "ctrLink", "clicksAll", "costPerClick", "landingPageViews", "actions"];
const RANGES = ["today", "yesterday", "last_7d", "last_30d", "last_90d", "this_month", "last_month"] as const;

function loadColumns(): ColumnId[] {
  try {
    const raw = localStorage.getItem("antcore:adsColumns:v2");
    if (raw) {
      const parsed = JSON.parse(raw).filter((c: string) => (ALL_COLUMNS as readonly string[]).includes(c));
      if (parsed.length) return parsed;
    }
    const legacy = localStorage.getItem("antcore:adsColumns");
    if (legacy) {
      const parsed = JSON.parse(legacy).filter((c: string) => (ALL_COLUMNS as readonly string[]).includes(c));
      if (parsed.length) return ALL_COLUMNS.filter((c) => parsed.includes(c) || DEFAULT_COLUMNS.includes(c));
    }
  } catch { /* default below */ }
  return DEFAULT_COLUMNS;
}

function AdsManager({ company, t, onNavigate }: { company: string; t: Record<string, string>; onNavigate?: (target: string) => void }) {
  const [data, setData] = useState<any>(() => {
    try { const raw = localStorage.getItem("antcore:adsCache:" + company); return raw ? JSON.parse(raw) : null; } catch { return null; }
  });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [tab, setTab] = useRememberedTab("adsTab", "campaigns", ["campaigns", "adsets", "ads"] as const);
  const [range, setRange] = useRememberedTab("adsRange", "last_30d", RANGES);
  const [search, setSearch] = useState("");
  const [accountId, setAccountId] = useState<string>(() => {
    try { return localStorage.getItem("antcore:adsAccount:" + company) || ""; } catch { return ""; }
  });
  const [columns, setColumns] = useState<ColumnId[]>(loadColumns);
  const [columnsOpen, setColumnsOpen] = useState(false);
  const columnsRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!columnsOpen) return;
    const onDown = (e: MouseEvent) => { if (columnsRef.current && !columnsRef.current.contains(e.target as Node)) setColumnsOpen(false); };
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setColumnsOpen(false); };
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    return () => { document.removeEventListener("mousedown", onDown); document.removeEventListener("keydown", onKey); };
  }, [columnsOpen]);
  const [selected, setSelected] = useState<string[]>([]);
  const [sort, setSort] = useState<{ key: string; dir: 1 | -1 }>(() => {
    try { const s = JSON.parse(localStorage.getItem("antcore:adsSort") || "null"); if (s && s.key) return s; } catch { /* default */ }
    return { key: "", dir: -1 };
  });
  const [creating, setCreating] = useState(false);
  const [wiz, setWiz] = useState<any>(null);
  const openWiz = () => {
    setWiz({ mode: "new", step: 0, buyingType: "auction", objective: "OUTCOME_LEADS", campaignName: "", budget: "30", budgetType: "daily", campaignId: "", adsetId: "", adsetName: "", location: "Malaysia", locationKey: "", locationType: "", interests: [], ageMin: "18", ageMax: "65", gender: "all", fb: true, ig: true, fbFeed: true, fbStory: false, fbReels: false, igFeed: true, igStory: false, igReels: true, startTime: "", endTime: "", adName: "", headline: "", adText: "", destination: "whatsapp", cta: "WHATSAPP_MESSAGE", link: "", whatsapp: "", leadFormId: "", imageHash: "", imagePreview: "", existingPostId: "" });
    setCreating(true); setGeoSuggestions([]); setInterestSuggestions([]); setInterestQuery("");
    api(base + "/posts").then((r: any) => setPostOptions(Array.isArray(r.posts) ? r.posts : [])).catch(() => setPostOptions([]));
    api(base + "/lead-forms").then((r: any) => setLeadForms(Array.isArray(r.forms) ? r.forms : [])).catch(() => setLeadForms([]));
  };
  const [confirm, setConfirm] = useState<any>(null);
  const [editing, setEditing] = useState<any>(null);
  const [bulkBudget, setBulkBudget] = useState<string | null>(null);
  const [postOptions, setPostOptions] = useState<any[]>([]);
  const [leadForms, setLeadForms] = useState<any[]>([]);
  const [geoSuggestions, setGeoSuggestions] = useState<any[]>([]);
  const [interestSuggestions, setInterestSuggestions] = useState<any[]>([]);
  const [interestQuery, setInterestQuery] = useState("");
  const [uploading, setUploading] = useState(false);
  const [detail, setDetail] = useState<any>(null);
  const [detailRange, setDetailRange] = useState<string>("last_30d");
  const openDetail = (item: any, r: string = detailRange) => {
    if (item.sample) return;
    setDetail({ item, loading: true });
    api(base + "/" + tab + "/" + item.id + "/detail?range=" + r + (accountId ? "&accountId=" + encodeURIComponent(accountId) : ""))
      .then((res: any) => setDetail({ item: res.item || item, daily: res.daily || [], activity: res.activity || [], activityNote: res.activityNote || "", loading: false }))
      .catch((e: any) => setDetail({ item, daily: [], activity: [], error: String(e.message || e), loading: false }));
  };
  const base = "/api/analytics/" + company + "/ads";
  const load = () => {
    setLoading(true);
    const timeout = new Promise((_, reject) => window.setTimeout(() => reject(new Error("Ads are taking too long to load. Please retry.")), 25000));
    return Promise.race([api(base + "?range=" + range + (accountId ? "&accountId=" + encodeURIComponent(accountId) : "")), timeout])
    .then((r: any) => {
      setData(r); setError("");
      try { localStorage.setItem("antcore:adsCache:" + company, JSON.stringify(r)); } catch { /* cache optional */ }
      // Remember the account actually shown (backend matched it to this
      // company), so refresh and Create ads stay on the same account.
      if (r && r.accountId && r.accountMatched) {
        try { localStorage.setItem("antcore:adsAccount:" + company, String(r.accountId)); } catch { /* ignore */ }
        if (!accountId) setAccountId(String(r.accountId));
      }
    }).catch((e: any) => setError(String(e.message || e)))
    .finally(() => setLoading(false));
  };
  useEffect(() => { void load(); }, [company, range, accountId]);
  useEffect(() => { setSelected([]); }, [tab]);
  const act = async (fn: () => Promise<any>) => {
    setBusy(true); setError("");
    try { await fn(); await load(); }
    catch (e: any) { setError(String(e.message || e)); }
    finally { setBusy(false); setConfirm(null); setEditing(null); setCreating(false); setWiz(null); setBulkBudget(null); }
  };
  // Bulk actions run one by one through the same safe endpoints; partial
  // failures are reported, never hidden.
  const bulk = async (action: (item: any) => Promise<any>) => {
    const targets = items.filter((i: any) => selected.includes(String(i.id)) && !i.sample);
    let failed = 0;
    for (const item of targets) { try { await action(item); } catch { failed++; } }
    if (failed) throw new Error(failed + " / " + targets.length + " " + (t.adsBulkFailed || "could not be updated. Please try again."));
    setSelected([]);
  };
  const connected = data && data.status === "ok";
  const allItems: any[] = data && Array.isArray(data[tab]) ? data[tab] : [];
  const items = useMemo(() => {
    const q = search.trim().toLowerCase();
    const filtered = q ? allItems.filter((i: any) => String(i.name || "").toLowerCase().includes(q) || String(i.id || "").includes(q)) : [...allItems];
    const activeRank = (i: any) => String(i.effectiveStatus || i.status || "") === "ACTIVE" ? 0 : 1;
    if (sort.key) {
      filtered.sort((a: any, b: any) => {
        const av = sort.key === "name" ? String(a.name || "") : Number(a[sort.key] ?? -1);
        const bv = sort.key === "name" ? String(b.name || "") : Number(b[sort.key] ?? -1);
        return (av < bv ? -1 : av > bv ? 1 : 0) * sort.dir;
      });
    } else {
      // Meta Ads Manager default: Active delivery first, then results, then spend.
      filtered.sort((a: any, b: any) => activeRank(a) - activeRank(b)
        || (Number(b.results) || 0) - (Number(a.results) || 0)
        || (Number(b.amountSpent ?? b.spend) || 0) - (Number(a.amountSpent ?? a.spend) || 0));
    }
    return filtered;
  }, [allItems, search, sort]);
  const deliveryLabel = (item: any) => {
    if (item.scheduleStatus === "SCHEDULED") return t.analyticsAdsScheduled || "Scheduled";
    if (item.scheduleStatus === "ENDED") return t.analyticsAdsEnded || "Ended";
    const d = String(item.delivery || item.effectiveStatus || item.status || "");
    if (d === "ACTIVE") return t.adsDeliveryActive || "Active";
    if (d.includes("PAUSED")) return t.adsDeliveryOff || "Off";
    if (d === "DISAPPROVED") return t.adsDeliveryDisapproved || "Not approved";
    if (d === "PENDING_REVIEW" || d === "IN_PROCESS" || d === "PREAPPROVED") return t.adsDeliveryReview || "In review";
    if (d === "WITH_ISSUES") return t.adsDeliveryIssue || "Has issues";
    if (d === "ARCHIVED" || d === "DELETED") return t.analyticsAdsEnded || "Ended";
    return item.status === "ACTIVE" ? (t.adsDeliveryActive || "Active") : (t.adsDeliveryOff || "Off");
  };
  const resultTypeLabel = (item: any) => {
    const r = String(item.resultType || "");
    if (r.includes("lead")) return t.adsResultLeads || "Leads";
    if (r.includes("messaging")) return t.adsResultMessaging || "Messaging conversations";
    if (r.includes("purchase")) return t.adsResultPurchases || "Purchases";
    if (r.includes("complete_registration")) return t.adsResultRegistrations || "Registrations";
    if (r === "link_click" || r === "landing_page_view") return t.adsResultLinkClicks || "Link clicks";
    if (r.includes("engagement")) return t.adsResultEngagement || "Engagement";
    if (r.includes("video")) return t.adsResultViews || "Video views";
    return "";
  };
  const columnLabel: Record<ColumnId, string> = {
    onoff: t.adsColOnOff || "On / Off",
    name: t.adsColName || "Name",
    delivery: t.adsColDelivery || "Delivery",
    results: t.adsColResults || "Results",
    reach: t.adsColReach || "Reach",
    frequency: t.adsColFrequency || "Frequency",
    costPerResult: t.adsColCostPerResult || "Cost per result",
    budget: t.adsColBudget || "Budget",
    amountSpent: t.adsColAmountSpent || "Amount spent",
    ends: t.adsColEnds || "Ends",
    impressions: t.adsColImpressions || "Impressions",
    cpm: t.adsColCpm || "CPM",
    linkClicks: t.adsColLinkClicks || "Link clicks",
    shopClicks: t.adsColShopClicks || "Shop clicks",
    cpcLink: t.adsColCpcLink || "CPC (cost per link click)",
    ctrLink: t.adsColCtrLink || "CTR (link click-through rate)",
    clicksAll: t.adsColClicksAll || "Clicks (all)",
    costPerClick: t.adsColCostPerClick || "Cost per click",
    landingPageViews: t.adsColLandingPageViews || "Landing page views",
    schedule: t.adsColSchedule || "Schedule",
    actions: t.adsColActions || "Actions",
  };
  const rangeLabel: Record<string, string> = {
    today: t.adsRangeToday || "Today",
    yesterday: t.adsRangeYesterday || "Yesterday",
    last_7d: t.adsRange7 || "Last 7 days",
    last_30d: t.adsRange30 || "Last 30 days",
    last_90d: t.adsRange90 || "Last 90 days",
    this_month: t.adsRangeThisMonth || "This month",
    last_month: t.adsRangeLastMonth || "Last month",
  };
  const toggleColumn = (c: ColumnId) => {
    setColumns((prev) => {
      const next = prev.includes(c) ? prev.filter((x) => x !== c) : ALL_COLUMNS.filter((x) => prev.includes(x) || x === c);
      try { localStorage.setItem("antcore:adsColumns:v2", JSON.stringify(next)); } catch { /* ignore */ }
      return next;
    });
  };
  const sortBy = (key: string) => setSort((s) => {
    const next = { key, dir: (s.key === key && s.dir === -1 ? 1 : -1) as 1 | -1 };
    try { localStorage.setItem("antcore:adsSort", JSON.stringify(next)); } catch { /* ignore */ }
    return next;
  });
  const exactRange = (() => {
    if (data?.dateStart && data?.dateStop) return data.dateStart + " – " + data.dateStop;
    const kl = new Date(new Date().toLocaleString("en-US", { timeZone: "Asia/Kuala_Lumpur" }));
    const fmtD = (d: Date) => d.toLocaleDateString("en-MY", { day: "numeric", month: "short", year: "numeric" });
    const days = range === "last_7d" ? 7 : range === "last_30d" ? 30 : range === "last_90d" ? 90 : 0;
    if (days) { const end = new Date(kl); end.setDate(end.getDate() - 1); const start = new Date(end); start.setDate(start.getDate() - days + 1); return fmtD(start) + " – " + fmtD(end); }
    return rangeLabel[range];
  })();
  const tabs = [
    { id: "campaigns" as const, label: t.analyticsAdsCampaigns || "Campaigns" },
    { id: "adsets" as const, label: t.analyticsAdsAdsets || "Ad sets" },
    { id: "ads" as const, label: t.analyticsAdsAds || "Ads" },
  ];
  const inputCls = "w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-white";
  const btnCls = "rounded border border-slate-700 px-2 py-1 text-slate-200 disabled:opacity-40";
  const selectable = items.filter((i: any) => !i.sample);
  const allSelected = selectable.length > 0 && selectable.every((i: any) => selected.includes(String(i.id)));
  const budgetCell = (item: any) => item.dailyBudget != null
    ? "RM" + (Number(item.dailyBudget) / 100).toFixed(2) + (t.adsPerDay || "/day")
    : item.lifetimeBudget != null
      ? "RM" + (Number(item.lifetimeBudget) / 100).toFixed(2)
      : tab === "campaigns" ? (t.adsUsingAdsetBudget || "Using ad set budget") : "—";
  const cell = (c: ColumnId, item: any) => {
    switch (c) {
      case "onoff": return (
        <button type="button" role="switch" aria-checked={item.status === "ACTIVE"} aria-label={columnLabel.onoff + " " + String(item.name || "")}
          disabled={busy || item.sample}
          onClick={() => item.status === "ACTIVE"
            ? void act(() => api(base + "/" + tab + "/" + item.id + "/pause", { method: "POST" }))
            : setConfirm({ kind: tab, id: item.id, name: String(item.name || "") })}
          className={"relative h-5 w-9 shrink-0 rounded-full transition disabled:opacity-40 " + (item.status === "ACTIVE" ? "bg-sky-500" : "bg-slate-700")}>
          <span className={"absolute top-0.5 h-4 w-4 rounded-full bg-white transition-all " + (item.status === "ACTIVE" ? "left-[18px]" : "left-0.5")} />
        </button>);
      case "name": return (<>
        <span className="block truncate font-medium text-slate-100" title={String(item.name || "")}>{String(item.name || item.id)}</span>
        {item.sample && <span className="mt-1 inline-block rounded bg-amber-500/20 px-1.5 py-0.5 text-[10px] text-amber-200">{t.analyticsAdsSample || "Sample"}</span>}
      </>);
      case "delivery": { const label = deliveryLabel(item); return (
        <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-slate-200">
          <span className={"h-2 w-2 rounded-full " + (label === (t.adsDeliveryActive || "Active") ? "bg-emerald-400" : label === (t.adsDeliveryIssue || "Has issues") || label === (t.adsDeliveryDisapproved || "Not approved") ? "bg-rose-400" : "bg-slate-500")} />
          {label}
        </span>); }
      case "results": return (<span className="block">{num(item.results)}{resultTypeLabel(item) && <span className="block text-[10px] text-slate-500">{resultTypeLabel(item)}</span>}</span>);
      case "reach": return num(item.reach);
      case "frequency": return dec(item.frequency);
      case "costPerResult": return money(item.costPerResult);
      case "budget": return <span className="whitespace-nowrap">{budgetCell(item)}</span>;
      case "amountSpent": return money(item.amountSpent ?? item.spend);
      case "ends": return item.endTime ? fmtDate(item.endTime) : (t.adsOngoing || "Ongoing");
      case "impressions": return num(item.impressions);
      case "cpm": return money(item.cpm);
      case "linkClicks": return num(item.linkClicks);
      case "shopClicks": return num(item.shopClicks);
      case "cpcLink": return money(item.cpcLink);
      case "ctrLink": return item.ctrLink == null || item.ctrLink === "" || isNaN(Number(item.ctrLink)) ? "—" : Number(item.ctrLink).toFixed(2) + "%";
      case "clicksAll": return num(item.clicksAll ?? item.clicks);
      case "costPerClick": return money(item.costPerClick);
      case "landingPageViews": return num(item.landingPageViews);
      case "schedule": return <span className="whitespace-nowrap" title={(item.startTime || item.endTime) ? fmtSchedule(item.startTime) + (item.endTime ? " → " + fmtSchedule(item.endTime) : "") : ""}>{item.startTime ? fmtDate(item.startTime) + "–" + (item.endTime ? fmtDate(item.endTime) : (t.adsOngoing || "Ongoing")) : item.endTime ? "–" + fmtDate(item.endTime) : "—"}</span>;
      case "actions": return !item.sample && (
        <span className="inline-flex gap-1.5">
          <button type="button" disabled={busy} className={btnCls}
            onClick={() => setEditing({ kind: tab, id: item.id, name: String(item.name || ""), budget: item.dailyBudget != null ? String(Number(item.dailyBudget) / 100) : "", startTime: toLocalInput(item.startTime), endTime: toLocalInput(item.endTime), activateOnSchedule: false, updateAudience: false, location: "Malaysia", ageMin: "18", ageMax: "65", gender: "all", fb: true, ig: true })}>{t.analyticsAdsEdit || "Edit"}</button>
          <button type="button" disabled={busy} className={btnCls}
            onClick={() => void act(() => api(base + "/" + tab + "/" + item.id + "/duplicate", { method: "POST" }))}>{t.adsDuplicate || "Duplicate"}</button>
          {item.status === "ACTIVE"
            ? <button type="button" disabled={busy} className={btnCls}
                onClick={() => void act(() => api(base + "/" + tab + "/" + item.id + "/pause", { method: "POST" }))}>{t.analyticsAdsPause || "Pause"}</button>
            : <button type="button" disabled={busy} className="rounded bg-gold-grad px-2 py-1 font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => setConfirm({ kind: tab, id: item.id, name: String(item.name || "") })}>{t.analyticsAdsResume || "Resume"}</button>}
        </span>);
    }
  };
  const numericCols: ColumnId[] = ["results", "reach", "frequency", "costPerResult", "amountSpent", "impressions", "cpm", "linkClicks", "shopClicks", "cpcLink", "ctrLink", "clicksAll", "costPerClick", "landingPageViews"];
  const sortKey: Partial<Record<ColumnId, string>> = { name: "name", results: "results", reach: "reach", frequency: "frequency", costPerResult: "costPerResult", amountSpent: "amountSpent", impressions: "impressions", cpm: "cpm", linkClicks: "linkClicks", shopClicks: "shopClicks", cpcLink: "cpcLink", ctrLink: "ctrLink", clicksAll: "clicksAll", costPerClick: "costPerClick", landingPageViews: "landingPageViews" };
  return (
    <div className="min-w-0 max-w-full overflow-x-clip rounded-xl bg-[#0f1a31] px-4 py-4">
      <div className="flex flex-wrap items-center gap-3">
        <div className="min-w-0 flex-1">
          <h4 className="text-sm font-medium text-white">{t.analyticsAdsManageTitle || "Manage ads"}{data && data.accountName ? <span className="ml-2 text-xs font-normal text-slate-400">{String(data.accountName)}</span> : null}</h4>
          <p className="mt-1 text-xs leading-5 text-slate-400">
            {loading && !data
              ? "Loading your ads…"
              : connected
                ? (t.analyticsAdsManageNote || "New ads start paused. Nothing spends until you confirm.")
                : (t.adsConnectNote || "Connect Facebook to manage ads here.")}
          </p>
        </div>
        {connected || loading || !data
          ? <button type="button" disabled={busy || loading || !connected} onClick={openWiz}
              className="shrink-0 rounded-full bg-gold-grad px-5 py-2 text-sm font-semibold text-[#1a1206] disabled:opacity-40">+ {t.adsCreateButton || "Create ads"}</button>
          : data && <button type="button" onClick={() => {
                window.history.pushState({}, "", window.location.pathname + "?page=dashboard#platform-connections");
                if (onNavigate) onNavigate("dashboard");
                else window.location.assign("?page=dashboard#platform-connections");
              }}
              className="rounded-full bg-gold-grad px-5 py-2 text-sm font-semibold text-[#1a1206]">{t.adsConnectButton || "Connect Facebook"}</button>}
      </div>
      {error && <p className="mt-2 flex flex-wrap items-center gap-2 text-xs text-rose-300">{error}
        <button type="button" className="rounded-full border border-rose-500/40 px-3 py-1 font-semibold text-rose-200" onClick={() => void load()}>Retry</button></p>}
      {loading && data && <p className="mt-2 animate-pulse text-xs text-slate-400">Refreshing ads…</p>}
      <>
        <div className="mt-4 flex min-w-0 max-w-full flex-wrap items-center gap-2">
          {(!data || !Array.isArray(data.accounts) || data.accounts.length === 0) && (
            <label className="flex max-w-full items-center gap-2 text-xs text-slate-400">
              {t.adsAccountLabel || "Ad account"}
              <select disabled aria-label={t.adsAccountLabel || "Ad account"} className="min-w-0 max-w-[260px] rounded-lg border border-slate-700 bg-[#0b1020] px-2 py-1.5 text-xs text-slate-400">
                <option>{loading ? "Loading…" : "—"}</option>
              </select>
            </label>
          )}
          {data && Array.isArray(data.accounts) && data.accounts.length > 0 && (
            <label className="flex max-w-full items-center gap-2 text-xs text-slate-400">
              {t.adsAccountLabel || "Ad account"}
              <select value={String(data.accountId || accountId || "")} aria-label={t.adsAccountLabel || "Ad account"}
                onChange={(e) => {
                  const next = e.target.value;
                  try { localStorage.setItem("antcore:adsAccount:" + company, next); } catch { /* ignore */ }
                  setSelected([]); setAccountId(next);
                }}
                className="min-w-0 max-w-[260px] rounded-lg border border-slate-700 bg-[#0b1020] px-2 py-1.5 text-xs text-white">
                {data.accounts.map((a: any) => (
                  <option key={String(a.id)} value={String(a.id)}>
                    {String(a.name || a.id)}{a.currency ? " (" + String(a.currency) + ")" : ""}
                  </option>
                ))}
              </select>
            </label>
          )}
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder={t.adsSearch || "Search by name"}
            aria-label={t.adsSearch || "Search by name"}
            className="w-56 max-w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-1.5 text-xs text-white placeholder:text-slate-500" />
          <select value={range} onChange={(e) => setRange(e.target.value as typeof RANGES[number])} aria-label={t.adsRange30 || "Last 30 days"}
            className="rounded-lg border border-slate-700 bg-[#0b1020] px-2 py-1.5 text-xs text-white">
            {RANGES.map((r) => <option key={r} value={r}>{rangeLabel[r]}</option>)}
          </select>
          <span className="text-xs text-slate-400">{exactRange}{data?.attribution ? " · " + data.attribution : ""}</span>
          <div ref={columnsRef} className="relative ml-auto shrink-0">
            <button type="button" onClick={() => setColumnsOpen(!columnsOpen)} aria-expanded={columnsOpen}
              className="rounded-lg border border-slate-700 px-3 py-1.5 text-xs text-slate-200">{t.adsColumns || "Columns"} ▾</button>
            {columnsOpen && (
              <div className="absolute right-0 z-20 mt-1 w-52 rounded-lg border border-slate-700 bg-[#0b1220] p-2 shadow-xl">
                {ALL_COLUMNS.map((c) => (
                  <label key={c} className="flex cursor-pointer items-center gap-2 rounded px-2 py-1 text-xs text-slate-200 hover:bg-white/[0.04]">
                    <input type="checkbox" checked={columns.includes(c)} onChange={() => toggleColumn(c)} />
                    {columnLabel[c]}
                  </label>
                ))}
              </div>
            )}
          </div>
        </div>
        <div className="mt-3 flex flex-wrap gap-1" role="tablist" aria-label={t.analyticsAdsManageTitle || "Manage ads"}>
          {tabs.map((x) => (
            <button key={x.id} type="button" role="tab" aria-selected={tab === x.id} onClick={() => setTab(x.id)}
              className={"rounded-full px-4 py-1.5 text-xs font-medium " + (tab === x.id ? "bg-gold-grad font-semibold text-[#1a1206]" : "border border-slate-700 text-slate-300")}>{x.label}</button>
          ))}
        </div>
        {selected.length > 0 && (
          <div className="mt-3 flex flex-wrap items-center gap-2 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-xs text-slate-200">
            <span className="font-medium">{selected.length} {t.adsSelected || "selected"}</span>
            <button type="button" disabled={busy} className={btnCls}
              onClick={() => void act(() => bulk((item) => api(base + "/" + tab + "/" + item.id + "/pause", { method: "POST" })))}>{t.analyticsAdsPause || "Pause"}</button>
            <button type="button" disabled={busy} className={btnCls}
              onClick={() => setConfirm({ bulk: true, name: selected.length + " " + (t.adsSelected || "selected") })}>{t.analyticsAdsResume || "Resume"}</button>
            <button type="button" disabled={busy} className={btnCls}
              onClick={() => void act(() => bulk((item) => api(base + "/" + tab + "/" + item.id + "/duplicate", { method: "POST" })))}>{t.adsDuplicate || "Duplicate"}</button>
            {tab !== "ads" && <button type="button" disabled={busy} className={btnCls}
              onClick={() => setBulkBudget("30")}>{t.analyticsAdsEdit || "Edit"}</button>}
            <button type="button" className="ml-auto text-slate-400" onClick={() => setSelected([])}>✕</button>
          </div>
        )}
        <div className="mt-3 max-w-full overflow-x-auto overscroll-x-contain rounded-lg border border-slate-800">
          <table className="w-full min-w-[1680px] text-left text-xs">
            <thead className="bg-[#0b1020] text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="w-9 px-3 py-2.5">
                  <input type="checkbox" aria-label={t.adsSelectAll || "Select all"} checked={allSelected} disabled={!selectable.length}
                    onChange={(e) => setSelected(e.target.checked ? selectable.map((i: any) => String(i.id)) : [])} />
                </th>
                {columns.map((c) => (
                  <th key={c} className={"whitespace-nowrap px-3 py-2.5 font-medium " + (numericCols.includes(c) || c === "actions" ? "text-right" : "")}>
                    {sortKey[c]
                      ? <button type="button" onClick={() => sortBy(sortKey[c]!)} className="uppercase tracking-wider hover:text-white">{columnLabel[c]}{sort.key === sortKey[c] ? (sort.dir === -1 ? " ↓" : " ↑") : (!sort.key && c === "results" ? " ↓" : " ↕")}</button>
                      : columnLabel[c]}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {loading && items.length === 0 && [0,1,2,3,4].map((row) => (
                <tr key={"sk" + row} className="border-t border-slate-800/80" aria-hidden="true">
                  <td colSpan={columns.length + 1} className="px-3 py-3"><div className="h-4 animate-pulse rounded bg-slate-800/80" /></td>
                </tr>
              ))}
              {items.map((item: any) => (
                <tr key={tab + item.id} onClick={() => openDetail(item)} className={"cursor-pointer border-t border-slate-800/80 hover:bg-white/[0.02] " + (selected.includes(String(item.id)) ? "bg-amber-500/[0.06]" : "")}>
                  <td className="px-3 py-3" onClick={(e) => e.stopPropagation()}>
                    <input type="checkbox" aria-label={String(item.name || item.id)} disabled={item.sample}
                      checked={selected.includes(String(item.id))}
                      onChange={(e) => setSelected(e.target.checked ? [...selected, String(item.id)] : selected.filter((x) => x !== String(item.id)))} />
                  </td>
                  {columns.map((c) => (
                    <td key={c} className={"px-3 py-3 text-slate-300 " + (c === "name" ? "max-w-[280px]" : "") + (numericCols.includes(c) ? " text-right text-slate-200" : "") + (c === "actions" ? " whitespace-nowrap text-right" : "")}>
                      {cell(c, item)}
                    </td>
                  ))}
                </tr>
              ))}
              {!loading && items.length === 0 && (
                <tr className="border-t border-slate-800/80"><td colSpan={columns.length + 1} className="px-3 py-8 text-center text-slate-500">{search ? (t.adsNoMatch || "No ads match your search.") : (t.adsEmpty || "Nothing here yet.")}</td></tr>
              )}
            </tbody>
          </table>
        </div>
      </>
      {creating && wiz && (() => {
        const objectives = [
          { id: "OUTCOME_AWARENESS", label: t.adsWizObjAwareness || "Awareness", desc: t.adsWizObjAwarenessDesc || "Show your ad to as many people as possible." },
          { id: "OUTCOME_TRAFFIC", label: t.adsWizObjTraffic || "Traffic", desc: t.adsWizObjTrafficDesc || "Send people to your website or WhatsApp." },
          { id: "OUTCOME_ENGAGEMENT", label: t.adsWizObjEngagement || "Engagement", desc: t.adsWizObjEngagementDesc || "Get more likes, comments, shares and messages." },
          { id: "OUTCOME_LEADS", label: t.adsWizObjLeads || "Leads", desc: t.adsWizObjLeadsDesc || "Collect enquiries from people interested in your offer." },
          { id: "OUTCOME_APP_PROMOTION", label: t.adsWizObjApp || "App promotion", desc: t.adsWizObjAppDesc || "Get more people to install or use your app." },
          { id: "OUTCOME_SALES", label: t.adsWizObjSales || "Sales", desc: t.adsWizObjSalesDesc || "Find people likely to buy from you." },
        ];
        const stepLabels = [t.adsWizObjective || "Objective", t.adsWizStepCampaign || "Campaign", t.adsWizStepAdset || "Ad set", t.adsWizStepAd || "Ad", t.adsWizStepReview || "Review"];
        const campaigns: any[] = data && Array.isArray(data.campaigns) ? data.campaigns.filter((c: any) => !c.sample) : [];
        const adsets: any[] = data && Array.isArray(data.adsets) ? data.adsets.filter((a: any) => !a.sample && (!wiz.campaignId || String(a.campaignId || a.campaign_id) === String(wiz.campaignId))) : [];
        const set = (patch: any) => setWiz({ ...wiz, ...patch });
        const stepValid =
          wiz.step === 0 ? (wiz.mode === "new" ? !!wiz.objective : !!wiz.campaignId) :
          wiz.step === 1 ? (wiz.mode === "existing" || wiz.campaignName.trim().length > 0) :
          wiz.step === 2 ? (wiz.adsetId || (wiz.location.trim() && Number(wiz.ageMin) >= 18 && Number(wiz.ageMax) >= Number(wiz.ageMin) && (wiz.fb || wiz.ig) && (wiz.budgetType !== "lifetime" || wiz.endTime) && (!wiz.startTime || !wiz.endTime || wiz.endTime > wiz.startTime))) :
          wiz.step === 3 ? ((wiz.existingPostId || wiz.adText.trim().length > 0) && (wiz.destination === "whatsapp" ? wiz.whatsapp.replace(/[^0-9]/g, "").length >= 9 : wiz.destination === "website" ? /^https?:\/\//.test(wiz.link.trim()) : wiz.destination === "leadform" ? !!wiz.leadFormId : true) && !(wiz.objective === "OUTCOME_SALES" && wiz.destination !== "website" && wiz.destination !== "whatsapp") && !(wiz.objective === "OUTCOME_APP_PROMOTION" && wiz.destination !== "website")) :
          true;
        const submit = () => void act(async () => {
          const selectedCampaign = campaigns.find((c: any) => String(c.id) === String(wiz.campaignId));
          await api(base + "/create", { method: "POST", body: JSON.stringify({
            objective: wiz.mode === "existing" && selectedCampaign && selectedCampaign.objective ? selectedCampaign.objective : wiz.objective,
            campaignId: wiz.mode === "existing" ? wiz.campaignId : undefined,
            adsetId: wiz.mode === "existing" && wiz.adsetId ? wiz.adsetId : undefined,
            campaignName: wiz.campaignName.trim(), dailyBudget: Number(wiz.budget) || undefined, budgetType: wiz.budgetType,
            adsetName: wiz.adsetName.trim(), location: wiz.location.trim(), locationKey: wiz.locationKey || undefined, locationType: wiz.locationType || undefined,
            interests: wiz.interests, ageMin: Number(wiz.ageMin), ageMax: Number(wiz.ageMax),
            gender: wiz.gender, placements: [wiz.fb ? "facebook" : "", wiz.ig ? "instagram" : ""].filter(Boolean).join(","),
            fbPositions: [wiz.fbFeed ? "feed" : "", wiz.fbStory ? "story" : "", wiz.fbReels ? "reels" : ""].filter(Boolean).join(","),
            igPositions: [wiz.igFeed ? "stream" : "", wiz.igStory ? "story" : "", wiz.igReels ? "reels" : ""].filter(Boolean).join(","),
            startTime: wiz.startTime || undefined, endTime: wiz.endTime || undefined,
            adName: wiz.adName.trim(), headline: wiz.headline.trim(), adText: wiz.adText.trim(),
            destination: wiz.destination, cta: wiz.cta, link: wiz.link.trim(), whatsapp: wiz.whatsapp.trim(),
            accountId: accountId || (data && data.accountId) || undefined,
            leadFormId: wiz.leadFormId || undefined, imageHash: wiz.imageHash || undefined, existingPostId: wiz.existingPostId || undefined,
          }) });
          setTab("ads");
        });
        const labelCls = "mt-3 block text-[11px] uppercase tracking-wider text-slate-400";
        return (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
          <div className="max-h-[92vh] w-full max-w-2xl overflow-y-auto rounded-2xl bg-[#0f1a31] p-5">
            <div className="flex items-start justify-between gap-3">
              <h3 className="text-base font-medium text-white">{t.adsCreateButton || "Create ads"}</h3>
              <button type="button" aria-label="Close" className="text-slate-400" onClick={() => { setCreating(false); setWiz(null); }}>✕</button>
            </div>
            <div className="mt-3 flex gap-1" role="tablist">
              {[{ id: "new", label: t.adsWizTabNew || "Create new campaign" }, { id: "existing", label: t.adsWizTabExisting || "New ad set or ad" }].map((x) => (
                <button key={x.id} type="button" role="tab" aria-selected={wiz.mode === x.id}
                  onClick={() => set({ mode: x.id, step: 0 })}
                  className={"rounded-full px-4 py-1.5 text-xs font-medium " + (wiz.mode === x.id ? "bg-gold-grad font-semibold text-[#1a1206]" : "border border-slate-700 text-slate-300")}>{x.label}</button>
              ))}
            </div>
            <div className="mt-4 flex flex-wrap gap-1.5">
              {stepLabels.map((label, i) => (
                <span key={label} className={"rounded-full px-2.5 py-1 text-[11px] " + (wiz.step === i ? "bg-sky-500/20 text-sky-200" : wiz.step > i ? "bg-emerald-500/15 text-emerald-200" : "bg-white/[0.04] text-slate-500")}>{i + 1}. {label}</span>
              ))}
            </div>
            {wiz.step === 0 && wiz.mode === "new" && <>
              <p className={labelCls}>{t.adsWizBuyingType || "Buying type"}</p>
              <label className="mt-1 flex cursor-pointer items-start gap-2 rounded-lg border border-sky-500/40 bg-sky-500/[0.06] px-3 py-2.5">
                <input type="radio" name="ads-buying-type" checked={wiz.buyingType === "auction"} onChange={() => set({ buyingType: "auction" })} className="mt-0.5" />
                <span><span className="block text-sm text-white">{t.adsWizAuction || "Auction"}</span>
                <span className="block text-xs text-slate-400">{t.adsWizAuctionDesc || "The usual way to buy ads. You set a budget and Meta finds the best audience."}</span></span>
              </label>
              <p className={labelCls}>{t.adsWizObjective || "Objective"}</p>
              <div className="mt-1 grid gap-2 sm:grid-cols-2">
                {objectives.map((o) => (
                  <label key={o.id} className={"flex cursor-pointer items-start gap-2 rounded-lg border px-3 py-2.5 " + (wiz.objective === o.id ? "border-sky-500/60 bg-sky-500/[0.08]" : "border-slate-700")}>
                    <input type="radio" name="ads-objective" checked={wiz.objective === o.id} onChange={() => set({ objective: o.id })} className="mt-0.5" />
                    <span><span className="block text-sm text-white">{o.label}</span>
                    <span className="block text-xs leading-5 text-slate-400">{o.desc}</span></span>
                  </label>
                ))}
              </div>
            </>}
            {wiz.step === 0 && wiz.mode === "existing" && <>
              <label className={labelCls}>{t.adsWizChooseCampaign || "Choose campaign"}</label>
              <select value={wiz.campaignId} onChange={(e) => set({ campaignId: e.target.value, adsetId: "" })} className={"mt-1 " + inputCls}>
                <option value="">—</option>
                {campaigns.map((c: any) => <option key={c.id} value={c.id}>{String(c.name || c.id)}</option>)}
              </select>
              <label className={labelCls}>{t.adsWizChooseAdset || "Choose ad set (optional)"}</label>
              <select value={wiz.adsetId} onChange={(e) => set({ adsetId: e.target.value })} className={"mt-1 " + inputCls}>
                <option value="">{t.adsWizNewAdset || "Create a new ad set"}</option>
                {adsets.map((a: any) => <option key={a.id} value={a.id}>{String(a.name || a.id)}</option>)}
              </select>
            </>}
            {wiz.step === 1 && <>
              {wiz.mode === "new" && <>
                <label className={labelCls}>{t.analyticsAdsName || "Campaign name"}</label>
                <input value={wiz.campaignName} onChange={(e) => set({ campaignName: e.target.value })} className={"mt-1 " + inputCls} />
              </>}
              <label className={labelCls}>{t.adsWizBudgetType || "Budget type"}</label>
              <select value={wiz.budgetType} onChange={(e) => set({ budgetType: e.target.value })} className={"mt-1 " + inputCls}>
                <option value="daily">{t.adsWizDailyBudget || "Daily budget"}</option>
                <option value="lifetime">{t.adsWizLifetimeBudget || "Lifetime budget (needs end date)"}</option>
              </select>
              <label className={labelCls}>{t.analyticsAdsDailyBudget || "Daily budget (RM)"}</label>
              <input value={wiz.budget} onChange={(e) => set({ budget: e.target.value })} inputMode="decimal" className={"mt-1 " + inputCls} />
              <p className="mt-2 text-xs leading-5 text-slate-400">{t.adsCreateNote || "Your new campaign starts paused. Nothing spends until you confirm."}</p>
            </>}
            {wiz.step === 2 && (wiz.adsetId
              ? <p className="mt-4 text-sm text-slate-300">{t.adsWizUsingAdset || "Using the ad set you chose. Audience and schedule stay as they are."}</p>
              : <>
              <label className={labelCls}>{t.adsWizAdsetName || "Ad set name"}</label>
              <input value={wiz.adsetName} onChange={(e) => set({ adsetName: e.target.value })} className={"mt-1 " + inputCls} />
              <label className={labelCls}>{t.adsWizLocation || "Location"}</label>
              <input value={wiz.location} placeholder="Malaysia / Puchong / Kuala Lumpur" className={"mt-1 " + inputCls}
                onChange={(e) => { const v = e.target.value; set({ location: v, locationKey: "", locationType: "" });
                  if (v.trim().length >= 2) api(base + "/targeting/search?type=geo&q=" + encodeURIComponent(v.trim())).then((r: any) => setGeoSuggestions(Array.isArray(r.results) ? r.results : [])).catch(() => setGeoSuggestions([]));
                  else setGeoSuggestions([]); }} />
              {geoSuggestions.length > 0 && <div className="mt-1 overflow-hidden rounded-lg border border-slate-700">
                {geoSuggestions.map((g: any) => <button key={g.key + g.type} type="button" className="block w-full px-3 py-2 text-left text-xs text-slate-200 hover:bg-white/[0.04]"
                  onClick={() => { set({ location: g.name, locationKey: g.key, locationType: g.type }); setGeoSuggestions([]); }}>{g.name}{g.detail ? " · " + g.detail : ""}</button>)}
              </div>}
              <label className={labelCls}>{t.adsWizInterests || "Interests (optional)"}</label>
              <input value={interestQuery} placeholder={t.adsWizInterestsHint || "Search interests, e.g. skincare, fitness"} className={"mt-1 " + inputCls}
                onChange={(e) => { const v = e.target.value; setInterestQuery(v);
                  if (v.trim().length >= 2) api(base + "/targeting/search?type=interest&q=" + encodeURIComponent(v.trim())).then((r: any) => setInterestSuggestions(Array.isArray(r.results) ? r.results : [])).catch(() => setInterestSuggestions([]));
                  else setInterestSuggestions([]); }} />
              {interestSuggestions.length > 0 && <div className="mt-1 overflow-hidden rounded-lg border border-slate-700">
                {interestSuggestions.map((g: any) => <button key={g.id} type="button" className="block w-full px-3 py-2 text-left text-xs text-slate-200 hover:bg-white/[0.04]"
                  onClick={() => { if (!wiz.interests.some((x: any) => x.id === g.id)) set({ interests: [...wiz.interests, { id: g.id, name: g.name }] }); setInterestSuggestions([]); setInterestQuery(""); }}>{g.name}</button>)}
              </div>}
              {wiz.interests.length > 0 && <div className="mt-2 flex flex-wrap gap-1.5">
                {wiz.interests.map((x: any) => <button key={x.id} type="button" className="rounded-full bg-sky-500/15 px-2.5 py-1 text-[11px] text-sky-200"
                  onClick={() => set({ interests: wiz.interests.filter((y: any) => y.id !== x.id) })}>{x.name} ✕</button>)}
              </div>}
              <div className="grid grid-cols-2 gap-3">
                <div><label className={labelCls}>{t.adsWizAgeFrom || "Age from"}</label>
                <input value={wiz.ageMin} onChange={(e) => set({ ageMin: e.target.value })} inputMode="numeric" className={"mt-1 " + inputCls} /></div>
                <div><label className={labelCls}>{t.adsWizAgeTo || "Age to"}</label>
                <input value={wiz.ageMax} onChange={(e) => set({ ageMax: e.target.value })} inputMode="numeric" className={"mt-1 " + inputCls} /></div>
              </div>
              <label className={labelCls}>{t.adsWizGender || "Gender"}</label>
              <select value={wiz.gender} onChange={(e) => set({ gender: e.target.value })} className={"mt-1 " + inputCls}>
                <option value="all">{t.adsWizGenderAll || "All"}</option>
                <option value="female">{t.adsWizGenderFemale || "Women"}</option>
                <option value="male">{t.adsWizGenderMale || "Men"}</option>
              </select>
              <p className={labelCls}>{t.adsWizPlacements || "Placements"}</p>
              <div className="mt-1 grid gap-2 text-sm text-slate-200 sm:grid-cols-2">
                <div className="rounded-lg border border-slate-700 px-3 py-2">
                  <label className="flex items-center gap-2 font-medium"><input type="checkbox" checked={wiz.fb} onChange={(e) => set({ fb: e.target.checked })} /> Facebook</label>
                  <div className="mt-1.5 flex flex-wrap gap-3 text-xs text-slate-400">
                    <label className="flex items-center gap-1.5"><input type="checkbox" disabled={!wiz.fb} checked={wiz.fbFeed} onChange={(e) => set({ fbFeed: e.target.checked })} /> Feed</label>
                    <label className="flex items-center gap-1.5"><input type="checkbox" disabled={!wiz.fb} checked={wiz.fbStory} onChange={(e) => set({ fbStory: e.target.checked })} /> Stories</label>
                    <label className="flex items-center gap-1.5"><input type="checkbox" disabled={!wiz.fb} checked={wiz.fbReels} onChange={(e) => set({ fbReels: e.target.checked })} /> Reels</label>
                  </div>
                </div>
                <div className="rounded-lg border border-slate-700 px-3 py-2">
                  <label className="flex items-center gap-2 font-medium"><input type="checkbox" checked={wiz.ig} onChange={(e) => set({ ig: e.target.checked })} /> Instagram</label>
                  <div className="mt-1.5 flex flex-wrap gap-3 text-xs text-slate-400">
                    <label className="flex items-center gap-1.5"><input type="checkbox" disabled={!wiz.ig} checked={wiz.igFeed} onChange={(e) => set({ igFeed: e.target.checked })} /> Feed</label>
                    <label className="flex items-center gap-1.5"><input type="checkbox" disabled={!wiz.ig} checked={wiz.igStory} onChange={(e) => set({ igStory: e.target.checked })} /> Stories</label>
                    <label className="flex items-center gap-1.5"><input type="checkbox" disabled={!wiz.ig} checked={wiz.igReels} onChange={(e) => set({ igReels: e.target.checked })} /> Reels</label>
                  </div>
                </div>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div><label className={labelCls}>{t.analyticsAdsScheduleStart || "Start"}</label>
                <input type="datetime-local" value={wiz.startTime} onChange={(e) => set({ startTime: e.target.value })} className={"mt-1 " + inputCls} /></div>
                <div><label className={labelCls}>{t.analyticsAdsScheduleEnd || "End (auto-pause)"}</label>
                <input type="datetime-local" value={wiz.endTime} onChange={(e) => set({ endTime: e.target.value })} className={"mt-1 " + inputCls} /></div>
              </div>
            </>)}
            {wiz.step === 3 && <>
              <label className={labelCls}>{t.adsWizDestination || "Where should people go?"}</label>
              <div className="mt-1 grid grid-cols-2 gap-2">
                {[{ id: "whatsapp", label: "WhatsApp" }, { id: "website", label: t.adsWizDestWebsite || "Website" }, { id: "page", label: t.adsWizDestPage || "Facebook Page" }, { id: "leadform", label: t.adsWizDestLeadForm || "Lead form" }].map((d) => (
                  <button key={d.id} type="button" onClick={() => set({ destination: d.id })}
                    className={"rounded-lg border px-3 py-2 text-left text-sm " + (wiz.destination === d.id ? "border-sky-500/60 bg-sky-500/[0.08] text-white" : "border-slate-700 text-slate-300")}>{d.label}</button>
                ))}
              </div>
              {wiz.objective === "OUTCOME_SALES" && wiz.destination !== "website" && wiz.destination !== "whatsapp" &&
                <p className="mt-2 text-xs text-amber-200">{t.adsWizSalesNote || "Sales ads need a website or WhatsApp destination so people can buy or enquire."}</p>}
              {wiz.objective === "OUTCOME_APP_PROMOTION" && wiz.destination !== "website" &&
                <p className="mt-2 text-xs text-amber-200">{t.adsWizAppNote || "App promotion needs your app store link as a website destination until your app is connected in Meta."}</p>}
              <label className={labelCls}>{t.adsWizExistingPost || "Use an existing post (optional)"}</label>
              <select value={wiz.existingPostId} onChange={(e) => set({ existingPostId: e.target.value })} className={"mt-1 " + inputCls}>
                <option value="">{t.adsWizNewCreative || "Write a new ad"}</option>
                {postOptions.map((post: any) => <option key={post.id} value={post.id}>{String(post.message || post.name || post.id).slice(0, 80)}</option>)}
              </select>
              {!wiz.existingPostId && <>
              <label className={labelCls}>{t.adsWizAdName || "Ad name"}</label>
              <input value={wiz.adName} onChange={(e) => set({ adName: e.target.value })} className={"mt-1 " + inputCls} />
              <label className={labelCls}>{t.adsWizAdText || "Ad text"}</label>
              <textarea value={wiz.adText} onChange={(e) => set({ adText: e.target.value })} rows={3} className={"mt-1 " + inputCls} />
              <label className={labelCls}>{t.adsWizHeadline || "Headline"}</label>
              <input value={wiz.headline} onChange={(e) => set({ headline: e.target.value })} className={"mt-1 " + inputCls} />
              <label className={labelCls}>{t.adsWizImage || "Ad image (optional)"}</label>
              <input type="file" accept="image/*" className={"mt-1 " + inputCls} disabled={uploading}
                onChange={(e) => { const file = e.target.files && e.target.files[0]; if (!file) return;
                  setUploading(true); setError("");
                  const form = new FormData(); form.append("file", file); if (accountId) form.append("accountId", accountId);
                  api(base + "/creative-image", { method: "POST", body: form })
                    .then((r: any) => set({ imageHash: r.imageHash || "", imagePreview: URL.createObjectURL(file) }))
                    .catch((err: any) => setError(String(err.message || err)))
                    .finally(() => setUploading(false)); }} />
              {uploading && <p className="mt-1 text-xs text-slate-400">{t.adsWizUploading || "Uploading image…"}</p>}
              <div className="mt-2">
                <ImageStudio company={company} surface="ADS" onApprove={async (url) => {
                  setUploading(true); setError("");
                  try {
                    const blob = await (await fetch(url)).blob();
                    const form = new FormData();
                    form.append("file", new File([blob], "ai-image.jpg", { type: blob.type || "image/jpeg" }));
                    if (accountId) form.append("accountId", accountId);
                    const r: any = await api(base + "/creative-image", { method: "POST", body: form });
                    set({ imageHash: r.imageHash || "", imagePreview: url });
                  } finally { setUploading(false); }
                }} />
                <p className="mt-1 text-xs text-slate-400">Approved AI image attaches to this ad only. The ad stays paused — nothing spends until you confirm.</p>
              </div>
              </>}
              <label className={labelCls}>{t.adsWizCta || "Button"}</label>
              <select value={wiz.cta} onChange={(e) => set({ cta: e.target.value })} className={"mt-1 " + inputCls}>
                <option value="WHATSAPP_MESSAGE">WhatsApp</option>
                <option value="LEARN_MORE">{t.adsWizCtaLearnMore || "Learn more"}</option>
                <option value="SHOP_NOW">{t.adsWizCtaShopNow || "Shop now"}</option>
                <option value="SIGN_UP">{t.adsWizCtaSignUp || "Sign up"}</option>
                <option value="SEND_MESSAGE">{t.adsWizCtaSendMessage || "Send message"}</option>
              </select>
              {wiz.destination === "whatsapp" && <><label className={labelCls}>{t.adsWizWhatsapp || "WhatsApp number"}</label>
                <input value={wiz.whatsapp} onChange={(e) => set({ whatsapp: e.target.value })} placeholder="+60 12-345 6789" inputMode="tel" className={"mt-1 " + inputCls} /></>}
              {wiz.destination === "website" && <><label className={labelCls}>{t.adsWizLink || "Website link"}</label>
                <input value={wiz.link} onChange={(e) => set({ link: e.target.value })} placeholder="https://…" inputMode="url" className={"mt-1 " + inputCls} /></>}
              {wiz.destination === "leadform" && <><label className={labelCls}>{t.adsWizDestLeadForm || "Lead form"}</label>
                <select value={wiz.leadFormId} onChange={(e) => set({ leadFormId: e.target.value })} className={"mt-1 " + inputCls}>
                  <option value="">—</option>
                  {leadForms.map((f: any) => <option key={f.id} value={f.id}>{String(f.name || f.id)}{f.status ? " · " + f.status : ""}</option>)}
                </select>
                {leadForms.length === 0 && <p className="mt-1 text-xs text-amber-200">{t.adsWizNoLeadForm || "No lead form found. Create one in Meta first, then come back."}</p>}</>}
              <p className={labelCls}>{t.adsWizPreview || "Preview"}</p>
              <div className="mt-1 overflow-hidden rounded-xl border border-slate-700 bg-[#0b1020]">
                <div className="px-4 pt-3 text-sm font-medium text-white">{data && data.accountName ? String(data.accountName) : "Facebook Page"} <span className="text-[11px] font-normal text-slate-500">· {t.adsWizSponsored || "Sponsored"}</span></div>
                <p className="whitespace-pre-wrap px-4 py-2 text-sm leading-6 text-slate-200">{wiz.existingPostId ? String((postOptions.find((x: any) => String(x.id) === String(wiz.existingPostId)) || {}).message || "") : (wiz.adText || "…")}</p>
                {wiz.imagePreview && !wiz.existingPostId && <img src={wiz.imagePreview} alt="" className="max-h-64 w-full object-cover" />}
                <div className="flex items-center justify-between gap-3 border-t border-slate-800 px-4 py-3">
                  <span className="min-w-0 truncate text-sm font-medium text-white">{wiz.headline || wiz.adName || "—"}</span>
                  <span className="shrink-0 rounded bg-sky-500/20 px-3 py-1.5 text-xs font-medium text-sky-200">
                    {wiz.destination === "whatsapp" ? "WhatsApp" : wiz.destination === "leadform" ? (t.adsWizCtaSignUp || "Sign up") : wiz.destination === "page" ? (t.adsWizCtaSendMessage || "Send message") : (t.adsWizCtaLearnMore || "Learn more")}
                  </span>
                </div>
              </div>
            </>}
            {wiz.step === 4 && <>
              <div className="mt-4 grid gap-1.5 rounded-lg border border-slate-700 bg-[#0b1020] px-4 py-3 text-sm text-slate-200">
                <p>{stepLabels[1]}: {wiz.mode === "new" ? wiz.campaignName : (campaigns.find((c: any) => String(c.id) === String(wiz.campaignId)) || {}).name || wiz.campaignId}</p>
                <p>{t.analyticsAdsDailyBudget || "Daily budget (RM)"}: RM{Number(wiz.budget || 0).toFixed(2)}</p>
                {!wiz.adsetId && <p>{t.adsWizLocation || "Location"}: {wiz.location} · {wiz.ageMin}–{wiz.ageMax} · {[wiz.fb ? "Facebook" : "", wiz.ig ? "Instagram" : ""].filter(Boolean).join(" + ")}</p>}
                <p>{t.adsWizHeadline || "Headline"}: {wiz.headline || "—"}</p>
                <p className="text-slate-400">{wiz.adText}</p>
              </div>
              <p className="mt-3 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-xs leading-5 text-amber-100">{t.adsWizReviewNote || "Everything is created paused. Nothing spends until you turn it on and confirm."}</p>
            </>}
            <div className="mt-5 flex justify-between gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200"
                onClick={() => wiz.step === 0 ? (setCreating(false), setWiz(null)) : set({ step: wiz.step - 1 })}>
                {wiz.step === 0 ? (t.analyticsAdsCancel || "Cancel") : (t.adsWizBack || "Back")}</button>
              {wiz.step < 4
                ? <button type="button" disabled={!stepValid} className="rounded-full bg-gold-grad px-5 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                    onClick={() => set({ step: wiz.step + 1 })}>{t.adsWizContinue || "Continue"}</button>
                : <button type="button" disabled={busy} className="rounded-full bg-gold-grad px-5 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                    onClick={submit}>{t.adsWizCreatePaused || "Create (paused)"}</button>}
            </div>
          </div>
        </div>);
      })()}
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
              <label className="mt-3 flex items-center gap-2 text-xs text-slate-300">
                <input type="checkbox" checked={!!editing.updateAudience} onChange={(e) => setEditing({ ...editing, updateAudience: e.target.checked })} />
                {t.adsWizUpdateAudience || "Update audience (location, age, gender, placements)"}
              </label>
              {editing.updateAudience && <>
                <input value={editing.location || ""} onChange={(e) => setEditing({ ...editing, location: e.target.value })} aria-label={t.adsWizLocation || "Location"} className={"mt-2 " + inputCls} />
                <div className="mt-2 grid grid-cols-2 gap-2">
                  <input value={editing.ageMin || ""} onChange={(e) => setEditing({ ...editing, ageMin: e.target.value })} aria-label={t.adsWizAgeFrom || "Age from"} inputMode="numeric" className={inputCls} />
                  <input value={editing.ageMax || ""} onChange={(e) => setEditing({ ...editing, ageMax: e.target.value })} aria-label={t.adsWizAgeTo || "Age to"} inputMode="numeric" className={inputCls} />
                </div>
                <select value={editing.gender || "all"} onChange={(e) => setEditing({ ...editing, gender: e.target.value })} aria-label={t.adsWizGender || "Gender"} className={"mt-2 " + inputCls}>
                  <option value="all">{t.adsWizGenderAll || "All"}</option>
                  <option value="female">{t.adsWizGenderFemale || "Women"}</option>
                  <option value="male">{t.adsWizGenderMale || "Men"}</option>
                </select>
                <div className="mt-2 flex gap-4 text-xs text-slate-300">
                  <label className="flex items-center gap-2"><input type="checkbox" checked={editing.fb !== false} onChange={(e) => setEditing({ ...editing, fb: e.target.checked })} /> Facebook</label>
                  <label className="flex items-center gap-2"><input type="checkbox" checked={editing.ig !== false} onChange={(e) => setEditing({ ...editing, ig: e.target.checked })} /> Instagram</label>
                </div>
              </>}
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
                    if (editing.updateAudience) { payload.updateAudience = true; payload.location = editing.location; payload.ageMin = Number(editing.ageMin); payload.ageMax = Number(editing.ageMax); payload.gender = editing.gender; payload.placements = [editing.fb !== false ? "facebook" : "", editing.ig !== false ? "instagram" : ""].filter(Boolean).join(","); }
                  }
                  if (payload.activateOnSchedule) setConfirm({ kind: editing.kind, id: editing.id, name: editing.name, payload });
                  else void act(() => api(base + "/" + editing.kind + "/" + editing.id, { method: "PATCH", body: JSON.stringify(payload) }));
                }}>{t.analyticsAdsSave || "Save"}</button>
            </div>
          </div>
        </div>
      )}
      {bulkBudget !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
          <div className="w-full max-w-sm rounded-2xl bg-[#0f1a31] p-5">
            <h3 className="text-base font-medium text-white">{t.analyticsAdsEdit || "Edit"} — {selected.length} {t.adsSelected || "selected"}</h3>
            <p className="mt-1 text-xs leading-5 text-slate-400">{t.adsBulkEditNote || "Set the same daily budget for all selected."}</p>
            <label className="mt-3 block text-[11px] uppercase tracking-wider text-slate-400">{t.analyticsAdsDailyBudget || "Daily budget (RM)"}</label>
            <input value={bulkBudget} onChange={(e) => setBulkBudget(e.target.value)} inputMode="decimal" className={"mt-1 " + inputCls} />
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200" onClick={() => setBulkBudget(null)}>{t.analyticsAdsCancel || "Cancel"}</button>
              <button type="button" disabled={busy || !(Number(bulkBudget) > 0)} className="rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => void act(() => bulk((item) => api(base + "/" + tab + "/" + item.id, { method: "PATCH", body: JSON.stringify({ dailyBudget: Number(bulkBudget) }) })))}>{t.analyticsAdsSave || "Save"}</button>
            </div>
          </div>
        </div>
      )}

      {detail && (() => {
        const item = detail.item || {}; const daily: any[] = detail.daily || [];
        const maxSpend = Math.max(1, ...daily.map((d: any) => Number(d.spend) || 0));
        const points = daily.map((d: any, i: number) => (daily.length < 2 ? 0 : i * 560 / (daily.length - 1)) + "," + (110 - (Number(d.spend) || 0) / maxSpend * 100)).join(" ");
        const metric = (label: string, value: any) => (<div className="rounded-lg bg-[#0b1020] p-3"><p className="text-[11px] uppercase tracking-wider text-slate-500">{label}</p><p className="mt-1 text-sm font-medium text-white">{value}</p></div>);
        return (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true" onClick={() => setDetail(null)}>
          <div className="max-h-[92vh] w-full max-w-3xl overflow-y-auto rounded-2xl bg-[#0f1a31] p-5" onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <div><h3 className="text-base font-medium text-white">{String(item.name || "")}</h3>
              <p className="mt-1 text-xs text-slate-400">{t.adsDetailOverview || "Performance overview"} · {deliveryLabel(item)}{item.objective ? " · " + item.objective : ""}</p></div>
              <button type="button" aria-label="Close" className="text-slate-400" onClick={() => setDetail(null)}>✕</button>
            </div>
            <div className="mt-3 flex items-center gap-2">
              <select value={detailRange} aria-label={t.adsDetailRange || "Date range"} className="rounded-lg border border-slate-700 bg-[#0b1020] px-2 py-1.5 text-xs text-white"
                onChange={(e) => { setDetailRange(e.target.value); openDetail(item, e.target.value); }}>
                {RANGES.map((r) => <option key={r} value={r}>{rangeLabel[r]}</option>)}
              </select>
              {detail.loading && <span className="text-xs text-slate-400">{t.adsDetailLoading || "Loading…"}</span>}
              {detail.error && <span className="text-xs text-rose-300">{detail.error}</span>}
            </div>
            <div className="mt-4 grid grid-cols-2 gap-2 sm:grid-cols-4">
              {metric(t.adsColAmountSpent || "Amount spent", money(item.amountSpent ?? item.spend))}
              {metric(t.adsColResults || "Results", num(item.results) + (resultTypeLabel(item) ? " " + resultTypeLabel(item) : ""))}
              {metric(t.adsColCostPerResult || "Cost per result", money(item.costPerResult))}
              {metric(t.adsColReach || "Reach", num(item.reach))}
              {metric(t.adsColImpressions || "Impressions", num(item.impressions))}
              {metric(t.adsColLinkClicks || "Link clicks", num(item.linkClicks))}
              {metric(t.adsColCpm || "CPM", money(item.cpm))}
              {metric(t.adsColCpcLink || "CPC", money(item.cpcLink))}
              {metric(t.adsColCtrLink || "CTR", item.ctrLink == null ? "—" : dec(item.ctrLink) + "%")}
              {metric(t.adsColFrequency || "Frequency", dec(item.frequency))}
              {metric(t.adsDetailVideoPlays || "Video plays", num(item.videoPlays))}
              {metric(t.adsDetailAvgPlay || "Avg play time", item.videoAvgSeconds == null ? "—" : dec(item.videoAvgSeconds) + "s")}
              {metric(t.adsDetailHook || "Hook rate", item.hookRate == null ? "—" : dec(item.hookRate) + "%")}
              {metric(t.adsDetailHold || "Hold rate", item.holdRate == null ? "—" : dec(item.holdRate) + "%")}
              {metric(t.adsDetailWatch || "Time watched", item.videoWatchSeconds == null ? "—" : num(Math.round(Number(item.videoWatchSeconds))) + "s")}
              {metric(t.adsColBudget || "Budget", budgetCell(item))}
            </div>
            <h4 className="mt-5 text-sm font-medium text-white">{t.adsDetailDailySpend || "Amount spent by day"}</h4>
            {daily.length ? (<>
              <svg viewBox="0 0 560 120" className="mt-2 w-full rounded-lg bg-[#0b1020] p-2" role="img" aria-label={t.adsDetailDailySpend || "Amount spent by day"}>
                <polyline fill="none" stroke="#d8b46a" strokeWidth="2" points={points} />
                {daily.map((d: any, i: number) => <circle key={i} cx={daily.length < 2 ? 0 : i * 560 / (daily.length - 1)} cy={110 - (Number(d.spend) || 0) / maxSpend * 100} r="2.5" fill="#d8b46a"><title>{d.date}: {money(d.spend)}</title></circle>)}
              </svg>
              <div className="mt-2 max-h-40 overflow-y-auto text-xs text-slate-300">
                {daily.map((d: any, i: number) => <div key={i} className="flex justify-between border-t border-slate-800 py-1.5"><span>{d.date}</span><span>{money(d.spend)} · {num(d.results)} {t.adsColResults || "Results"} · {num(d.impressions)} {t.adsColImpressions || "Impressions"} · {num(d.clicks)} {t.adsColLinkClicks || "Link clicks"}</span></div>)}
              </div></>) : !detail.loading && <p className="mt-2 text-xs text-slate-500">{t.adsDetailNoDaily || "No daily data for this date range."}</p>}
            <h4 className="mt-5 text-sm font-medium text-white">{t.adsDetailActivity || "Activity history"}</h4>
            {(detail.activity || []).length ? detail.activity.map((a: any, i: number) => (
              <div key={i} className="flex justify-between border-t border-slate-800 py-1.5 text-xs text-slate-300"><span>{String(a.type || "")}{a.actor ? " · " + a.actor : ""}</span><span>{fmtSchedule(a.time)}</span></div>
            )) : <p className="mt-2 text-xs text-slate-500">{detail.activityNote || t.adsDetailNoActivity || "No activity history available from Meta for this item."}</p>}
          </div>
        </div>); })()}
      {confirm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
          <div className="w-full max-w-sm rounded-2xl bg-[#0f1a31] p-5">
            <h3 className="text-base font-medium text-white">{t.analyticsAdsConfirmTitle || "Start spending?"}</h3>
            <p className="mt-2 text-sm leading-6 text-slate-300">{confirm.name} — {t.analyticsAdsConfirmBody || "This will start the ad and Facebook may charge your ad account. Continue only if you approve the budget."}</p>
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200" onClick={() => setConfirm(null)}>{t.analyticsAdsCancel || "Cancel"}</button>
              <button type="button" disabled={busy} className="rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => void act(() => confirm.bulk
                  ? bulk((item) => api(base + "/" + tab + "/" + item.id + "/resume", { method: "POST", body: JSON.stringify({ confirmed: true }) }))
                  : confirm.payload
                    ? api(base + "/" + confirm.kind + "/" + confirm.id, { method: "PATCH", body: JSON.stringify({ ...confirm.payload, confirmed: true }) })
                    : api(base + "/" + confirm.kind + "/" + confirm.id + "/resume", { method: "POST", body: JSON.stringify({ confirmed: true }) }))}>{t.analyticsAdsConfirmYes || "Yes, start"}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
