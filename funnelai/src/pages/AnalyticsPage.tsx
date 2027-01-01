import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverActive, hoverSlate } from "../lib/hover";
import { countryLabel } from "../lib/countryName";
import { BusyLine, BusySpinner } from "../components/Busy";
import { SkeletonBlock, SkeletonCards, SkeletonRows } from "../components/Skeleton";

type RevenueGrain = "week" | "month" | "quarter";

type RevenuePoint = { label: string; amount: number };

function finiteNumber(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "") {
    const parsed = Number(value);
    if (Number.isFinite(parsed)) return parsed;
  }
  return null;
}

function readChange(data: any, key: string): number | null {
  const changeKey = key + "Change";
  if (data && Object.prototype.hasOwnProperty.call(data, changeKey)) {
    const direct = finiteNumber(data[changeKey]);
    if (direct != null) return direct;
  }
  const changes = data?.changes;
  if (changes && typeof changes === "object" && Object.prototype.hasOwnProperty.call(changes, key)) {
    return finiteNumber(changes[key]);
  }
  return null;
}

function formatChange(value: number): string {
  if (value > 0) return "+" + value + "%";
  return value + "%";
}

function readRevenuePoints(data: any, grain: RevenueGrain): RevenuePoint[] | null {
  const keys: Record<RevenueGrain, string[]> = {
    week: ["revenueByWeek", "weeklyRevenue"],
    month: ["revenueByMonth", "monthlyRevenue"],
    quarter: ["revenueByQuarter", "quarterlyRevenue"]
  };
  for (const key of keys[grain]) {
    if (!data || !Object.prototype.hasOwnProperty.call(data, key)) continue;
    const raw = data[key];
    const points: RevenuePoint[] = [];
    const add = (label: unknown, amount: unknown) => {
      const value = finiteNumber(amount);
      if (value == null || typeof label !== "string" || label.trim() === "") return;
      points.push({ label: label.trim(), amount: value });
    };
    if (Array.isArray(raw)) {
      raw.forEach((item) => {
        if (!item || typeof item !== "object") return;
        add(item.label ?? item.month ?? item.period ?? item.week ?? item.quarter, item.amount ?? item.revenue ?? item.value);
      });
    } else if (raw && typeof raw === "object") {
      Object.entries(raw).forEach(([label, amount]) => add(label, amount));
    }
    return points;
  }
  return null;
}

function AnalyticsMetric({ label, value, change }: { label: string; value: number | null; change: number | null }) {
  return (
    <div className="min-w-0 rounded-2xl border border-slate-800 bg-[#0f1a31] px-4 py-4">
      <div className="break-words text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
      {value == null ? (
        <SkeletonBlock className="mt-3 h-9 w-20" />
      ) : (
        <div className="mt-3 text-3xl font-semibold tabular-nums tracking-tight text-white">{value.toLocaleString()}</div>
      )}
      {change != null && (
        <div className={`mt-2 text-sm font-medium ${change < 0 ? "text-rose-400" : "text-emerald-400"}`}>{formatChange(change)}</div>
      )}
    </div>
  );
}

function RevenueChart({ points, emptyLabel }: { points: RevenuePoint[] | null; emptyLabel: string }) {
  const series = points != null && points.length > 0 ? points : [];
  const max = series.length > 0 ? Math.max(...series.map((point) => point.amount)) : 0;
  return (
    <div className="mt-5">
      <div className="relative h-56">
        <div className="absolute inset-x-0 top-1 border-t border-slate-800" />
        <div className="absolute inset-x-0 top-1/3 border-t border-slate-800" />
        <div className="absolute inset-x-0 top-2/3 border-t border-slate-800" />
        <div className="absolute inset-x-8 bottom-0 border-t border-slate-500" />
        <span className="absolute bottom-1 left-0 text-[10px] leading-none text-slate-500">0</span>
        {series.length > 0 ? (
          <div className="absolute inset-x-8 bottom-0 top-0 flex items-end gap-2">
            {series.map((point, index) => {
              const height = max > 0 ? (point.amount / max) * 100 : 0;
              return (
                <div key={point.label + index} className="flex h-full min-w-0 flex-1 flex-col justify-end">
                  <div className="mb-1 truncate text-center text-[10px] text-teal-100">{point.amount.toLocaleString()}</div>
                  <div className="flex h-[calc(100%-1.25rem)] items-end">
                    <div
                      className="mx-auto w-full max-w-12 rounded-t-md bg-gradient-to-t from-teal-600 to-teal-300"
                      style={{ height: height + "%" }}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        ) : (
          <p className="absolute inset-0 flex items-center justify-center px-8 text-center text-sm text-slate-500">{emptyLabel}</p>
        )}
      </div>
      {series.length > 0 && (
        <div className="mt-2 flex gap-2 pl-8">
          {series.map((point, index) => (
            <div key={point.label + index} className="min-w-0 flex-1 truncate text-center text-[10px] text-slate-500">{point.label}</div>
          ))}
        </div>
      )}
    </div>
  );
}

function GoogleIcon({ className = "h-4 w-4" }: { className?: string }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M12.545 10.239v3.821h5.445c-.712 2.315-2.647 3.972-5.445 3.972a6.033 6.033 0 1 1 0-12.064c1.498 0 2.866.549 3.921 1.453l2.814-2.814A9.969 9.969 0 0 0 12.545 2C7.021 2 2.543 6.477 2.543 12s4.478 10 10.002 10c8.396 0 10.249-7.85 9.426-11.748l-9.426-.013z" />
    </svg>
  );
}

function TokenUsageCard({ company, t }: { company: string; t: Record<string, string> }) {
  const [days, setDays] = useState(30);
  const [usage, setUsage] = useState<any>(null);
  const [usageError, setUsageError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [reloadTick, setReloadTick] = useState(0);
  useEffect(() => {
    setUsage(null);
    setInitialLoading(true);
  }, [company]);
  useEffect(() => {
    let live = true;
    setUsageError("");
    if (!usage) setInitialLoading(true);
    api("/api/token-usage/" + company + "?days=" + days)
      .then((res: any) => { if (live) setUsage(res); })
      .catch((err: any) => { if (live) setUsageError(String(err.message || err)); })
      .finally(() => { if (live) setInitialLoading(false); });
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, days, reloadTick]);
  const total = usage?.total || {};
  const today = usage?.today || {};
  const rerank = usage?.rerank || {};
  const rerankStatus = usage?.rerankStatus || {};
  const rerankToday = usage?.rerankToday || {};
  const contextBudget = usage?.contextBudget || {};
  const daily: any[] = Array.isArray(usage?.daily) ? usage.daily : [];
  const maxTokens = Math.max(1, ...daily.map((d: any) => finiteNumber(d.tokens) ?? 0));
  const num = (v: unknown) => (finiteNumber(v) ?? 0).toLocaleString();
  const pct = (v: unknown) => (finiteNumber(v) ?? 0) + "%";
  const rm = (v: unknown) => "RM " + (finiteNumber(v) ?? 0).toFixed(2);
  const rows = (list: any) => (Array.isArray(list) ? list.slice(0, 6) : []);
  return (
    <div className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-5 shadow-card">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-medium text-white">{t.tokenUsageTitle || "Token usage"}</h2>
          <p className="mt-0.5 text-xs text-slate-400">{t.tokenUsageSubtitle || "Bot replies, cache and estimated cost (Asia/Kuala_Lumpur)"}</p>
        </div>
        <div className="flex rounded-lg bg-[#0b1020] p-1 text-xs" role="group" aria-label={t.tokenUsageTitle || "Token usage"}>
          {[7, 30, 90].map((d) => (
            <button key={d} type="button" aria-pressed={days === d}
              className={`rounded-md px-3 py-1 ${days === d ? `bg-teal-500 font-medium text-slate-950 ${hoverActive}` : `text-slate-400 ${hoverSlate}`}`}
              onClick={() => setDays(d)}>{d}d</button>
          ))}
        </div>
      </div>
      {usageError && (
        <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-rose-300">
          <span>{usageError}</span>
          <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
            onClick={() => setReloadTick((n) => n + 1)}>{t.retry || "Retry"}</button>
        </p>
      )}
      {initialLoading && !usage && !usageError && (
        <>
          <SkeletonCards count={4} gridClassName="mt-4 grid grid-cols-2 gap-3 lg:grid-cols-4" />
          <SkeletonRows count={3} className="mt-4" />
        </>
      )}
      {usage && (
        <>
          {usage.alert === true && (
            <p className="mt-3 rounded-xl border border-amber-400/40 bg-amber-400/10 px-3 py-2 text-sm text-amber-200">
              {t.tokenUsageAlert || "Token use today is over 30% above the 7-day average."}
            </p>
          )}
          <div className="mt-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
            <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.tokenUsagePerReply || "Tokens / reply"}</div>
              <div className="mt-1 text-3xl font-semibold tabular-nums text-white">{num(total.tokensPerReply)}</div>
              <div className="text-xs text-slate-400">{t.tokenUsageToday || "Today"}: {num(today.tokensPerReply)}</div></div>
            <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.tokenUsageTotal || "Total tokens"}</div>
              <div className="mt-1 text-3xl font-semibold tabular-nums text-white">{num(total.tokens)}</div>
              <div className="text-xs text-slate-400">{num(total.replies)} {t.tokenUsageReplies || "replies"}</div></div>
            <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.tokenUsageCache || "Cache / deterministic"}</div>
              <div className="mt-1 text-3xl font-semibold tabular-nums text-white">{pct(total.cacheHitPercent)}</div>
              <div className="text-xs text-slate-400">{pct(total.deterministicPercent)} {t.tokenUsageDeterministic || "no-LLM"}</div>
              <div className="text-xs text-teal-300">Est. saved {num(total.estimatedSavedTokens)} tok · {rm(total.estimatedSavedCostRm)} ({num(total.savedReplies)} replies)</div></div>
            <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.tokenUsageCost || "Est. cost"}</div>
              <div className="mt-1 text-3xl font-semibold tabular-nums text-white">{rm(total.estimatedCostRm)}</div>
              <div className="text-xs text-slate-400">{t.tokenUsageClarifyHandover || "Clarify / handover"}: {pct(total.clarifyPercent)} / {pct(total.handoverPercent)}</div></div>
          </div>
          <div className="mt-4 flex h-24 items-end gap-1" aria-hidden="true">
            {daily.map((d: any) => (
              <div key={String(d.date)} title={String(d.date) + ": " + num(d.tokens)}
                className="min-w-[3px] flex-1 rounded-t bg-gradient-to-t from-teal-600 to-teal-300"
                style={{ height: Math.max(3, ((finiteNumber(d.tokens) ?? 0) / maxTokens) * 100) + "%" }} />
            ))}
          </div>
          <div className="mt-4 grid gap-3 lg:grid-cols-2">
            {[{ title: t.tokenUsageByIntent || "By intent", list: rows(usage.byIntent) },
              { title: t.tokenUsageByModel || "By model", list: rows(usage.byModel) }].map((box) => (
              <div key={box.title}>
                <h3 className="text-sm font-medium text-white">{box.title}</h3>
                <ul className="mt-2 space-y-1 text-sm text-slate-300">
                  {box.list.map((row: any) => (
                    <li key={String(row.key)} className="flex justify-between gap-3 rounded-xl bg-[#0b1020] px-3 py-2">
                      <span className="break-words">{String(row.key)}</span>
                      <span className="tabular-nums text-slate-400">{num(row.tokens)} tok · {num(row.replies)}</span>
                    </li>
                  ))}
                  {box.list.length === 0 && <li className="text-slate-500">—</li>}
                </ul>
              </div>
            ))}
          </div>
          <div className="mt-4">
            <h3 className="text-sm font-medium text-white">Smart Routing vs BYOK</h3>
            <ul className="mt-2 space-y-1 text-sm text-slate-300">
              {rows(usage.byKeySource).filter((row: any) => row.key !== "none").map((row: any) => (
                <li key={String(row.key)} className="flex justify-between gap-3 rounded-xl bg-[#0b1020] px-3 py-2">
                  <span>{row.key === "PLATFORM" ? "Smart Routing (plan AI credits)" : row.key === "BYOK" ? "BYOK (your keys, no credits)" : "Before split was recorded"}</span>
                  <span className="tabular-nums text-slate-400">{num(row.tokens)} tok · {num(row.replies)} replies · est. {rm(row.estimatedCostRm)}</span>
                </li>
              ))}
              {rows(usage.byKeySource).filter((row: any) => row.key !== "none").length === 0 && <li className="text-slate-500">—</li>}
            </ul>
          </div>
          <div className="mt-4 rounded-xl border border-[rgba(216,180,106,.25)] bg-[#0b1020] px-3 py-3">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h3 className="text-sm font-medium text-white">{t.tokenUsageRerankTitle || "Rerank (complex questions only)"}</h3>
              <span className="text-[11px] uppercase tracking-wider text-slate-500">{t.tokenUsageRerankAuxiliary || "Auxiliary · estimated · not in LLM tokens/cost"}</span>
            </div>
            <p className="mt-1 text-xs text-slate-400">
              {rerankStatus.enabled
                ? (t.tokenUsageRerankEnabled || "Rerank enabled") + (rerankStatus.provider ? " · " + String(rerankStatus.provider) : "") + (rerankStatus.model ? " · " + String(rerankStatus.model) : "")
                : (t.tokenUsageRerankDisabled || "Rerank not configured")}
            </p>
            <p className="mt-1 text-xs text-slate-500">{t.tokenUsageRerankZeroNote || "0 calls means no complex or low-confidence reply triggered rerank in this window — simple replies skip it. Metering started 27 Dec 2026; older replies show 0."}</p>
            <div className="mt-2 grid grid-cols-2 gap-3 lg:grid-cols-4">
              <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">Rerank calls</div>
                <div className="mt-1 text-2xl font-semibold tabular-nums text-white">{num(rerank.calls)}</div>
                <div className="text-xs text-slate-400">Today: {num(rerankToday.calls)} · {pct(rerank.repliesWithRerankPercent)} of replies</div></div>
              <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">Est. rerank tokens</div>
                <div className="mt-1 text-2xl font-semibold tabular-nums text-white">{num(rerank.estimatedTokens)}</div>
                <div className="text-xs text-slate-400">Today: {num(rerankToday.estimatedTokens)}</div></div>
              <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">Avg rerank latency</div>
                <div className="mt-1 text-2xl font-semibold tabular-nums text-white">{num(rerank.averageLatencyMs)} ms</div>
                <div className="text-xs text-slate-400">Today: {num(rerankToday.averageLatencyMs)} ms</div></div>
              <div><div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">Documents ranked</div>
                <div className="mt-1 text-2xl font-semibold tabular-nums text-white">{num(rerank.documentsRanked)}</div>
                <div className="text-xs text-slate-400">Failures: {num(rerank.failures)} (fallback keeps vector order)</div></div>
            </div>
          </div>
          {Number(contextBudget.replies || 0) > 0 && (
            <p className="mt-3 text-xs text-slate-400">
              Context budget (est. tokens/reply): system {num(contextBudget.avgSystemTokens)} ·
              rules/history {num(contextBudget.avgRulesHistoryTokens)} ·
              evidence {num(contextBudget.avgEvidenceTokens)} ·
              passages packed {num(contextBudget.packedPassages)}, dropped {num(contextBudget.droppedPassages)} ·
              history trimmed on {num(contextBudget.rulesTrimmedReplies)} replies
            </p>
          )}
          <p className="mt-3 text-xs text-slate-500">{t.tokenUsageEstimateNote || "Cost is an estimate from configurable per-provider prices, not billing."}</p>
        </>
      )}
    </div>
  );
}

