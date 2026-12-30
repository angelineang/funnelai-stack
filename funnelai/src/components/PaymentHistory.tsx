import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { SkeletonRows } from "./Skeleton";

function when(value: unknown) {
  const date = new Date(String(value || ""));
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleString("en-GB", {
    timeZone: "Asia/Kuala_Lumpur",
    day: "2-digit", month: "short", year: "numeric",
    hour: "2-digit", minute: "2-digit"
  });
}

function statusClass(status: unknown) {
  const s = String(status || "").toUpperCase();
  if (s === "PAID" || s === "COMPLETED" || s === "SUCCEEDED") return "bg-emerald-500/15 text-emerald-300";
  if (s === "FAILED" || s === "REFUNDED" || s === "CANCELLED") return "bg-rose-500/15 text-rose-300";
  return "bg-amber-500/15 text-amber-200";
}

/**
 * Customer payment history (total paid, list, status) — shown in the
 * Chatbot conversation captured-data area and profile pop-out. This is
 * the only home for it; CRM no longer duplicates the prospect view.
 */
export function PaymentHistory({ company, leadId, t }: {
  company: string;
  leadId: unknown;
  t: Record<string, string>;
}) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);
  useEffect(() => {
    if (!leadId) { setData(null); setError(""); setInitialLoading(false); return; }
    let live = true;
    setInitialLoading(true);
    setData(null);
    setError("");
    api("/api/payments/" + company + "/lead/" + leadId)
      .then((out: any) => { if (live) { setData(out); setError(""); } })
      .catch((err: any) => { if (live) { setData(null); setError(String(err.message || err)); } })
      .finally(() => { if (live) setInitialLoading(false); });
    return () => { live = false; };
  }, [company, leadId, reloadKey]);
  if (!leadId) return null;
  const rows: any[] = (data && data.payments) || [];
  return (
    <div className="mt-3 rounded-xl border border-[rgba(216,180,106,.14)] bg-[#0f1a31] p-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-[11px] font-semibold uppercase tracking-[0.14em] text-[#d8b46a]">
          {t.paymentHistory || "Payment history"}
        </span>
        {data && (
        <span className="text-xs text-slate-300">
          {t.paymentTotalPaid || "Total paid (net)"}:{" "}
          <span className="font-semibold text-[#f4e4b8]">
            RM{Number(data.totalPaidRm || 0).toFixed(2)}
          </span>
        </span>
        )}
      </div>
      {initialLoading && !data ? (
        <SkeletonRows count={2} className="mt-2" />
      ) : error ? (
        <p className="mt-1 text-xs text-rose-300">{error}{" "}
          <button type="button" className="underline" onClick={() => setReloadKey((k) => k + 1)}>{t.retry || "Retry"}</button></p>
      ) : !data || rows.length === 0 ? (
        <p className="mt-1 text-xs text-slate-500">
          {t.paymentHistoryEmpty || "No payments for this customer yet."}
        </p>
      ) : (
        <ul className="mt-2 space-y-1.5 text-xs text-slate-300">
          {rows.map((p: any) => (
            <li key={p.id} className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <span className="min-w-0 truncate">{p.title}</span>
              <span className="font-medium text-[#f4e4b8]">RM{Number(p.amountRm || 0).toFixed(2)}</span>
              <span className={"rounded-full px-2 py-0.5 text-[10px] font-semibold " + statusClass(p.status)}>
                {p.kind ? p.kind + " · " : ""}{p.status}{p.mock ? " · MOCK" : ""}
              </span>
              {p.paidAt && <span className="text-slate-500">{when(p.paidAt)}</span>}
              {p.invoiceUrl && <a className="text-[#f1dba4] underline" href={p.invoiceUrl} target="_blank" rel="noreferrer">Invoice</a>}
              {p.receiptUrl && <a className="text-[#f1dba4] underline" href={p.receiptUrl} target="_blank" rel="noreferrer">Receipt</a>}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
