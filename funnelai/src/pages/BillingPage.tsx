import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode, colonyFromCheckout } from "../lib/colony";
import type { Colony } from "../lib/types";

function GoogleIntegration({ company }: { company: string }) {
  const [connected, setConnected] = useState<boolean | null>(null);
  const [disconnecting, setDisconnecting] = useState(false);

  const checkStatus = () =>
    api("/api/oauth/google/status?company=" + company)
      .then((res: any) => setConnected(res.connected === true))
      .catch(() => setConnected(false));

  useEffect(() => { checkStatus(); }, [company]);

  const handleConnect = () => {
    const popup = window.open(
      "/api/oauth/google/initiate?company=" + company,
      "google_oauth",
      "width=600,height=700,left=200,top=100"
    );
    if (!popup) return;
    const timer = setInterval(() => {
      if (popup.closed) { clearInterval(timer); checkStatus(); }
    }, 1000);
  };

  const handleDisconnect = async () => {
    setDisconnecting(true);
    try {
      await api("/api/oauth/google/disconnect?company=" + company, { method: "POST" });
      setConnected(false);
    } catch {
      // ignore
    } finally {
      setDisconnecting(false);
    }
  };

  return (
    <div className="mt-6 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
      <div className="flex items-center gap-3">
        <svg className="h-5 w-5 shrink-0" viewBox="0 0 24 24" fill="currentColor">
          <path d="M12.545 10.239v3.821h5.445c-.712 2.315-2.647 3.972-5.445 3.972a6.033 6.033 0 1 1 0-12.064c1.498 0 2.866.549 3.921 1.453l2.814-2.814A9.969 9.969 0 0 0 12.545 2C7.021 2 2.543 6.477 2.543 12s4.478 10 10.002 10c8.396 0 10.249-7.85 9.426-11.748l-9.426-.013z"/>
        </svg>
        <h2 className="font-display text-2xl text-[#f4eee2]">Google Integration</h2>
        {connected === true && (
          <span className="ml-auto inline-flex items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2.5 py-0.5 text-xs font-medium text-gold-200"><span className="h-1.5 w-1.5 rounded-full bg-emerald-400" aria-hidden="true" />Connected</span>
        )}
        {connected === false && (
          <span className="ml-auto rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">Not connected</span>
        )}
      </div>
      <p className="mt-1 text-sm text-slate-400">
        Connect your Google account to enable Search Console keyword tracking in Analytics.
      </p>
      <div className="mt-4 flex flex-wrap gap-3">
        {connected === false && (
          <button
            type="button"
            onClick={handleConnect}
            className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105"
          >
            <svg className="h-4 w-4" viewBox="0 0 24 24" fill="currentColor">
              <path d="M12.545 10.239v3.821h5.445c-.712 2.315-2.647 3.972-5.445 3.972a6.033 6.033 0 1 1 0-12.064c1.498 0 2.866.549 3.921 1.453l2.814-2.814A9.969 9.969 0 0 0 12.545 2C7.021 2 2.543 6.477 2.543 12s4.478 10 10.002 10c8.396 0 10.249-7.85 9.426-11.748l-9.426-.013z"/>
            </svg>
            Connect Google
          </button>
        )}
        {connected === true && (
          <button
            type="button"
            onClick={handleConnect}
            className="inline-flex items-center gap-2 rounded-full border border-[rgba(216,180,106,.45)] px-5 py-2.5 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]"
          >
            Reconnect
          </button>
        )}
        {connected === true && (
          <button
            type="button"
            onClick={handleDisconnect}
            disabled={disconnecting}
            className="inline-flex items-center gap-2 rounded-full border border-rose-400/50 px-5 py-2.5 text-sm font-semibold text-rose-200 transition hover:bg-rose-500/10 disabled:opacity-50"
          >
            {disconnecting ? "Disconnecting…" : "Disconnect"}
          </button>
        )}
      </div>
    </div>
  );
}

const PLAN_IDS = ["free", "sprout", "grove", "canopy"] as const;

/** Existing checkout prices. Free has none, so Default does not open Stripe. */
const CHECKOUT_PLAN: Record<(typeof PLAN_IDS)[number], string> = {
  free: "",
  sprout: "STARTER",
  grove: "GROWTH",
  canopy: "AGENCY"
};