function ConnectedAccountLine({ email, name, t }: { email: unknown; name: unknown; t?: Record<string, string> }) {
  const mail = typeof email === "string" && email.trim() ? email.trim() : "";
  const label = typeof name === "string" && name.trim() ? name.trim() : "";
  if (!mail) {
    return (
      <p className="text-[11px] text-amber-300">
        {(t && t.analyticsAccountUnknown) || "Connected"}
      </p>
    );
  }
  return (
    <p className="inline-flex max-w-full items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-[11px] font-medium text-gold-200">
      <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-emerald-400" aria-hidden="true" />
      <span className="min-w-0 break-all">
        {((t && t.analyticsConnectedAs) || "Connected as") + " " + (label ? label + " · " : "") + mail}
      </span>
    </p>
  );
}

type TrendPoint = { date: string; primary: number; secondary: number; extra?: string };

/** Dual-series daily trend (SVG, same hand-rolled approach as RevenueChart). */
function TrendChart({ title, points, primaryLabel, secondaryLabel, emptyLabel, ranges }: {
  title: string; points: TrendPoint[]; primaryLabel: string; secondaryLabel: string;
  emptyLabel: string; ranges?: number[];
}) {
  const [days, setDays] = useState(ranges && ranges.length > 0 ? ranges[ranges.length - 1] : 0);
  const [hover, setHover] = useState<number | null>(null);
  const sorted = [...points].sort((a, b) => a.date.localeCompare(b.date));
  const series = days > 0 ? sorted.slice(-days) : sorted;
  const W = 640, H = 150, PAD = 8, TOP = 10, BOTTOM = 20;
  const maxP = Math.max(1, ...series.map((d) => d.primary));
  const maxS = Math.max(1, ...series.map((d) => d.secondary));
  const x = (i: number) => PAD + (series.length <= 1 ? (W - PAD * 2) / 2 : (i / (series.length - 1)) * (W - PAD * 2));
  const yP = (v: number) => TOP + (1 - v / maxP) * (H - TOP - BOTTOM);
  const yS = (v: number) => TOP + (1 - v / maxS) * (H - TOP - BOTTOM);
  const line = (get: (d: TrendPoint) => number, y: (v: number) => number) =>
    series.map((d, i) => (i === 0 ? "M" : "L") + x(i).toFixed(1) + "," + y(get(d)).toFixed(1)).join(" ");
  const area = series.length > 0
    ? line((d) => d.primary, yP) + " L" + x(series.length - 1).toFixed(1) + "," + (H - BOTTOM) + " L" + x(0).toFixed(1) + "," + (H - BOTTOM) + " Z"
    : "";
  const hovered = hover != null && series[hover] ? series[hover] : null;
  return (
    <div className="mt-3 rounded-xl bg-[#0b1020] px-3 py-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-xs font-medium text-white">{title}</h3>
        <div className="flex items-center gap-3 text-[11px] text-slate-400">
          <span><span className="mr-1 inline-block h-2 w-2 rounded-full bg-[#d8b46a]" aria-hidden="true" />{primaryLabel} (max {maxP.toLocaleString()}/day)</span>
          <span><span className="mr-1 inline-block h-2 w-2 rounded-full bg-teal-300" aria-hidden="true" />{secondaryLabel} (max {maxS.toLocaleString()}/day)</span>
          {ranges && ranges.length > 1 && (
            <span className="flex rounded-lg bg-[#0f1a31] p-0.5" role="group" aria-label={title}>
              {ranges.map((d) => (
                <button key={d} type="button" aria-pressed={days === d} onClick={() => { setDays(d); setHover(null); }}
                  className={`rounded-md px-2 py-0.5 ${days === d ? "bg-gold-grad font-semibold text-[#1a1206]" : "text-slate-400"}`}>{d}d</button>
              ))}
            </span>
          )}
        </div>
      </div>
      {series.length === 0 ? (
        <p className="py-4 text-center text-xs text-slate-500">{emptyLabel}</p>
      ) : (
        <div className="relative mt-2">
          <svg viewBox={`0 0 ${W} ${H}`} className="w-full" role="img" aria-label={title}
            onMouseLeave={() => setHover(null)}
            onMouseMove={(e) => {
              const rect = (e.currentTarget as SVGSVGElement).getBoundingClientRect();
              const ratio = (e.clientX - rect.left) / rect.width;
              const idx = Math.round(((ratio * W - PAD) / (W - PAD * 2)) * (series.length - 1));
              setHover(Math.max(0, Math.min(series.length - 1, idx)));
            }}>
            {[0.25, 0.5, 0.75].map((f) => (
              <line key={f} x1={PAD} x2={W - PAD} y1={TOP + f * (H - TOP - BOTTOM)} y2={TOP + f * (H - TOP - BOTTOM)} stroke="#1e293b" strokeWidth="1" />
            ))}
            <line x1={PAD} x2={W - PAD} y1={H - BOTTOM} y2={H - BOTTOM} stroke="#334155" strokeWidth="1" />
            <path d={area} fill="rgba(216,180,106,0.16)" />
            <path d={line((d) => d.secondary, yS)} fill="none" stroke="#5eead4" strokeWidth="1.8" strokeLinejoin="round" />
            <path d={line((d) => d.primary, yP)} fill="none" stroke="#d8b46a" strokeWidth="2.2" strokeLinejoin="round" />
            {hovered && hover != null && (
              <>
                <line x1={x(hover)} x2={x(hover)} y1={TOP} y2={H - BOTTOM} stroke="#64748b" strokeDasharray="3 3" />
                <circle cx={x(hover)} cy={yP(hovered.primary)} r="3.5" fill="#d8b46a" />
                <circle cx={x(hover)} cy={yS(hovered.secondary)} r="3.5" fill="#5eead4" />
              </>
            )}
            <text x={PAD} y={H - 6} fill="#64748b" fontSize="10">{series[0].date}</text>
            <text x={W - PAD} y={H - 6} fill="#64748b" fontSize="10" textAnchor="end">{series[series.length - 1].date}</text>
          </svg>
          {hovered && hover != null && (
            <div className="pointer-events-none absolute top-0 z-10 -translate-x-1/2 rounded-lg border border-slate-700 bg-[#0f1a31] px-3 py-2 text-[11px] leading-5 text-slate-200 shadow-card"
              style={{ left: Math.max(12, Math.min(88, (x(hover) / W) * 100)) + "%" }}>
              <div className="font-medium text-white">{hovered.date}</div>
              <div>{primaryLabel}: {hovered.primary.toLocaleString()}</div>
              <div>{secondaryLabel}: {hovered.secondary.toLocaleString()}</div>
              {hovered.extra && <div className="text-slate-400">{hovered.extra}</div>}
            </div>
          )}
        </div>
      )}
    </div>
  );
}


