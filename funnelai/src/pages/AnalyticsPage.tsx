import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverActive, hoverSlate } from "../lib/hover";

type RevenueGrain = "week" | "month" | "quarter";

type RevenuePoint = { label: string; amount: number };

type StoredReport = { id: string; title: string; detail: string; fileUrl: string | null };

type SeoKeyword = { query: string; position: number | null; change: number | null; volume: number | null };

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

function safeFileUrl(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const url = value.trim();
  if (!url || url.startsWith("//")) return null;
  if (url.startsWith("/")) return url;
  try {
    const parsed = new URL(url);
    if (parsed.protocol === "https:" || parsed.protocol === "http:") return url;
  } catch {
    return null;
  }
  return null;
}

function readReports(data: any): StoredReport[] {
  const raw = data?.reports;
  if (!Array.isArray(raw)) return [];
  return raw.flatMap((row: any, index: number) => {
    if (!row || typeof row !== "object") return [];
    const title = typeof row.title === "string" && row.title.trim()
      ? row.title.trim()
      : typeof row.name === "string" && row.name.trim()
        ? row.name.trim()
        : "";
    const detail = ["cadence", "period", "range", "generatedAt", "createdAt"]
      .map((key) => row[key])
      .filter((part) => typeof part === "string" && part.trim() !== "")
      .join(" · ");
    const fileUrl = safeFileUrl(row.fileUrl) || safeFileUrl(row.downloadUrl) || safeFileUrl(row.pdfUrl) || safeFileUrl(row.file);
    const id = row.id == null ? "report-" + index : String(row.id);
    return [{ id, title, detail, fileUrl }];
  });
}

function readSeo(data: any): { connected: boolean; rows: SeoKeyword[] } {
  const consoleBox = data?.googleSearchConsole;
  const connected = data?.searchConsoleConnected === true || consoleBox?.connected === true;
  if (!connected) return { connected: false, rows: [] };
  const raw = Array.isArray(data?.keywords)
    ? data.keywords
    : Array.isArray(data?.seoKeywords)
      ? data.seoKeywords
      : Array.isArray(consoleBox?.keywords)
        ? consoleBox.keywords
        : [];
  const rows = raw.flatMap((row: any) => {
    const query = typeof row?.query === "string" ? row.query.trim() : typeof row?.keyword === "string" ? row.keyword.trim() : "";
    if (!query) return [];
    return [{
      query,
      position: finiteNumber(row.position ?? row.rank),
      change: finiteNumber(row.change ?? row.changePercent),
      volume: finiteNumber(row.volume ?? row.impressions)
    }];
  });
  return { connected: true, rows };
}

function AnalyticsMetric({ label, value, change }: { label: string; value: number; change: number | null }) {
  return (
    <div className="min-w-0 rounded-2xl border border-slate-800 bg-[#0f1a31] px-4 py-4">
      <div className="break-words text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
      <div className="mt-3 text-3xl font-semibold tabular-nums tracking-tight text-white">{value.toLocaleString()}</div>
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
  useEffect(() => {
    let live = true;
    setUsageError("");
    api("/api/token-usage/" + company + "?days=" + days)
      .then((res: any) => { if (live) setUsage(res); })
      .catch((err: any) => { if (live) setUsageError(String(err.message || err)); });
    return () => { live = false; };
  }, [company, days]);
  const total = usage?.total || {};
  const today = usage?.today || {};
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
      {usageError && <p className="mt-3 text-sm text-rose-300">{usageError}</p>}
      {!usage && !usageError && <p className="mt-3 text-sm text-slate-400">Loading…</p>}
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
              <div className="text-xs text-slate-400">{pct(total.deterministicPercent)} {t.tokenUsageDeterministic || "no-LLM"}</div></div>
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
          <p className="mt-3 text-xs text-slate-500">{t.tokenUsageEstimateNote || "Cost is an estimate from configurable per-provider prices, not billing."}</p>
        </>
      )}
    </div>
  );
}

