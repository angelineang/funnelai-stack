import { useEffect, useRef, useState } from "react";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import { hoverSlate } from "../lib/hover";
import { PAYMENT_METHODS, depositAmount, methodLabel, paymentsCopy, rm, statusLabel } from "../lib/payments";
import type { Lang } from "../lib/types";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";

function when(value: unknown) {
  if (!value) return "";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString("en-GB", { timeZone: "Asia/Kuala_Lumpur", day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" });
}

function statusChip(status: string) {
  if (status === "PAID") return "bg-emerald-500/20 text-emerald-300";
  if (status === "PENDING") return "bg-amber-500/20 text-amber-300";
  if (status === "REFUNDED" || status === "PARTIALLY_REFUNDED") return "bg-sky-500/20 text-sky-300";
  if (status === "FORFEITED") return "bg-rose-500/20 text-rose-300";
  return "bg-slate-700 text-slate-300";
}

type Rule = {
  type: string; fixedRm: string; percent: string;
  sendAfterConfirm: boolean; autoRefund24h: boolean;
  releaseUnpaid: boolean; releaseHours: string;
  payWithinMinutes: string; freeCancelHours: string; attendanceMode: string;
  firstBookingFree: boolean; repeatNoShowRequired: boolean;
};

export function PaymentsPage({ company, lang }: { company: string; lang: Lang }) {
  const s = paymentsCopy(lang);
  const [data, setData] = useState<any>(null);
  const [leads, setLeads] = useState<any[]>([]);
  const [bookings, setBookings] = useState<any[]>([]);
  const [promos, setPromos] = useState<any[]>([]);
  const [campaigns, setCampaigns] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [createLoading, setCreateLoading] = useState(true);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const [copied, setCopied] = useState("");
  const [openRow, setOpenRow] = useState<any>(null);
  const [showSetup, setShowSetup] = useState(false);
  const [showCreate, setShowCreate] = useState(false);
  const [showDeposit, setShowDeposit] = useState(false);
  const createRef = useRef<HTMLDivElement>(null);
  // setup form (write-only secrets)
  const [secretKey, setSecretKey] = useState("");
  const [webhookSecret, setWebhookSecret] = useState("");
  const [methods, setMethods] = useState<string[]>(["card", "fpx", "grabpay"]);
  const [depositPercent, setDepositPercent] = useState("30");
  const [setupSaved, setSetupSaved] = useState<any>(null);
  // deposit rule form
  const [rule, setRule] = useState<Rule>({
    type: "NONE", fixedRm: "50", percent: "30",
    sendAfterConfirm: true, autoRefund24h: false, releaseUnpaid: false, releaseHours: "3",
    payWithinMinutes: "60", freeCancelHours: "24", attendanceMode: "REFUND",
    firstBookingFree: false, repeatNoShowRequired: true
  });
  const [ruleSaved, setRuleSaved] = useState<Rule | null>(null);
  // create form
  const [leadId, setLeadId] = useState("");
  const [linkKind, setLinkKind] = useState("general");
  const [linkId, setLinkId] = useState("");
  const [kind, setKind] = useState("DEPOSIT");
  const [totalRm, setTotalRm] = useState("");
  const [amountRm, setAmountRm] = useState("");
  const [title, setTitle] = useState("");
  const [refundAmounts, setRefundAmounts] = useState<Record<string, string>>({});
  const busyRef = useRef("");

  const config = data?.config || {};
  const revenue = data?.revenue || {};
  const payments: any[] = data?.payments || [];
  const canManage = data?.canManageStripe === true;
  const params = new URLSearchParams(window.location.search);
  const paidBanner = params.get("paid");
  const cancelledBanner = params.get("cancelled");

  async function load() {
    const out = await api("/api/payments/" + company);
    setData(out);
    if (Array.isArray(out.config?.methods)) setMethods(out.config.methods);
    if (out.config?.depositPercent) setDepositPercent(String(out.config.depositPercent));
    setSetupSaved({ secretKey: "", webhookSecret: "",
      methods: (Array.isArray(out.config?.methods) ? out.config.methods : ["card", "fpx", "grabpay"]).slice().sort(),
      depositPercent: out.config?.depositPercent ? String(out.config.depositPercent) : "30" });
    const r = out.config?.depositRule;
    if (r) {
      const next: Rule = {
        type: r.type || "NONE",
        fixedRm: String(r.fixedRm ?? 50),
        percent: String(r.percent ?? 30),
        sendAfterConfirm: r.sendAfterConfirm !== false,
        autoRefund24h: r.autoRefund24h === true,
        releaseUnpaid: r.releaseUnpaid === true,
        releaseHours: String(r.releaseHours ?? 3),
        payWithinMinutes: String(r.payWithinMinutes ?? 60),
        freeCancelHours: String(r.freeCancelHours ?? 24),
        attendanceMode: r.attendanceMode || "REFUND",
        firstBookingFree: r.firstBookingFree === true,
        repeatNoShowRequired: r.repeatNoShowRequired !== false
      };
      setRule(next);
      setRuleSaved(next);
    }
    return out;
  }

  async function reloadInitial() {
    setError("");
    if (!data) setInitialLoading(true);
    try {
      await load();
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    void reloadInitial();
    setCreateLoading(true);
    Promise.allSettled([
      api("/api/leads/" + company).then((d: any) => setLeads(d.leads || [])).catch(() => setLeads([])),
      api("/api/bookings/" + company).then((d: any) => setBookings(d.bookings || [])).catch(() => setBookings([])),
      api("/api/promotions/" + company).then((d: any) => setPromos(d.promotions || [])).catch(() => setPromos([])),
      api("/api/campaigns/" + company).then((d: any) => setCampaigns(d.campaigns || [])).catch(() => setCampaigns([]))
    ]).finally(() => setCreateLoading(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  async function run(label: string, action: () => Promise<any>, done?: string) {
    if (busyRef.current) return;
    busyRef.current = label;
    setBusy(label);
    setError("");
    setNote("");
    try {
      await action();
      await load();
      if (done) setNote(done);
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      busyRef.current = "";
      setBusy("");
    }
  }

  function copyText(text: string, key: string) {
    if (navigator.clipboard) void navigator.clipboard.writeText(text);
    setCopied(key);
    window.setTimeout(() => setCopied(""), 2000);
  }

  function applyTotal(value: string) {
    setTotalRm(value);
    if (kind === "DEPOSIT") {
      const deposit = depositAmount(Number(value), Number(depositPercent));
      if (deposit > 0) setAmountRm(String(deposit));
    } else if (value) {
      setAmountRm(value);
    }
  }

  function exportCsv() {
    const esc = (v: unknown) => '"' + String(v ?? "").replace(/"/g, '""') + '"';
    const lines = [["id", "customer", "title", "kind", "purpose", "status", "amount_rm", "refunded_rm", "net_rm", "method", "created_at", "paid_at", "expires_at"].join(",")];
    for (const p of payments) {
      lines.push([p.id, p.customerName, p.title, p.kind, p.purpose, p.status, p.amountRm, p.refundedRm, p.netRm,
        p.paymentMethodType, p.createdAt, p.paidAt, p.expiresAt].map(esc).join(","));
    }
    const blob = new Blob([lines.join("\n")], { type: "text/csv" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "antcore-payments-" + company + ".csv";
    a.click();
    URL.revokeObjectURL(url);
  }

  const linkOptions = linkKind === "booking" ? bookings : linkKind === "promo" ? promos : linkKind === "campaign" ? campaigns : [];
  const vsPct = revenue.collectedVsYesterdayPct;
  const gatewayLabel = config.gateway?.stripeConnected
    ? "Stripe connected" : (config.gateway?.label || s.notConfigured);

  const kpis = [
    {
      label: s.collectedToday, value: rm(revenue.collectedTodayRm ?? revenue.todayRm),
      sub: vsPct === null || vsPct === undefined
        ? s.noYesterday
        : (Number(vsPct) >= 0 ? "▲ " : "▼ ") + Math.abs(Number(vsPct)) + "% " + s.vsYesterday,
      subCls: Number(vsPct) >= 0 ? "text-emerald-300" : "text-rose-300"
    },
    {
      label: s.depositsHeld, value: rm(revenue.depositsHeldRm),
      sub: (revenue.depositsHeldBookings ?? 0) + " " + s.upcomingBookings, subCls: "text-slate-400"
    },
    {
      label: s.awaitingPayment, value: rm(revenue.awaitingRm ?? revenue.pendingRm),
      sub: (revenue.awaitingCount ?? 0) + " " + s.linksUnpaid, subCls: "text-slate-400"
    },
    {
      label: s.noShowMonth, value: String(revenue.noShowMonth ?? 0),
      sub: s.lastMonth + " " + (revenue.noShowLastMonth ?? 0), subCls: "text-slate-400"
    }
  ];

  function toggleRow(label: string, sub: string, checked: boolean, onChange: (v: boolean) => void) {
    return (
      <div className="flex items-center justify-between gap-3 border-t border-slate-700/60 py-3">
        <div>
          <div className="text-sm font-medium text-slate-100">{label}</div>
          <div className="text-xs text-slate-400">{sub}</div>
        </div>
        <button type="button" role="switch" aria-checked={checked} disabled={!canManage}
          onClick={() => onChange(!checked)}
          className={"relative h-6 w-11 shrink-0 rounded-full transition " + (checked ? "bg-gold-grad" : "bg-slate-700") + (!canManage ? " opacity-50" : "")}>
          <span className={"absolute top-0.5 h-5 w-5 rounded-full bg-white transition-all " + (checked ? "left-[22px]" : "left-0.5")} />
        </button>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="text-2xl font-semibold text-[#f4e4b8]">{s.title}</h1>
        <p className="mt-1 text-sm text-slate-400">
          {initialLoading && !data
            ? company + " · Asia/Kuala_Lumpur"
            : (config.tenantName || company) + " · Asia/Kuala_Lumpur · " + s.gateway + ": " + gatewayLabel
              + " · " + s.billplzNot}
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <button type="button" className={goldBtn} onClick={() => setShowCreate(true)}>{s.newPaymentLink}</button>
        <span className={"rounded-full px-3 py-1.5 text-xs font-semibold " + (config.configured ? "bg-emerald-500/20 text-emerald-300" : "bg-amber-500/20 text-amber-300")}>
          Stripe: {config.configured ? s.configured : s.notConfigured}
        </span>
        <button type="button" className={ghostBtn + " px-4 py-2 text-sm"} onClick={() => setShowSetup(true)}>
          {s.setupTitle}
        </button>
        <button type="button" className={ghostBtn + " px-4 py-2 text-sm"} onClick={() => setShowDeposit(true)}>
          {s.depositRule}
        </button>
      </div>
      {paidBanner && <p className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-200">{s.paidBanner}</p>}
      {cancelledBanner && <p className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm text-amber-200">{s.cancelledBanner}</p>}
      {config.mockPayment && <p className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm text-amber-200">{s.mockBanner}</p>}
      {error && <p className="rounded-xl border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-200">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>{(s as any).retry || "Retry"}</button></p>}
      {note && <p className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-200">{note}</p>}

      {initialLoading && !data ? (
        <div className="space-y-5">
          <SkeletonCards count={4} gridClassName="grid grid-cols-2 gap-3 xl:grid-cols-4" />
          <SkeletonCards count={2} gridClassName="grid gap-5 lg:grid-cols-2" />
          <SkeletonRows count={4} />
          <SkeletonRows count={3} />
        </div>
      ) : data && (<>
      <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        {kpis.map((kpi) => (
          <div key={kpi.label} className={cardCls}>
            <div className="text-xs uppercase tracking-wide text-slate-400">{kpi.label}</div>
            <div className="mt-1 text-2xl font-semibold text-[#f4e4b8]">{kpi.value}</div>
            <div className={"mt-1 text-xs " + kpi.subCls}>{kpi.sub}</div>
          </div>
        ))}
      </div>
      <p className="-mt-2 text-xs text-slate-500">{s.netNote}</p>

      <div className="grid gap-5">
        <section className={cardCls}>
          <h2 className="text-lg text-slate-100">{s.transactions}</h2>
          <p className="mt-1 text-xs text-slate-400">{s.transactionsSub}</p>
          {payments.length === 0 ? (
            <p className="mt-4 text-sm text-slate-400">{s.empty}</p>
          ) : (
            <div className="mt-2 divide-y divide-slate-700/60">
              {payments.map((p: any) => {
                const refunded = Number(p.refundedRm) > 0;
                const signed = (p.status === "REFUNDED" || refunded) && Number(p.netRm) === 0
                  ? "-" + rm(p.refundedRm) : rm(p.amountRm);
                const sub = [
                  p.paidAt ? when(p.paidAt) : p.status === "PENDING" && p.expiresAt
                    ? s.linkSent + " " + when(p.createdAt) + " · " + s.expiresIn + " " + when(p.expiresAt)
                    : when(p.createdAt),
                  p.paymentMethodType ? methodLabel(p.paymentMethodType) : "",
                  "#PAY-" + p.id,
                  p.mock ? s.mockTag : ""
                ].filter(Boolean).join(" · ");
                const open = openRow === p.id;
                return (
                  <div key={p.id}>
                    <button type="button" className="flex w-full items-center gap-3 py-3 text-left"
                      onClick={() => setOpenRow(open ? null : p.id)}>
                      <span className="min-w-0 flex-1">
                        <span className="block truncate font-medium text-slate-100">
                          {(p.customerName ? p.customerName + " — " : "") + p.title}
                        </span>
                        <span className="block truncate text-xs text-slate-400">{sub}</span>
                      </span>
                      <span className={"shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold " + statusChip(p.status)}>
                        {statusLabel(p.status, lang)}
                      </span>
                      <span className="shrink-0 font-semibold text-slate-100">{signed}</span>
                    </button>
                    {open && (
                      <div className="pb-4">
                        <div className="text-xs text-slate-400">
                          {[(p.kind === "DEPOSIT" ? s.deposit : s.full) + " · " + p.purpose,
                            p.approvedBy ? s.approvedBy + " " + p.approvedBy : "",
                            p.totalRm ? s.total + " " + rm(p.totalRm) : "",
                            refunded ? s.refunded + " " + rm(p.refundedRm) : ""]
                            .filter(Boolean).join(" · ")}
                        </div>
                        {p.methodFallbackNote && <p className="mt-1 text-xs text-amber-300">{p.methodFallbackNote}</p>}
                        <div className="mt-2 flex flex-wrap items-center gap-2">
                          {p.checkoutUrl && p.status === "PENDING" && (
                            <>
                              <button type="button" className={ghostBtn} onClick={() => copyText(p.checkoutUrl, "pay" + p.id)}>
                                {copied === "pay" + p.id ? s.copied : s.copyLink}
                              </button>
                              <a className={ghostBtn} href={p.checkoutUrl} target="_blank" rel="noreferrer">{s.openLink}</a>
                            </>
                          )}
                          {p.invoiceUrl && <a className={ghostBtn} href={p.invoiceUrl} target="_blank" rel="noreferrer">{s.invoice}</a>}
                          {p.invoicePdfUrl && <a className={ghostBtn} href={p.invoicePdfUrl} target="_blank" rel="noreferrer">{s.invoice} PDF</a>}
                          {p.receiptUrl && <a className={ghostBtn} href={p.receiptUrl} target="_blank" rel="noreferrer">{s.receipt}</a>}
                          {p.status === "PENDING" && (
                            <button type="button" className={ghostBtn} disabled={busy !== ""}
                              onClick={() => run("cancel" + p.id, () => api("/api/payments/" + company + "/" + p.id + "/cancel", { method: "POST" }))}>
                              {s.cancelLink}
                            </button>
                          )}
                          {p.mock && p.status === "PENDING" && (
                            <button type="button" className={ghostBtn} disabled={busy !== ""}
                              onClick={() => run("mock" + p.id, () => api("/api/payments/" + company + "/" + p.id + "/mock-complete", { method: "POST" }))}>
                              {s.mockComplete}
                            </button>
                          )}
                          {(p.status === "PAID" || p.status === "PARTIALLY_REFUNDED") && canManage && p.kind === "DEPOSIT" && (
                            <button type="button" className={ghostBtn} disabled={busy !== ""}
                              onClick={() => { if (window.confirm("Mark no-show? The paid deposit will be forfeited.")) void run("noshow" + p.id, () => api("/api/payments/" + company + "/" + p.id + "/no-show", { method: "POST" })); }}>
                              {s.markNoShow}
                            </button>
                          )}
                          {(p.status === "PAID" || p.status === "PARTIALLY_REFUNDED") && canManage && p.kind === "DEPOSIT" && (
                            <button type="button" className={ghostBtn} disabled={busy !== ""}
                              onClick={() => run("attended" + p.id, () => api("/api/payments/" + company + "/" + p.id + "/attended", {
                                method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({})
                              }))}>
                              Attended → refund / apply
                            </button>
                          )}
                          {(p.status === "PAID" || p.status === "PARTIALLY_REFUNDED") && canManage && (
                            <>
                              <input type="number" min={0} step="0.01" placeholder={s.refundAmount}
                                className="w-56 rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-xs text-slate-100"
                                value={refundAmounts[p.id] || ""}
                                onChange={(e) => setRefundAmounts({ ...refundAmounts, [p.id]: e.target.value })} />
                              <button type="button" className={ghostBtn}
                                disabled={submitDisabled({ busy, dirty: !!(refundAmounts[p.id] || "").trim(),
                                  valid: Number(refundAmounts[p.id]) > 0 })}
                                onClick={() => run("refund" + p.id, () => api("/api/payments/" + company + "/" + p.id + "/refund", {
                                  method: "POST",
                                  headers: { "Content-Type": "application/json" },
                                  body: JSON.stringify({ amountRm: refundAmounts[p.id] ? Number(refundAmounts[p.id]) : undefined })
                                }))}>
                                {s.refund}
                              </button>
                            </>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
          <div className="mt-4 flex flex-wrap gap-2">
            <button type="button" className={goldBtn}
              onClick={() => setShowCreate(true)}>
              {s.newPaymentLink}
            </button>
            <button type="button" className={ghostBtn + " px-4 py-2 text-sm"} disabled={payments.length === 0} onClick={exportCsv}>
              {s.exportCsv}
            </button>
          </div>
        </section>

        {showDeposit && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setShowDeposit(false)}>
        <section className={cardCls + " mt-10 w-full max-w-2xl"} role="dialog" aria-modal="true" aria-label={s.depositRule} onClick={(e) => e.stopPropagation()}>
          <div className="flex items-center gap-3">
            <h2 className="text-lg text-slate-100">{s.depositRule}</h2>
            <button type="button" className="ml-auto rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label="Close" onClick={() => setShowDeposit(false)}>×</button>
          </div>
          <p className="mt-1 text-xs text-slate-400">{s.depositRuleSub}</p>
          <div className="mt-4 text-xs uppercase tracking-wide text-slate-400">{s.kind}</div>
          <div className="mt-2 grid grid-cols-3 gap-2">
            {[["FIXED", s.fixedRm], ["PERCENT", s.percentPrice], ["NONE", s.noDeposit]].map(([value, label]) => (
              <button key={value} type="button" disabled={!canManage}
                onClick={() => setRule({ ...rule, type: value })}
                className={"rounded-xl border px-2 py-2 text-sm font-medium " + (rule.type === value
                  ? "border-[rgba(216,180,106,.7)] bg-[rgba(216,180,106,.15)] text-[#f4e4b8]"
                  : "border-slate-700 text-slate-300") + (!canManage ? " opacity-50" : "")}>
                {label}
              </button>
            ))}
          </div>
          {rule.type !== "NONE" && (
            <div className="mt-4">
              <div className="flex items-center justify-between text-xs uppercase tracking-wide text-slate-400">
                <span>{s.amountLabel}</span>
                <span className="text-sm font-semibold normal-case text-[#f4e4b8]">
                  {rule.type === "FIXED" ? rm(Number(rule.fixedRm) || 0) : (Number(rule.percent) || 0) + "%"}
                </span>
              </div>
              <input type="range" className="mt-2 w-full accent-[#d8b46a]" disabled={!canManage}
                min={rule.type === "FIXED" ? 1 : 1} max={rule.type === "FIXED" ? 500 : 100}
                step={rule.type === "FIXED" ? 5 : 1}
                value={rule.type === "FIXED" ? Number(rule.fixedRm) || 0 : Number(rule.percent) || 0}
                onChange={(e) => setRule(rule.type === "FIXED"
                  ? { ...rule, fixedRm: e.target.value } : { ...rule, percent: e.target.value })} />
              <input type="number" min={1} step="0.01" className={inputCls + " mt-2"} disabled={!canManage}
                value={rule.type === "FIXED" ? rule.fixedRm : rule.percent}
                onChange={(e) => setRule(rule.type === "FIXED"
                  ? { ...rule, fixedRm: e.target.value } : { ...rule, percent: e.target.value })} />
              {rule.type === "PERCENT" && <p className="mt-2 text-xs text-slate-500">{s.percentNote}</p>}
            </div>
          )}
          <div className="mt-2">
            {toggleRow(s.sendAfterConfirm, s.sendAfterConfirmSub, rule.sendAfterConfirm,
              (v) => setRule({ ...rule, sendAfterConfirm: v }))}
            {toggleRow(s.autoRefund, s.autoRefundSub, rule.autoRefund24h,
              (v) => setRule({ ...rule, autoRefund24h: v }))}
            <div className="flex items-center justify-between gap-3 border-t border-slate-700/60 py-3">
              <div>
                <div className="flex items-center gap-2 text-sm font-medium text-slate-100">
                  {s.releaseUnpaid}
                  <input type="number" min={1} max={72} disabled={!canManage}
                    className="w-16 rounded border border-slate-700 bg-slate-900 px-2 py-1 text-sm text-slate-100"
                    value={rule.releaseHours}
                    onChange={(e) => setRule({ ...rule, releaseHours: e.target.value })} />
                  {s.hours}
                </div>
                <div className="text-xs text-slate-400">{s.releaseSub}</div>
              </div>
              <button type="button" role="switch" aria-checked={rule.releaseUnpaid} disabled={!canManage}
                onClick={() => setRule({ ...rule, releaseUnpaid: !rule.releaseUnpaid })}
                className={"relative h-6 w-11 shrink-0 rounded-full transition " + (rule.releaseUnpaid ? "bg-gold-grad" : "bg-slate-700") + (!canManage ? " opacity-50" : "")}>
                <span className={"absolute top-0.5 h-5 w-5 rounded-full bg-white transition-all " + (rule.releaseUnpaid ? "left-[22px]" : "left-0.5")} />
              </button>
            </div>
          </div>
          <div className="mt-4 grid grid-cols-2 gap-3">
            <label className="text-sm text-slate-300">Deposit amount (RM)
              <input type="number" min={0} className={inputCls + " mt-1"} disabled={!canManage}
                value={rule.fixedRm} onChange={(e) => setRule({ ...rule, fixedRm: e.target.value, type: rule.type === "NONE" ? "FIXED" : rule.type })} />
            </label>
            <label className="text-sm text-slate-300">Pay within (minutes)
              <input type="number" min={5} className={inputCls + " mt-1"} disabled={!canManage}
                value={rule.payWithinMinutes} onChange={(e) => setRule({ ...rule, payWithinMinutes: e.target.value })} />
            </label>
            <label className="text-sm text-slate-300">Free cancel before (hours)
              <input type="number" min={0} className={inputCls + " mt-1"} disabled={!canManage}
                value={rule.freeCancelHours} onChange={(e) => setRule({ ...rule, freeCancelHours: e.target.value })} />
            </label>
            <label className="text-sm text-slate-300">On attendance
              <select className={inputCls + " mt-1"} disabled={!canManage} value={rule.attendanceMode}
                onChange={(e) => setRule({ ...rule, attendanceMode: e.target.value })}>
                <option value="REFUND">Refund to original payment method</option>
                <option value="APPLY">Apply to final bill</option>
                <option value="CHOICE">Customer chooses</option>
              </select>
            </label>
          </div>
          <label className="mt-3 flex items-center gap-2 text-sm text-slate-200">
            <input type="checkbox" className="accent-[#d8b46a]" disabled={!canManage} checked={rule.firstBookingFree}
              onChange={(e) => setRule({ ...rule, firstBookingFree: e.target.checked })} />
            First booking free — deposit only from the 2nd booking
          </label>
          <label className="mt-2 flex items-center gap-2 text-sm text-slate-200">
            <input type="checkbox" className="accent-[#d8b46a]" disabled={!canManage} checked={rule.repeatNoShowRequired}
              onChange={(e) => setRule({ ...rule, repeatNoShowRequired: e.target.checked })} />
            Require deposit from repeat no-shows (even if deposit is normally off)
          </label>
          <div className="mt-4 rounded-xl border border-dashed border-[rgba(216,180,106,.45)] px-4 py-3 text-sm text-slate-200">
            <div className="text-xs font-bold uppercase tracking-wide text-[#e6c96a]">Customer message preview</div>
            <p className="mt-2">Your slot is confirmed by our team 🎉 To lock it in, please pay the RM{Number(rule.fixedRm) || 50} deposit within {Number(rule.payWithinMinutes) || 60} minutes: [payment link]. Cancel at least {Number(rule.freeCancelHours) || 24} hours before and it’s fully refunded. When you attend, it’s {rule.attendanceMode === "APPLY" ? "applied to your final bill" : rule.attendanceMode === "CHOICE" ? "refunded or applied to your bill — your choice" : "refunded to your original payment method"}.</p>
          </div>
          {!canManage && <p className="mt-2 text-xs text-slate-400">{s.ownerOnly}</p>}
          {canManage && (
            <button type="button" className={goldBtn + " mt-4"}
              disabled={submitDisabled({ busy, dirty: isDirty(ruleSaved, rule),
                valid: (rule.type !== "FIXED" || Number(rule.fixedRm) >= 1)
                  && (rule.type !== "PERCENT" || (Number(rule.percent) >= 1 && Number(rule.percent) <= 100))
                  && Number(rule.releaseHours) >= 1 && Number(rule.releaseHours) <= 72 })}
              onClick={() => run("rule", () => api("/api/payments/" + company + "/deposit-rule", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                  type: rule.type,
                  fixedRm: Number(rule.fixedRm) || undefined,
                  percent: Number(rule.percent) || undefined,
                  sendAfterConfirm: rule.sendAfterConfirm,
                  autoRefund24h: rule.autoRefund24h,
                  releaseUnpaid: rule.releaseUnpaid,
                  releaseHours: Number(rule.releaseHours),
                  payWithinMinutes: Number(rule.payWithinMinutes),
                  freeCancelHours: Number(rule.freeCancelHours),
                  attendanceMode: rule.attendanceMode,
                  firstBookingFree: rule.firstBookingFree,
                  repeatNoShowRequired: rule.repeatNoShowRequired
                })
              }), s.saveRule)}>
              {s.saveRule}
            </button>
          )}
        </section>
        </div>
        )}
      </div>

      <div className="grid gap-5 lg:grid-cols-2">
        <section className={cardCls}>
          <h2 className="text-lg text-slate-100">Deposit lifecycle</h2>
          <p className="mt-1 text-xs text-slate-400">Latest deposit booking — bot holds → team confirms → deposit link. The bot never takes money for an unconfirmed slot.</p>
          {(() => {
            const latest = payments.find((p: any) => p.kind === "DEPOSIT");
            if (!latest) return <p className="mt-4 text-sm text-slate-400">No deposit yet. Confirm a booking with the deposit rule on and the lifecycle appears here.</p>;
            const tag = latest.status === "PENDING" ? "AWAITING PAYMENT"
              : latest.status === "PAID" ? "PAID · HELD"
              : latest.status === "EXPIRED" ? "RELEASED"
              : latest.status === "REFUNDED" ? "REFUNDED"
              : latest.status === "APPLIED" ? "COMPLETED"
              : latest.status === "FORFEITED" ? "FORFEITED" : latest.status;
            return (
              <div className="mt-4">
                <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[rgba(216,180,106,.3)] bg-[rgba(6,11,22,.5)] px-4 py-3">
                  <div>
                    <div className="font-semibold text-slate-100">{latest.customerName || "Customer"} — {latest.title}</div>
                    <div className="text-xs text-slate-400">{rm(latest.amountRm)} · {when(latest.createdAt)}{latest.expiresAt && latest.status === "PENDING" ? " · pay by " + when(latest.expiresAt) : ""}</div>
                  </div>
                  <span className={"rounded-full px-2.5 py-1 text-xs font-bold " + statusChip(latest.status)}>{tag}</span>
                </div>
                <ol className="mt-3 list-decimal space-y-1 pl-5 text-sm text-slate-300">
                  <li>Booking request held by bot — pending team confirm</li>
                  <li>Team confirms → deposit link sent ({rule.payWithinMinutes} minutes to pay)</li>
                  <li>Customer pays → slot locked · unpaid → release countdown, then slot freed for the waitlist</li>
                  <li>Cancel &gt;{rule.freeCancelHours}h → refund · cancel &lt;{rule.freeCancelHours}h / no-show → forfeit</li>
                  <li>Attended → {rule.attendanceMode === "APPLY" ? "applied to final bill" : rule.attendanceMode === "CHOICE" ? "refund or apply — customer chooses" : "refunded"}</li>
                </ol>
              </div>
            );
          })()}
        </section>
        <section className={cardCls}>
          <h2 className="text-lg text-slate-100">Repeat no-show risk flag</h2>
          <p className="mt-1 text-xs text-slate-400">CRM deposit history, shown before staff confirm the next booking.</p>
          <div className="mt-3 space-y-2">
            {((data?.riskFlags || []) as any[]).length === 0 && <p className="text-sm text-slate-400">No booking history yet.</p>}
            {((data?.riskFlags || []) as any[]).slice(0, 8).map((row: any, i: number) => (
              <div key={i} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-700/60 px-3 py-2 text-sm">
                <span className="text-slate-200">{row.name} · {row.bookings} bookings · {row.noShows} no-shows{row.forfeited ? " · " + row.forfeited + " forfeited" : ""}{row.refunded ? " · " + row.refunded + " refunded" : ""}</span>
                <span className={"rounded-full px-2.5 py-1 text-xs font-bold " + (row.tone === "red" ? "bg-rose-500/20 text-rose-300" : row.tone === "green" ? "bg-emerald-500/20 text-emerald-300" : "bg-slate-700 text-slate-300")}>
                  {row.tone === "red" ? "⚠ " : ""}{row.level}
                </span>
              </div>
            ))}
          </div>
          <h3 className="mt-5 text-sm font-semibold text-slate-100">Customer messages</h3>
          <ul className="mt-2 space-y-2 text-sm text-slate-300">
            <li>✓ Paid &amp; held — “Deposit received, your slot is locked in.”</li>
            <li>⏰ Unpaid reminder — “Your slot is held for {rule.payWithinMinutes} minutes. Pay to keep it, or it will be released.”</li>
            <li>↩ Refund — “Thanks for coming / cancelling early. RM{Number(rule.fixedRm) || 50} is on its way back (3–5 working days).”</li>
            <li>✕ Forfeit — “We missed you. The deposit covers the reserved slot — reply to rebook.”</li>
          </ul>
        </section>
      </div>

      {showSetup && (
      <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setShowSetup(false)}>
      <section className={cardCls + " mt-10 w-full max-w-2xl"} role="dialog" aria-modal="true" aria-label={s.setupTitle} onClick={(e) => e.stopPropagation()}>
        <div className="flex flex-wrap items-center gap-3">
          <h2 className="text-lg text-slate-100">{s.setupTitle}</h2>
          <button type="button" className="ml-auto rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label="Close" onClick={() => setShowSetup(false)}>×</button>
          <span className={"rounded-full px-2.5 py-1 text-xs font-semibold " + (config.configured ? "bg-emerald-500/20 text-emerald-300" : "bg-amber-500/20 text-amber-300")}>
            {config.configured ? s.configured : s.notConfigured}
          </span>
        </div>
        <ul className="mt-3 space-y-1 text-sm text-slate-300">
          <li>{config.secretKeySet ? "✓ " + s.secretSet : "✗ " + s.secretMissing}</li>
          <li>{config.webhookSecretSet ? "✓ " + s.webhookSet : "✗ " + s.webhookMissing}</li>
        </ul>
        <div className="mt-3">
          <div className="text-xs text-slate-400">{s.webhookUrl}</div>
          <div className="mt-1 flex flex-wrap items-center gap-2">
            <code className="break-all rounded bg-slate-900 px-2 py-1 text-xs text-teal-200">{config.webhookUrl || ""}</code>
            <button type="button" className={ghostBtn} onClick={() => copyText(String(config.webhookUrl || ""), "webhook")}>
              {copied === "webhook" ? s.copied : s.copy}
            </button>
          </div>
        </div>
        <details className="mt-3 text-sm text-slate-300">
          <summary className="cursor-pointer text-[#f4e4b8]">{s.steps}</summary>
          <ol className="mt-2 list-decimal space-y-1 pl-5">
            {(config.setupSteps || []).map((step: string, i: number) => <li key={i}>{step}</li>)}
          </ol>
        </details>
        {!canManage && <p className="mt-3 text-xs text-slate-400">{s.ownerOnly}</p>}
        <div className="mt-4 grid gap-3 md:grid-cols-2">
          <label className="text-sm text-slate-300">{s.secretKey}
            <input type="password" autoComplete="off" className={inputCls + " mt-1"} value={secretKey}
              onChange={(e) => setSecretKey(e.target.value)} placeholder="sk_live_…" disabled={!canManage} />
          </label>
          <label className="text-sm text-slate-300">{s.webhookSecret}
            <input type="password" autoComplete="off" className={inputCls + " mt-1"} value={webhookSecret}
              onChange={(e) => setWebhookSecret(e.target.value)} placeholder="whsec_…" disabled={!canManage} />
          </label>
        </div>
        <div className="mt-3 flex flex-wrap items-end gap-4">
          <div>
            <div className="text-sm text-slate-300">{s.methods}</div>
            <div className="mt-1 flex gap-3">
              {PAYMENT_METHODS.map((method) => (
                <label key={method} className="flex items-center gap-1.5 text-sm text-slate-200">
                  <input type="checkbox" checked={methods.indexOf(method) >= 0} disabled={!canManage || method === "card"}
                    onChange={(e) => setMethods(e.target.checked ? [...methods, method] : methods.filter((m) => m !== method))} />
                  {methodLabel(method)}
                </label>
              ))}
            </div>
          </div>
        </div>
        <p className="mt-2 text-xs text-slate-500">{s.methodsNote}</p>
        {canManage && (
          <div className="mt-4 flex flex-wrap gap-2">
            <button type="button" className={goldBtn}
              disabled={submitDisabled({ busy, dirty: isDirty(setupSaved, { secretKey, webhookSecret, methods: methods.slice().sort(), depositPercent }),
                valid: methods.indexOf("card") >= 0
                  && (!secretKey.trim() || /^sk_(live|test)_/.test(secretKey.trim()))
                  && (!webhookSecret.trim() || /^whsec_/.test(webhookSecret.trim())) })}
              onClick={() => run("setup", async () => {
                await api("/api/payments/" + company + "/config", {
                  method: "POST",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ secretKey, webhookSecret, methods, depositPercent: Number(depositPercent) })
                });
                setSecretKey("");
                setWebhookSecret("");
              }, s.configured)}>
              {s.saveSetup}
            </button>
            {(config.secretKeySet || config.webhookSecretSet) && (
              <button type="button" className={ghostBtn} disabled={busy !== ""}
                onClick={() => run("clear", () => api("/api/payments/" + company + "/config/clear", { method: "POST" }))}>
                {s.clearSetup}
              </button>
            )}
          </div>
        )}
      </section>
      </div>
      )}

      </>)}
      {showCreate && (
      <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/60 p-4" onClick={() => setShowCreate(false)}>
      <section className={cardCls + " mt-10 w-full max-w-2xl"} role="dialog" aria-modal="true" aria-label={s.createTitle} onClick={(e) => e.stopPropagation()}>
        <div className="flex items-center gap-3">
          <h2 className="text-lg text-slate-100">{s.createTitle}</h2>
          <button type="button" className="ml-auto rounded bg-slate-800 px-2 py-1 text-sm text-slate-200" aria-label="Close" onClick={() => setShowCreate(false)}>×</button>
        </div>
        {(initialLoading || createLoading) && leads.length === 0 && bookings.length === 0 && promos.length === 0 && campaigns.length === 0 ? (
          <SkeletonRows count={3} className="mt-3" />
        ) : (<>
        <div className="mt-3 grid gap-3 md:grid-cols-3">
          <label className="text-sm text-slate-300">{s.customer}
            <select className={inputCls + " mt-1"} value={leadId} onChange={(e) => setLeadId(e.target.value)}>
              <option value="">{s.noCustomer}</option>
              {leads.filter((lead) => lead.id).map((lead) => (
                <option key={lead.id} value={lead.id}>{(lead.name || lead.contact || lead.waUser) + (lead.interest ? " · " + lead.interest : "")}</option>
              ))}
            </select>
          </label>
          <label className="text-sm text-slate-300">{s.linkTo}
            <select className={inputCls + " mt-1"} value={linkKind} onChange={(e) => { setLinkKind(e.target.value); setLinkId(""); }}>
              <option value="general">{s.general}</option>
              <option value="booking">{s.booking}</option>
              <option value="promo">{s.promo}</option>
              <option value="campaign">{s.campaign}</option>
            </select>
          </label>
          {linkKind !== "general" && (
            <label className="text-sm text-slate-300">{linkKind === "booking" ? s.booking : linkKind === "promo" ? s.promo : s.campaign}
              <select className={inputCls + " mt-1"} value={linkId} onChange={(e) => setLinkId(e.target.value)}>
                <option value="">—</option>
                {linkOptions.map((row: any) => (
                  <option key={row.id} value={row.id}>
                    {row.title || row.name || row.treatment || ("#" + row.id)}
                    {row.customerName ? " · " + row.customerName : row.name && row.treatment ? " · " + row.name : ""}
                    {row.status ? " · " + row.status : ""}
                  </option>
                ))}
              </select>
            </label>
          )}
          <label className="text-sm text-slate-300">{s.kind}
            <select className={inputCls + " mt-1"} value={kind} onChange={(e) => setKind(e.target.value)}>
              <option value="DEPOSIT">{s.deposit}</option>
              <option value="FULL">{s.full}</option>
            </select>
          </label>
          <label className="text-sm text-slate-300">{s.total}
            <input type="number" min={0} step="0.01" className={inputCls + " mt-1"} value={totalRm} onChange={(e) => applyTotal(e.target.value)} />
          </label>
          <label className="text-sm text-slate-300">{s.amount}
            <input type="number" min={1} step="0.01" className={inputCls + " mt-1"} value={amountRm} onChange={(e) => setAmountRm(e.target.value)} />
          </label>
          <label className="text-sm text-slate-300 md:col-span-2">{s.itemTitle}
            <input className={inputCls + " mt-1"} value={title} onChange={(e) => setTitle(e.target.value)} />
          </label>
        </div>
        <p className="mt-2 text-xs text-slate-500">{s.approveNote}</p>
        <button type="button" className={goldBtn + " mt-3"}
          disabled={submitDisabled({ busy, dirty: isDirty({ leadId: "", linkKind: "general", linkId: "", kind: "DEPOSIT", totalRm: "", amountRm: "", title: "" },
              { leadId, linkKind, linkId, kind, totalRm, amountRm, title }),
            valid: Number(amountRm) >= 1 && (linkKind === "general" || !!linkId) })}
          onClick={() => run("create", async () => {
            const body: any = { kind, amountRm: Number(amountRm), title: title || undefined };
            if (totalRm) body.totalRm = Number(totalRm);
            if (leadId) body.leadId = Number(leadId);
            if (linkKind === "booking" && linkId) body.bookingId = Number(linkId);
            if (linkKind === "promo" && linkId) body.promotionId = Number(linkId);
            if (linkKind === "campaign" && linkId) body.campaignId = Number(linkId);
            const created = await api("/api/payments/" + company, {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify(body)
            });
            if (created.checkoutUrl) copyText(created.checkoutUrl, "created");
          }, s.copied)}>
          {busy === "create" ? s.creating : s.create}
        </button>
        </>)}
      </section>
      </div>
      )}
    </div>
  );
}
