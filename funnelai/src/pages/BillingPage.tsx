import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

export function Billing({ company, t }: { company: string; t: Record<string, string> }) {
  const [status, setStatus] = useState<any>(null);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const plans = [
    { id: "STARTER", price: "$79" },
    { id: "GROWTH", price: "$199" },
    { id: "AGENCY", price: "$499" }
  ];
  useEffect(() => {
    const sessionId = new URLSearchParams(window.location.search).get("session_id");
    if (!sessionId) {
      api("/api/billing/" + company).then(setStatus).catch((err) => setError(String(err.message || err)));
      return;
    }
    api("/api/billing/confirm?session_id=" + encodeURIComponent(sessionId))
      .then((body) => {
        setMessage(body.message || "Plan is active.");
        setStatus(body);
        window.history.replaceState({}, "", window.location.pathname);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Checkout confirm failed"));
  }, [company]);

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.billing}</h1>
      {status && <p className="mt-2 text-sm text-slate-300">Current: {status.plan} · {status.status} · bot {status.botAllowed ? "on" : "off"}</p>}
      <div className="mt-4 grid gap-3 md:grid-cols-3">
        {plans.map((plan) => (
          <button
            key={plan.id}
            type="button"
            className={"rounded border border-slate-700 bg-slate-900 p-4 text-left disabled:opacity-70 " + hoverSlate}
            disabled={action.busy !== ""}
            onClick={async () => {
              if (!action.start(plan.id)) return;
              setMessage("");
              setError("");
              try {
                const body = await api("/api/billing/checkout", {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ tenantCode: company, plan: plan.id })
                });
                if (body.checkoutUrl) {
                  window.location.href = body.checkoutUrl;
                  return;
                }
                setMessage(body.message || `${plan.id} is active for 30 days. No card was charged.`);
                setStatus(await api("/api/billing/" + company));
              } catch (err) {
                setError(err instanceof Error ? err.message : "Checkout failed");
              } finally {
                action.finish();
              }
            }}
          >
            <div className="text-lg">{plan.id}</div>
            <div className="text-teal-300">{plan.price}/mo</div>
            {action.busy === plan.id && (
              <div className="mt-2 inline-flex items-center gap-2 text-sm text-teal-100">
                <BusySpinner onDark />
                {t.actionWorking}
                <SavingDots />
              </div>
            )}
          </button>
        ))}
      </div>
      {action.busy !== "" && <BusyLine label={t.actionWorking} />}
      {message && <p className="mt-4 text-sm text-emerald-300">{message}</p>}
      {error && <p className="mt-4 text-sm text-red-300">{error}</p>}
    </section>
  );
}
