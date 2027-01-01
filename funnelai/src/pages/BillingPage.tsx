import { useEffect, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode, colonyFromCheckout } from "../lib/colony";
import {
  AGENCY_CONTACT_EMAIL,
  LEGACY_USD_MONTHLY,
  PLAN_IDS,
  chargeRm,
  formatRm,
  historyAmountLabel,
  monthlyEquivalentRm,
  yearlySavingPercent,
  type BillingInterval,
  type PlanId
} from "../lib/pricing";
import type { Colony, Lang } from "../lib/types";
import { PwaPanel } from "../components/PwaPanel";
import { WalletSetupPanel } from "../components/WalletSetupPanel";
import { SkeletonBlock, SkeletonCards, SkeletonRows } from "../components/Skeleton";

const GOOGLE_FEATURES = [
  { id: "calendar", labelKey: "googleFeatureCalendar", label: "Booking calendar", descKey: "googleFeatureCalendarDesc", desc: "Push confirmed bookings to Google Calendar and block busy times." },
  { id: "gsc", labelKey: "googleFeatureSeo", label: "Search Console (SEO)", descKey: "googleFeatureSeoDesc", desc: "Website performance in Google Search for Analytics SEO." },
  { id: "gbp", labelKey: "googleFeatureGbp", label: "Business Profile", descKey: "googleFeatureGbpDesc", desc: "Maps/Search listing rating, reviews, views and calls." }
] as const;

