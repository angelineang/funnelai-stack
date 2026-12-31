import { type FormEvent, useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import { MetaConnectGuide, isMetaPlatform } from "../components/MetaConnect";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverActive, hoverSlate } from "../lib/hover";
import { industryLabel } from "../lib/industries";
import { isDirty, submitDisabled } from "../lib/dirty";
import type { Lang } from "../lib/types";

const stageKey: Record<string, string> = {
  TOFU: "stageTofu",
  MOFU: "stageMofu",
  BOFU: "stageBofu",
  POST: "stagePost",
  ADVOCACY: "stageAdvocacy"
};

const funnelChannelPills = [
  { id: "tiktok", label: "TikTok" },
  { id: "instagram", label: "Instagram" },
  { id: "facebook", label: "Facebook" },
  { id: "xhs", label: "XHS/RedBook" },
  { id: "google-business", label: "Google" },
  { id: "telegram", label: "Telegram" }
];

function canConnectAccounts() {
  try {
    const raw = sessionStorage.getItem("roles");
    const roles = raw ? JSON.parse(raw) : [];
    if (!Array.isArray(roles)) return false;
    return roles.indexOf("owner") >= 0 || roles.indexOf("admin") >= 0 || roles.indexOf("superuser") >= 0;
  } catch {
    return false;
  }
}

function SourceChips({ sources, t, compact }: { sources: any[]; t: Record<string, string>; compact?: boolean }) {
  if (!sources || sources.length === 0) return null;
  const missing = sources.filter((row: any) => !row.available);
  return (
    <div>
      <div className="flex flex-wrap items-center gap-1.5">
        {!compact && <span className="text-xs text-slate-400">{t.strategyBasedOn || "Based on your real data:"}</span>}
        {sources.map((row: any) => (
          <span
            key={row.id}
            title={row.available ? String(row.detail || "") : String(t["strategyHint_" + row.id + "_" + row.state] || t.strategyHint_error || row.hint || "")}
            className={`rounded-full border px-2 py-0.5 text-[11px] ${row.available ? "border-gold-500/40 bg-gold-500/10 text-gold-200" : "border-slate-800 bg-[#101828] text-slate-500"}`}
          >
            {t["strategySource_" + row.id] || row.label} {row.available ? "✓" : "—"}
            {row.available && row.detail && !compact ? <span className="text-slate-400"> · {row.detail}</span> : null}
          </span>
        ))}
      </div>
      {!compact && missing.length > 0 && (
        <ul className="mt-1.5 space-y-0.5 text-[11px] text-slate-500">
          {missing.map((row: any) => (
            <li key={row.id}>{t["strategySource_" + row.id] || row.label}: {t["strategyHint_" + row.id + "_" + row.state] || t.strategyHint_error || row.hint}</li>
          ))}
        </ul>
      )}
    </div>
  );
}

function metricText(value: unknown) {
  if (typeof value === "number" && Number.isFinite(value)) return String(value);
  if (typeof value === "string" && value.trim() !== "") return value.trim();
  return "0";
}