export function Analytics({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [grain, setGrain] = useState<RevenueGrain>("month");
  const [googleConnected, setGoogleConnected] = useState<boolean | null>(null);
  const [googleBusy, setGoogleBusy] = useState(false);

  const checkGoogleStatus = () =>
    api("/api/oauth/google/status?company=" + company)
      .then((res: any) => setGoogleConnected(res.connected === true))
      .catch(() => setGoogleConnected(false));

  useEffect(() => {
    api("/api/analytics/" + company).then(setData).catch((err) => setError(String(err.message || err)));
    checkGoogleStatus();
  }, [company]);

  const handleConnectGoogle = () => {
    const popup = window.open(
      "/api/oauth/google/initiate?company=" + company,
      "google_oauth",
      "width=600,height=700,left=200,top=100"
    );
    if (!popup) return;
    const timer = setInterval(() => {
      if (popup.closed) {
        clearInterval(timer);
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
      api("/api/analytics/" + company).then(setData).catch(() => {});
    } catch {
      // ignore
    } finally {
      setGoogleBusy(false);
    }
  };
  if (error) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const impressions = finiteNumber(data.impressions) ?? 0;
  const clicks = finiteNumber(data.clicks) ?? 0;
  const conversions = finiteNumber(data.conversionNumerator) ?? finiteNumber(data.funnel?.counts?.CONVERTED) ?? 0;
  const revenue = data.revenueStored === true ? (finiteNumber(data.revenue) ?? 0) : 0;
  const savings = finiteNumber(data.aiCostSavings) ?? finiteNumber(data.costSavings) ?? finiteNumber(data.savings) ?? 0;
  const points = readRevenuePoints(data, grain);
  const reports = readReports(data);
  const seo = readSeo(data);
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
        <RevenueChart points={points} emptyLabel={t.analyticsNoRevenue} />
      </div>
      <div className="grid gap-3 lg:grid-cols-2">
        <div className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-4">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <h2 className="text-base font-medium text-white">{t.analyticsReports}</h2>
            <div className="ml-auto flex flex-wrap items-center justify-end gap-2">
              {googleConnected === true && (
                <span className="inline-flex items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2.5 py-0.5 text-xs font-medium text-gold-200"><span className="h-1.5 w-1.5 rounded-full bg-emerald-400" aria-hidden="true" />
                  {t.analyticsGoogleConnected || "Google connected"}
                </span>
              )}
              {googleConnected === false && (
                <span className="rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">
                  {t.analyticsGoogleOff || "Google not connected"}
                </span>
              )}
              {googleConnected === false && (
                <button
                  type="button"
                  onClick={handleConnectGoogle}
                  className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-3 py-1.5 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105"
                >
                  <GoogleIcon />
                  {t.analyticsConnectGoogle || "Connect Google"}
                </button>
              )}
              {googleConnected === true && (
                <>
                  <button
                    type="button"
                    onClick={handleConnectGoogle}
                    className="inline-flex items-center gap-2 rounded-lg border border-slate-600 px-3 py-1.5 text-xs text-slate-300 hover:border-slate-400"
                  >
                    <GoogleIcon />
                    {t.analyticsReconnectGoogle || "Reconnect"}
                  </button>
                  <button
                    type="button"
                    onClick={handleDisconnectGoogle}
                    disabled={googleBusy}
                    className="inline-flex items-center gap-2 rounded-lg border border-rose-800 px-3 py-1.5 text-xs text-rose-400 hover:border-rose-600 disabled:opacity-50"
                  >
                    {googleBusy ? (t.actionWorking || "Working…") : (t.analyticsDisconnectGoogle || "Disconnect")}
                  </button>
                </>
              )}
            </div>
          </div>
          {reports.length === 0 ? (
            <p className="mt-4 rounded-xl bg-[#0b1020] px-4 py-6 text-sm text-slate-500">{t.analyticsNoReports}</p>
          ) : (
            <ul className="mt-4 space-y-2">
              {reports.map((row) => (
                <li key={row.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-[#0b1020] px-4 py-3">
                  <div className="min-w-0">
                    <div className="break-words text-sm font-medium text-slate-100">{row.title || t.analyticsReport}</div>
                    {row.detail && <div className="mt-1 break-words text-xs text-slate-500">{row.detail}</div>}
                  </div>
                  {row.fileUrl && (
                    <a
                      href={row.fileUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="shrink-0 rounded-lg border border-teal-500 px-3 py-1.5 text-xs font-medium text-teal-300"
                    >
                      {t.analyticsDownload}
                    </a>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>
        <div className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-4">
          <h2 className="text-base font-medium text-white">{t.analyticsSeo}</h2>
          {seo.connected && seo.rows.length > 0 ? (
            <ul className="mt-4 space-y-2">
              {seo.rows.map((row) => (
                <li key={row.query} className="flex items-center justify-between gap-3 rounded-xl bg-[#0b1020] px-4 py-3">
                  <span className="min-w-0 break-words text-sm text-slate-200">{row.query}</span>
                  <span className="shrink-0 text-sm tabular-nums text-slate-300">
                    {row.position != null ? "#" + row.position : ""}
                    {row.change != null ? " " + formatChange(row.change) : ""}
                    {row.volume != null ? " " + row.volume.toLocaleString() : ""}
                  </span>
                </li>
              ))}
            </ul>
          ) : (
            <div className="mt-4 rounded-xl bg-[#0b1020] px-4 py-4">
              <div className="flex items-center justify-between gap-3">
                <span className="text-sm text-slate-300">{t.analyticsSeoKeywords}</span>
                <span className="text-xl font-semibold tabular-nums text-white">0</span>
              </div>
              {!seo.connected && (
                <p className="mt-3 text-sm text-slate-500">{t.analyticsSeoOff}</p>
              )}
              {seo.connected && googleConnected === true && (
                <p className="mt-3 text-sm text-emerald-400">{t.analyticsGoogleWaiting || "Google connected — keyword data will appear shortly"}</p>
              )}
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