function GoogleIntegration({ company, t }: { company: string; t: Record<string, string> }) {
  const [status, setStatus] = useState<any>(null);
  const [selected, setSelected] = useState<Record<string, boolean>>({ calendar: true, gsc: true, gbp: true });
  const [busy, setBusy] = useState("");
  const [connecting, setConnecting] = useState(false);
  const [connectError, setConnectError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [loadError, setLoadError] = useState("");

  const checkStatus = () =>
    api("/api/oauth/google/hub?company=" + company)
      .then((res: any) => {
        setStatus(res);
        if (res?.features) {
          setSelected((prev) => {
            const next = { ...prev };
            for (const f of GOOGLE_FEATURES) {
              if (res.features[f.id]?.connected) next[f.id] = true;
              if (res.features[f.id]?.disabled) next[f.id] = false;
            }
            return next;
          });
        }
      })
      .catch((err: any) => { setStatus({ connected: false, features: {} }); setLoadError(String(err?.message || err || "Could not load Google status.")); })
      .finally(() => setInitialLoading(false));

  useEffect(() => { setInitialLoading(true); setStatus(null); setLoadError(""); checkStatus(); }, [company]);

  const chosen = GOOGLE_FEATURES.filter((f) => selected[f.id]).map((f) => f.id);

  const handleConnect = async () => {
    if (connecting || chosen.length === 0) return;
    setConnecting(true);
    setConnectError("");
    try {
      const res: any = await api("/api/oauth/google/connect-url?company=" + company + "&features=" + chosen.join(","));
      if (!res?.url) throw new Error("not configured");
      const popup = window.open(res.url, "google_oauth", "width=600,height=700,left=200,top=100");
      if (!popup) {
        setConnecting(false);
        setConnectError(t.connectPopupBlocked || "Popup blocked — allow popups for antcore.ai, then try again.");
        return;
      }
      const timer = setInterval(() => {
        if (popup.closed) { clearInterval(timer); setConnecting(false); checkStatus(); }
      }, 1000);
    } catch {
      setConnecting(false);
      setConnectError(t.googleConnectFailed || "Google connect failed — only the company owner/admin can connect Google.");
    }
  };

  const handleDisconnectAll = async () => {
    if (!window.confirm(t.googleDisconnectAllConfirm || "Disconnect Google for Calendar, Search Console and Business Profile?")) return;
    setBusy("all");
    try { setStatus(await api("/api/oauth/google/disconnect-all?company=" + company, { method: "POST" })); }
    catch { setConnectError(t.googleConnectFailed || "Could not disconnect Google."); }
    finally { setBusy(""); }
  };

  const handleDisable = async (feature: string) => {
    setBusy(feature);
    try { setStatus(await api("/api/oauth/google/disable?company=" + company + "&feature=" + feature, { method: "POST" })); }
    catch { setConnectError(t.googleConnectFailed || "Could not update Google feature."); }
    finally { setBusy(""); }
  };

  const connected = status?.connected === true;
  const showSkeleton = initialLoading && !status;
  const accountEmail = typeof status?.connectedEmail === "string" ? status.connectedEmail : "";
  const accountName = typeof status?.connectedName === "string" ? status.connectedName : "";

  return (
    <div className="mt-6 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
      <div className="flex items-center gap-3">
        <svg className="h-5 w-5 shrink-0" viewBox="0 0 24 24" fill="currentColor">
          <path d="M12.545 10.239v3.821h5.445c-.712 2.315-2.647 3.972-5.445 3.972a6.033 6.033 0 1 1 0-12.064c1.498 0 2.866.549 3.921 1.453l2.814-2.814A9.969 9.969 0 0 0 12.545 2C7.021 2 2.543 6.477 2.543 12s4.478 10 10.002 10c8.396 0 10.249-7.85 9.426-11.748l-9.426-.013z"/>
        </svg>
        <h2 className="font-display text-2xl text-[#f4eee2]">Google Integration</h2>
        {connected ? (
          <span className={"ml-auto inline-flex max-w-full items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-xs font-medium " + (status?.needsReconnect ? "border-amber-400/50 bg-amber-400/10 text-amber-200" : "border-gold-500/40 bg-gold-500/10 text-gold-200")}><span className={"h-1.5 w-1.5 shrink-0 rounded-full " + (status?.needsReconnect ? "bg-amber-400" : "bg-emerald-400")} aria-hidden="true" /><span className="min-w-0 break-all">{status?.needsReconnect ? (t.googleNeedsReconnect || "Needs reconnect") + (accountEmail ? " · " + accountEmail : "") : accountEmail ? ((t.analyticsConnectedAs || "Connected as") + " " + (accountName ? accountName + " \u00b7 " : "") + accountEmail) : (t.analyticsGoogleConnected || "Google connected")}</span></span>
        ) : status ? (
          <span className="ml-auto rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">Not connected</span>
        ) : <SkeletonBlock className="ml-auto h-6 w-28 rounded-full" />}
      </div>
      <p className="mt-1 text-sm text-slate-400">
        {t.googleHubSubtitle || "One Google login for Calendar, Search Console and Business Profile. Tick what to enable, connect once — one reconnect fixes all."}
      </p>
      {loadError && !showSkeleton && (
        <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-rose-300">
          <span>{loadError}</span>
          <button type="button" className="rounded-full border border-rose-300/50 px-3 py-1 text-xs font-semibold"
            onClick={() => { setLoadError(""); setStatus(null); setInitialLoading(true); checkStatus(); }}>
            {t.retry || "Retry"}
          </button>
        </p>
      )}
      {showSkeleton ? <SkeletonRows count={3} className="mt-4" /> : (
      <div className="mt-4 space-y-2">
        {GOOGLE_FEATURES.map((f) => {
          const fs = status?.features?.[f.id];
          return (
            <div key={f.id} className="flex flex-wrap items-center gap-3 rounded-xl border border-[rgba(216,180,106,.14)] px-3 py-2.5">
              <label className="flex min-w-0 flex-1 cursor-pointer items-start gap-2.5">
                <input type="checkbox" className="mt-1 accent-[#d8b46a]" checked={!!selected[f.id]}
                  onChange={(e) => setSelected((prev) => ({ ...prev, [f.id]: e.target.checked }))} />
                <span className="min-w-0">
                  <span className="block text-sm font-semibold text-[#f4eee2]">{t[f.labelKey] || f.label}</span>
                  <span className="block text-xs text-slate-400">{t[f.descKey] || f.desc}</span>
                </span>
              </label>
              {fs?.needsReconnect ? (
                <span className="rounded-full border border-amber-400/50 bg-amber-400/10 px-2.5 py-0.5 text-xs font-medium text-amber-200">{t.googleNeedsReconnect || "Needs reconnect"}</span>
              ) : fs?.connected ? (
                <span className="rounded-full border border-emerald-400/40 bg-emerald-400/10 px-2.5 py-0.5 text-xs font-medium text-emerald-200">{t.analyticsGoogleConnected || "Connected"}</span>
              ) : fs?.disabled ? (
                <span className="rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">{t.googleFeatureDisabled || "Disabled"}</span>
              ) : (
                <span className="rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">Not connected</span>
              )}
              {fs?.connected && (
                <button type="button" disabled={busy === f.id} onClick={() => handleDisable(f.id)}
                  className="rounded-full border border-slate-600 px-3 py-1 text-xs font-semibold text-slate-300 transition hover:bg-slate-800 disabled:opacity-50">
                  {busy === f.id ? (t.actionWorking || "Working…") : (t.googleDisableFeature || "Disable")}
                </button>
              )}
            </div>
          );
        })}
      </div>
      )}
      <p className="mt-3 text-[11px] text-slate-500">{t.googleHubTestingNote || "While Google verification is pending (Testing mode), Google expires connections after about 7 days. One reconnect here restores every ticked feature. Revoking access inside your Google account disconnects all features at once."}</p>
      <div className="mt-4 flex flex-wrap gap-3">
        <button type="button" onClick={handleConnect} disabled={connecting || showSkeleton || chosen.length === 0} aria-busy={connecting}
          className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50">
          {connecting && <BusySpinner />}
          {connecting ? (t.connectingGoogle || "Connecting to Google") + "…" : connected ? (t.googleReconnectAll || "Reconnect Google (all ticked)") : (t.analyticsConnectGoogle || "Connect Google")}
        </button>
        {connected && (
          <button type="button" onClick={handleDisconnectAll} disabled={busy === "all"}
            className="inline-flex items-center gap-2 rounded-full border border-rose-400/50 px-5 py-2.5 text-sm font-semibold text-rose-200 transition hover:bg-rose-500/10 disabled:opacity-50">
            {busy === "all" ? (t.actionWorking || "Working…") : (t.googleDisconnectAll || "Disconnect all")}
          </button>
        )}
      </div>
      {connecting && <BusyLine label={t.connectingGoogle || "Connecting to Google"} />}
      {connecting && <p className="mt-2 text-xs text-slate-400">{t.googleConnectingHint || "Finish sign-in in the Google popup — this updates automatically when it closes."}</p>}
      {connectError && <p role="alert" className="mt-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm text-rose-300">{connectError}</p>}
    </div>
  );
}

function planCopyKey(id: PlanId) {
  if (id === "free") return "planFree";
  if (id === "grove") return "planGrove";
  if (id === "canopy") return "planCanopy";
  return "planSprout";
}

function billingColony(value: unknown, companyCode: string): "free" | Colony {
  const raw = typeof value === "string" ? value.trim().toLowerCase() : "";
  if (raw === "free") return "free";
  return colonyCode(value, companyCode);
}

function fill(template: string, values: Record<string, string>) {
  return template.replace(/\{(\w+)\}/g, (_, key: string) => (values[key] == null ? "" : values[key]));
}

export function Billing({
  company,
  colony,
  tokenLabel,
  t,
  lang,
  onColony,
  onReopenSetup
}: {
  company: string;
  colony: string;
  tokenLabel: string;
  t: Record<string, string>;
  lang?: Lang;
  onColony: (code: string) => void;
  onReopenSetup?: () => void;
}) {
  const [status, setStatus] = useState<any>(null);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [confirmTarget, setConfirmTarget] = useState<PlanId | null>(null);
  const [interval, setInterval] = useRememberedTab("billingInterval", "month", ["month", "year"] as const);
  const [confirmInterval, setConfirmInterval] = useState<BillingInterval>("month");
  const [stopOpen, setStopOpen] = useState(false);
  const [stopImmediate, setStopImmediate] = useState(false);
  const [history, setHistory] = useState<any[]>([]);
  const [initialLoading, setInitialLoading] = useState(true);
  const [historyLoaded, setHistoryLoaded] = useState(false);
  const action = useActionLock();
  const current = billingColony(status && status.colony ? status.colony : colony, company);
  const stripeOn = !!(status && status.stripeConfigured === true);
  const grandfathered = !!(status && status.grandfatheredUsd === true);
  const currentInterval: BillingInterval = status && status.interval === "year" ? "year" : "month";
  const pendingCheckoutDue = !!(status && status.pendingCheckoutDue === true);
  const stripeSecretMissing = !!(status && status.stripeConfigured !== true && status.mockPayment !== true);
  const myrNotConfigured = !!(status && status.stripeConfigured === true && status.stripeMyrConfigured === false && status.mockPayment !== true);
  const mockMode = !!(status && status.mockPayment === true);
  const canSyncStripe = !!(status && status.canSyncStripePrices === true);
  // Platform superuser only (server-set); company owner/admin/staff never see Wallet setup.
  const canManageWalletSetup = !!(status && status.canManageWalletSetup === true);
  const byok = status && status.llmMode
    ? String(status.llmMode).toUpperCase() === "BYOK"
    : tokenLabel.toLowerCase().indexOf("byok") >= 0;

  useEffect(() => {
    setInitialLoading(true);
    setHistoryLoaded(false);
    setStatus(null);
    setHistory([]);
    const loadHistory = api("/api/billing/" + company + "/history")
      .then((body) => setHistory(Array.isArray(body.history) ? body.history : []))
      .catch(() => setHistory([]))
      .finally(() => setHistoryLoaded(true));
    const sessionId = new URLSearchParams(window.location.search).get("session_id");
    if (!sessionId) {
      void Promise.allSettled([
        api("/api/billing/" + company).then(setStatus).catch((err) => setError(String(err.message || err))),
        loadHistory
      ]).finally(() => setInitialLoading(false));
      return;
    }
    void loadHistory;
    api("/api/billing/confirm?session_id=" + encodeURIComponent(sessionId))
      .then((body) => {
        setMessage(body.message || "");
        setStatus(body);
        if (String(body.status || "").toUpperCase() === "ACTIVE" || String(body.status || "").toUpperCase() === "TRIALING") {
          sessionStorage.setItem("subscriptionExpired", "0");
          window.dispatchEvent(new Event("funnelai-subscription"));
        }
        const next = colonyFromCheckout(body);
        if (next) onColony(next);
        window.history.replaceState({}, "", window.location.pathname);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Checkout confirm failed"))
      .finally(() => setInitialLoading(false));
  }, [company]);

  const rank = (id: string) => PLAN_IDS.indexOf(id as (typeof PLAN_IDS)[number]);
  const fmtDate = (value: unknown) => {
    if (!value) return "";
    const d = new Date(String(value));
    return isNaN(d.getTime()) ? String(value) : d.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  };
  const planName = (id: string) => t[planCopyKey(id as PlanId)] || id;
  const currentPriceLabel = () =>
    grandfathered
      ? "US$" + LEGACY_USD_MONTHLY[current] + " (USD)/" + t.billingPerMonth
      : chargeRm(current, currentInterval) == null
        ? t.billingCustom
        : formatRm(chargeRm(current, currentInterval) as number) + "/" + (currentInterval === "year" ? t.billingPerYear : t.billingPerMonth);
  const targetPriceLabel = (id: PlanId, iv: BillingInterval) =>
    chargeRm(id, iv) == null
      ? t.billingCustom
      : formatRm(chargeRm(id, iv) as number) + "/" + (iv === "year" ? t.billingPerYear : t.billingPerMonth);
  const isPendingSwitch = (id: PlanId, iv: BillingInterval) =>
    grandfathered || rank(id) < rank(current) || (id === current && iv !== currentInterval);

  async function refreshBilling() {
    const nextStatus = await api("/api/billing/" + company);
    setStatus(nextStatus);
    const body = await api("/api/billing/" + company + "/history").catch(() => null);
    if (body) setHistory(Array.isArray(body.history) ? body.history : []);
    setHistoryLoaded(true);
    if (String(nextStatus.status || "").toUpperCase() === "ACTIVE" || String(nextStatus.status || "").toUpperCase() === "TRIALING") {
      sessionStorage.setItem("subscriptionExpired", "0");
      window.dispatchEvent(new Event("funnelai-subscription"));
    }
    return nextStatus;
  }

  async function confirmSwitch() {
    const id = confirmTarget;
    if (!id || !action.start(id)) return;
    setMessage("");
    setError("");
    try {
      const body = await api("/api/billing/switch", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, colony: id, interval: confirmInterval })
      });
      if (body.checkoutUrl) {
        window.location.href = body.checkoutUrl;
        return;
      }
      setConfirmTarget(null);
      const next = colonyFromCheckout(body);
      if (next) onColony(next);
      setMessage(body.message || "");
      await refreshBilling();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Plan switch failed");
    } finally {
      action.finish();
    }
  }

  async function billingAction(path: string, key: string, extra?: Record<string, unknown>) {
    if (!action.start(key)) return;
    setMessage("");
    setError("");
    try {
      const body = await api(path, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, ...(extra || {}) })
      });
      setStopOpen(false);
      setMessage(body.message || "");
      await refreshBilling();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Billing action failed");
    } finally {
      action.finish();
    }
  }

  const showSkeleton = initialLoading && !status;
  const subtitle = status
    ? fill(t.billingSubtitle, {
        colony: planName(current),
        status: String(status.status || "").toLowerCase(),
        mode: byok ? t.billingModeByok : t.billingModePlatform
      })
    : "";

  return (
    <section>
      <h1 className="font-display text-5xl leading-none text-[#f4eee2]">{t.billingTitle}</h1>
      <div className="mt-3 h-px w-24 bg-gold-grad" aria-hidden="true" />
      {showSkeleton && <SkeletonBlock className="mt-2 h-4 w-72 max-w-full" />}
      {subtitle && <p className="mt-2 max-w-3xl text-sm text-slate-400">{subtitle}</p>}
      {onReopenSetup && (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.3)] bg-card-grad px-4 py-3 shadow-card">
          <div className="min-w-56 flex-1">
            <p className="font-semibold text-[#f1dba4]">{t.onboarding || "Setup wizard"}</p>
            <p className="mt-0.5 text-sm text-slate-400">{t.setupReopenHint || "Run the 6-step setup wizard again anytime."}</p>
          </div>
          <button type="button" onClick={onReopenSetup}
            className="rounded-full border border-[rgba(216,180,106,.55)] px-4 py-2 text-sm font-bold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]">
            {t.setupReopen || "Reopen setup wizard"} →
          </button>
        </div>
      )}
      {grandfathered && (
        <div className="mt-4 rounded-[20px] border border-[rgba(216,180,106,.45)] bg-[rgba(216,180,106,.08)] px-4 py-3 text-sm text-[#f6e2ad] shadow-card">
          {fill(t.billingGrandfathered, { price: "US$" + LEGACY_USD_MONTHLY[current] + " (USD)", date: fmtDate(status && status.endsAt) })}
        </div>
      )}
      {(stripeSecretMissing || myrNotConfigured || mockMode) && (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.3)] bg-[rgba(216,180,106,.05)] px-4 py-3 text-sm text-slate-300 shadow-card">
          <span>
            {mockMode
              ? t.billingStripeMock
              : stripeSecretMissing
                ? t.billingStripeSecretMissing
                : t.billingMyrNotConfigured}
            {status && status.stripeSyncError ? " " + String(status.stripeSyncError) : ""}
          </span>
          {canSyncStripe && !mockMode && (
            <button type="button" disabled={action.busy !== ""}
              onClick={async () => {
                if (!action.start("stripeSync")) return;
                setMessage("");
                setError("");
                try {
                  const body = await api("/api/billing/stripe-prices/sync", { method: "POST" });
                  setMessage(body.message || t.billingStripeSynced);
                  await refreshBilling();
                } catch (err) {
                  setError(err instanceof Error ? err.message : t.billingStripeSyncFailed);
                  await refreshBilling().catch(() => null);
                } finally {
                  action.finish();
                }
              }}
              className="ml-auto inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-1.5 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50">
              {action.busy === "stripeSync" && <BusySpinner onDark />}
              {action.busy === "stripeSync" ? t.actionWorking : t.billingStripeSync}
              {action.busy === "stripeSync" && <SavingDots />}
            </button>
          )}
        </div>
      )}
      {status && status.pendingColony && (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.45)] bg-[rgba(216,180,106,.08)] px-4 py-3 text-sm text-[#f6e2ad] shadow-card">
          <span>{fill(pendingCheckoutDue ? t.billingPendingCheckoutDue : t.billingPendingDowngrade, { target: planName(String(status.pendingColony)), date: fmtDate(status.pendingEffectiveAt), current: planName(current), interval: status.pendingInterval === "year" ? t.billingYearly : t.billingMonthly })}</span>
          {pendingCheckoutDue && (
            <button type="button" disabled={action.busy !== ""} onClick={() => { setConfirmInterval(status.pendingInterval === "year" ? "year" : "month"); setConfirmTarget(String(status.pendingColony) as PlanId); }}
              className="ml-auto rounded-full bg-gold-grad px-4 py-1.5 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50">
              {t.billingCompleteCheckout}
            </button>
          )}
          <button type="button" disabled={action.busy !== ""} onClick={() => void billingAction("/api/billing/switch/cancel", "cancelPending")}
            className="ml-auto rounded-full border border-[rgba(216,180,106,.55)] px-4 py-1.5 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)] disabled:opacity-50">
            {t.billingCancelPending}
          </button>
        </div>
      )}
      {status && status.cancelAtPeriodEnd && (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-rose-400/40 bg-[rgba(244,63,94,.07)] px-4 py-3 text-sm text-rose-100 shadow-card">
          <span>{fill(t.billingCancellingBanner, { date: fmtDate(status.endsAt) })}</span>
          <button type="button" disabled={action.busy !== ""} onClick={() => void billingAction("/api/billing/resume-subscription", "resume")}
            className="ml-auto rounded-full border border-rose-400/60 px-4 py-1.5 text-sm font-semibold text-rose-100 transition hover:bg-rose-500/10 disabled:opacity-50">
            {t.billingResume}
          </button>
        </div>
      )}
      <div className="mt-6 flex flex-wrap items-center gap-3">
        <div className="inline-flex rounded-full border border-[rgba(216,180,106,.35)] bg-[rgba(11,20,38,.6)] p-1" role="group" aria-label={t.billingIntervalLabel}>
          {(["month", "year"] as BillingInterval[]).map((iv) => (
            <button
              key={iv}
              type="button"
              aria-pressed={interval === iv}
              onClick={() => setInterval(iv)}
              className={interval === iv
                ? "rounded-full bg-gold-grad px-5 py-2 text-sm font-bold text-[#1a1206] shadow-gold"
                : "rounded-full px-5 py-2 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]"}
            >
              {iv === "month" ? t.billingMonthly : t.billingYearly}
            </button>
          ))}
        </div>
        <span className="rounded-full border border-gold-500/40 bg-gold-500/10 px-3 py-1 text-xs font-bold text-gold-200">
          {fill(t.billingYearlySave, { pct: String(yearlySavingPercent("sprout")) })}
        </span>
        <span className="text-sm text-slate-400">{interval === "year" ? t.billingYearlyNote : t.billingMonthlyNote}</span>
      </div>
      {showSkeleton ? (
        <SkeletonCards count={4} gridClassName="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-4" />
      ) : (
      <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-4">
        {PLAN_IDS.map((id) => {
          const key = planCopyKey(id);
          const isCurrent = id === current;
          const isAgency = id === "canopy";
          const isExactCurrent = isCurrent && (id === "free" || isAgency || (interval === currentInterval && !grandfathered));
          const perMonth = monthlyEquivalentRm(id, interval);
          const charge = chargeRm(id, interval);
          const label = isExactCurrent
            ? t.planCurrent
            : isAgency
              ? t.billingContactSales
              : isCurrent && grandfathered
                ? t.billingMoveToRm
                : isCurrent
                  ? t.billingSwitchInterval
                  : t.planSwitch;
          return (
            <article
              key={id}
              className={`flex flex-col rounded-[20px] bg-card-grad p-5 shadow-card ${isCurrent ? "border border-[#d8b46a] shadow-gold" : "border border-[rgba(216,180,106,.18)]"}`}
            >
              <div className="flex items-center gap-2"><h2 className="font-display text-2xl text-[#f4eee2]">{t[key]}</h2>{isCurrent && <span className="ml-auto rounded-full border border-gold-500/40 bg-gold-500/10 px-2.5 py-0.5 text-[11px] font-bold uppercase tracking-wide text-gold-200">{t.planCurrent}</span>}</div>
              <div className="mt-2 text-3xl font-semibold text-[#f6e2ad]">
                {perMonth == null ? t.billingCustom : formatRm(perMonth)}
                {perMonth != null && <span className="text-base font-normal text-slate-400"> /{t.billingPerMonth}</span>}
              </div>
              <p className="mt-1 min-h-[20px] text-xs text-slate-400">
                {isAgency
                  ? t.billingAgencyNote
                  : interval === "year" && charge != null && charge > 0
                    ? fill(t.billingBilledYearly, { total: formatRm(charge) })
                    : grandfathered && isCurrent
                      ? fill(t.billingGrandfatheredShort, { price: "US$" + LEGACY_USD_MONTHLY[current] + " (USD)" })
                      : t.billingBilledMonthly}
              </p>
              <p className="mt-2 text-sm font-medium text-slate-200">{t[key + "For"]}</p>
              <ul className="mt-4 flex-1 space-y-1.5 border-t border-[rgba(216,180,106,.14)] pt-4 text-sm text-slate-400">
                {[1, 2, 3, 4, 5].map((n) => (
                  <li key={n}>{t[key + n]}</li>
                ))}
              </ul>
              {isAgency && !isCurrent ? (
                <a
                  href={"mailto:" + AGENCY_CONTACT_EMAIL + "?subject=" + encodeURIComponent("AntcoreAI Agency plan")}
                  className="mt-5 rounded-full bg-gold-grad px-4 py-2.5 text-center text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105"
                >
                  {label}
                </a>
              ) : (
                <button
                  type="button"
                  className={
                    isExactCurrent
                      ? "mt-5 rounded-full border border-[rgba(216,180,106,.55)] bg-[rgba(216,180,106,.08)] px-4 py-2.5 text-sm font-bold text-[#f1dba4] disabled:opacity-80"
                      : "mt-5 rounded-full bg-gold-grad px-4 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold transition enabled:hover:brightness-105 disabled:opacity-60 disabled:shadow-none"
                  }
                  disabled={action.busy !== "" || isExactCurrent}
                  onClick={() => {
                    if (isExactCurrent) return;
                    setConfirmInterval(interval);
                    setConfirmTarget(id);
                  }}
                >
                  {action.busy === id ? (
                    <span className="inline-flex items-center gap-2">
                      <BusySpinner onDark />
                      {t.actionWorking}
                      <SavingDots />
                    </span>
                  ) : (
                    label
                  )}
                </button>
              )}
            </article>
          );
        })}
      </div>
      )}
      {action.busy !== "" && <BusyLine label={t.actionWorking} />}
      <div className="mt-6 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
        <h2 className="font-display text-2xl text-[#f4eee2]">{t.billingManage}</h2>
        <p className="mt-1 text-sm text-slate-400">{t.billingManageLine}</p>
        {showSkeleton && <SkeletonRows count={1} className="mt-4" />}
        <button
          type="button"
          className="mt-4 inline-flex items-center gap-2 rounded-full border border-[rgba(216,180,106,.45)] px-5 py-2.5 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)] disabled:opacity-50"
          disabled={!stripeOn || action.busy !== ""}
          onClick={async () => {
            if (!stripeOn || !action.start("portal")) return;
            setMessage("");
            setError("");
            try {
              const body = await api("/api/billing/portal", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ tenantCode: company })
              });
              if (body.portalUrl) {
                window.location.href = body.portalUrl;
                return;
              }
              setError("Unable to open the billing portal");
            } catch (err) {
              setError(err instanceof Error ? err.message : "Unable to open the billing portal");
            } finally {
              action.finish();
            }
          }}
        >
          {action.busy === "portal" && <BusySpinner onDark />}
          {action.busy === "portal" ? t.actionWorking : t.billingPortal}
          {action.busy === "portal" && <SavingDots />}
        </button>
      </div>
      {status && String(status.status || "").toUpperCase() !== "CANCELED" && !status.cancelAtPeriodEnd && (
        <button
          type="button"
          disabled={action.busy !== ""}
          onClick={() => { setStopImmediate(false); setStopOpen(true); }}
          className="mt-4 rounded-full border border-rose-400/50 px-5 py-2.5 text-sm font-semibold text-rose-200 transition hover:bg-rose-500/10 disabled:opacity-50"
        >
          {t.billingStop}
        </button>
      )}
      <div className="mt-6 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
        <h2 className="font-display text-2xl text-[#f4eee2]">{t.billingHistory}</h2>
        {(initialLoading || !historyLoaded) && history.length === 0 ? (
          <SkeletonRows count={3} className="mt-3" />
        ) : history.filter((row) => String(row.status || "").toUpperCase() === "PAID").length === 0 ? (
          <p className="mt-2 text-sm text-slate-400">{t.billingHistoryEmpty}</p>
        ) : (
          <ul className="mt-3 divide-y divide-[rgba(216,180,106,.12)]">
            {history.filter((row) => String(row.status || "").toUpperCase() === "PAID").slice(0, 10).map((row, i) => (
              <li key={i} className="flex flex-wrap items-baseline gap-x-3 gap-y-1 py-2.5 text-sm">
                <span className="w-28 shrink-0 text-slate-400">{fmtDate(row.date)}</span>
                <span className="font-semibold text-[#f4eee2]">{planName(String(row.colony || current))}</span>
                <span className="flex-1 text-slate-300">{row.message || row.type}</span>
                {historyAmountLabel(row) && <span className="font-semibold text-[#f6e2ad]">{historyAmountLabel(row)}</span>}
                {row.status && (
                  <span className={`rounded-full px-2 py-0.5 text-xs ${String(row.status).toUpperCase() === "PENDING" ? "bg-amber-500/15 text-amber-200" : String(row.status).toUpperCase() === "CANCELED" ? "bg-rose-500/15 text-rose-200" : "bg-emerald-500/15 text-emerald-200"}`}>
                    {row.status}
                  </span>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
      {confirmTarget && (
        <div className="fixed inset-0 z-[90] flex items-center justify-center bg-black/70 p-4" onClick={() => setConfirmTarget(null)}>
          <div className="relative w-full max-w-md rounded-[20px] border border-[rgba(216,180,106,.3)] bg-card-grad p-6 shadow-lift" onClick={(e) => e.stopPropagation()}>
            <button type="button" aria-label="Close" onClick={() => setConfirmTarget(null)}
              className="absolute right-4 top-4 flex h-8 w-8 items-center justify-center rounded-full border border-[rgba(216,180,106,.4)] text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]">×</button>
            <h2 className="font-display text-3xl text-[#f4eee2]">{t.billingSwitchTitle}</h2>
            <div className="mt-4 space-y-2 text-sm text-slate-300">
              <p>{t.billingCurrentPlan}: <span className="font-medium text-white">{planName(current)}</span> ({currentPriceLabel()})</p>
              <p>{t.billingNewPlan}: <span className="font-medium text-white">{planName(confirmTarget)}</span> ({targetPriceLabel(confirmTarget, confirmInterval)}{confirmInterval === "year" && monthlyEquivalentRm(confirmTarget, "year") ? ", " + formatRm(monthlyEquivalentRm(confirmTarget, "year") as number) + "/" + t.billingPerMonth : ""})</p>
              <p className="pt-1 text-slate-400">
                {pendingCheckoutDue && confirmTarget === String(status && status.pendingColony)
                  ? fill(t.billingCompleteCheckoutNote, { target: planName(confirmTarget), price: targetPriceLabel(confirmTarget, confirmInterval) })
                  : isPendingSwitch(confirmTarget, confirmInterval)
                    ? fill(t.billingPendingSwitchNote, { current: planName(current), target: planName(confirmTarget), date: fmtDate(status && status.endsAt), price: targetPriceLabel(confirmTarget, confirmInterval) })
                    : fill(t.billingUpgradeNote, { target: planName(confirmTarget), price: targetPriceLabel(confirmTarget, confirmInterval) })}
              </p>
            </div>
            <div className="mt-6 flex justify-end gap-3">
              <button type="button" onClick={() => setConfirmTarget(null)}
                className="rounded-full border border-[rgba(216,180,106,.45)] px-5 py-2.5 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]">{t.billingCancel}</button>
              <button type="button" disabled={action.busy !== ""} onClick={() => void confirmSwitch()}
                className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold transition enabled:hover:brightness-105 disabled:opacity-60 disabled:shadow-none">
                {action.busy === confirmTarget && <BusySpinner onDark />}
                {pendingCheckoutDue && confirmTarget === String(status && status.pendingColony)
                  ? t.billingCompleteCheckout
                  : isPendingSwitch(confirmTarget, confirmInterval)
                    ? t.billingConfirmPendingSwitch
                    : t.billingConfirmUpgrade}
              </button>
            </div>
          </div>
        </div>
      )}
      {stopOpen && (
        <div className="fixed inset-0 z-[90] flex items-center justify-center bg-black/70 p-4" onClick={() => setStopOpen(false)}>
          <div className="relative w-full max-w-md rounded-[20px] border border-[rgba(216,180,106,.3)] bg-card-grad p-6 shadow-lift" onClick={(e) => e.stopPropagation()}>
            <button type="button" aria-label="Close" onClick={() => setStopOpen(false)}
              className="absolute right-4 top-4 flex h-8 w-8 items-center justify-center rounded-full border border-[rgba(216,180,106,.4)] text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]">×</button>
            <h2 className="font-display text-3xl text-[#f4eee2]">{t.billingStopTitle}</h2>
            <p className="mt-4 text-sm text-slate-300">
              {fill(t.billingStopNote, { date: fmtDate(status && status.endsAt) })}
            </p>
            <label className="mt-4 flex items-center gap-2 text-sm text-slate-300">
              <input type="checkbox" checked={stopImmediate} onChange={(e) => setStopImmediate(e.target.checked)} />
              {t.billingStopImmediate}
            </label>
            <div className="mt-6 flex justify-end gap-3">
              <button type="button" onClick={() => setStopOpen(false)}
                className="rounded-full border border-[rgba(216,180,106,.45)] px-5 py-2.5 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]">{t.billingCancel}</button>
              <button type="button" disabled={action.busy !== ""}
                onClick={() => void billingAction("/api/billing/cancel-subscription", "stop", { immediate: stopImmediate })}
                className="inline-flex items-center gap-2 rounded-full border border-rose-400/60 bg-rose-500/15 px-5 py-2.5 text-sm font-bold text-rose-100 transition enabled:hover:bg-rose-500/25 disabled:opacity-60">
                {action.busy === "stop" && <BusySpinner onDark />}
                {stopImmediate ? t.billingStopConfirmNow : t.billingStopConfirm}
              </button>
            </div>
          </div>
        </div>
      )}
      {message && <p className="mt-4 rounded-[16px] border border-emerald-400/30 bg-emerald-400/10 px-4 py-3 text-sm text-emerald-100">{message}</p>}
      {error && (
        <p className="mt-4 flex flex-wrap items-center gap-3 rounded-[16px] border border-rose-400/40 bg-rose-500/10 px-4 py-3 text-sm text-rose-100">
          <span>{error}</span>
          <button type="button" className="rounded-full border border-rose-300/50 px-3 py-1 text-xs font-semibold"
            onClick={() => {
              setError("");
              if (!status) setInitialLoading(true);
              refreshBilling().catch((err) => setError(err instanceof Error ? err.message : String(err))).finally(() => setInitialLoading(false));
            }}>
            {t.retry || "Retry"}
          </button>
        </p>
      )}
      {canManageWalletSetup && (
        <div className="mt-6">
          <WalletSetupPanel lang={lang || "en"} />
        </div>
      )}
      <div className="mt-6">
        <PwaPanel company={company} lang={lang || "en"} />
      </div>
      <GoogleIntegration company={company} t={t} />
    </section>
  );
}
