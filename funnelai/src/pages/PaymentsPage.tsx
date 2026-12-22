import { useEffect, useRef, useState } from "react";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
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

export function PaymentsPage({ company, lang }: { company: string; lang: Lang }) {
  const s = paymentsCopy(lang);
  const [data, setData] = useState<any>(null);
  const [leads, setLeads] = useState<any[]>([]);
  const [bookings, setBookings] = useState<any[]>([]);
  const [promos, setPromos] = useState<any[]>([]);
  const [campaigns, setCampaigns] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const [copied, setCopied] = useState("");
  // setup form (write-only secrets)
  const [secretKey, setSecretKey] = useState("");
  const [webhookSecret, setWebhookSecret] = useState("");
  const [methods, setMethods] = useState<string[]>(["card", "fpx", "grabpay"]);
  const [depositPercent, setDepositPercent] = useState("30");
  // create form
  const [leadId, setLeadId] = useState("");
  const [linkKind, setLinkKind] = useState("general");
  const [linkId, setLinkId] = useState("");
  const [kind, setKind] = useState("DEPOSIT");
  const [totalRm, setTotalRm] = useState("");
  const [amountRm, setAmountRm] = useState("");
  const [title, setTitle] = useState("");
  const [refundAmounts, setRefundAmounts] = useState<Record<string, string>>({});
  const [setupSaved, setSetupSaved] = useState<any>(null);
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
    return out;
  }

  useEffect(() => {
    setError("");
    load().catch((e: any) => setError(e.message || s.loadError));
    api("/api/leads/" + company).then((d: any) => setLeads(d.leads || [])).catch(() => setLeads([]));
    api("/api/bookings/" + company).then((d: any) => setBookings(d.bookings || [])).catch(() => setBookings([]));
    api("/api/promotions/" + company).then((d: any) => setPromos(d.promotions || [])).catch(() => setPromos([]));
    api("/api/campaigns/" + company).then((d: any) => setCampaigns(d.campaigns || [])).catch(() => setCampaigns([]));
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

  const linkOptions = linkKind === "booking" ? bookings : linkKind === "promo" ? promos : linkKind === "campaign" ? campaigns : [];

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="text-2xl font-semibold text-[#f4e4b8]">{s.title}</h1>
        <p className="mt-1 max-w-3xl text-sm text-slate-400">{s.subtitle}</p>
      </div>
      {paidBanner && <p className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-200">{s.paidBanner}</p>}
      {cancelledBanner && <p className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm text-amber-200">{s.cancelledBanner}</p>}
      {config.mockPayment && <p className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm text-amber-200">{s.mockBanner}</p>}
      {error && <p className="rounded-xl border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-200">{error}</p>}
      {note && <p className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-200">{note}</p>}

      <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        {[
          [s.revenueMonth, revenue.monthRm],
          [s.revenueToday, revenue.todayRm],
          [s.revenueTotal, revenue.totalRm],
          [s.pending, revenue.pendingRm]
        ].map(([label, value]) => (
          <div key={String(label)} className={cardCls}>
            <div className="text-xs uppercase tracking-wide text-slate-400">{label}</div>
            <div className="mt-1 text-2xl font-semibold text-[#f4e4b8]">{rm(value)}</div>
          </div>
        ))}
      </div>
      <p className="-mt-2 text-xs text-slate-500">{s.netNote}</p>

      <section className={cardCls}>
        <div className="flex flex-wrap items-center gap-3">
          <h2 className="text-lg text-slate-100">{s.setupTitle}</h2>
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
          <label className="text-sm text-slate-300">{s.depositPercent}
            <input type="number" min={1} max={100} className={inputCls + " mt-1 w-24"} value={depositPercent}
              onChange={(e) => setDepositPercent(e.target.value)} disabled={!canManage} />
          </label>
        </div>
        <p className="mt-2 text-xs text-slate-500">{s.methodsNote}</p>
        {canManage && (
          <div className="mt-4 flex flex-wrap gap-2">
            <button type="button" className={goldBtn}
              disabled={submitDisabled({ busy, dirty: isDirty(setupSaved, { secretKey, webhookSecret, methods: methods.slice().sort(), depositPercent }),
                valid: methods.indexOf("card") >= 0 && Number(depositPercent) >= 1 && Number(depositPercent) <= 100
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

      <section className={cardCls}>
        <h2 className="text-lg text-slate-100">{s.createTitle}</h2>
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
      </section>

      <section className={cardCls}>
        <h2 className="text-lg text-slate-100">{s.listTitle}</h2>
        {payments.length === 0 ? (
          <p className="mt-2 text-sm text-slate-400">{s.empty}</p>
        ) : (
          <div className="mt-3 space-y-3">
            {payments.map((p: any) => (
              <div key={p.id} className="rounded-xl border border-slate-700/70 bg-slate-950/40 p-4">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-semibold text-slate-100">{p.title}</span>
                  <span className="rounded-full bg-slate-800 px-2 py-0.5 text-xs text-slate-300">
                    {p.kind === "DEPOSIT" ? s.deposit : s.full} · {p.purpose}
                  </span>
                  <span className={"rounded-full px-2 py-0.5 text-xs font-semibold " + (p.status === "PAID" ? "bg-emerald-500/20 text-emerald-300" : p.status === "PENDING" ? "bg-amber-500/20 text-amber-300" : "bg-slate-700 text-slate-300")}>
                    {statusLabel(p.status, lang)}
                  </span>
                  {p.mock && <span className="rounded-full bg-amber-500/20 px-2 py-0.5 text-xs text-amber-300">{s.mockTag}</span>}
                  <span className="ml-auto text-lg font-semibold text-[#f4e4b8]">{rm(p.amountRm)}</span>
                </div>
                <div className="mt-1 text-xs text-slate-400">
                  {[p.customerName, p.approvedBy ? s.approvedBy + " " + p.approvedBy : "",
                    p.totalRm ? s.total + " " + rm(p.totalRm) : "",
                    Number(p.refundedRm) > 0 ? s.refunded + " " + rm(p.refundedRm) : "",
                    p.paymentMethodType ? s.method + " " + methodLabel(p.paymentMethodType) : "",
                    p.paidAt ? s.paidAt + " " + when(p.paidAt) : p.expiresAt ? s.expires + " " + when(p.expiresAt) : ""]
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
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