export function FunnelBuilder({ company, t, lang, onOpenSession }: { company: string; t: Record<string, string>; lang: Lang; onOpenSession?: (leadKey: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [stage, setStage] = useState("TOFU");
  const [prompt, setPrompt] = useState("");
  const [error, setError] = useState("");
  const [channelError, setChannelError] = useState("");
  const [metaGuide, setMetaGuide] = useState("");
  const [editingId, setEditingId] = useState("");
  const [openStrategyId, setOpenStrategyId] = useState("");
  const [popStep, setPopStep] = useState("");
  const [popData, setPopData] = useState<any>(null);
  const [popQuery, setPopQuery] = useState("");
  const [popPage, setPopPage] = useState(0);
  const [popBusy, setPopBusy] = useState(false);
  const [popError, setPopError] = useState("");
  const [editTitle, setEditTitle] = useState("");
  const [editBody, setEditBody] = useState("");
  const action = useActionLock();

  useEffect(() => {
    api("/api/funnel/" + company + "/builder").then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);


  useEffect(() => {
    if (!popStep) return;
    let live = true;
    setPopBusy(true);
    const timer = window.setTimeout(() => {
      api("/api/funnel/" + company + "/builder/events?step=" + encodeURIComponent(popStep)
        + "&q=" + encodeURIComponent(popQuery.trim()) + "&page=" + popPage + "&size=20")
        .then((body) => { if (live) { setPopData(body); setPopError(""); } })
        .catch((err) => { if (live) setPopError(String(err.message || err)); })
        .finally(() => { if (live) setPopBusy(false); });
    }, popQuery ? 300 : 0);
    return () => { live = false; window.clearTimeout(timer); };
  }, [company, popStep, popQuery, popPage]);

  useEffect(() => {
    if (!openStrategyId && !popStep) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") { setOpenStrategyId(""); setEditingId(""); setPopStep(""); }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [openStrategyId, popStep]);

  function openPop(step: string) {
    setPopStep(step);
    setPopQuery("");
    setPopPage(0);
    setPopData(null);
    setPopError("");
  }

  function klTime(value: unknown) {
    if (!value) return "";
    const date = new Date(String(value));
    if (Number.isNaN(date.getTime())) return String(value);
    return new Intl.DateTimeFormat("en-GB", {
      timeZone: "Asia/Kuala_Lumpur", year: "numeric", month: "2-digit", day: "2-digit",
      hour: "2-digit", minute: "2-digit", hour12: false
    }).format(date).replace(",", "");
  }

  function generatedLabel(value: unknown) {
    if (!value) return "";
    const date = new Date(String(value));
    if (Number.isNaN(date.getTime())) return String(value);
    return new Intl.DateTimeFormat("en-GB", {
      timeZone: "Asia/Kuala_Lumpur", day: "numeric", month: "short", year: "numeric",
      hour: "numeric", minute: "2-digit", hour12: true
    }).format(date).replace(/\b(am|pm)\b/i, (m) => m.toUpperCase());
  }

  if (!data) {
    return (
      <section>
        <h1 className="text-4xl leading-none text-[#f4eee2]">{t.funnel}</h1>
        {error
          ? <p className="mt-4 rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}</p>
          : <>
              <SkeletonCards count={5} gridClassName="mt-4 grid grid-cols-2 gap-2 md:grid-cols-5" />
              <SkeletonRows count={4} className="mt-4" />
            </>}
      </section>
    );
  }

  const allowConnect = canConnectAccounts();
  const selected = (data.stages || []).find((row: any) => row.id === stage) || data.stages?.[0];
  const staff = (data.strategies || [])
    .filter((row: any) => row.stage === stage && row.template === data.template)
    .slice()
    .sort((a: any, b: any) => {
      const at = a.createdAt ? new Date(a.createdAt).getTime() : NaN;
      const bt = b.createdAt ? new Date(b.createdAt).getTime() : NaN;
      if (!Number.isNaN(at) && !Number.isNaN(bt)) return bt - at;
      if (!Number.isNaN(at)) return -1;
      if (!Number.isNaN(bt)) return 1;
      return 0;
    });
  const metrics = [
    { id: "reach", label: t.reach, value: metricText(selected?.reach) },
    { id: "ctr", label: t.ctr, value: metricText(selected?.ctr) },
    { id: "cost", label: t.cost, value: metricText(selected?.cost) }
  ];

  async function connectChannel(platform: string) {
    if (isMetaPlatform(platform)) {
      setChannelError("");
      setMetaGuide(platform);
      return;
    }
    if (!action.start("channel:" + platform)) return;
    setChannelError("");
    try {
      const started = await api("/api/channels/" + company + "/" + platform + "/start");
      if (started.url) {
        window.location.href = started.url;
        return;
      }
      setChannelError("Cannot open the business login.");
    } catch (err) {
      setChannelError(err instanceof Error ? err.message : "Cannot connect this channel");
    } finally {
      action.finish();
    }
  }

  async function disconnectChannel(platform: string) {
    if (!window.confirm(t.disconnectAsk || "Disconnect this account?")) return;
    if (!action.start("channel:" + platform)) return;
    setChannelError("");
    try {
      await api("/api/channels/" + company + "/" + platform, { method: "DELETE" });
      setData(await api("/api/funnel/" + company + "/builder"));
    } catch (err) {
      setChannelError(err instanceof Error ? err.message : "Cannot disconnect this channel");
    } finally {
      action.finish();
    }
  }

  async function refreshInsights() {
    if (!action.start("refresh-insights")) return;
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/builder/refresh-insights", { method: "POST" }));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot refresh insights");
    } finally {
      action.finish();
    }
  }

  async function generate(event: FormEvent, mode: string) {
    event.preventDefault();
    if (mode === "staff" && prompt.trim() === "") return;
    if (!action.start("generate:" + mode)) return;
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/strategy", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ stage, prompt, mode })
      }));
      setPrompt("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot generate strategy");
    } finally {
      action.finish();
    }
  }

  async function saveEdit(id: string) {
    if (!action.start("edit:" + id)) return;
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/strategy/" + id, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ title: editTitle, prompt: editBody })
      }));
      setEditingId("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot save strategy");
    } finally {
      action.finish();
    }
  }

  async function deleteStrategy(id: string) {
    if (!window.confirm(t.deleteStrategyAsk || "Delete this strategy?")) return;
    if (!action.start("delete:" + id)) return;
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/strategy/" + id, { method: "DELETE" }));
      setOpenStrategyId(""); setEditingId("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot delete strategy");
    } finally {
      action.finish();
    }
  }

  return (
    <section>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{t.funnel}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.funnelSubtitle}</p>
      {industryLabel(data.template, lang) && (
        <p className="mt-1 text-sm text-slate-300">{t.usersIndustry || "Industry"} · {industryLabel(data.template, lang)}</p>
      )}
      <div className="mt-4 flex flex-wrap gap-2">
        {(data.stages || []).map((row: any) => (
          <button
            key={row.id}
            type="button"
            className={`rounded-full border px-3 py-1.5 text-xs sm:text-sm ${stage === row.id ? `border-blue-500 bg-blue-600 text-white ${hoverActive}` : `border-slate-700 bg-[#121a2f] text-slate-300 ${hoverSlate}`}`}
            onClick={() => setStage(row.id)}
          >
            {t[stageKey[row.id]] || row.id}
          </button>
        ))}
      </div>
      <div className="mt-4 grid items-start gap-4 xl:grid-cols-[minmax(0,1.25fr)_minmax(18rem,0.9fr)]">
        <div className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
          <h2 className="flex items-center gap-2 text-sm font-medium text-slate-100">
            <span className="text-sky-400" aria-hidden="true">✦</span>
            {t.strategies}
          </h2>
          <ul className="mt-3 space-y-2 text-sm">
            {staff.map((row: any, index: number) => {
              const title = String(row.title || "").trim();
              const text = String(row.prompt || "").trim();
              const id = String(row.id || "");
              const rowKey = id || String(index);
              const isAi = row.source === "AI";
              const generated = generatedLabel(row.createdAt);
              const meta = (
                <>
                  <span className={isAi ? "text-sky-300" : ""}>{isAi ? (t.aiGenerated || "AI generated") : (t.staffNote || "Staff note")}</span>
                  {generated && <span>· {(t.generatedOn || "Generated")} {generated}{row.createdAtBackfilled ? " (" + (t.dateBackfilled || "date backfilled") + ")" : ""}</span>}
                </>
              );
              const actions = id !== "" && (
                <span className="flex shrink-0 items-center gap-2 text-xs">
                  <button type="button" className="text-gold-200 disabled:opacity-70" disabled={action.busy !== ""} onClick={(e) => { e.stopPropagation(); setOpenStrategyId(rowKey); setEditingId(id); setEditTitle(title); setEditBody(text); }}>{t.edit || "Edit"}</button>
                  <button type="button" className="text-red-300 disabled:opacity-70" disabled={action.busy !== ""} onClick={(e) => { e.stopPropagation(); deleteStrategy(id); }}>{t.delete || "Delete"}</button>
                </span>
              );
              return (
                <li key={stage + "-" + rowKey} className="rounded-lg border border-slate-800 bg-[#101828]">
                  <div className="flex w-full items-start gap-2 px-3 py-2.5">
                  <button
                    type="button"
                    aria-haspopup="dialog"
                    className={"flex min-w-0 flex-1 items-start gap-2 text-left " + hoverSlate}
                    onClick={() => { setEditingId(""); setOpenStrategyId(rowKey); }}
                  >
                    <span className="mt-0.5 shrink-0 text-sky-400" aria-hidden="true">{isAi ? "✦" : "✓"}</span>
                    <span className="min-w-0 flex-1">
                      <span className="block truncate font-medium text-slate-100">{title || text}</span>
                      <span className="mt-0.5 flex flex-wrap items-center gap-x-1.5 gap-y-1 text-xs text-slate-500">{meta}</span>
                      {isAi && Array.isArray(row.basedOn) && row.basedOn.length > 0 && (
                        <span className="mt-1.5 block">
                          <SourceChips compact t={t} sources={row.basedOn.map((sourceId: string) => ({ id: sourceId, label: sourceId, available: true, detail: "" }))} />
                        </span>
                      )}
                    </span>
                    <span className="mt-0.5 shrink-0 text-gold-200" aria-hidden="true">›</span>
                  </button>
                  {actions}
                  </div>
                </li>
              );
            })}
            {staff.length === 0 && (
              <li className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-3 text-slate-500">
                {(t.noStrategies || "").replace("{stage}", t[stageKey[stage]] || stage)}
              </li>
            )}
          </ul>
          <div className="mt-4">
            <SourceChips sources={data.strategySources || []} t={t} />
          </div>
          <form onSubmit={(e) => generate(e, "ai")} className="mt-3 space-y-2">
            <textarea className="w-full rounded-lg border border-slate-800 bg-[#101828] p-2 text-sm" rows={2} placeholder={t.promptOptional || "Optional direction for AI (e.g. focus on reels for nearby customers)"} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
            <div className="flex flex-wrap gap-2">
              <button className={"flex flex-1 items-center justify-center gap-2 rounded-lg bg-gold-grad px-4 py-2.5 text-sm font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-70"} type="submit" disabled={action.busy !== ""}>
                {action.busy === "generate:ai" ? <BusySpinner /> : <span aria-hidden="true">✦</span>}
                {action.busy === "generate:ai" ? t.actionWorking : (t.generateAi || "Generate with AI")}
                {action.busy === "generate:ai" && <SavingDots />}
              </button>
              <button className={"flex items-center justify-center gap-2 rounded-lg border border-slate-700 bg-[#101828] px-4 py-2.5 text-sm text-sky-300 disabled:opacity-70 " + hoverSlate} type="button" disabled={prompt.trim() === "" || action.busy !== ""} onClick={(e) => generate(e as unknown as FormEvent, "staff")}>
                {t.saveStaffNote || "Save staff note"}
              </button>
            </div>
            {action.busy.startsWith("generate:") && <BusyLine label={t.actionWorking} />}
          </form>
          {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
        </div>
        <div className="space-y-4">
          <div className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
            <div className="flex items-center justify-between gap-2">
              <h2 className="text-sm font-medium text-slate-100">{t.stageMetrics}</h2>
              <button
                type="button"
                className={"rounded-lg border border-slate-700 bg-[#101828] px-3 py-1.5 text-xs text-sky-300 disabled:opacity-70 " + hoverSlate}
                disabled={action.busy !== ""}
                onClick={refreshInsights}
              >
                {action.busy === "refresh-insights" ? t.actionWorking : (t.refreshInsights || "Refresh insights")}
              </button>
            </div>
            <div className="mt-3 grid grid-cols-3 gap-2">
              {metrics.map((metric) => (
                <div key={metric.id} className="rounded-lg border border-slate-800 bg-[#101828] px-2 py-3 text-center">
                  <div className="text-[10px] font-medium uppercase tracking-wider text-slate-500">{metric.label}</div>
                  <div className="mt-1 text-lg font-semibold text-sky-400 sm:text-xl">{metric.value}</div>
                </div>
              ))}
            </div>
            <div className="mt-3 space-y-1.5">
              {(selected?.events || []).map((event: any) => (
                <button
                  key={event.step}
                  type="button"
                  title={t.funnelPopHint || "View people"}
                  className={"flex w-full items-center justify-between rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-left text-sm " + hoverSlate}
                  onClick={() => openPop(event.step)}
                >
                  <span className="text-slate-400">{t["funnelEvent_" + event.step] || event.step} <span className="text-gold-200" aria-hidden="true">›</span></span>
                  <span className="font-semibold text-slate-100">{event.count}</span>
                </button>
              ))}
              {(selected?.events || []).length > 0 && Number(selected?.total || 0) === 0 && (
                <p className="text-xs text-slate-500">{t.noStageDataYet || "No data recorded for this stage yet."}</p>
              )}
            </div>
            <div className="mt-3 space-y-1.5">
              {(data.channelInsights || []).map((row: any) => {
                const hasInsights = row.status === "ok" || ((row.status === "partial") && (Number(row.reach || 0) > 0 || Number(row.impressions || 0) > 0));
                const rawError = String(row.error || "");
                const cleanError = /Some metrics could not sync|viewsBreakdown|postInsights|is_from_ads|page_media_view/.test(rawError)
                  ? (t.analyticsSocialViewsBreakdownUnavailable || "Total views are available; Meta did not return the organic vs ads split for this Page yet.")
                  : rawError;
                return (
                <div key={row.platform} className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="text-slate-300">{row.platform} · {row.accountName}</span>
                    <span className={hasInsights ? "text-emerald-300" : "text-amber-300"}>
                      {hasInsights
                        ? (t.insightsOk || "Insights") + " · " + (row.period === "days_28" ? (t.last28Days || "last 28 days") : (t.last30Days || "last 30 days")) + " · " + (t.reach || "Reach") + " " + row.reach
                        : (t.insightsUnavailable || "Insights unavailable")}
                    </span>
                  </div>
                  {cleanError && <p className={"mt-1 " + (hasInsights ? "text-slate-500" : "text-amber-200/90")} title={hasInsights ? undefined : rawError}>{cleanError}</p>}
                  {(row.platform === "facebook" || row.platform === "instagram") && (
                    <p className="mt-1 text-slate-500">
                      {(row.platform === "facebook" ? "read_insights" : "instagram_manage_insights") + ": "}
                      {row.grantedScopes
                        ? (("," + row.grantedScopes + ",").indexOf("," + (row.platform === "facebook" ? "read_insights" : "instagram_manage_insights") + ",") >= 0
                            ? (t.scopeGranted || "granted")
                            : (t.scopeNotGranted || "not granted"))
                        : (t.scopeUnknown || "not checked yet — Refresh insights")}
                    </p>
                  )}
                </div>
                );
              })}
              {(data.channelInsights || []).length === 0 && (
                <p className="text-xs text-slate-500">{t.noAd}</p>
              )}
            </div>
          </div>
          <div className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
            <h2 className="text-sm font-medium text-slate-100">{t.channels}</h2>
            <div className="mt-3 flex flex-wrap gap-2">
              {funnelChannelPills.map((pill) => {
                const row = (data.channels || []).find((item: any) => item.id === pill.id);
                const live = row?.active === true;
                const connectable = row?.connectable === true && allowConnect;
                const label = live && row?.accountName ? pill.label + " · " + row.accountName : pill.label;
                if (connectable && live) {
                  return (
                    <span key={pill.id} className="inline-flex items-center gap-1 rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-1 text-xs text-gold-200">
                      <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" aria-hidden="true" />
                      {label}
                      <button
                        type="button"
                        className="rounded px-1 text-gold-100 disabled:opacity-70"
                        disabled={action.busy !== ""}
                        onClick={() => disconnectChannel(pill.id)}
                      >
                        {action.busy === "channel:" + pill.id ? t.actionWorking : (t.disconnect || "Disconnect")}
                      </button>
                    </span>
                  );
                }
                if (connectable) {
                  return (
                    <button
                      key={pill.id}
                      type="button"
                      className={"rounded-full bg-gold-grad px-3 py-1 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-70"}
                      disabled={action.busy !== ""}
                      onClick={() => connectChannel(pill.id)}
                    >
                      {action.busy === "channel:" + pill.id ? t.actionWorking : "Connect " + pill.label}
                    </button>
                  );
                }
                return (
                  <span
                    key={pill.id}
                    className={`rounded-full border px-3 py-1 text-xs ${live ? "border-gold-500/40 bg-gold-500/10 text-gold-200" : "border-slate-800 bg-[#101828] text-slate-500"}`}
                  >
                    {label}
                  </span>
                );
              })}
            </div>
            {channelError && <p className="mt-3 text-sm text-red-300">{channelError}</p>}
          </div>
        </div>
      </div>


      {openStrategyId !== "" && (() => {
        const row = staff.find((r: any, i: number) => (String(r.id || "") || String(i)) === openStrategyId);
        if (!row) return null;
        const title = String(row.title || "").trim();
        const text = String(row.prompt || "").trim();
        const id = String(row.id || "");
        const isAi = row.source === "AI";
        const generated = generatedLabel(row.createdAt);
        const editing = editingId === id && id !== "";
        const close = () => { setOpenStrategyId(""); setEditingId(""); };
        return (
          <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/70 p-3 sm:p-6" role="dialog" aria-modal="true" aria-label={title || text} onClick={close}>
            <div className="relative flex max-h-[88vh] w-full max-w-2xl flex-col rounded-[20px] border border-[rgba(216,180,106,.35)] bg-[#0d1526] shadow-card" onClick={(e) => e.stopPropagation()}>
              <button type="button" aria-label={t.close || "Close"} className="absolute right-4 top-4 z-10 rounded-full border border-slate-600 px-2.5 py-1 text-sm text-slate-300 hover:border-slate-400" onClick={close}>×</button>
              <div className="border-b border-slate-800 px-5 py-4 pr-14">
                <h2 className="break-words text-lg font-semibold leading-snug text-[#f4eee2]"><span className="mr-2 text-sky-400" aria-hidden="true">{isAi ? "✦" : "✓"}</span>{title || text}</h2>
                <p className="mt-1.5 flex flex-wrap items-center gap-x-1.5 gap-y-1 text-xs text-slate-500">
                  <span className={isAi ? "text-sky-300" : ""}>{isAi ? (t.aiGenerated || "AI generated") : (t.staffNote || "Staff note")}</span>
                  {generated && <span>· {(t.generatedOn || "Generated")} {generated}{row.createdAtBackfilled ? " (" + (t.dateBackfilled || "date backfilled") + ")" : ""}</span>}
                </p>
                {isAi && Array.isArray(row.basedOn) && row.basedOn.length > 0 && (
                  <div className="mt-2.5">
                    <SourceChips compact t={t} sources={row.basedOn.map((sourceId: string) => ({ id: sourceId, label: sourceId, available: true, detail: "" }))} />
                  </div>
                )}
              </div>
              <div className="min-h-0 flex-1 overflow-y-auto px-5 py-4">
                {editing ? (
                  <div className="space-y-2">
                    <input className="w-full rounded-lg border border-slate-700 bg-[#0b1220] p-2 text-sm" value={editTitle} onChange={(e) => setEditTitle(e.target.value)} />
                    <textarea className="w-full rounded-lg border border-slate-700 bg-[#0b1220] p-2 text-sm" rows={10} value={editBody} onChange={(e) => setEditBody(e.target.value)} />
                  </div>
                ) : text !== "" ? (
                  <div className="whitespace-pre-line break-words text-sm leading-relaxed text-slate-300">{text}</div>
                ) : (
                  <p className="text-sm text-slate-500">—</p>
                )}
              </div>
              {id !== "" && (
                <div className="flex flex-wrap items-center justify-end gap-2 border-t border-slate-800 px-5 py-3">
                  {editing ? (
                    <>
                      <button type="button" className="rounded-lg border border-slate-700 px-3 py-1.5 text-xs text-slate-300" onClick={() => setEditingId("")}>{t.cancel || "Cancel"}</button>
                      <button type="button" className="rounded-lg bg-gold-grad px-3 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-70" disabled={submitDisabled({ busy: action.busy, dirty: isDirty({ title, text }, { title: editTitle, text: editBody }), valid: !!editTitle.trim() || !!editBody.trim() })} onClick={() => saveEdit(id)}>{t.save || "Save"}</button>
                    </>
                  ) : (
                    <>
                      <button type="button" className="rounded-lg border border-gold-500/50 px-3 py-1.5 text-xs font-medium text-gold-200 disabled:opacity-70" disabled={action.busy !== ""} onClick={() => { setEditingId(id); setEditTitle(title); setEditBody(text); }}>{t.edit || "Edit"}</button>
                      <button type="button" className="rounded-lg border border-rose-800 px-3 py-1.5 text-xs text-rose-400 hover:border-rose-600 disabled:opacity-70" disabled={action.busy !== ""} onClick={() => deleteStrategy(id)}>{t.delete || "Delete"}</button>
                    </>
                  )}
                </div>
              )}
            </div>
          </div>
        );
      })()}
      {popStep !== "" && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-3" role="dialog" aria-modal="true" onClick={() => setPopStep("")}>
          <div className="flex max-h-[88vh] w-full max-w-2xl flex-col rounded-[20px] border border-[rgba(216,180,106,.35)] bg-[#0d1526] shadow-card" onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3 border-b border-slate-800 px-4 py-3">
              <div>
                <h2 className="text-base font-medium text-[#f4eee2]">{t["funnelEvent_" + popStep] || popStep}</h2>
                <p className="text-xs text-slate-500">
                  {(t[stageKey[stage]] || stage)}
                  {popData ? " · " + popData.total + " " + (t.funnelPopTotal || "people/events") : ""}
                </p>
              </div>
              <button type="button" aria-label={t.close || "Close"} className="rounded-lg border border-slate-700 px-2.5 py-1 text-slate-300" onClick={() => setPopStep("")}>✕</button>
            </div>
            <div className="px-4 pt-3">
              <input
                className="w-full rounded-lg border border-slate-700 bg-[#101828] px-3 py-2 text-sm text-slate-100"
                placeholder={t.funnelPopSearch || "Search name, channel or topic"}
                value={popQuery}
                onChange={(e) => { setPopQuery(e.target.value); setPopPage(0); }}
              />
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto px-4 py-3">
              {popBusy && <p className="text-sm text-slate-400">{t.actionWorking || "Working…"}</p>}
              {popError && <p className="text-sm text-red-300">{popError}</p>}
              {!popBusy && !popError && popData && (popData.rows || []).length === 0 && (
                <p className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-4 text-center text-sm text-slate-500">
                  {t.funnelPopEmpty || "No people recorded for this yet."}
                </p>
              )}
              <ul className="space-y-1.5">
                {((popData && popData.rows) || []).map((row: any) => {
                  const inner = (
                    <>
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-medium text-slate-100">
                          {row.name || (t.funnelAnonymous || "Anonymous visitor")}
                          {row.contactMasked ? <span className="ml-2 text-xs font-normal text-slate-500">{row.channelIdLabel ? `${row.channelIdLabel} ` : ""}{row.contactMasked}</span> : null}
                        </span>
                        <span className="text-xs text-slate-500">{klTime(row.at)}</span>
                      </div>
                      <div className="mt-0.5 flex flex-wrap gap-x-2 text-xs text-slate-400">
                        {row.channel ? <span className="text-gold-200">{row.channel}</span> : null}
                        {row.topic ? <span>{row.topic}</span> : null}
                        <span>{t[stageKey[row.stage]] || row.stage}</span>
                        {row.leadKey ? <span className="text-sky-300">{t.funnelOpenChat || "Open chat"} ›</span> : null}
                      </div>
                    </>
                  );
                  return (
                    <li key={row.id + "-" + row.at}>
                      {row.leadKey && onOpenSession ? (
                        <button type="button" className={"w-full rounded-lg border border-slate-800 bg-[#101828] px-3 py-2.5 text-left text-sm " + hoverSlate} onClick={() => onOpenSession(row.leadKey)}>
                          {inner}
                        </button>
                      ) : (
                        <div className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-2.5 text-sm">{inner}</div>
                      )}
                    </li>
                  );
                })}
              </ul>
            </div>
            {popData && popData.total > popData.size && (
              <div className="flex items-center justify-between border-t border-slate-800 px-4 py-3 text-sm">
                <button type="button" className="rounded-lg border border-slate-700 px-3 py-1.5 text-slate-300 disabled:opacity-40" disabled={popPage <= 0 || popBusy} onClick={() => setPopPage(popPage - 1)}>
                  {t.funnelPopPrev || "Previous"}
                </button>
                <span className="text-xs text-slate-500">{popPage + 1} / {Math.ceil(popData.total / popData.size)}</span>
                <button type="button" className="rounded-lg border border-slate-700 px-3 py-1.5 text-slate-300 disabled:opacity-40" disabled={(popPage + 1) * popData.size >= popData.total || popBusy} onClick={() => setPopPage(popPage + 1)}>
                  {t.funnelPopNext || "Next"}
                </button>
              </div>
            )}
          </div>
        </div>
      )}
      {metaGuide !== "" && (
        <MetaConnectGuide company={company} platform={metaGuide} t={t} onClose={() => setMetaGuide("")} onError={setChannelError} />
      )}
    </section>
  );
}
