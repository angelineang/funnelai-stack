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
        <h2 className="text-lg font-medium text-white">Google Integration</h2>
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
            className="inline-flex items-center gap-2 rounded-lg border border-slate-600 px-4 py-2 text-sm text-slate-300 hover:border-slate-400"
          >
            Reconnect
          </button>
        )}
        {connected === true && (
          <button
            type="button"
            onClick={handleDisconnect}
            disabled={disconnecting}
            className="inline-flex items-center gap-2 rounded-lg border border-rose-800 px-4 py-2 text-sm text-rose-400 hover:border-rose-600 disabled:opacity-50"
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

  async function switchPlan(id: (typeof PLAN_IDS)[number]) {
    const plan = CHECKOUT_PLAN[id];
    if (!plan || !action.start(id)) return;
    setMessage("");
    setError("");
    try {
      const body = await api("/api/billing/checkout", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, plan })
      });
      if (body.checkoutUrl) {
        window.location.href = body.checkoutUrl;
        return;
      }
      const next = colonyFromCheckout(body);
      if (next) onColony(next);
      setMessage(body.message || "");
      const nextStatus = await api("/api/billing/" + company);
      setStatus(nextStatus);
      if (String(nextStatus.status || "").toUpperCase() === "ACTIVE" || String(nextStatus.status || "").toUpperCase() === "TRIALING") {
        sessionStorage.setItem("subscriptionExpired", "0");
        window.dispatchEvent(new Event("funnelai-subscription"));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Checkout failed");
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
      <h1 className="text-4xl leading-none text-[#f4eee2]">{t.billingTitle}</h1>
      {subtitle && <p className="mt-2 max-w-3xl text-sm text-slate-400">{subtitle}</p>}
      <div className="mt-6 grid gap-3 md:grid-cols-2 xl:grid-cols-4">
        {PLAN_IDS.map((id) => {
          const key = planCopyKey(id);
          const isCurrent = id === current;
          const outline = id === "free" || isCurrent;
          const label = isCurrent ? t.planCurrent : id === "free" ? t.planDefault : t.planSwitch;
          return (
            <article
              key={id}
              className={`flex flex-col rounded-xl bg-[#0f1a31] p-4 ${isCurrent ? "border-2 border-orange-500" : "border-2 border-slate-800"}`}
            >
              <h2 className="text-lg font-medium text-white">{t[key]}</h2>
              <div className="mt-2 text-2xl font-semibold text-white">
                ${PRICE[id].toLocaleString("en-US")}
                <span className="text-base font-normal text-slate-400">/mo</span>
              </div>
              <p className="mt-2 text-sm text-slate-300">{t[key + "For"]}</p>
              <ul className="mt-3 flex-1 space-y-1 text-sm text-slate-400">
                {[1, 2, 3, 4, 5].map((n) => (
                  <li key={n}>{t[key + n]}</li>
                ))}
              </ul>
              <button
                type="button"
                className={
                  outline
                    ? "mt-4 rounded-lg border border-slate-500 bg-transparent px-3 py-2 text-sm text-slate-100"
                    : "mt-4 rounded-lg bg-orange-500 px-3 py-2 text-sm font-medium text-white transition-colors enabled:hover:bg-orange-400 disabled:opacity-70"
                }
                disabled={action.busy !== ""}
                onClick={() => {
                  if (outline) return;
                  void switchPlan(id);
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
        <h2 className="text-lg font-medium text-white">{t.billingManage}</h2>
        <p className="mt-1 text-sm text-slate-400">{t.billingManageLine}</p>
        <button
          type="button"
          className="mt-4 inline-flex items-center gap-2 rounded-lg border border-slate-500 px-4 py-2 text-sm text-slate-100 disabled:opacity-50"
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
      {message && <p className="mt-4 text-sm text-emerald-300">{message}</p>}
      {error && <p className="mt-4 text-sm text-red-300">{error}</p>}
      <GoogleIntegration company={company} />
    </section>
  );
}