function SeoCard({ company, t }: { company: string; t: Record<string, string> }) {
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});
  const [seo, setSeo] = useState<any>(null);
  const [seoError, setSeoError] = useState("");
  const [properties, setProperties] = useState<any[]>([]);
  const [busy, setBusy] = useState(false);
  const [connecting, setConnecting] = useState(false);
  const base = "/api/analytics/" + company + "/seo";
  const load = () => api(base).then(setSeo).catch((err: any) => setSeoError(String(err.message || err)));
  const loadProperties = () =>
    api(base + "/properties")
      .then((res: any) => setProperties(Array.isArray(res.properties) ? res.properties : []))
      .catch(() => setProperties([]));
  useEffect(() => {
    let live = true;
    setSeo(null);
    setSeoError("");
    api(base).then((res: any) => { if (live) setSeo(res); }).catch((err: any) => { if (live) setSeoError(String(err.message || err)); });
    loadProperties();
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);
  const connect = async () => {
    if (busy) return;
    setBusy(true);
    setConnecting(true);
    setSeoError("");
    try {
      const res: any = await api("/api/oauth/google/connect-url?company=" + company + "&features=calendar,gsc,gbp");
      if (!res.url) {
        setSeo(res);
        setBusy(false);
        setConnecting(false);
        return;
      }
      const popup = window.open(res.url, "google_search_console_oauth", "width=600,height=700,left=200,top=100");
      if (!popup) {
        setSeoError(t.connectPopupBlocked || "Popup blocked — allow popups for antcore.ai, then try again.");
        setBusy(false);
        setConnecting(false);
        return;
      }
      // Stay in the connecting state until the Google popup closes.
      const timer = setInterval(() => {
        if (popup.closed) {
          clearInterval(timer);
          setBusy(false);
          setConnecting(false);
          load();
          loadProperties();
        }
      }, 1000);
    } catch (err: any) {
      setSeoError(String(err.message || err));
      setBusy(false);
      setConnecting(false);
    }
  };
  const act = async (path: string, body?: any) => {
    setBusy(true);
    setSeoError("");
    try {
      const res: any = await api(base + path, { method: "POST", headers: body ? { "Content-Type": "application/json" } : undefined, body: body ? JSON.stringify(body) : undefined });
      setSeo(res);
      loadProperties();
    } catch (err: any) {
      setSeoError(String(err.message || err));
    } finally {
      setBusy(false);
    }
  };
  if (!seo && !seoError) {
    return <SkeletonRows count={4} className="mt-4" />;
  }
  const num = (v: unknown) => (finiteNumber(v) ?? 0).toLocaleString();
  const totals = (label: string, range: any) => range ? (
    <div className="rounded-xl bg-[#0b1020] px-3 py-2">
      <div className="truncate text-[10px] font-medium uppercase tracking-wider text-slate-400" title={label + " · " + range.startDate + " – " + range.endDate}>{label} · {range.startDate} – {range.endDate}</div>
      <div className="mt-1 grid grid-cols-4 gap-1 text-center">
        <div><div className="text-base font-semibold tabular-nums text-white">{num(range.clicks)}</div><div className="text-[10px] text-slate-500">Clicks</div></div>
        <div><div className="text-base font-semibold tabular-nums text-white">{num(range.impressions)}</div><div className="text-[10px] text-slate-500">Impr.</div></div>
        <div><div className="text-base font-semibold tabular-nums text-white">{finiteNumber(range.ctrPercent) ?? 0}%</div><div className="text-[10px] text-slate-500">CTR</div></div>
        <div><div className="text-base font-semibold tabular-nums text-white">{range.position != null ? range.position : "—"}</div><div className="text-[10px] text-slate-500">Avg pos.</div></div>
      </div>
    </div>
  ) : null;
  const rows = (title: string, list: any, keyName: string) => Array.isArray(list) && list.length > 0 ? (
    <div className="min-w-0">
      <div className="flex items-center justify-between gap-2">
        <h3 className="truncate text-xs font-medium text-white">{title}</h3>
        {list.length > 5 && (
          <button type="button" onClick={() => setExpanded((prev) => ({ ...prev, [title]: !prev[title] }))}
            className="shrink-0 text-[11px] font-medium text-gold-300 hover:text-gold-200">
            {expanded[title] ? "Show less" : "Show all (" + list.length + ")"}
          </button>
        )}
      </div>
      <ul className="mt-1.5 space-y-1">
        {(expanded[title] ? list : list.slice(0, 5)).map((row: any, index: number) => (
          <li key={String(row[keyName]) + index} className="flex items-center justify-between gap-2 rounded-lg bg-[#0b1020] px-2.5 py-1.5">
            <span className="min-w-0 truncate text-xs text-slate-200" title={keyName === "country" ? countryLabel(row[keyName]) : String(row[keyName] || "")}>{keyName === "country" ? countryLabel(row[keyName]) : String(row[keyName] || "")}</span>
            <span className="shrink-0 text-[11px] tabular-nums text-slate-400">
              {num(row.clicks)} clicks · {num(row.impressions)} impr · {finiteNumber(row.ctrPercent) ?? 0}%{row.position != null ? " · #" + row.position : ""}
            </span>
          </li>
        ))}
      </ul>
    </div>
  ) : null;
  return (
    <div className="mt-4">
      {seoError && (
        <p className="mb-3 flex flex-wrap items-center gap-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm text-rose-300">
          <span>{seoError}</span>
          <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
            onClick={() => { setSeoError(""); void load(); }}>{t.retry || "Retry"}</button>
        </p>
      )}
      {seo && seo.configured === false && (
        <p className="rounded-xl bg-[#0b1020] px-4 py-4 text-sm text-slate-400">{String(seo.note || t.analyticsSeoOff)}</p>
      )}
      {seo && seo.configured !== false && seo.connected !== true && (
        <div className="rounded-xl bg-[#0b1020] px-4 py-4">
          <p className="text-sm text-slate-400">{t.analyticsSeoOff || "Not connected. Connect in Settings & Billing → Google Integration to see clicks, impressions, CTR, position and top keywords."}</p>
          <div className="mt-3"><a href="?page=billing" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-gold-200 hover:border-gold-400">{(t && t.googleManageInSettings) || "Manage in Settings"} →</a></div>
        </div>
      )}
      {seo && seo.connected === true && (
        <>
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1.5">
            <span className="inline-flex max-w-full items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-[11px] font-medium text-gold-200">
              <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-emerald-400" aria-hidden="true" />
              <span className="truncate">{seo.property ? String(seo.property) : "Search Console connected"}</span>
            </span>
            <ConnectedAccountLine email={seo.connectedEmail} name={seo.connectedName} t={t} />
            {seo.lastSyncAt && <span className="text-[11px] text-slate-500">Synced {new Date(String(seo.lastSyncAt)).toLocaleString()}</span>}
            <span className="ml-auto flex shrink-0 gap-1.5">
              <button type="button" onClick={() => act("/sync")} disabled={busy} aria-busy={busy}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-slate-300 hover:border-slate-400 disabled:opacity-50">
                {busy && <BusySpinner onDark />}{busy ? (t.actionWorking || "Working…") : "Refresh"}
              </button>
              <a href="?page=billing" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-gold-200 hover:border-gold-400">{(t && t.googleManageInSettings) || "Manage in Settings"} →</a>
            </span>
          </div>
          {seo.syncError && <p className="mt-1.5 text-xs text-amber-300">{String(seo.syncError)}</p>}
          {(properties.length > 1 || seo.needsPropertyPick) && properties.length > 0 && (
            <label className="mt-2 flex flex-wrap items-center gap-2 text-[11px] text-slate-400">
              Search Console property
              <select value={seo.property || ""} disabled={busy}
                onChange={(e) => { if (e.target.value) act("/property", { property: e.target.value }); }}
                className="min-w-0 max-w-full flex-1 rounded-lg border border-slate-700 bg-[#0b1020] px-2 py-1.5 text-xs text-slate-200">
                <option value="">Choose a property…</option>
                {properties.map((row: any) => (
                  <option key={String(row.siteUrl)} value={String(row.siteUrl)}>{String(row.siteUrl)}</option>
                ))}
              </select>
            </label>
          )}
          <div className="mt-3 grid gap-2 md:grid-cols-2">
            {totals("Last 28 days", seo.range28)}
            {totals("Last 3 months", seo.range90)}
          </div>
          {!seo.range28 && !seo.needsPropertyPick && (
            <p className="mt-3 text-sm text-slate-500">No Search Console data synced yet — click Refresh.</p>
          )}
          {seo.range28 && (
            <TrendChart title="Clicks & impressions trend" primaryLabel="Clicks" secondaryLabel="Impressions"
              ranges={[28, 90]}
              emptyLabel="No daily trend yet — click Refresh to sync it."
              points={(Array.isArray(seo.dailySeries) ? seo.dailySeries : []).map((d: any) => ({
                date: String(d.date || ""),
                primary: finiteNumber(d.clicks) ?? 0,
                secondary: finiteNumber(d.impressions) ?? 0,
                extra: "CTR " + (finiteNumber(d.ctrPercent) ?? 0) + "%" + (d.position != null ? " · avg position " + d.position : "")
              })).filter((d: TrendPoint) => d.date)} />
          )}
          <div className="mt-3 grid gap-3 lg:grid-cols-2">
            {rows(t.analyticsSeoKeywords || "Top keywords (3 months)", seo.topQueries, "query")}
            {rows("Top pages (3 months)", seo.topPages, "page")}
          </div>
          <div className="mt-3 grid gap-3 lg:grid-cols-2">
            {rows("Countries (28 days)", seo.countries, "country")}
            {rows("Devices (28 days)", seo.devices, "device")}
          </div>
          {Array.isArray(seo.sitemaps) && seo.sitemaps.length > 0 && (
            <div className="mt-3">
              <h3 className="text-xs font-medium text-white">Sitemaps</h3>
              <ul className="mt-1.5 space-y-1">
                {seo.sitemaps.map((row: any, index: number) => (
                  <li key={String(row.path) + index} className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-[#0b1020] px-2.5 py-1.5 text-xs text-slate-300">
                    <span className="min-w-0 truncate" title={String(row.path || "")}>{String(row.path || "")}</span>
                    <span className="shrink-0 text-[11px] text-slate-500">
                      {row.isPending ? "Pending" : "Read"} · {num(row.submitted)} submitted · {num(row.indexed)} indexed · {num(row.errors)} errors · {num(row.warnings)} warnings
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}
          {seo.indexNote && <p className="mt-3 text-xs text-slate-500">{String(seo.indexNote)}</p>}
        </>
      )}
    </div>
  );
}

function GbpCard({ company }: { company: string }) {
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});
  const [gbp, setGbp] = useState<any>(null);
  const [gbpError, setGbpError] = useState("");
  const [locations, setLocations] = useState<any[]>([]);
  const [busy, setBusy] = useState(false);
  const [connecting, setConnecting] = useState(false);
  const base = "/api/analytics/" + company + "/gbp";
  const load = () => api(base).then(setGbp).catch((err: any) => setGbpError(String(err.message || err)));
  const loadLocations = () =>
    api(base + "/locations")
      .then((res: any) => setLocations(Array.isArray(res.locations) ? res.locations : []))
      .catch(() => setLocations([]));
  useEffect(() => {
    let live = true;
    setGbp(null);
    setGbpError("");
    api(base).then((res: any) => { if (live) setGbp(res); }).catch((err: any) => { if (live) setGbpError(String(err.message || err)); });
    loadLocations();
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);
  const connect = async () => {
    if (busy) return;
    setBusy(true);
    setConnecting(true);
    setGbpError("");
    try {
      const res: any = await api("/api/oauth/google/connect-url?company=" + company + "&features=calendar,gsc,gbp");
      if (!res.url) {
        setGbp(res);
        setBusy(false);
        setConnecting(false);
        return;
      }
      const popup = window.open(res.url, "google_business_profile_oauth", "width=600,height=700,left=200,top=100");
      if (!popup) {
        setGbpError("Popup blocked — allow popups for antcore.ai, then try again.");
        setBusy(false);
        setConnecting(false);
        return;
      }
      const timer = setInterval(() => {
        if (popup.closed) {
          clearInterval(timer);
          setBusy(false);
          setConnecting(false);
          load();
          loadLocations();
        }
      }, 1000);
    } catch (err: any) {
      setGbpError(String(err.message || err));
      setBusy(false);
      setConnecting(false);
    }
  };
  const act = async (path: string, body?: any) => {
    setBusy(true);
    setGbpError("");
    try {
      const res: any = await api(base + path, { method: "POST", headers: body ? { "Content-Type": "application/json" } : undefined, body: body ? JSON.stringify(body) : undefined });
      setGbp(res);
      loadLocations();
    } catch (err: any) {
      setGbpError(String(err.message || err));
    } finally {
      setBusy(false);
    }
  };
  if (!gbp && !gbpError) {
    return <SkeletonRows count={4} className="mt-4" />;
  }
  const num = (v: unknown) => (finiteNumber(v) ?? 0).toLocaleString();
  const metrics = gbp && gbp.performance ? gbp.performance.metrics || {} : {};
  const metricTiles: { label: string; value: unknown }[] = [
    { label: "Search + Maps views (28d)", value: gbp && gbp.performance ? gbp.performance.impressionsTotal : null },
    { label: "Website clicks", value: metrics.WEBSITE_CLICKS },
    { label: "Call clicks", value: metrics.CALL_CLICKS },
    { label: "Direction requests", value: metrics.BUSINESS_DIRECTION_REQUESTS },
    { label: "Conversations", value: metrics.BUSINESS_CONVERSATIONS },
    { label: "Bookings", value: metrics.BUSINESS_BOOKINGS }
  ];
  const stars = (n: unknown) => {
    const count = finiteNumber(n);
    if (count == null) return "";
    return "★".repeat(Math.max(0, Math.min(5, Math.round(count)))) + "☆".repeat(Math.max(0, 5 - Math.round(count)));
  };
  return (
    <div className="mt-4">
      {gbpError && (
        <p className="mb-3 flex flex-wrap items-center gap-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm text-rose-300">
          <span>{gbpError}</span>
          <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
            onClick={() => { setGbpError(""); void load(); }}>Retry</button>
        </p>
      )}
      {gbp && gbp.configured === false && (
        <p className="rounded-xl bg-[#0b1020] px-4 py-4 text-sm text-slate-400">{String(gbp.note || "Google Business Profile is not configured on the server yet.")}</p>
      )}
      {gbp && gbp.configured !== false && gbp.connected !== true && (
        <div className="rounded-xl bg-[#0b1020] px-4 py-4">
          <p className="text-sm text-slate-400">Not connected. Connect in Settings & Billing → Google Integration to see your rating, reviews, search views, calls and top search keywords.</p>
          {gbp.scopeNote && <p className="mt-2 text-xs text-slate-500">{String(gbp.scopeNote)}</p>}
          <div className="mt-3"><a href="?page=billing" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-gold-200 hover:border-gold-400">Manage in Settings →</a></div>
        </div>
      )}
      {gbp && gbp.connected === true && (
        <>
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1.5">
            <span className="inline-flex max-w-full items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-[11px] font-medium text-gold-200">
              <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-emerald-400" aria-hidden="true" />
              <span className="truncate">{gbp.locationTitle ? String(gbp.locationTitle) : "Business Profile connected"}</span>
            </span>
            <ConnectedAccountLine email={gbp.connectedEmail} name={gbp.connectedName} />
            {gbp.lastSyncAt && <span className="text-[11px] text-slate-500">Synced {new Date(String(gbp.lastSyncAt)).toLocaleString()}</span>}
            <span className="ml-auto flex shrink-0 gap-1.5">
              <button type="button" onClick={() => act("/sync")} disabled={busy} aria-busy={busy}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-slate-300 hover:border-slate-400 disabled:opacity-50">
                {busy && <BusySpinner onDark />}{busy ? "Working…" : "Refresh"}
              </button>
              <a href="?page=billing" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-gold-200 hover:border-gold-400">Manage in Settings →</a>
            </span>
          </div>
          {gbp.needsApproval === true ? (
            <p className="mt-3 rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm text-amber-200">{String(gbp.syncError || "")}</p>
          ) : gbp.syncError ? (
            <p className="mt-2 text-sm text-amber-300">{String(gbp.syncError)}</p>
          ) : null}
          {(locations.length > 1 || gbp.needsLocationPick) && locations.length > 0 && (
            <label className="mt-2 flex flex-wrap items-center gap-2 text-[11px] text-slate-400">
              Business Profile location
              <select value={gbp.location || ""} disabled={busy}
                onChange={(e) => {
                  const row = locations.find((loc: any) => String(loc.location) === e.target.value);
                  if (row) act("/location", { account: row.account, location: row.location });
                }}
                className="min-w-0 max-w-full flex-1 rounded-lg border border-slate-700 bg-[#0b1020] px-2 py-1.5 text-xs text-slate-200">
                <option value="">Choose a location…</option>
                {locations.map((row: any) => (
                  <option key={String(row.account) + String(row.location)} value={String(row.location)}>
                    {String(row.title || row.location)}{row.accountName ? " · " + String(row.accountName) : ""}
                  </option>
                ))}
              </select>
            </label>
          )}
          {gbp.rating && (
            <div className="mt-3 flex flex-wrap items-baseline gap-x-2 gap-y-0.5 rounded-xl bg-[#0b1020] px-3 py-2">
              <span className="text-[10px] font-medium uppercase tracking-wider text-slate-400">Google rating</span>
              <span className="flex items-baseline gap-2">
                <span className="text-xl font-semibold tabular-nums text-white">{gbp.rating.average != null ? gbp.rating.average : "—"}</span>
                <span className="text-amber-300" aria-hidden="true">{stars(gbp.rating.average)}</span>
                <span className="text-xs text-slate-400">{num(gbp.rating.total)} reviews</span>
              </span>
            </div>
          )}
          {gbp.performance && (
            <div className="mt-2 grid grid-cols-3 gap-1.5">
              {metricTiles.map((tile) => (
                <div key={tile.label} className="rounded-xl bg-[#0b1020] px-2 py-2 text-center">
                  <div className="text-base font-semibold tabular-nums text-white">{tile.value != null ? num(tile.value) : "—"}</div>
                  <div className="text-[10px] text-slate-500">{tile.label}</div>
                </div>
              ))}
            </div>
          )}
          {gbp.performance && (
            <TrendChart title="Views & calls trend (28 days)" primaryLabel="Views" secondaryLabel="Calls"
              emptyLabel="No daily trend yet — click Refresh to sync it."
              points={(Array.isArray(gbp.performance.dailySeries) ? gbp.performance.dailySeries : []).map((d: any) => ({
                date: String(d.date || ""),
                primary: finiteNumber(d.views) ?? 0,
                secondary: finiteNumber(d.calls) ?? 0,
                extra: "Website clicks " + (finiteNumber(d.websiteClicks) ?? 0) + " · directions " + (finiteNumber(d.directionRequests) ?? 0)
              })).filter((d: TrendPoint) => d.date)} />
          )}
          {!gbp.rating && !gbp.needsLocationPick && gbp.needsApproval !== true && gbp.noAccess !== true && (
            <p className="mt-3 text-sm text-slate-500">No Business Profile data synced yet — click Refresh.</p>
          )}
          {Array.isArray(gbp.keywords) && gbp.keywords.length > 0 && (
            <div className="mt-3">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-xs font-medium text-white">Top search keywords (3 months)</h3>
                {gbp.keywords.length > 5 && (
                  <button type="button" onClick={() => setExpanded((prev) => ({ ...prev, keywords: !prev.keywords }))}
                    className="shrink-0 text-[11px] font-medium text-gold-300 hover:text-gold-200">
                    {expanded.keywords ? "Show less" : "Show all (" + gbp.keywords.length + ")"}
                  </button>
                )}
              </div>
              <ul className="mt-1.5 grid gap-1 sm:grid-cols-2">
                {(expanded.keywords ? gbp.keywords : gbp.keywords.slice(0, 5)).map((row: any, index: number) => (
                  <li key={String(row.keyword) + index} className="flex items-center justify-between gap-2 rounded-lg bg-[#0b1020] px-2.5 py-1.5">
                    <span className="min-w-0 truncate text-xs text-slate-200" title={String(row.keyword || "")}>{String(row.keyword || "")}</span>
                    <span className="shrink-0 text-[11px] tabular-nums text-slate-400">
                      {finiteNumber(row.impressions) ? num(row.impressions) + " impr" : row.threshold != null ? "<" + num(row.threshold) + " impr" : "—"}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}
          {Array.isArray(gbp.reviews) && gbp.reviews.length > 0 && (
            <div className="mt-3">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-xs font-medium text-white">Recent reviews</h3>
                {gbp.reviews.length > 3 && (
                  <button type="button" onClick={() => setExpanded((prev) => ({ ...prev, reviews: !prev.reviews }))}
                    className="shrink-0 text-[11px] font-medium text-gold-300 hover:text-gold-200">
                    {expanded.reviews ? "Show less" : "Show all (" + gbp.reviews.length + ")"}
                  </button>
                )}
              </div>
              <ul className="mt-1.5 space-y-1.5">
                {(expanded.reviews ? gbp.reviews : gbp.reviews.slice(0, 3)).map((row: any, index: number) => (
                  <li key={String(row.author || "review") + index} className="rounded-lg bg-[#0b1020] px-3 py-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-medium text-slate-100">{String(row.author || "Google user")}</span>
                      <span className="text-xs text-amber-300" aria-hidden="true">{stars(row.stars)}</span>
                      {row.createTime && <span className="text-xs text-slate-500">{new Date(String(row.createTime)).toLocaleDateString()}</span>}
                      <span className={`rounded-full px-2 py-0.5 text-[10px] font-medium ${row.hasReply ? "bg-emerald-500/15 text-emerald-300" : "bg-amber-500/15 text-amber-300"}`}>
                        {row.hasReply ? "Replied" : "No reply yet"}
                      </span>
                    </div>
                    {row.comment && <p className="mt-1 break-words text-sm text-slate-300">{String(row.comment)}</p>}
                    {row.replyComment && <p className="mt-2 break-words rounded-lg bg-teal-500/10 px-3 py-2 text-sm text-teal-200">{String(row.replyComment)}</p>}
                  </li>
                ))}
              </ul>
            </div>
          )}
          {gbp.scopeNote && <p className="mt-3 text-xs text-slate-500">{String(gbp.scopeNote)}</p>}
        </>
      )}
    </div>
  );
}

function GeoCard({ company, t }: { company: string; t: Record<string, string> }) {
  const [geo, setGeo] = useState<any>(null);
  const [geoError, setGeoError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [engine, setEngine] = useState("CHATGPT");
  const [query, setQuery] = useState("");
  const [mentioned, setMentioned] = useState(false);
  const [cited, setCited] = useState(false);
  const [csv, setCsv] = useState("");
  const [busy, setBusy] = useState(false);
  const [busyAction, setBusyAction] = useState("");
  const [queriesText, setQueriesText] = useState("");
  const [runMsg, setRunMsg] = useState("");
  const load = () => api("/api/analytics/" + company + "/geo").then((data: any) => {
    setGeo(data);
    if (data?.auto?.queries) setQueriesText((data.auto.queries as string[]).join("\n"));
  }).catch((err: any) => setGeoError(String(err.message || err)))
    .finally(() => setInitialLoading(false));
  useEffect(() => { setGeo(null); setGeoError(""); setInitialLoading(true); load(); }, [company]);
  const postGeo = async (path: string, body?: any, action = "") => {
    if (busy) return;
    setBusy(true); setBusyAction(action); setGeoError(""); setRunMsg("");
    try {
      const data = await api("/api/analytics/" + company + "/geo" + path, {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body || {})
      });
      setGeo(data);
      if (data?.auto?.queries) setQueriesText((data.auto.queries as string[]).join("\n"));
      if (data?.runResult) {
        const r = data.runResult;
        // Counts only — the failure banner below shows r.error once.
        setRunMsg("Recorded " + r.recorded + " checks · " + r.mentioned + " mentioned · " + r.cited + " cited");
      }
    } catch (err: any) { setGeoError(String(err.message || err)); } finally { setBusy(false); setBusyAction(""); }
  };
  const runChecks = () => {
    if (busy) return;
    const last = geo?.auto?.lastAutoRunAt ? new Date(geo.auto.lastAutoRunAt).getTime() : 0;
    const recent = last > 0 && Date.now() - last < 20 * 60 * 60 * 1000;
    if (recent) {
      const est = geo?.auto?.estimate;
      const cost = est ? " " + est.calls + " calls, est. RM" + Number(est.estCostRm || 0).toFixed(2) + "." : "";
      const msg = (t.analyticsGeoRerunConfirm || "GEO checks already ran today. Run again now?") + cost;
      if (!window.confirm(msg)) return;
    }
    postGeo("/run", { force: recent }, "run");
  };
  const saveCheck = async () => {
    if (!query.trim() || busy) return;
    setBusy(true); setGeoError("");
    try {
      await api("/api/analytics/" + company + "/geo/checks", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ engine, query: query.trim(), mentioned, cited })
      });
      setQuery(""); setMentioned(false); setCited(false);
      await load();
    } catch (err: any) { setGeoError(String(err.message || err)); } finally { setBusy(false); }
  };
  const importCsv = async () => {
    if (!csv.trim() || busy) return;
    setBusy(true); setGeoError("");
    try {
      await api("/api/analytics/" + company + "/geo/import", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ csv })
      });
      setCsv("");
      await load();
    } catch (err: any) { setGeoError(String(err.message || err)); } finally { setBusy(false); }
  };
  const engineLabel = (value: string) => value === "CHATGPT" ? "ChatGPT" : value === "GEMINI" ? "Gemini" : value === "PERPLEXITY" ? "Perplexity" : "Other";
  const inputCls = "min-w-0 rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-slate-100 placeholder:text-slate-500";
  return (
    <div className="mt-4 space-y-4">
      {geoError && (
        <p className="flex flex-wrap items-center gap-3 text-sm text-rose-300">
          <span>{geoError}</span>
          <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
            onClick={() => { setGeoError(""); if (!geo) setInitialLoading(true); void load(); }}>{t.retry || "Retry"}</button>
        </p>
      )}
      {initialLoading && !geo && !geoError && (
        <>
          <SkeletonCards count={4} gridClassName="grid grid-cols-2 gap-3 lg:grid-cols-4" />
          <SkeletonRows count={3} />
        </>
      )}
      {geo && (
        <>
          {geo.hasData ? (
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <div className="rounded-xl bg-[#0b1020] px-4 py-3">
                <div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.analyticsGeoScore || "AI visibility score"}</div>
                <div className="mt-1 text-3xl font-semibold tabular-nums text-gold-200">{geo.visibilityScore ?? "—"}<span className="text-sm text-slate-500"> / 100</span></div>
              </div>
              <div className="rounded-xl bg-[#0b1020] px-4 py-3">
                <div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.analyticsGeoMention || "Mention rate"}</div>
                <div className="mt-1 text-3xl font-semibold tabular-nums text-white">{geo.mentionRate ?? 0}%</div>
              </div>
              <div className="rounded-xl bg-[#0b1020] px-4 py-3">
                <div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.analyticsGeoCitation || "Citation rate"}</div>
                <div className="mt-1 text-3xl font-semibold tabular-nums text-white">{geo.citationRate ?? 0}%</div>
              </div>
              <div className="rounded-xl bg-[#0b1020] px-4 py-3">
                <div className="text-[11px] font-medium uppercase tracking-wider text-slate-400">{t.analyticsGeoQueries || "Tracked queries"}</div>
                <div className="mt-1 text-3xl font-semibold tabular-nums text-white">{geo.trackedQueries ?? 0}</div>
                <div className="text-xs text-slate-500">{geo.totalChecks ?? 0} checks</div>
              </div>
            </div>
          ) : (
            <p className="rounded-xl bg-[#0b1020] px-4 py-4 text-sm text-slate-400">
              {t.analyticsGeoNoData || "No GEO checks recorded yet — score appears after real checks are recorded. Nothing is invented."}
            </p>
          )}
          <ul className="space-y-2">
            {(Array.isArray(geo.byEngine) ? geo.byEngine : []).map((row: any) => (
              <li key={String(row.engine)} className="flex items-center justify-between gap-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm">
                <span className="font-medium text-slate-100">{engineLabel(String(row.engine))}</span>
                <span className="tabular-nums text-slate-400">{row.mentioned}/{row.checks} mentioned · {row.cited} cited</span>
              </li>
            ))}
          </ul>
          {Array.isArray(geo.byQuery) && geo.byQuery.length > 0 && (
            <ul className="space-y-2">
              {geo.byQuery.slice(0, 10).map((row: any) => (
                <li key={String(row.query)} className="flex items-center justify-between gap-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm">
                  <span className="min-w-0 break-words text-slate-200">{String(row.query)}</span>
                  <span className="shrink-0 tabular-nums text-slate-400">{row.mentioned}/{row.checks}</span>
                </li>
              ))}
            </ul>
          )}

          {geo.auto?.available && (
            <div className="rounded-xl border border-[rgba(216,180,106,.25)] bg-[#0b1020] p-4">
              <div className="flex flex-wrap items-center gap-3">
                <h3 className="text-sm font-medium text-white">{t.analyticsGeoAuto || "Automatic checks (API)"}</h3>
                <span className="text-xs text-slate-500">
                  {geo.autoChecks ?? 0} auto · {geo.manualChecks ?? 0} manual
                  {geo.auto.lastAutoRunAt ? " · " + (t.analyticsGeoLastRun || "Last run") + " " + new Date(geo.auto.lastAutoRunAt).toLocaleString() : ""}
                </span>
                <button type="button" disabled={busy} aria-busy={busyAction === "run"} onClick={runChecks}
                  className="ml-auto inline-flex items-center gap-1.5 rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-40">
                  {busyAction === "run" && <BusySpinner />}{busyAction === "run" ? (t.analyticsGeoRunning || "Running checks…") : (t.analyticsGeoRunNow || "Run checks now")}
                </button>
              </div>
              <p className="mt-2 text-xs text-slate-500">
                {t.analyticsGeoAutoNote || "Antcore asks ChatGPT / Gemini / Perplexity APIs your tracked queries and records mentioned/cited from the real answer (model + date shown). API answers can differ from the consumer apps — manual checks stay the ground truth."}
              </p>
              <ul className="mt-3 space-y-1 text-sm">
                {(geo.auto.engines || []).map((row: any) => (
                  <li key={String(row.engine)} className="flex flex-wrap items-center gap-2">
                    <span className={row.configured ? "text-emerald-400" : "text-amber-300"}>{row.configured ? "●" : "○"}</span>
                    <span className="text-slate-200">{engineLabel(String(row.engine))}</span>
                    <span className="text-xs text-slate-500">{String(row.model || "")}{row.configured ? "" : " — " + String(row.note || "not configured")}</span>
                  </li>
                ))}
              </ul>
              {geo.auto.estimate && (
                <p className="mt-2 text-xs tabular-nums text-slate-500">
                  {geo.auto.estimate.calls} calls/run · ~{geo.auto.estimate.estTokens} tokens · est. RM{Number(geo.auto.estimate.estCostRm || 0).toFixed(2)}/run
                </p>
              )}
              {busyAction === "run" && (
                <BusyLine label={(t.analyticsGeoRunning || "Running checks…") + " "
                  + (geo.auto.estimate ? geo.auto.estimate.calls + " " : "")
                  + (t.analyticsGeoRunningHint || "AI calls — may take a minute, please wait")} />
              )}
              {runMsg && <p className="mt-2 text-sm text-gold-200">{runMsg}</p>}
              {geo.auto.lastAutoError && <p className="mt-2 text-sm text-amber-300">{String(geo.auto.lastAutoError)}</p>}
              <label className="mt-3 block text-xs font-medium uppercase tracking-wider text-slate-400">
                {t.analyticsGeoTrackedQueries || "Tracked queries (one per line, max 10)"}
              </label>
              <textarea value={queriesText} onChange={(e) => setQueriesText(e.target.value)} rows={5}
                className={inputCls + " mt-1 w-full"} />
              <div className="mt-2 flex flex-wrap items-center gap-4">
                <button type="button" disabled={busy || !queriesText.trim()} aria-busy={busyAction === "queries"}
                  onClick={() => postGeo("/queries", { queries: queriesText.split("\n") }, "queries")}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-gold-500/50 px-3 py-1.5 text-xs font-medium text-gold-200 disabled:opacity-40">
                  {busyAction === "queries" && <BusySpinner onDark />}{busyAction === "queries" ? (t.analyticsGeoSavingQueries || "Saving…") : (t.analyticsGeoSaveQueries || "Save queries")}
                </button>
                <label className="inline-flex items-center gap-2 text-sm text-slate-300">
                  <input type="checkbox" checked={Boolean(geo.auto.autoEnabled)} disabled={busy}
                    onChange={(e) => postGeo("/auto", { enabled: e.target.checked })} />
                  {t.analyticsGeoWeekly || "Run weekly automatically (Mon 12am)"}
                </label>
              </div>
              {Array.isArray(geo.trend) && geo.trend.length > 0 && (
                <div className="mt-4">
                  <h4 className="text-xs font-medium uppercase tracking-wider text-slate-400">{t.analyticsGeoTrend || "Mention trend (by week)"}</h4>
                  <ul className="mt-2 space-y-1 text-sm">
                    {geo.trend.slice(-12).map((row: any, i: number) => (
                      <li key={i} className="flex items-center gap-3">
                        <span className="w-24 shrink-0 tabular-nums text-slate-500">{String(row.week)}</span>
                        <span className="w-24 shrink-0 text-slate-300">{engineLabel(String(row.engine))}</span>
                        <span className="h-2 min-w-0 flex-1 overflow-hidden rounded bg-slate-800">
                          <span className="block h-full bg-gold-grad" style={{ width: Math.min(100, Number(row.mentionRate || 0)) + "%" }} />
                        </span>
                        <span className="shrink-0 tabular-nums text-slate-400">{row.mentioned}/{row.checks} · {row.mentionRate}%</span>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          )}
          <div>
            <h3 className="text-sm font-medium text-white">{t.analyticsGeoReadiness || "Entity / FAQ / schema readiness"}</h3>
            <ul className="mt-2 space-y-1 text-sm">
              {(Array.isArray(geo.readiness) ? geo.readiness : []).map((item: any) => (
                <li key={String(item.key)} className="flex gap-2 rounded-xl bg-[#0b1020] px-3 py-2">
                  <span className={item.ok ? "text-emerald-400" : "text-amber-300"}>{item.ok ? "✓" : "!"}</span>
                  <span className="text-slate-300">{String(item.detail)}</span>
                </li>
              ))}
            </ul>
          </div>
          <div>
            <h3 className="text-sm font-medium text-white">{t.analyticsGeoRecommendations || "Recommendations"}</h3>
            <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-slate-300">
              {(Array.isArray(geo.recommendations) ? geo.recommendations : []).map((item: any, index: number) => (
                <li key={index}>{String(item)}</li>
              ))}
            </ul>
          </div>
          {geo.note && <p className="text-xs text-slate-500">{String(geo.note)}</p>}
        </>
      )}
      <div className="rounded-xl border border-[rgba(216,180,106,.25)] bg-[#0b1020] p-4">
        <h3 className="text-sm font-medium text-white">{t.analyticsGeoAddCheck || "Record a check"}</h3>
        <div className="mt-3 flex flex-wrap gap-2">
          <select value={engine} onChange={(e) => setEngine(e.target.value)} className={inputCls} aria-label="AI engine">
            <option value="CHATGPT">ChatGPT</option>
            <option value="GEMINI">Gemini</option>
            <option value="PERPLEXITY">Perplexity</option>
            <option value="OTHER">Other</option>
          </select>
          <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder={t.analyticsGeoQueryPlaceholder || "Query asked"}
            className={inputCls + " flex-1"} />
        </div>
        <div className="mt-3 flex flex-wrap items-center gap-4 text-sm text-slate-300">
          <label className="inline-flex items-center gap-2">
            <input type="checkbox" checked={mentioned} onChange={(e) => setMentioned(e.target.checked)} />
            {t.analyticsGeoMentioned || "Mentioned"}
          </label>
          <label className="inline-flex items-center gap-2">
            <input type="checkbox" checked={cited} onChange={(e) => setCited(e.target.checked)} />
            {t.analyticsGeoCited || "Cited"}
          </label>
          <button type="button" disabled={!query.trim() || busy} onClick={saveCheck}
            className="ml-auto rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-40">
            {t.analyticsGeoSave || "Save check"}
          </button>
        </div>
        <div className="mt-4">
          <textarea value={csv} onChange={(e) => setCsv(e.target.value)} rows={3}
            placeholder={t.analyticsGeoCsvHint || "engine,query,mentioned,cited,position,sourceUrl"}
            className={inputCls + " w-full"} />
          <button type="button" disabled={!csv.trim() || busy} onClick={importCsv}
            className="mt-2 rounded-lg border border-gold-500/50 px-3 py-1.5 text-xs font-medium text-gold-200 disabled:opacity-40">
            {t.analyticsGeoImport || "Import CSV"}
          </button>
        </div>
      </div>
    </div>
  );
}

const SOCIAL_METRIC_LABELS: Record<string, string> = {
  views: "Views", viewers: "Viewers", reach: "Reach", interactions: "Interactions",
  visits: "Page visits", linkClicks: "Link clicks", videoViews: "3-second video views", watchTime: "Watch time",
  follows: "Follows",
  unfollows: "Unfollows", conversations: "New messaging contacts",
  accountsEngaged: "Accounts engaged", profileTaps: "Profile link taps",
  followers: "Net followers"
};

function SocialBarRow({ label, value, percent, tone }: { label: string; value: number; percent: number | null; tone?: string }) {
  const width = Math.max(0, Math.min(100, percent ?? 0));
  return (
    <div className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-2 gap-y-1 text-xs">
      <span className="truncate text-slate-300" title={label}>{label}</span>
      <span className="tabular-nums text-slate-400">{value.toLocaleString()}{percent != null ? " · " + percent.toFixed(1) + "%" : ""}</span>
      <span className="col-span-2 h-1.5 overflow-hidden rounded-full bg-slate-800">
        <span className={"block h-full rounded-full " + (tone || "bg-gold-grad")} style={{ width: width + "%" }} />
      </span>
    </div>
  );
}

function formatWatchTime(ms: number): string {
  const minutes = Math.floor(ms / 60000);
  const days = Math.floor(minutes / 1440);
  const hours = Math.floor((minutes % 1440) / 60);
  const mins = minutes % 60;
  if (days > 0) return days + "d " + hours + "h";
  if (hours > 0) return hours + "h " + mins + "m";
  return mins + "m";
}

function SocialViewsBreakdown({ metrics, errors, diagnostic, t }: { metrics: any; errors: any; diagnostic?: any; t: Record<string, string> }) {
  const organic = metrics?.viewsOrganic;
  const ads = metrics?.viewsAds;
  // Raw Meta diagnostic is tooltip-only; the visible note stays clean.
  const rawDiagnostic = diagnostic ? String(diagnostic)
    : errors?.viewsBreakdown ? String(errors.viewsBreakdown) : "";
  const unavailable = metrics?.viewsBreakdownUnavailable === true || !!rawDiagnostic;
  if (!organic && !ads && !unavailable) return null;
  const organicValue = finiteNumber(organic?.current) ?? 0;
  const adsValue = finiteNumber(ads?.current) ?? 0;
  const total = organicValue + adsValue;
  const row = (label: string, metric: any, value: number, tone: string) => {
    const change = finiteNumber(metric?.changePct);
    return (
      <div>
        <div className="flex flex-wrap items-baseline justify-between gap-x-2 text-xs">
          <span className="text-slate-300">{label}</span>
          <span className="tabular-nums text-slate-400">
            <span className="text-sm font-semibold text-white">{value.toLocaleString()}</span>
            {total > 0 ? " · " + (value * 100 / total).toFixed(1) + "%" : ""}
            {change != null && <span className={change < 0 ? " text-rose-400" : " text-emerald-400"}>{" " + (change < 0 ? "↓ " : "↑ ") + Math.abs(change).toFixed(1) + "%"}</span>}
          </span>
        </div>
        <div className="mt-1 h-1.5 overflow-hidden rounded-full bg-slate-800">
          <div className={"h-full rounded-full " + tone} style={{ width: (total > 0 ? value * 100 / total : 0) + "%" }} />
        </div>
      </div>
    );
  };
  return (
    <div className="mt-3 rounded-lg bg-[#0f1a31] px-3 py-2.5">
      <h4 className="text-sm font-medium text-white">{t.analyticsSocialViewsBreakdown || "Views breakdown"}</h4>
      {(organic || ads) ? (
        <div className="mt-2 grid gap-2.5">
          {row(t.analyticsSocialOrganic || "From organic", organic, organicValue, "bg-teal-400")}
          {row(t.analyticsSocialAds || "From ads", ads, adsValue, "bg-gold-grad")}
          {metrics?.viewsBreakdownSource === "posts" && (
            <p className="text-[11px] text-slate-500">{t.analyticsSocialViewsBreakdownPostsNote || "From posts published in the last 30 days (lifetime views); Meta did not return the Page-level split."}</p>
          )}
          {metrics?.viewsBreakdownSource === "page-total" && (
            <p className="text-[11px] text-slate-500">{t.analyticsSocialViewsBreakdownTotalNote || "30-day totals from Meta; daily split not returned."}</p>
          )}
        </div>
      ) : (
        <p className="mt-1 text-xs leading-5 text-slate-500" title={rawDiagnostic || undefined}>
          {t.analyticsSocialViewsBreakdownUnavailable || "Meta did not return the organic vs ads split for this Page yet. Total views above still include both."}
        </p>
      )}
    </div>
  );
}

function SocialFormats({ formats, t }: { formats: any; t: Record<string, string> }) {
  const rows = Array.isArray(formats) ? formats.filter((f: any) => f && typeof f === "object") : [];
  if (rows.length === 0) return null;
  const labels: Record<string, string> = {
    reels: "Reels", stories: "Stories", live: "Live", posts: "Posts", video: "Video", photo: "Posts",
    link: "Posts", others: "Posts"
  };
  const maxViews = Math.max(1, ...rows.map((f: any) => finiteNumber(f.views) ?? 0));
  const maxInteractions = Math.max(1, ...rows.map((f: any) => finiteNumber(f.interactions) ?? 0));
  return (
    <div className="mt-3 rounded-lg bg-[#0f1a31] px-3 py-2.5">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h4 className="text-sm font-medium text-white">{t.analyticsSocialFormats || "Top content formats"}</h4>
        <span className="text-[11px] text-slate-500">{t.analyticsSocialFormatNote || "From posts synced in the last 30 days."}</span>
      </div>
      <div className="mt-2 grid gap-3 sm:grid-cols-2">
        <div className="grid content-start gap-2">
          <p className="text-[11px] font-medium uppercase tracking-wider text-slate-500">{t.analyticsSocialViews || "Views"}</p>
          {rows.map((f: any) => (
            <SocialBarRow key={"v-" + String(f.format)} label={labels[String(f.format)] || String(f.format)}
              value={finiteNumber(f.views) ?? 0}
              percent={finiteNumber(f.viewsSharePct) ?? ((finiteNumber(f.views) ?? 0) * 100 / maxViews)} />
          ))}
        </div>
        <div className="grid content-start gap-2">
          <p className="text-[11px] font-medium uppercase tracking-wider text-slate-500">{t.analyticsSocialInteractions || "Interactions"}</p>
          {rows.map((f: any) => (
            <SocialBarRow key={"i-" + String(f.format)}
              label={(labels[String(f.format)] || String(f.format)) + " · " + (finiteNumber(f.published) ?? 0) + " " + (t.analyticsSocialPublished || "published")}
              value={finiteNumber(f.interactions) ?? 0}
              percent={(finiteNumber(f.interactions) ?? 0) * 100 / maxInteractions} tone="bg-teal-400" />
          ))}
        </div>
      </div>
    </div>
  );
}

function SocialContacts({ metrics, t }: { metrics: any; t: Record<string, string> }) {
  const rows: [string, any][] = [
    [t.analyticsSocialNewContacts || "New contacts", metrics?.conversations],
    [t.analyticsSocialMessageOrders || "Orders from messages", metrics?.messageOrders],
    [t.analyticsSocialContactsWithOrders || "Contacts with orders", metrics?.contactsWithOrders],
    [t.analyticsSocialMessagingConnections || "People you can message", metrics?.messagingConnections]
  ];
  const shown = rows.filter(([, m]) => m && finiteNumber(m.current) != null);
  if (shown.length === 0) return null;
  return (
    <div className="mt-3 rounded-lg bg-[#0f1a31] px-3 py-2.5">
      <h4 className="text-sm font-medium text-white">{t.analyticsSocialContacts || "Messaging contacts"}</h4>
      <div className="mt-2 grid grid-cols-2 gap-2 sm:grid-cols-4">
        {shown.map(([label, m]) => {
          const change = finiteNumber(m.changePct);
          return (
            <div key={label} className="min-w-0">
              <div className="truncate text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
              <div className="mt-0.5 flex flex-wrap items-baseline gap-x-2">
                <span className="text-lg font-semibold tabular-nums text-white">{(finiteNumber(m.current) ?? 0).toLocaleString()}</span>
                {change != null && <span className={`text-xs font-medium ${change < 0 ? "text-rose-400" : "text-emerald-400"}`}>{(change < 0 ? "↓ " : "↑ ") + Math.abs(change).toFixed(1) + "%"}</span>}
              </div>
            </div>
          );
        })}
      </div>
      <p className="mt-2 text-[11px] leading-4 text-slate-500">{t.analyticsSocialContactsNote || "Total contacts, conversations started, organic vs paid and returning contacts are only in Meta Business Suite — Graph API does not return them."}</p>
    </div>
  );
}

function SocialAds({ ads, suggestion, t }: { ads: any; suggestion: any; t: Record<string, string> }) {
  if (!ads && !suggestion) return null;
  const num = (v: any) => { const n = finiteNumber(v); return n == null ? String(v ?? "—") : n.toLocaleString(undefined, { maximumFractionDigits: 2 }); };
  return (
    <div className="mt-3 rounded-lg bg-[#0f1a31] px-3 py-2.5">
      <h4 className="text-sm font-medium text-white">{t.analyticsSocialAdsTitle || "Ads (read-only)"}</h4>
      {ads?.status === "ok" ? (
        <>
          <p className="mt-1 text-xs text-slate-400">{String(ads.accountName || ads.accountId || "")}{ads.dateStart ? " · " + String(ads.dateStart) + " – " + String(ads.dateStop || "") : ""}</p>
          <div className="mt-2 grid grid-cols-3 gap-2 text-xs">
            {[[t.analyticsSocialAdSpend || "Spend", String(ads.currency || "") + " " + num(ads.spend)],
              [t.analyticsSocialViews || "Views", num(ads.impressions)],
              [t.analyticsSocialReach || "Reach", num(ads.reach)],
              [t.analyticsSocialClicks || "Clicks", num(ads.clicks)],
              ["CTR", num(ads.ctr) + "%"],
              ["CPC", String(ads.currency || "") + " " + num(ads.cpc)]].map(([label, value]) => (
              <div key={label} className="min-w-0">
                <div className="truncate text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
                <div className="text-base font-semibold tabular-nums text-white">{value}</div>
              </div>
            ))}
          </div>
        </>
      ) : ads?.note ? <p className="mt-1 text-xs leading-5 text-slate-500">{String(ads.note)}</p> : null}
      {suggestion && (
        <div className="mt-2 border-t border-slate-800 pt-2">
          <p className="text-xs font-medium text-gold-200">{t.analyticsSocialAdSuggestion || "Suggested next ad"}</p>
          <p className="mt-1 text-xs leading-5 text-slate-300">
            {(t.analyticsSocialAdSuggestionBody || "Boost a {format} post ({views} views, your best format) with a {objective} objective.")
              .replace("{format}", String(suggestion.format || "post"))
              .replace("{views}", (finiteNumber(suggestion.formatViews) ?? 0).toLocaleString())
              .replace("{objective}", String(suggestion.objective || "messages"))}
            {suggestion.topPostCaption ? " " + (t.analyticsSocialAdTopPost || "Top post:") + " “" + String(suggestion.topPostCaption) + "”" : ""}
          </p>
          <p className="mt-1 text-[11px] leading-4 text-slate-500">{t.analyticsSocialAdSuggestionNote || "Suggestion only — no ad is created and no money is spent without your approval. Creating ads needs ads_management + Meta App Review."}</p>
        </div>
      )}
    </div>
  );
}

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
      <span className="text-slate-400">{item.status === "ACTIVE" ? (t.analyticsAdsActive || "Active") : (t.analyticsAdsPaused || "Paused")}</span>
      {item.dailyBudget != null && <span className="text-slate-400">RM{(Number(item.dailyBudget) / 100).toFixed(2)}/day</span>}
      {!item.sample && <>
        <button type="button" disabled={busy} className="rounded border border-slate-700 px-2 py-1 text-slate-200 disabled:opacity-40"
          onClick={() => setEditing({ kind, id: item.id, name: String(item.name || ""), budget: item.dailyBudget != null ? String(Number(item.dailyBudget) / 100) : "" })}>{t.analyticsAdsEdit || "Edit"}</button>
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
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" className="rounded-full border border-slate-700 px-4 py-1.5 text-xs text-slate-200" onClick={() => setEditing(null)}>{t.analyticsAdsCancel || "Cancel"}</button>
              <button type="button" disabled={busy} className="rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40"
                onClick={() => void act(() => api(base + "/" + editing.kind + "/" + editing.id, { method: "PATCH", body: JSON.stringify({ name: editing.name, dailyBudget: Number(editing.budget) || undefined }) }))}>{t.analyticsAdsSave || "Save"}</button>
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
                onClick={() => void act(() => api(base + "/" + confirm.kind + "/" + confirm.id + "/resume", { method: "POST", body: JSON.stringify({ confirmed: true }) }))}>{t.analyticsAdsConfirmYes || "Yes, activate"}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function SocialAudienceTrends({ data, metrics, t }: { data: any; metrics: any; t: Record<string, string> }) {
  const follows = finiteNumber(metrics?.follows?.current);
  const unfollows = finiteNumber(metrics?.unfollows?.current);
  const followsPrev = finiteNumber(metrics?.follows?.previous);
  const unfollowsPrev = finiteNumber(metrics?.unfollows?.previous);
  const net = follows != null && unfollows != null ? follows - unfollows : null;
  const netPrev = followsPrev != null && unfollowsPrev != null ? followsPrev - unfollowsPrev : null;
  const netChange = net != null && netPrev != null && netPrev !== 0 ? Math.round((net - netPrev) * 1000 / netPrev) / 10 : null;
  const lifetime = finiteNumber(data?.followersTotal) ?? finiteNumber(metrics?.followers?.total);
  const rows: [string, number | null, number | null][] = [
    [t.analyticsSocialFollows || "Follows", follows, finiteNumber(metrics?.follows?.changePct)],
    [t.analyticsSocialUnfollows || "Unfollows", unfollows, finiteNumber(metrics?.unfollows?.changePct)],
    [t.analyticsSocialNetFollows || "Net follows", net, netChange],
    [t.analyticsSocialMessagingContacts || "Messaging contacts (new)", finiteNumber(metrics?.conversations?.current), finiteNumber(metrics?.conversations?.changePct)],
    [t.analyticsSocialFollowersLifetime || "Followers (lifetime)", lifetime, null],
    [t.analyticsSocialReturningViewers || "Returning viewers", null, null],
    [t.analyticsSocialEngagedFollowers || "Engaged followers", null, null]
  ];
  if (rows.every(([, v]) => v == null)) return null;
  return (
    <div className="mt-3 rounded-lg bg-[#0f1a31] px-3 py-2.5">
      <h4 className="text-sm font-medium text-white">{t.analyticsSocialAudienceTrends || "Audience trends"}</h4>
      <div className="mt-2 grid gap-1.5">
        {rows.map(([label, value, change]) => (
          <div key={label} className="flex flex-wrap items-baseline justify-between gap-x-3 text-xs">
            <span className="text-slate-300">{label}</span>
            <span className="tabular-nums text-slate-400">
              {value == null
                ? <span className="text-slate-500">{t.analyticsSocialSuiteOnly || "Meta Business Suite only"}</span>
                : <><span className="text-sm font-semibold text-white">{value.toLocaleString()}</span>
                  {change != null && <span className={change < 0 ? " text-rose-400" : " text-emerald-400"}>{" " + (change < 0 ? "↓ " : "↑ ") + Math.abs(change).toFixed(1) + "%"}</span>}</>}
            </span>
          </div>
        ))}
      </div>
      <p className="mt-2 text-[11px] leading-4 text-slate-500">{t.analyticsSocialAudienceTrendsNote || "Returning viewers and engaged followers are not returned by Graph API; see Meta Business Suite. Net follows = follows − unfollows."}</p>
    </div>
  );
}

function SocialAudience({ demographics, connected, t }: { demographics: any; connected?: boolean; t: Record<string, string> }) {
  if (!demographics || typeof demographics !== "object") {
    if (!connected) return null;
    return (
      <div className="mt-4 border-t border-slate-800 pt-3">
        <h4 className="text-sm font-medium text-white">{t.analyticsSocialAudience || "Audience"}</h4>
        <p className="mt-2 text-xs leading-5 text-slate-500">{t.analyticsSocialAudienceEmpty || "No audience demographics synced yet — click Refresh above. If it stays empty, reconnect Facebook granting the insights permission."}</p>
      </div>
    );
  }
  const gender = Array.isArray(demographics.gender) ? demographics.gender : [];
  const age = Array.isArray(demographics.age) ? demographics.age : [];
  const ageGender = Array.isArray(demographics.ageGender) ? demographics.ageGender : [];
  const cities = Array.isArray(demographics.cities) ? demographics.cities : [];
  const countries = Array.isArray(demographics.countries) ? demographics.countries : [];
  const errors = demographics.errors && typeof demographics.errors === "object"
    ? Object.entries(demographics.errors).map(([key, value]) => key + ": " + String(value)) : [];
  const noData = gender.length === 0 && age.length === 0 && cities.length === 0 && countries.length === 0;
  const ages: string[] = [];
  ageGender.forEach((row: any) => { if (row.age && !ages.includes(String(row.age))) ages.push(String(row.age)); });
  return (
    <div className="mt-4 border-t border-slate-800 pt-3">
      <div className="flex flex-wrap items-center gap-2">
        <h4 className="text-sm font-medium text-white">{t.analyticsSocialAudience || "Audience"}</h4>
        {demographics.total != null && <span className="text-[11px] text-slate-500">{(finiteNumber(demographics.total) ?? 0).toLocaleString()} {t.analyticsSocialFollowers || "Followers"}</span>}
        {demographics.stale === true && <span className="rounded-full bg-amber-950 px-2 py-0.5 text-[11px] text-amber-300">{t.analyticsSocialStale || "Last synced snapshot"}</span>}
      </div>
      {demographics.note && <p className="mt-2 text-xs leading-5 text-amber-300">{String(demographics.note)}</p>}
      {demographics.ageGenderNote && demographics.ageGenderNote !== demographics.note && <p className="mt-2 text-xs leading-5 text-slate-500">{String(demographics.ageGenderNote)}</p>}
      {noData && !demographics.note && errors.length === 0 && <p className="mt-2 text-xs leading-5 text-slate-500">{t.analyticsSocialAudienceEmpty || "No audience demographics returned by Meta yet — click Refresh above. If it stays empty, reconnect Facebook granting the insights permission."}</p>}
      {errors.map((message) => <p key={message} className="mt-2 break-words text-xs leading-5 text-amber-300">{message}</p>)}
      {(gender.length > 0 || age.length > 0 || ageGender.length > 0) && (
        <div className="mt-3 grid gap-4 sm:grid-cols-2">
          {gender.length > 0 && (
            <div className="space-y-2">
              <p className="text-[11px] font-medium uppercase tracking-wider text-slate-500">{t.analyticsSocialGender || "Gender"}</p>
              {gender.map((row: any, i: number) => (
                <SocialBarRow key={String(row.label || i)} label={String(row.label || "—")}
                  value={finiteNumber(row.value) ?? 0} percent={finiteNumber(row.percent)}
                  tone={String(row.label).toLowerCase().includes("women") ? "bg-[#d8b46a]" : "bg-teal-500"} />
              ))}
            </div>
          )}
          <div className="space-y-2">
            <p className="text-[11px] font-medium uppercase tracking-wider text-slate-500">{t.analyticsSocialAge || "Age"}</p>
            {ageGender.length > 0 ? ages.map((ageLabel) => {
              const women = ageGender.find((row: any) => String(row.age) === ageLabel && String(row.genderCode || "").toUpperCase() === "F");
              const men = ageGender.find((row: any) => String(row.age) === ageLabel && String(row.genderCode || "").toUpperCase() === "M");
              const womenPct = finiteNumber(women?.percent) ?? 0;
              const menPct = finiteNumber(men?.percent) ?? 0;
              const total = (finiteNumber(women?.value) ?? 0) + (finiteNumber(men?.value) ?? 0);
              return (
                <div key={ageLabel} className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-2 gap-y-1 text-xs">
                  <span className="text-slate-300">{ageLabel}</span>
                  <span className="tabular-nums text-slate-400">{total.toLocaleString()} · {(womenPct + menPct).toFixed(1)}%</span>
                  <span className="col-span-2 flex h-1.5 overflow-hidden rounded-full bg-slate-800">
                    <span className="block h-full bg-[#d8b46a]" style={{ width: Math.min(100, womenPct) + "%" }} />
                    <span className="block h-full bg-teal-500" style={{ width: Math.min(100, menPct) + "%" }} />
                  </span>
                </div>
              );
            }) : age.map((row: any, i: number) => (
              <SocialBarRow key={String(row.label || i)} label={String(row.label || "—")}
                value={finiteNumber(row.value) ?? 0} percent={finiteNumber(row.percent)} />
            ))}
            {ageGender.length > 0 && <p className="text-[11px] text-slate-500"><span className="text-[#d8b46a]">■</span> {t.analyticsSocialWomen || "Women"} · <span className="text-teal-400">■</span> {t.analyticsSocialMen || "Men"}</p>}
          </div>
        </div>
      )}
      {(cities.length > 0 || countries.length > 0) && (
        <div className="mt-4 grid gap-4 sm:grid-cols-2">
          {cities.length > 0 && (
            <div className="space-y-2">
              <p className="text-[11px] font-medium uppercase tracking-wider text-slate-500">{t.analyticsSocialTopCities || "Top cities"}</p>
              {cities.slice(0, 5).map((row: any, i: number) => (
                <SocialBarRow key={String(row.label || i)} label={String(row.label || "—")}
                  value={finiteNumber(row.value) ?? 0} percent={finiteNumber(row.percent)} tone="bg-teal-500" />
              ))}
            </div>
          )}
          {countries.length > 0 && (
            <div className="space-y-2">
              <p className="text-[11px] font-medium uppercase tracking-wider text-slate-500">{t.analyticsSocialTopCountries || "Top countries"}</p>
              {countries.slice(0, 5).map((row: any, i: number) => (
                <SocialBarRow key={String(row.label || i)} label={row.label ? countryLabel(row.label) : "—"}
                  value={finiteNumber(row.value) ?? 0} percent={finiteNumber(row.percent)} tone="bg-teal-500" />
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function SocialTopPosts({ posts, summary, t }: { posts: any; summary: any; t: Record<string, string> }) {
  const rows = Array.isArray(posts) ? posts : [];
  if (rows.length === 0 && !summary?.note) return null;
  const metricLabels: Record<string, string> = {
    views: t.analyticsSocialViews || "Views", reach: t.analyticsSocialReach || "Reach",
    interactions: t.analyticsSocialInteractions || "Interactions", clicks: t.analyticsSocialClicks || "Clicks",
    saved: t.analyticsSocialSaved || "Saved", shares: t.analyticsSocialShares || "Shares",
    replies: t.analyticsSocialReplies || "Replies"
  };
  return (
    <div className="mt-4 border-t border-slate-800 pt-3">
      <h4 className="text-sm font-medium text-white">{t.analyticsSocialTopPosts || "Top posts & stories (30d)"}</h4>
      {summary?.note && rows.length === 0 && <p className="mt-2 text-xs leading-5 text-slate-500">{String(summary.note)}</p>}
      {rows.length > 0 && (
        <ul className="mt-2 divide-y divide-slate-800">
          {rows.slice(0, 5).map((post: any, i: number) => {
            const metrics = post.metrics && typeof post.metrics === "object" ? post.metrics : {};
            const shown = Object.keys(metricLabels).filter((key) => finiteNumber(metrics[key]) != null);
            const permalink = post.permalink && /^https?:\/\//i.test(String(post.permalink)) ? String(post.permalink) : "";
            const row = (
              <>
                <div className="flex flex-wrap items-center gap-2">
                  <span className="rounded-full bg-slate-800 px-2 py-0.5 text-[11px] font-medium text-gold-200">{String(post.mediaType || post.source || "POST")}</span>
                  {post.postedAt && <span className="text-[11px] text-slate-500">{new Date(String(post.postedAt)).toLocaleDateString()}</span>}
                  {post.expired === true && <span className="text-[11px] text-amber-300">{t.analyticsSocialStoryExpired || "Story expired · captured insights"}</span>}
                  {permalink && (
                    <span className="ml-auto text-[11px] font-medium text-teal-300 group-hover:text-teal-200">
                      {t.analyticsSocialOpenPost || "Open post"} ↗
                    </span>
                  )}
                </div>
                <p className="mt-1 line-clamp-2 break-words text-sm leading-5 text-slate-200">{String(post.caption || "—")}</p>
                <p className="mt-1 flex flex-wrap gap-x-3 gap-y-1 text-xs tabular-nums text-slate-400">
                  {shown.map((key) => <span key={key}>{metricLabels[key]} <strong className="font-semibold text-slate-100">{(finiteNumber(metrics[key]) ?? 0).toLocaleString()}</strong></span>)}
                </p>
              </>
            );
            return (
              <li key={String(post.postId || post.externalPostId || i)}>
                {permalink ? (
                  <a className="group block rounded-lg px-2 py-2.5 -mx-2 transition hover:bg-slate-800/60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-gold-400"
                    href={permalink} target="_blank" rel="noreferrer"
                    aria-label={(t.analyticsSocialOpenPost || "Open post") + ": " + String(post.caption || post.mediaType || "post")}>
                    {row}
                  </a>
                ) : (
                  <div className="px-2 py-2.5 -mx-2">{row}</div>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

function SocialPlatformPanel({ data, company, t }: { data: any; company: string; t: Record<string, string> }) {
  if (!data) return null;
  const metrics = data.metrics && typeof data.metrics === "object" ? data.metrics : {};
  const keys = Object.keys(SOCIAL_METRIC_LABELS).filter((k) => metrics[k]);
  const viewsSeries = Array.isArray(metrics.views?.series) ? metrics.views.series : [];
  const secondKey = metrics.viewers ? "viewers" : metrics.reach ? "reach" : metrics.interactions ? "interactions" : "";
  const secondSeries = secondKey && Array.isArray(metrics[secondKey]?.series) ? metrics[secondKey].series : [];
  const secondByDate: Record<string, number> = {};
  secondSeries.forEach((p: any) => { secondByDate[String(p.date)] = finiteNumber(p.value) ?? 0; });
  const hasAudience = data.demographics && ["gender", "age", "cities", "countries"].some(
    (key) => Array.isArray(data.demographics[key]) && data.demographics[key].length > 0);
  const hasTopPosts = Array.isArray(data.topPosts) && data.topPosts.length > 0;
  return (
    <div className="min-w-0 rounded-xl bg-[#0b1020] px-3 py-3">
      <div className="flex flex-wrap items-center gap-2">
        <h3 className="text-sm font-medium text-white">
          {data.platform === "facebook" ? "Facebook" : "Instagram"}
          {data.accountName ? <span className="ml-2 text-xs font-normal text-slate-400">{String(data.accountName)}</span> : null}
        </h3>
        {data.connected === true
          ? <span className="inline-flex items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-[11px] font-medium text-gold-200"><span className="h-1.5 w-1.5 rounded-full bg-emerald-400" aria-hidden="true" />{t.analyticsSocialConnected || "Connected"}</span>
          : <span className="rounded-full bg-slate-800 px-2 py-0.5 text-[11px] font-medium text-slate-400">{data.historical ? (t.analyticsSocialHistorical || "Not connected · historical data") : (t.analyticsSocialNotConnected || "Not connected")}</span>}
        {data.lastSyncAt && <span className="text-[11px] text-slate-500">{(t.analyticsSocialSynced || "Synced") + " " + new Date(String(data.lastSyncAt)).toLocaleString()}</span>}
        {data.followersTotal != null && <span className="text-[11px] text-slate-400">{(t.analyticsSocialFollowers || "Followers") + ": " + (finiteNumber(data.followersTotal) ?? 0).toLocaleString()}</span>}
        <a href="?page=dashboard#platform-connections" className="ml-auto inline-flex items-center gap-1.5 rounded-lg border border-gold-500/40 px-2 py-1 text-[11px] font-medium text-gold-200 hover:border-gold-400">{t.manageConnection || "Manage connection"} →</a>
      </div>
      {data.connected === true && data.permission === "missing" && (
        <p className="mt-2 text-xs text-amber-300">
          {(t.analyticsSocialPermissionMissing || "Insights permission missing — reconnect Facebook granting") + " " + String(data.permissionName || "") + "."}
        </p>
      )}
      {data.error && (String(data.error).startsWith("Some metrics could not sync")
        ? <p className="mt-2 text-xs text-slate-500" title={String(data.error)}>{t.analyticsSocialPartialSync || "Some optional metrics are unavailable from Meta right now; the numbers shown are up to date."}</p>
        : <p className="mt-2 break-words text-xs text-amber-300">{String(data.error)}</p>)}
      {keys.length === 0 && !hasAudience && !hasTopPosts ? (
        <p className="mt-3 text-sm text-slate-500">
          {data.connected === true
            ? (t.analyticsSocialNoData || "No insights synced yet — click Refresh.")
            : (t.analyticsSocialConnectHint || "Connect Facebook (Instagram connects together) to sync insights.")}
        </p>
      ) : null}
      {keys.length > 0 && (
        <>
          <div className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-3">
            {keys.map((key) => {
              const metric = metrics[key] || {};
              const change = finiteNumber(metric.changePct);
              return (
                <div key={key} className="min-w-0 rounded-lg bg-[#0f1a31] px-3 py-2">
                  <div className="truncate text-[11px] font-medium uppercase tracking-wider text-slate-400">{key === "watchTime" ? (t.analyticsSocialWatchTime || SOCIAL_METRIC_LABELS[key]) : key === "videoViews" ? (t.analyticsSocial3sViews || SOCIAL_METRIC_LABELS[key]) : key === "interactions" && data.platform === "facebook" ? (t.analyticsSocialPostEngagements || "Post engagements") : key === "linkClicks" ? (t.analyticsSocialLinkClicks || SOCIAL_METRIC_LABELS[key]) : key === "conversations" ? (t.analyticsSocialNewContactsCard || SOCIAL_METRIC_LABELS[key]) : SOCIAL_METRIC_LABELS[key]}</div>
                  <div className="mt-0.5 flex flex-wrap items-baseline gap-x-2">
                    <span className="text-xl font-semibold tabular-nums text-white">{key === "watchTime" ? formatWatchTime(finiteNumber(metric.current) ?? 0) : (finiteNumber(metric.current) ?? 0).toLocaleString()}</span>
                    {change != null && (
                      <span className={`text-xs font-medium ${change < 0 ? "text-rose-400" : "text-emerald-400"}`}>
                        {(change < 0 ? "↓ " : "↑ ") + Math.abs(change).toFixed(1) + "%"}
                      </span>
                    )}
                  </div>
                  <div className="text-[11px] text-slate-500">{(t.analyticsSocialPrev30 || "prev 30d") + ": " + (key === "watchTime" ? formatWatchTime(finiteNumber(metric.previous) ?? 0) : (finiteNumber(metric.previous) ?? 0).toLocaleString())}</div>
                  {key === "viewers" && metric.source === "days_28" && <div className="text-[10px] leading-3 text-slate-500">{t.analyticsSocialViewers28 || "28-day unique viewers"}</div>}
                  {key === "viewers" && metric.source === "period-unique" && <div className="text-[10px] leading-3 text-slate-500">{t.analyticsSocialViewersPeriod || "Unique viewers in period"}</div>}
                  {key === "viewers" && !metric.source && <div className="text-[10px] leading-3 text-slate-500">{t.analyticsSocialViewersDailySum || "Daily unique viewers summed — refresh for period-unique"}</div>}
                  {key === "interactions" && data.platform === "facebook" && <div className="text-[10px] leading-3 text-slate-500">{t.analyticsSocialEngagementsNote || "Incl. clicks & video plays; differs from Suite content interactions"}</div>}
                  {key === "linkClicks" && <div className="text-[10px] leading-3 text-slate-500">{t.analyticsSocialLinkClicksNote || "Posts published last 30d, lifetime"}</div>}
                </div>
              );
            })}
          </div>
          <SocialViewsBreakdown metrics={metrics} errors={data.metricErrors} diagnostic={data.metricDiagnostics?.viewsBreakdown} t={t} />
          <SocialFormats formats={data.postInsights?.formats} t={t} />
          {data.platform === "facebook" && <SocialContacts metrics={metrics} t={t} />}
          {data.platform === "facebook" && <SocialAudienceTrends data={data} metrics={metrics} t={t} />}
          {data.platform === "facebook" && <SocialAds ads={data.ads} suggestion={data.adSuggestion} t={t} />}
          {data.platform === "facebook" && <AdsManager company={company} t={t} />}
          <SocialAudience demographics={data.demographics} connected={data.connected === true || data.historical === true} t={t} />
          <TrendChart title={(t.analyticsSocialTrend || "Views trend (30d)")}
            primaryLabel="Views" secondaryLabel={secondKey ? SOCIAL_METRIC_LABELS[secondKey] : "—"}
            emptyLabel={t.analyticsSocialNoTrend || "No daily trend yet — click Refresh."}
            points={viewsSeries.map((p: any) => ({
              date: String(p.date), primary: finiteNumber(p.value) ?? 0,
              secondary: secondByDate[String(p.date)] ?? 0
            }))} />
        </>
      )}
      {keys.length === 0 && <SocialAudience demographics={data.demographics} connected={data.connected === true || data.historical === true} t={t} />}
      {keys.length === 0 && data.platform === "facebook" && <AdsManager company={company} t={t} />}
      <SocialTopPosts posts={data.topPosts} summary={data.postInsights} t={t} />
    </div>
  );
}

function SocialInsightsCard({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [posting, setPosting] = useState(false);
  const base = "/api/analytics/" + company + "/social-insights";
  const syncing = data?.syncing === true;
  const busy = posting || syncing;
  useEffect(() => {
    let live = true;
    setData(null);
    setError("");
    api(base).then((res: any) => { if (live) setData(res); })
      .catch((err: any) => { if (live) setError(String(err.message || err)); });
    return () => { live = false; };
  }, [company]);
  // Background sync: poll every 3s until done, picking up each
  // platform's interim cache (Audience first) as it lands.
  useEffect(() => {
    if (!syncing) return;
    let live = true;
    let polls = 0;
    const timer = window.setInterval(() => {
      polls += 1;
      if (polls > 100) { // ~5 min ceiling, then stop honestly
        window.clearInterval(timer);
        if (live) setError(t.analyticsSocialSyncTimeout || "Sync is taking longer than usual — it continues in the background; reopen Analytics shortly.");
        return;
      }
      api(base).then((res: any) => {
        if (!live) return;
        setData(res);
        if (res?.syncing !== true && res?.syncError) setError(String(res.syncError));
      }).catch((err: any) => { if (live) setError(String(err.message || err)); });
    }, 3000);
    return () => { live = false; window.clearInterval(timer); };
  }, [syncing, company]);
  const refresh = async () => {
    setPosting(true);
    setError("");
    try {
      setData(await api(base + "/sync", { method: "POST" }));
    } catch (err: any) {
      setError(String(err.message || err));
    } finally {
      setPosting(false);
    }
  };
  const stageLabel = data?.syncStage === "instagram" ? "Instagram"
    : data?.syncStage === "facebook" ? "Facebook" : "";
  return (
    <div className="rounded-2xl border border-[rgba(216,180,106,.18)] bg-[#0f1a31] p-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-base font-medium text-white">{t.analyticsSocialTitle || "Social Insights — Facebook & Instagram"}</h2>
          <p className="mt-0.5 text-[11px] leading-snug text-slate-400">
            {t.analyticsSocialExplain || "Views, follows, interactions and visits for the last 30 days vs the previous 30 days, from Meta. Updated daily at 12am."}
          </p>
          {syncing && (
            <p className="mt-1 flex items-center gap-1.5 text-[11px] text-gold-200" aria-live="polite">
              <BusySpinner />{(t.analyticsSocialSyncing || "Syncing…") + (stageLabel ? " " + stageLabel : "")}
            </p>
          )}
        </div>
        <button type="button" disabled={busy} onClick={refresh} aria-busy={busy}
          className="inline-flex items-center gap-1.5 rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-40">
          {busy && <BusySpinner />}{busy ? (t.analyticsSocialSyncing || "Syncing…") : (t.analyticsSocialRefresh || "Refresh")}
        </button>
      </div>
      {error && (
        <p className="mt-3 flex flex-wrap items-center gap-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm text-rose-300">
          <span>{error}</span>
          <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
            onClick={() => void refresh()}>{t.retry || "Retry"}</button>
        </p>
      )}
      {!data && !error && (
        <SkeletonCards count={2} gridClassName="mt-3 grid gap-3 lg:grid-cols-2" />
      )}
      {data && (
        <>
          <div className="mt-3 grid gap-3 lg:grid-cols-2">
            <SocialPlatformPanel data={data.facebook} company={company} t={t} />
            <SocialPlatformPanel data={data.instagram} company={company} t={t} />
          </div>
          {data.note && <p className="mt-3 text-xs text-slate-500">{String(data.note)}</p>}
        </>
      )}
    </div>
  );
}

type AiReportRow = {
  id: number;
  title: string;
  language?: string;
  generatedBy?: string;
  tokensUsed?: number;
  sources?: string[];
  createdAt?: string;
  body?: string;
};

function reportDate(value?: string): string {
  if (!value) return "";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return new Intl.DateTimeFormat("en-GB", {
    timeZone: "Asia/Kuala_Lumpur",
    day: "numeric", month: "short", year: "numeric", hour: "numeric", minute: "2-digit", hour12: true
  }).format(date).replace(/\b(am|pm)\b/i, (m) => m.toUpperCase());
}

function ReportBody({ body }: { body: string }) {
  const lines = body.split("\n");
  return (
    <div className="space-y-2 text-sm leading-relaxed text-slate-200">
      {lines.map((raw, index) => {
        const line = raw.trim();
        if (!line) return null;
        const bold = (text: string) =>
          text.split("**").map((part, i) => (i % 2 === 1 ? <strong key={i} className="text-white">{part}</strong> : part));
        if (line.startsWith("## ")) {
          return <h3 key={index} className="pt-3 text-sm font-semibold uppercase tracking-wide text-gold-200">{bold(line.slice(3))}</h3>;
        }
        if (line.startsWith("# ")) {
          return <h3 key={index} className="pt-3 text-base font-semibold text-white">{bold(line.slice(2))}</h3>;
        }
        if (/^[-*]\s+/.test(line)) {
          return <p key={index} className="pl-4 -indent-3">• {bold(line.replace(/^[-*]\s+/, ""))}</p>;
        }
        return <p key={index}>{bold(line)}</p>;
      })}
    </div>
  );
}

function AiReportsCard({ company, t, lang }: { company: string; t: Record<string, string>; lang: string }) {
  const [reports, setReports] = useState<AiReportRow[] | null>(null);
  const [error, setError] = useState("");
  const [generating, setGenerating] = useState(false);
  const [open, setOpen] = useState<AiReportRow | null>(null);
  const [openLoading, setOpenLoading] = useState(false);
  const [deletingId, setDeletingId] = useState<number | null>(null);

  const load = () =>
    api("/api/analytics/" + company + "/reports")
      .then((res: any) => setReports(Array.isArray(res.reports) ? res.reports : []))
      .catch((err: any) => { setReports([]); setError(String(err.message || err)); });

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setOpen(null); };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open]);

  useEffect(() => {
    setReports(null);
    setError("");
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  const generate = async () => {
    if (generating) return;
    setGenerating(true);
    setError("");
    try {
      const created: AiReportRow = await api("/api/analytics/" + company + "/reports/generate", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ language: lang })
      });
      await load();
      setOpen(created);
    } catch (err: any) {
      setError(String(err.message || err));
    } finally {
      setGenerating(false);
    }
  };

  const openReport = async (row: AiReportRow) => {
    if (row.body) { setOpen(row); return; }
    setOpenLoading(true);
    setError("");
    try {
      const full: AiReportRow = await api("/api/analytics/" + company + "/reports/" + row.id);
      setOpen(full);
    } catch (err: any) {
      setError(String(err.message || err));
    } finally {
      setOpenLoading(false);
    }
  };

  const deleteReport = async (row: AiReportRow) => {
    if (deletingId != null) return;
    if (!window.confirm(t.analyticsReportDeleteAsk || "Delete this report?")) return;
    setDeletingId(row.id);
    setError("");
    try {
      const res: any = await api("/api/analytics/" + company + "/reports/" + row.id, { method: "DELETE" });
      setReports(Array.isArray(res.reports) ? res.reports : []);
      if (open?.id === row.id) setOpen(null);
    } catch (err: any) {
      setError(String(err.message || err));
    } finally {
      setDeletingId(null);
    }
  };

  return (
    <div className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-base font-medium text-white">{t.analyticsReports}</h2>
          <p className="mt-0.5 text-[11px] leading-snug text-slate-400">
            {t.analyticsReportsExplain || "Owner report from your real SEO, GEO, Business Profile, social, funnel and chat data. Auto-generated every Monday 8am."}
          </p>
        </div>
        <button
          type="button"
          onClick={generate}
          disabled={generating}
          aria-busy={generating}
          className="inline-flex shrink-0 items-center gap-2 rounded-full bg-gold-grad px-3.5 py-1.5 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50"
        >
          {generating ? <BusySpinner /> : null}
          {generating ? (t.analyticsReportGenerating || "Generating report…") : (t.analyticsReportGenerate || "Generate report")}
        </button>
      </div>
      {generating && <BusyLine label={t.analyticsReportGenerating || "Generating report…"} />}
      {error && (
        <p role="alert" className="mt-3 flex flex-wrap items-center gap-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm text-rose-300">
          <span>{error}</span>
          <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
            onClick={() => { setError(""); if (!reports || reports.length === 0) setReports(null); void load(); }}>{t.retry || "Retry"}</button>
        </p>
      )}
      {reports === null ? (
        <SkeletonRows count={3} className="mt-4" />
      ) : reports.length === 0 ? (
        <p className="mt-4 rounded-xl bg-[#0b1020] px-4 py-6 text-sm text-slate-500">{t.analyticsNoReports}</p>
      ) : (
        <ul className="mt-4 space-y-2">
          {reports.slice().sort((a, b) => new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime()).map((row) => (
            <li key={row.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-[#0b1020] px-4 py-3">
              <button type="button" onClick={() => openReport(row)} className="min-w-0 flex-1 text-left">
                <span className="block break-words text-sm font-medium text-slate-100">{row.title || t.analyticsReport}</span>
                <span className="mt-1 flex flex-wrap items-center gap-x-1.5 gap-y-1 text-xs text-slate-500">
                  <span className="text-sky-300">{t.aiGenerated || "AI generated"}</span>
                  {row.createdAt && <span>· {(t.generatedOn || "Generated")} {reportDate(row.createdAt)}</span>}
                  {row.generatedBy === "weekly" ? <span>· {t.analyticsReportWeekly || "Weekly auto"}</span> : null}
                  {(row.sources || []).map((source) => (
                    <span key={source} className="rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-[11px] text-gold-200">{source.toUpperCase()} ✓</span>
                  ))}
                  <span className="text-gold-200" aria-hidden="true">›</span>
                </span>
              </button>
              <span className="flex shrink-0 items-center gap-2">
                <button
                  type="button"
                  onClick={() => openReport(row)}
                  disabled={openLoading}
                  className="rounded-lg border border-gold-500/50 px-3 py-1.5 text-xs font-medium text-gold-200 disabled:opacity-50"
                >
                  {t.analyticsReportOpen || "Open"}
                </button>
                <button
                  type="button"
                  onClick={() => deleteReport(row)}
                  disabled={deletingId != null}
                  aria-busy={deletingId === row.id}
                  className="rounded-lg border border-rose-800 px-3 py-1.5 text-xs text-rose-400 hover:border-rose-600 disabled:opacity-50"
                >
                  {deletingId === row.id ? (t.actionWorking || "Working…") : (t.analyticsReportDelete || "Delete")}
                </button>
              </span>
            </li>
          ))}
        </ul>
      )}
      {open && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center overflow-y-auto bg-slate-950/80 p-4 sm:p-8" role="dialog" aria-modal="true" aria-label={open.title} onClick={() => setOpen(null)}>
          <div className="relative my-auto max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-2xl border border-[rgba(216,180,106,.25)] bg-[#0f1a31] p-5 shadow-card" onClick={(e) => e.stopPropagation()}>
            <button
              type="button"
              onClick={() => setOpen(null)}
              aria-label={t.close || "Close"}
              className="absolute right-4 top-4 rounded-full border border-slate-600 px-2.5 py-1 text-sm text-slate-300 hover:border-slate-400"
            >
              ×
            </button>
            <h3 className="pr-12 text-lg font-semibold leading-snug text-white">{open.title}</h3>
            <p className="mt-1 flex flex-wrap items-center gap-x-1.5 gap-y-1 text-xs text-slate-500">
              <span className="text-sky-300">{t.aiGenerated || "AI generated"}</span>
              {open.createdAt && <span>· {(t.generatedOn || "Generated")} {reportDate(open.createdAt)}</span>}
              {open.generatedBy === "weekly" ? <span>· {t.analyticsReportWeekly || "Weekly auto"}</span> : null}
              {(open.sources || []).map((source) => (
                <span key={source} className="rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-[11px] text-gold-200">{source.toUpperCase()} ✓</span>
              ))}
            </p>
            <div className="mt-4">
              <ReportBody body={open.body || ""} />
            </div>
            <div className="mt-5 flex justify-end border-t border-slate-800 pt-3">
              <button type="button" onClick={() => deleteReport(open)} disabled={deletingId != null} aria-busy={deletingId === open.id}
                className="rounded-lg border border-rose-800 px-3 py-1.5 text-xs text-rose-400 hover:border-rose-600 disabled:opacity-50">
                {deletingId === open.id ? (t.actionWorking || "Working…") : (t.analyticsReportDelete || t.delete || "Delete")}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

export function Analytics({ company, t, lang = "en" }: { company: string; t: Record<string, string>; lang?: string }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [reloadTick, setReloadTick] = useState(0);
  const [grain, setGrain] = useState<RevenueGrain>("month");
  const [googleConnected, setGoogleConnected] = useState<boolean | null>(null);
  const [googleAccount, setGoogleAccount] = useState<{ email: string; name: string }>({ email: "", name: "" });
  const [googleBusy, setGoogleBusy] = useState(false);
  const [googleConnecting, setGoogleConnecting] = useState(false);
  const [googleConnectError, setGoogleConnectError] = useState("");
  const [searchTab, setSearchTab] = useState<"seo" | "gbp" | "geo">("seo");

  const checkGoogleStatus = () =>
    api("/api/oauth/google/status?company=" + company)
      .then((res: any) => {
        setGoogleConnected(res.connected === true);
        setGoogleAccount({
          email: typeof res.connectedEmail === "string" ? res.connectedEmail : "",
          name: typeof res.connectedName === "string" ? res.connectedName : ""
        });
      })
      .catch(() => setGoogleConnected(false));

  useEffect(() => {
    let live = true;
    setData(null);
    setError("");
    setInitialLoading(true);
    api("/api/analytics/" + company)
      .then((res: any) => { if (live) setData(res); })
      .catch((err: any) => { if (live) setError(String(err.message || err)); })
      .finally(() => { if (live) setInitialLoading(false); });
    checkGoogleStatus();
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, reloadTick]);

  const handleConnectGoogle = () => {
    if (googleConnecting) return;
    setGoogleConnecting(true);
    setGoogleConnectError("");
    const popup = window.open(
      "/api/oauth/google/initiate?company=" + company,
      "google_oauth",
      "width=600,height=700,left=200,top=100"
    );
    if (!popup) {
      setGoogleConnecting(false);
      setGoogleConnectError(t.connectPopupBlocked || "Popup blocked — allow popups for antcore.ai, then try again.");
      return;
    }
    const timer = setInterval(() => {
      if (popup.closed) {
        clearInterval(timer);
        setGoogleConnecting(false);
        checkGoogleStatus();
        api("/api/analytics/" + company).then(setData).catch(() => {});
      }
    }, 1000);
  };

  const handleDisconnectGoogle = async () => {
    setGoogleBusy(true);
    try {
      await api("/api/oauth/google/disconnect?company=" + company, { method: "POST" });
      setGoogleConnected(false);
      setGoogleAccount({ email: "", name: "" });
      api("/api/analytics/" + company).then(setData).catch(() => {});
    } catch {
      // ignore
    } finally {
      setGoogleBusy(false);
    }
  };
  // Page shell renders immediately; sections fill in as their data arrives.
  // TokenUsageCard and GeoCard fetch independently in parallel.
  const loading = initialLoading && !data && !error;
  const impressions = data ? (finiteNumber(data.impressions) ?? 0) : null;
  const clicks = data ? (finiteNumber(data.clicks) ?? 0) : null;
  const conversions = data ? (finiteNumber(data.conversionNumerator) ?? finiteNumber(data.funnel?.counts?.CONVERTED) ?? 0) : null;
  const revenue = data ? (data.revenueStored === true ? (finiteNumber(data.revenue) ?? 0) : 0) : null;
  const savings = data ? (finiteNumber(data.aiCostSavings) ?? finiteNumber(data.costSavings) ?? finiteNumber(data.savings) ?? 0) : null;
  const points = data ? readRevenuePoints(data, grain) : null;
  const sectionState = error ? (
    <p className="mt-4 flex flex-wrap items-center gap-3 rounded-xl bg-[#0b1020] px-4 py-6 text-sm text-rose-300">
      <span>{error}</span>
      <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
        onClick={() => setReloadTick((n) => n + 1)}>{t.retry || "Retry"}</button>
    </p>
  ) : (
    <SkeletonRows count={4} className="mt-4" />
  );
  const grains: { id: RevenueGrain; label: string }[] = [
    { id: "week", label: t.analyticsWeekly },
    { id: "month", label: t.analyticsMonthly },
    { id: "quarter", label: t.analyticsQuarterly }
  ];

  return (
    <section className="space-y-4">
      <div>
        <h1 className="text-4xl leading-none text-[#f4eee2]">{t.analytics}</h1>
        <p className="mt-1 text-sm text-slate-400">{t.analyticsSubtitle}</p>
      </div>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-5">
        <AnalyticsMetric label={t.analyticsImpressions} value={impressions} change={readChange(data, "impressions")} />
        <AnalyticsMetric label={t.analyticsClicks} value={clicks} change={readChange(data, "clicks")} />
        <AnalyticsMetric label={t.analyticsConversions} value={conversions} change={readChange(data, "conversions")} />
        <AnalyticsMetric label={t.analyticsRevenue} value={revenue} change={readChange(data, "revenue")} />
        <AnalyticsMetric label={t.analyticsSavings} value={savings} change={readChange(data, "savings")} />
      </div>
      {impressions === 0 && clicks === 0 && <p className="text-sm text-slate-500">{t.analyticsAdNote}</p>}
      <TokenUsageCard company={company} t={t} />
      <div className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-base font-medium text-white">{t.analyticsTrend}</h2>
          <div className="flex rounded-lg bg-[#0b1020] p-1 text-xs" role="group" aria-label={t.analyticsTrend}>
            {grains.map((item) => (
              <button
                key={item.id}
                type="button"
                aria-pressed={grain === item.id}
                className={`rounded-md px-3 py-1 ${grain === item.id ? `bg-teal-500 font-medium text-slate-950 ${hoverActive}` : `text-slate-400 ${hoverSlate}`}`}
                onClick={() => setGrain(item.id)}
              >
                {item.label}
              </button>
            ))}
          </div>
        </div>
        {loading || error ? sectionState : <RevenueChart points={points} emptyLabel={t.analyticsNoRevenue} />}
      </div>
      <div className="grid gap-3 lg:grid-cols-2">
        <AiReportsCard company={company} t={t} lang={lang} />
        <div className="rounded-2xl border border-[rgba(216,180,106,.18)] bg-[#0f1a31] p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0">
              <h2 className="text-base font-medium text-white">{searchTab === "seo" ? t.analyticsSeo : searchTab === "gbp" ? "Google Business Profile" : (t.analyticsGeo || "GEO — AI Visibility")}</h2>
              <p className="mt-0.5 max-w-xl truncate text-[11px] leading-snug text-slate-400" title={searchTab === "seo" ? (t.analyticsSeoExplain || "SEO = how your website performs in Google Search: clicks, impressions, CTR, average position and top search terms/pages, from Google Search Console, updated daily at 12am.") : searchTab === "gbp" ? (t.analyticsGbpExplain || "Your Google Maps/Search business listing: rating, reviews, views, calls, direction requests and top search keywords. Updated daily at 12am.") : (t.analyticsGeoExplain || "GEO = whether AI assistants (ChatGPT, Gemini, Perplexity) mention and cite your business — separate from Google Search SEO.")}>
                {searchTab === "seo"
                  ? (t.analyticsSeoExplain || "SEO = how your website performs in Google Search: clicks, impressions, CTR, average position and top search terms/pages, from Google Search Console, updated daily at 12am.")
                  : searchTab === "gbp"
                    ? (t.analyticsGbpExplain || "Your Google Maps/Search business listing: rating, reviews, views, calls, direction requests and top search keywords. Updated daily at 12am.")
                    : (t.analyticsGeoExplain || "GEO = whether AI assistants (ChatGPT, Gemini, Perplexity) mention and cite your business — separate from Google Search SEO.")}
              </p>
            </div>
            <div className="flex rounded-lg bg-[#0b1020] p-1 text-xs" role="group" aria-label="SEO GBP GEO">
              {(["seo", "gbp", "geo"] as const).map((tab) => (
                <button key={tab} type="button" aria-pressed={searchTab === tab}
                  className={`rounded-md px-3 py-1 uppercase ${searchTab === tab ? `bg-gold-grad font-semibold text-[#1a1206] ${hoverActive}` : `text-slate-400 ${hoverSlate}`}`}
                  onClick={() => setSearchTab(tab)}>{tab}</button>
              ))}
            </div>
          </div>
          {searchTab !== "geo" && (
            <div className="mt-3">
            <div className="flex flex-wrap items-center gap-2">
              {googleConnected === true && (
                <span className="inline-flex items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2.5 py-0.5 text-xs font-medium text-gold-200"><span className="h-1.5 w-1.5 rounded-full bg-emerald-400" aria-hidden="true" />
                  {googleAccount.email
                    ? (t.analyticsConnectedAs || "Connected as") + " " + (googleAccount.name ? googleAccount.name + " · " : "") + googleAccount.email
                    : (t.analyticsGoogleConnected || "Google connected")}
                </span>
              )}
              {googleConnected === null && <SkeletonBlock className="h-6 w-36 rounded-full" />}
              {googleConnected === false && (
                <span className="rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">
                  {t.analyticsGoogleOff || "Google not connected"}
                </span>
              )}
              {googleConnected === false && (<a href="?page=billing" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-gold-200 hover:border-gold-400">{(t && t.googleManageInSettings) || "Manage in Settings"} →</a>)}
              {googleConnected === true && (<a href="?page=billing" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-600 px-2 py-1 text-[11px] text-gold-200 hover:border-gold-400">{(t && t.googleManageInSettings) || "Manage in Settings"} →</a>)}
            </div>
          {googleConnected === true && !googleAccount.email && (
            <ConnectedAccountLine email="" name="" t={t} />
          )}
          {googleConnecting && <BusyLine label={t.connectingGoogle || "Connecting to Google"} />}
          {googleConnecting && <p className="mt-2 text-xs text-slate-400">{t.googleConnectingHint || "Finish sign-in in the Google popup — this updates automatically when it closes."}</p>}
          {googleConnectError && <p role="alert" className="mt-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm text-rose-300">{googleConnectError}</p>}
            </div>
          )}
          {searchTab === "geo" ? <GeoCard company={company} t={t} /> : searchTab === "gbp" ? <GbpCard company={company} /> : <SeoCard company={company} t={t} />}
        </div>
      </div>
      <SocialInsightsCard company={company} t={t} />
    </section>
  );
}