const PRICE: Record<(typeof PLAN_IDS)[number], number> = {
  free: 0,
  sprout: 49,
  grove: 199,
  canopy: 999
};

function planCopyKey(id: (typeof PLAN_IDS)[number]) {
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
  onColony
}: {
  company: string;
  colony: string;
  tokenLabel: string;
  t: Record<string, string>;
  onColony: (code: string) => void;
}) {
  const [status, setStatus] = useState<any>(null);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [confirmTarget, setConfirmTarget] = useState<(typeof PLAN_IDS)[number] | null>(null);
  const [stopOpen, setStopOpen] = useState(false);
  const [stopImmediate, setStopImmediate] = useState(false);
  const [history, setHistory] = useState<any[]>([]);
  const action = useActionLock();
  const current = billingColony(status && status.colony ? status.colony : colony, company);
  const stripeOn = !!(status && status.stripeConfigured === true);
  const byok = status && status.llmMode
    ? String(status.llmMode).toUpperCase() === "BYOK"
    : tokenLabel.toLowerCase().indexOf("byok") >= 0;

  useEffect(() => {
    const sessionId = new URLSearchParams(window.location.search).get("session_id");
    if (!sessionId) {
      api("/api/billing/" + company).then(setStatus).catch((err) => setError(String(err.message || err)));
      api("/api/billing/" + company + "/history")
        .then((body) => setHistory(Array.isArray(body.history) ? body.history : []))
        .catch(() => setHistory([]));
      return;
    }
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
      .catch((err) => setError(err instanceof Error ? err.message : "Checkout confirm failed"));
  }, [company]);

  const rank = (id: string) => PLAN_IDS.indexOf(id as (typeof PLAN_IDS)[number]);
  const fmtDate = (value: unknown) => {
    if (!value) return "";
    const d = new Date(String(value));
    return isNaN(d.getTime()) ? String(value) : d.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  };
  const planName = (id: string) => t[planCopyKey(id as (typeof PLAN_IDS)[number])] || id;

  async function refreshBilling() {
    const nextStatus = await api("/api/billing/" + company);
    setStatus(nextStatus);
    const body = await api("/api/billing/" + company + "/history").catch(() => null);
    if (body) setHistory(Array.isArray(body.history) ? body.history : []);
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
        body: JSON.stringify({ tenantCode: company, colony: id })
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

  const subtitle = status
    ? fill(t.billingSubtitle, {
        colony: current,
        status: String(status.status || "").toLowerCase(),
        mode: byok ? t.billingModeByok : t.billingModePlatform
      })
    : "";

  return (
    <section>
      <h1 className="font-display text-5xl leading-none text-[#f4eee2]">{t.billingTitle}</h1>
      <div className="mt-3 h-px w-24 bg-gold-grad" aria-hidden="true" />
      {subtitle && <p className="mt-2 max-w-3xl text-sm text-slate-400">{subtitle}</p>}
      {status && status.pendingColony && (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.45)] bg-[rgba(216,180,106,.08)] px-4 py-3 text-sm text-[#f6e2ad] shadow-card">
          <span>{fill(t.billingPendingDowngrade, { target: planName(String(status.pendingColony)), date: fmtDate(status.pendingEffectiveAt), current: planName(current) })}</span>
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
      <div className="mt-6 grid gap-3 md:grid-cols-2 xl:grid-cols-4">
        {PLAN_IDS.map((id) => {
          const key = planCopyKey(id);
          const isCurrent = id === current;
          const outline = isCurrent;
          const label = isCurrent ? t.planCurrent : t.planSwitch;
          return (
            <article
              key={id}
              className={`flex flex-col rounded-[20px] bg-card-grad p-5 shadow-card ${isCurrent ? "border border-[#d8b46a] shadow-gold" : "border border-[rgba(216,180,106,.18)]"}`}
            >
              <div className="flex items-center gap-2"><h2 className="font-display text-2xl text-[#f4eee2]">{t[key]}</h2>{isCurrent && <span className="ml-auto rounded-full border border-gold-500/40 bg-gold-500/10 px-2.5 py-0.5 text-[11px] font-bold uppercase tracking-wide text-gold-200">{t.planCurrent}</span>}</div>
              <div className="mt-2 text-3xl font-semibold text-[#f6e2ad]">
                ${PRICE[id].toLocaleString("en-US")}
                <span className="text-base font-normal text-slate-400"> /mo</span>
              </div>
              <p className="mt-2 text-sm font-medium text-slate-200">{t[key + "For"]}</p>
              <ul className="mt-4 flex-1 space-y-1.5 border-t border-[rgba(216,180,106,.14)] pt-4 text-sm text-slate-400">
                {[1, 2, 3, 4, 5].map((n) => (
                  <li key={n}>{t[key + n]}</li>
                ))}
              </ul>
              <button
                type="button"
                className={
                  outline
                    ? "mt-5 rounded-full border border-[rgba(216,180,106,.55)] bg-[rgba(216,180,106,.08)] px-4 py-2.5 text-sm font-bold text-[#f1dba4] disabled:opacity-80"
                    : "mt-5 rounded-full bg-gold-grad px-4 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold transition enabled:hover:brightness-105 disabled:opacity-60 disabled:shadow-none"
                }
                disabled={action.busy !== "" || isCurrent}
                onClick={() => {
                  if (isCurrent) return;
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
            </article>
          );
        })}
      </div>
      {action.busy !== "" && <BusyLine label={t.actionWorking} />}
      <div className="mt-6 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
        <h2 className="font-display text-2xl text-[#f4eee2]">{t.billingManage}</h2>
        <p className="mt-1 text-sm text-slate-400">{t.billingManageLine}</p>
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
        {history.filter((row) => String(row.status || "").toUpperCase() === "PAID").length === 0 ? (
          <p className="mt-2 text-sm text-slate-400">{t.billingHistoryEmpty}</p>
        ) : (
          <ul className="mt-3 divide-y divide-[rgba(216,180,106,.12)]">
            {history.filter((row) => String(row.status || "").toUpperCase() === "PAID").slice(0, 10).map((row, i) => (
              <li key={i} className="flex flex-wrap items-baseline gap-x-3 gap-y-1 py-2.5 text-sm">
                <span className="w-28 shrink-0 text-slate-400">{fmtDate(row.date)}</span>
                <span className="font-semibold text-[#f4eee2]">{planName(String(row.colony || current))}</span>
                <span className="flex-1 text-slate-300">{row.message || row.type}</span>
                {row.amountUsd != null && <span className="font-semibold text-[#f6e2ad]">${Number(row.amountUsd).toLocaleString("en-US")}</span>}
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
              <p>{t.billingCurrentPlan}: <span className="font-medium text-white">{planName(current)}</span> (${PRICE[current]}/mo)</p>
              <p>{t.billingNewPlan}: <span className="font-medium text-white">{planName(confirmTarget)}</span> (${PRICE[confirmTarget]}/mo)</p>
              <p className="pt-1 text-slate-400">
                {rank(confirmTarget) < rank(current)
                  ? fill(t.billingDowngradeNote, { current: planName(current), target: planName(confirmTarget), date: fmtDate(status && status.endsAt) })
                  : fill(t.billingUpgradeNote, { target: planName(confirmTarget) })}
              </p>
            </div>
            <div className="mt-6 flex justify-end gap-3">
              <button type="button" onClick={() => setConfirmTarget(null)}
                className="rounded-full border border-[rgba(216,180,106,.45)] px-5 py-2.5 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]">{t.billingCancel}</button>
              <button type="button" disabled={action.busy !== ""} onClick={() => void confirmSwitch()}
                className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold transition enabled:hover:brightness-105 disabled:opacity-60 disabled:shadow-none">
                {action.busy === confirmTarget && <BusySpinner onDark />}
                {rank(confirmTarget) < rank(current) ? t.billingConfirmDowngrade : t.billingConfirmUpgrade}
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
      {error && <p className="mt-4 rounded-[16px] border border-rose-400/40 bg-rose-500/10 px-4 py-3 text-sm text-rose-100">{error}</p>}
      <GoogleIntegration company={company} />
    </section>
  );
}
