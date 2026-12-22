import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import {
  MARKET_CATEGORIES, MARKET_LANGUAGES, availabilityLabel, categoryLabel,
  expertStatusLabel, languageLabel, marketCopy, payoutLabel, rateText, rm,
  statusLabel, type MarketCopy
} from "../lib/marketplace";
import type { Lang } from "../lib/types";

export const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
export const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
export const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
export const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";
export const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

export function Chip({ children }: { children: any }) {
  return <span className="rounded-full border border-[rgba(216,180,106,.35)] bg-slate-900 px-2 py-0.5 text-[11px] text-[#f1dba4]">{children}</span>;
}

export function fmtDate(value: any): string {
  if (!value) return "—";
  const d = new Date(value);
  return isNaN(d.getTime()) ? String(value) : d.toLocaleString();
}

export function JobMoney({ copy, job }: { copy: MarketCopy; job: any }) {
  if (!job.quoteSen) return null;
  return (
    <div className="mt-2 grid grid-cols-2 gap-2 text-xs text-slate-300 md:grid-cols-3">
      <div>{copy.quote}: <b className="text-[#f1dba4]">{rm(job.quoteSen)}</b></div>
      <div>{copy.deposit} ({job.depositPercent}%): {rm(job.depositSen)}{job.depositPaidAt ? " ✓" : ""}</div>
      <div>{copy.balance}: {rm(job.balanceSen)}{job.balancePaidAt ? " ✓" : ""}</div>
      <div>{copy.commission} ({job.commissionPercent}%): {rm(job.commissionSen)}</div>
      <div>{copy.expertNet}: {rm(job.expertNetSen)}</div>
      <div>{copy.payout}: {payoutLabel(copy, job.payoutStatus)}{job.payoutRef ? " · " + job.payoutRef : ""}</div>
    </div>
  );
}

export function MessageThread({ copy, messages }: { copy: MarketCopy; messages: any[] }) {
  return (
    <div className="mt-3 space-y-2">
      {(messages || []).map((m: any) => (
        <div key={m.id} className={"rounded-xl p-3 text-sm " + (m.senderType === "SYSTEM"
          ? "border border-[rgba(216,180,106,.25)] bg-slate-950 text-slate-300"
          : "bg-slate-900 text-slate-100")}>
          <div className="text-[11px] text-slate-500">
            {m.senderLabel || m.senderType} · {fmtDate(m.createdAt)}
            {m.deliverable ? " · " + copy.deliverable : ""}
          </div>
          <div className="mt-1 whitespace-pre-wrap">{m.body}</div>
          {m.attachmentUrl && (
            <a className="mt-1 block text-xs text-[#f1dba4] underline" href={m.attachmentUrl} target="_blank" rel="noreferrer">
              {m.attachmentUrl}
            </a>
          )}
        </div>
      ))}
    </div>
  );
}

type Tab = "browse" | "jobs" | "admin";

export function Marketplace({ company, lang, siteSuperuser }:
  { company: string; lang: Lang; siteSuperuser: boolean }) {
  const copy = marketCopy(lang);
  const [tab, setTab] = useState<Tab>("browse");
  const [data, setData] = useState<any>(null);
  const [jobs, setJobs] = useState<any[]>([]);
  const [admin, setAdmin] = useState<any>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const busyRef = useRef("");
  const [q, setQ] = useState("");
  const [category, setCategory] = useState("");
  const [language, setLanguage] = useState("");
  const [availableOnly, setAvailableOnly] = useState(false);
  const [sort, setSort] = useState("rating");
  const [detail, setDetail] = useState<any>(null);
  const [hireForm, setHireForm] = useState<any>({ title: "", brief: "", budgetRm: "", deadline: "" });
  const [openJob, setOpenJob] = useState<any>(null);
  const [msgText, setMsgText] = useState("");
  const [reviewForm, setReviewForm] = useState<any>({ rating: 5, text: "" });
  const [disputeText, setDisputeText] = useState("");
  const [adminNotes, setAdminNotes] = useState<Record<string, string>>({});
  const [configForm, setConfigForm] = useState<any>({ commissionPercent: 15, depositPercent: 50 });
  const [payoutRefs, setPayoutRefs] = useState<Record<string, string>>({});
  const [revealed, setRevealed] = useState<Record<string, any>>({});
  const [disputeForms, setDisputeForms] = useState<Record<string, any>>({});

  function run(key: string, fn: () => Promise<void>) {
    if (busyRef.current) return;
    busyRef.current = key;
    setBusy(key);
    setError("");
    fn().catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => { busyRef.current = ""; setBusy(""); });
  }

  async function loadBrowse() {
    const params = new URLSearchParams();
    if (q.trim()) params.set("q", q.trim());
    if (category) params.set("category", category);
    if (language) params.set("language", language);
    if (availableOnly) params.set("availableOnly", "true");
    params.set("sort", sort);
    setData(await api("/api/marketplace/" + company + "?" + params.toString()));
  }
  async function loadJobs() {
    const res = await api("/api/marketplace/" + company + "/jobs");
    setJobs(res.jobs || []);
  }
  async function loadAdmin() {
    const res = await api("/api/marketplace/admin/overview");
    setAdmin(res);
    if (res.config) {
      setConfigForm({
        commissionPercent: res.config.commissionPercent,
        depositPercent: res.config.depositPercent
      });
    }
  }
  async function refresh() {
    await loadBrowse();
    await loadJobs();
    if (siteSuperuser) await loadAdmin();
  }

  useEffect(() => {
    refresh().catch((err) => setError(err instanceof Error ? err.message : String(err)));
    // Stripe return: confirm server-side, never trust the browser claim alone.
    const params = new URLSearchParams(window.location.search);
    const sessionId = params.get("session_id");
    if (params.get("marketPaid") && sessionId) {
      api("/api/marketplace/confirm-payment", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, sessionId })
      }).then(() => { setNote(copy.paidNote); setTab("jobs"); return refresh(); })
        .catch((err) => setError(err instanceof Error ? err.message : String(err)));
      window.history.replaceState({}, "", window.location.pathname + "?page=market");
    } else if (params.get("marketCancelled")) {
      setNote(copy.cancelledNote);
      window.history.replaceState({}, "", window.location.pathname + "?page=market");
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      loadBrowse().catch((err) => setError(err instanceof Error ? err.message : String(err)));
    }, 300);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q, category, language, availableOnly, sort]);

  async function post(path: string, body: any) {
    return api(path, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ tenantCode: company, ...body })
    });
  }

  function openExpert(expert: any) {
    run("detail:" + expert.id, async () => {
      setDetail(await api("/api/marketplace/" + company + "/experts/" + expert.id));
      setHireForm({ title: "", brief: "", budgetRm: "", deadline: "" });
    });
  }

  function openJobDetail(job: any) {
    run("job:" + job.id, async () => {
      setOpenJob(await api("/api/marketplace/" + company + "/jobs/" + job.id));
      setMsgText("");
      setDisputeText("");
    });
  }

  function jobAction(job: any, action: string, body: any, after?: (res: any) => void) {
    run(action + ":" + job.id, async () => {
      const res = await post("/api/marketplace/jobs/" + job.id + "/" + action, body || {});
      if (res && res.checkoutUrl) {
        window.location.href = res.checkoutUrl;
        return;
      }
      if (res && res.mockPayment) setNote(copy.mockNote);
      if (after) after(res);
      await refresh();
      if (openJob && openJob.id === job.id) {
        setOpenJob(await api("/api/marketplace/" + company + "/jobs/" + job.id));
      }
    });
  }

  const experts = (data && data.experts) || [];

  return (
    <section>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{copy.title}</h1>
      <p className="mt-2 max-w-3xl text-sm text-slate-400">{copy.sub}</p>
      <p className="mt-1 text-xs text-slate-500">
        <a className="text-[#f1dba4] underline" href="/expert" target="_blank" rel="noreferrer">{copy.becomeExpert}</a>
        {data ? " · " + copy.commission + " " + data.commissionPercent + "% · " + copy.deposit + " " + data.depositPercent + "%" : ""}
      </p>

      <div className="mt-4 flex flex-wrap gap-2">
        {(["browse", "jobs"] as Tab[]).concat(siteSuperuser ? ["admin" as Tab] : []).map((id) => (
          <button key={id} type="button" onClick={() => setTab(id)}
            className={"rounded-full px-4 py-2 text-sm font-semibold " + (tab === id
              ? "bg-gold-grad text-[#1a1206] shadow-gold"
              : "border border-slate-600 text-slate-200 " + hoverSlate)}>
            {id === "browse" ? copy.tabBrowse : id === "jobs" ? copy.tabJobs + " (" + jobs.length + ")" : copy.tabAdmin}
          </button>
        ))}
      </div>

      {note && <p className="mt-3 rounded-xl border border-emerald-500/40 bg-emerald-950/30 p-3 text-sm text-emerald-200">{note}</p>}
      {error && <p className="mt-3 rounded-xl border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-200">{error}</p>}

      {tab === "browse" && (
        <>
          <div className="mt-4 grid gap-2 md:grid-cols-5">
            <input className={inputCls + " md:col-span-2"} placeholder={copy.search}
              value={q} onChange={(e) => setQ(e.target.value)} />
            <select className={inputCls} value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="">{copy.allCategories}</option>
              {MARKET_CATEGORIES.map((c) => <option key={c} value={c}>{categoryLabel(copy, c)}</option>)}
            </select>
            <select className={inputCls} value={language} onChange={(e) => setLanguage(e.target.value)}>
              <option value="">{copy.allLanguages}</option>
              {MARKET_LANGUAGES.map((l) => <option key={l} value={l}>{languageLabel(copy, l)}</option>)}
            </select>
            <select className={inputCls} value={sort} onChange={(e) => setSort(e.target.value)}>
              <option value="rating">{copy.sortRating}</option>
              <option value="rate-low">{copy.sortRateLow}</option>
              <option value="rate-high">{copy.sortRateHigh}</option>
              <option value="newest">{copy.sortNewest}</option>
            </select>
          </div>
          <label className="mt-2 flex items-center gap-2 text-sm text-slate-300">
            <input type="checkbox" checked={availableOnly}
              onChange={(e) => setAvailableOnly(e.target.checked)} />
            {copy.availableOnly}
          </label>

          {!data && <p className="mt-4 text-sm text-slate-400">{copy.loading}</p>}
          {data && experts.length === 0 && (
            <div className={cardCls + " mt-4 text-sm text-slate-300"}>{copy.noExperts}</div>
          )}
          <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3">
            {experts.map((expert: any) => (
              <article key={expert.id} className={cardCls}>
                <div className="flex items-start gap-3">
                  {expert.avatarUrl
                    ? <img src={expert.avatarUrl} alt="" className="h-12 w-12 rounded-full object-cover" />
                    : <div className="flex h-12 w-12 items-center justify-center rounded-full bg-gold-grad text-lg font-bold text-[#1a1206]">
                        {(expert.name || "?").slice(0, 1)}
                      </div>}
                  <div className="min-w-0">
                    <div className="truncate text-lg text-[#f4eee2]">{expert.name}</div>
                    <div className="text-sm text-slate-400">{expert.headline}</div>
                  </div>
                </div>
                <div className="mt-2 flex flex-wrap gap-1">
                  <Chip>{availabilityLabel(copy, expert.availability)}</Chip>
                  {expert.kycVerified && <Chip>{copy.kycVerified}</Chip>}
                  {expert.remote && <Chip>{copy.remote}</Chip>}
                  {expert.location && <Chip>{expert.location}</Chip>}
                </div>
                <div className="mt-2 text-sm text-slate-200">
                  {rateText(copy, expert)}
                  {" · "}{expert.ratingCount > 0
                    ? copy.rating + " " + expert.rating + " (" + expert.ratingCount + ") · " + expert.completedJobs + " " + copy.jobsDone
                    : copy.newExpert}
                </div>
                <div className="mt-2 flex flex-wrap gap-1">
                  {(expert.skills || []).slice(0, 6).map((s: string) => <Chip key={s}>{s}</Chip>)}
                </div>
                <div className="mt-2 text-xs text-slate-500">
                  {(expert.categories || []).map((c: string) => categoryLabel(copy, c)).join(" · ")}
                  {" · "}{(expert.languages || []).map((l: string) => languageLabel(copy, l)).join(" · ")}
                </div>
                <div className="mt-1 text-xs text-slate-500">{copy.contactMasked}</div>
                <button type="button" className={goldBtn + " mt-3 w-full"}
                  disabled={busy !== ""} onClick={() => openExpert(expert)}>
                  {copy.viewProfile} · {copy.hire}
                </button>
              </article>
            ))}
          </div>
        </>
      )}

      {tab === "jobs" && (
        <div className="mt-4 space-y-3">
          {jobs.length === 0 && <div className={cardCls + " text-sm text-slate-300"}>{copy.noJobs}</div>}
          {jobs.map((job: any) => (
            <article key={job.id} className={cardCls}>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="text-lg text-[#f4eee2]">{job.title}</div>
                  <div className="text-sm text-slate-400">{job.expertName} · {job.expertHeadline}</div>
                </div>
                <Chip>{statusLabel(copy, job.status)}</Chip>
              </div>
              <JobMoney copy={copy} job={job} />
              <div className="mt-3 flex flex-wrap gap-2">
                <button type="button" className={ghostBtn} disabled={busy !== ""}
                  onClick={() => openJobDetail(job)}>{copy.messages}</button>
                {job.status === "QUOTED" && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "accept", {})}>{copy.acceptQuote}</button>
                )}
                {job.status === "ACCEPTED" && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "pay", { kind: "DEPOSIT" })}>
                    {copy.payDeposit} {rm(job.depositSen)}
                  </button>
                )}
                {(job.status === "DELIVERED" || job.status === "CONFIRMED")
                  && !job.balancePaidAt && job.balanceSen > 0 && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "pay", { kind: "BALANCE" })}>
                    {copy.payBalance} {rm(job.balanceSen)}
                  </button>
                )}
                {job.status === "DELIVERED" && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "confirm", {})}>{copy.confirmDelivery}</button>
                )}
                {!job.depositPaidAt && ["REQUESTED", "QUOTED", "ACCEPTED"].indexOf(job.status) >= 0 && (
                  <button type="button" className={ghostBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "cancel", {})}>{copy.cancelJob}</button>
                )}
              </div>
            </article>
          ))}
        </div>
      )}

      {tab === "admin" && siteSuperuser && admin && (
        <div className="mt-4 space-y-4">
          <div className={cardCls}>
            <div className="flex flex-wrap gap-4 text-sm text-slate-200">
              <span><b className="text-[#f1dba4]">{admin.pendingExperts}</b> {copy.pendingExperts}</span>
              <span><b className="text-[#f1dba4]">{admin.approvedExperts}</b> {copy.approvedExperts}</span>
              <span>{copy.payoutDueTotal}: <b className="text-[#f1dba4]">{rm(admin.payoutDueSen)}</b></span>
            </div>
            <div className="mt-3 grid gap-2 md:grid-cols-3">
              <label className="text-xs text-slate-400">{copy.commissionPercent}
                <input type="number" min={0} max={50} className={inputCls}
                  value={configForm.commissionPercent}
                  onChange={(e) => setConfigForm({ ...configForm, commissionPercent: e.target.value })} />
              </label>
              <label className="text-xs text-slate-400">{copy.depositPercent}
                <input type="number" min={1} max={100} className={inputCls}
                  value={configForm.depositPercent}
                  onChange={(e) => setConfigForm({ ...configForm, depositPercent: e.target.value })} />
              </label>
              <div className="flex items-end">
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => run("config", async () => {
                    await api("/api/marketplace/admin/config", {
                      method: "PUT",
                      headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({
                        commissionPercent: Number(configForm.commissionPercent),
                        depositPercent: Number(configForm.depositPercent)
                      })
                    });
                    setNote(copy.configSaved);
                    await refresh();
                  })}>{copy.saveConfig}</button>
              </div>
            </div>
          </div>

          <h2 className="text-xl text-[#f4eee2]">{copy.adminQueue}</h2>
          {(admin.experts || []).map((expert: any) => (
            <article key={expert.id} className={cardCls}>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="text-lg text-[#f4eee2]">{expert.name} · {expert.headline}</div>
                  <div className="text-xs text-slate-400">
                    {expert.email} · {expert.emailVerified ? copy.emailVerified : copy.emailNotVerified}
                    {" · "}{copy.kyc}: {expert.kycStatus}
                    {expert.kycDocType ? " (" + expert.kycDocType + ")" : ""}
                    {expert.kycDocRef ? " · " + expert.kycDocRef : ""}
                  </div>
                  <div className="text-xs text-slate-400">
                    {(expert.categories || []).map((c: string) => categoryLabel(copy, c)).join(" · ")}
                    {" · "}{(expert.skills || []).join(", ")}
                    {" · "}{rateText(copy, expert)}
                  </div>
                  {expert.bio && <p className="mt-1 text-sm text-slate-300">{expert.bio}</p>}
                  <div className="text-xs text-slate-500">
                    {(expert.portfolioUrls || []).map((u: string) => (
                      <a key={u} className="mr-2 text-[#f1dba4] underline" href={u} target="_blank" rel="noreferrer">{u}</a>
                    ))}
                  </div>
                  <div className="text-xs text-slate-400">
                    {expert.payoutBank || "—"} · {expert.payoutName || "—"} · {expert.payoutAccountMasked || "—"}
                    {revealed[expert.id] ? " · " + revealed[expert.id].payoutAccount : ""}
                  </div>
                  {expert.adminNote && <div className="text-xs text-amber-200">{expert.adminNote}</div>}
                </div>
                <Chip>{expertStatusLabel(copy, expert.status)}</Chip>
              </div>
              <input className={inputCls + " mt-3"} placeholder={copy.adminNote}
                value={adminNotes[expert.id] || ""}
                onChange={(e) => setAdminNotes({ ...adminNotes, [expert.id]: e.target.value })} />
              <div className="mt-2 flex flex-wrap gap-2">
                {["approve", "request-info", "reject", "suspend", "reinstate"].map((action) => (
                  <button key={action} type="button"
                    className={action === "approve" ? goldBtn : ghostBtn}
                    disabled={busy !== ""}
                    onClick={() => run("admin:" + action + ":" + expert.id, async () => {
                      await post("/api/marketplace/admin/experts/" + expert.id + "/" + action,
                        { note: adminNotes[expert.id] || "" });
                      await refresh();
                    })}>
                    {action === "approve" ? copy.approve
                      : action === "reject" ? copy.reject
                      : action === "request-info" ? copy.requestInfo
                      : action === "suspend" ? copy.suspend : copy.reinstate}
                  </button>
                ))}
                <button type="button" className={ghostBtn} disabled={busy !== ""}
                  onClick={() => run("reveal:" + expert.id, async () => {
                    const res = await post("/api/marketplace/admin/experts/" + expert.id + "/reveal-payout", {});
                    setRevealed({ ...revealed, [expert.id]: res });
                  })}>{copy.revealPayout}</button>
              </div>
            </article>
          ))}

          <h2 className="text-xl text-[#f4eee2]">{copy.adminJobs}</h2>
          {(admin.jobs || []).map((job: any) => (
            <article key={job.id} className={cardCls}>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="text-lg text-[#f4eee2]">{job.title}</div>
                  <div className="text-sm text-slate-400">{job.tenantCode} → {job.expertName}</div>
                </div>
                <Chip>{statusLabel(copy, job.status)}</Chip>
              </div>
              <JobMoney copy={copy} job={job} />
              {job.disputeReason && (
                <p className="mt-2 text-sm text-amber-200">{copy.dispute}: {job.disputeReason}</p>
              )}
              <div className="mt-3 flex flex-wrap items-end gap-2">
                {job.payoutStatus === "DUE" && (
                  <>
                    <input className={inputCls + " max-w-xs"} placeholder={copy.payoutRef}
                      value={payoutRefs[job.id] || ""}
                      onChange={(e) => setPayoutRefs({ ...payoutRefs, [job.id]: e.target.value })} />
                    <button type="button" className={goldBtn} disabled={busy !== ""}
                      onClick={() => run("payout:" + job.id, async () => {
                        await post("/api/marketplace/admin/jobs/" + job.id + "/payout",
                          { reference: payoutRefs[job.id] || "" });
                        await refresh();
                      })}>{copy.markPayout} {rm(job.expertNetSen)}</button>
                  </>
                )}
              </div>
              {job.status === "DISPUTED" && (
                <div className="mt-3 grid gap-2 md:grid-cols-3">
                  <select className={inputCls}
                    value={(disputeForms[job.id] || {}).outcome || "resume"}
                    onChange={(e) => setDisputeForms({
                      ...disputeForms,
                      [job.id]: { ...(disputeForms[job.id] || {}), outcome: e.target.value }
                    })}>
                    <option value="resume">{copy.outcomeResume}</option>
                    <option value="release">{copy.outcomeRelease}</option>
                    <option value="refund">{copy.outcomeRefund}</option>
                  </select>
                  <input className={inputCls} placeholder={copy.disputeDecision}
                    value={(disputeForms[job.id] || {}).decision || ""}
                    onChange={(e) => setDisputeForms({
                      ...disputeForms,
                      [job.id]: { ...(disputeForms[job.id] || {}), decision: e.target.value }
                    })} />
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => run("dispute:" + job.id, async () => {
                      const form = disputeForms[job.id] || {};
                      await post("/api/marketplace/admin/jobs/" + job.id + "/resolve-dispute", {
                        outcome: form.outcome || "resume",
                        decision: form.decision || ""
                      });
                      await refresh();
                    })}>{copy.resolveDispute}</button>
                </div>
              )}
            </article>
          ))}
        </div>
      )}

      {detail && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/70 p-4"
          onClick={() => setDetail(null)}>
          <div className={cardCls + " mt-8 w-full max-w-2xl"} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-2xl text-[#f4eee2]">{detail.name}</div>
                <div className="text-sm text-slate-400">{detail.headline}</div>
              </div>
              <button type="button" className={ghostBtn} onClick={() => setDetail(null)}>× {copy.close}</button>
            </div>
            <div className="mt-2 flex flex-wrap gap-1">
              <Chip>{availabilityLabel(copy, detail.availability)}</Chip>
              {detail.kycVerified && <Chip>{copy.kycVerified}</Chip>}
              {detail.remote && <Chip>{copy.remote}</Chip>}
              {detail.location && <Chip>{detail.location}</Chip>}
            </div>
            <div className="mt-2 text-sm text-slate-200">
              {rateText(copy, detail)} · {detail.ratingCount > 0
                ? copy.rating + " " + detail.rating + " (" + detail.ratingCount + ")"
                : copy.newExpert}
            </div>
            {detail.bio && <p className="mt-2 whitespace-pre-wrap text-sm text-slate-300">{detail.bio}</p>}
            <div className="mt-3 text-xs font-semibold text-[#f1dba4]">{copy.skills}</div>
            <div className="mt-1 flex flex-wrap gap-1">
              {(detail.skills || []).map((s: string) => <Chip key={s}>{s}</Chip>)}
            </div>
            <div className="mt-3 text-xs font-semibold text-[#f1dba4]">{copy.languages}</div>
            <div className="text-sm text-slate-300">
              {(detail.languages || []).map((l: string) => languageLabel(copy, l)).join(" · ")}
            </div>
            {(detail.portfolioUrls || []).length > 0 && (
              <>
                <div className="mt-3 text-xs font-semibold text-[#f1dba4]">{copy.portfolio}</div>
                {(detail.portfolioUrls || []).map((u: string) => (
                  <a key={u} className="block text-sm text-[#f1dba4] underline" href={u} target="_blank" rel="noreferrer">{u}</a>
                ))}
              </>
            )}
            <div className="mt-3 text-xs text-slate-500">{copy.contactMasked}</div>
            <div className="mt-4 text-xs font-semibold text-[#f1dba4]">{copy.reviews}</div>
            {(detail.reviews || []).length === 0 && <p className="text-sm text-slate-500">{copy.noReviews}</p>}
            {(detail.reviews || []).map((r: any, i: number) => (
              <p key={i} className="mt-1 text-sm text-slate-300">★ {r.rating} — {r.text}</p>
            ))}
            <div className="mt-5 border-t border-slate-800 pt-4">
              <div className="text-lg text-[#f4eee2]">{copy.hire} {detail.name}</div>
              <label className={labelCls + " mt-3"}>{copy.hireTitle}</label>
              <input className={inputCls} value={hireForm.title}
                onChange={(e) => setHireForm({ ...hireForm, title: e.target.value })} />
              <label className={labelCls + " mt-3"}>{copy.hireBrief}</label>
              <textarea className={inputCls} rows={4} value={hireForm.brief}
                onChange={(e) => setHireForm({ ...hireForm, brief: e.target.value })} />
              <div className="mt-3 grid gap-2 md:grid-cols-2">
                <div>
                  <label className={labelCls}>{copy.hireBudget}</label>
                  <input className={inputCls} inputMode="decimal" value={hireForm.budgetRm}
                    onChange={(e) => setHireForm({ ...hireForm, budgetRm: e.target.value })} />
                </div>
                <div>
                  <label className={labelCls}>{copy.hireDeadline}</label>
                  <input className={inputCls} type="date" value={hireForm.deadline}
                    onChange={(e) => setHireForm({ ...hireForm, deadline: e.target.value })} />
                </div>
              </div>
              <button type="button" className={goldBtn + " mt-4 w-full"}
                disabled={busy !== "" || !hireForm.title.trim() || hireForm.brief.trim().length < 10}
                onClick={() => run("hire:" + detail.id, async () => {
                  await post("/api/marketplace/hire", { expertId: detail.id, ...hireForm });
                  setDetail(null);
                  setNote(copy.requestSent);
                  setTab("jobs");
                  await refresh();
                })}>{copy.sendRequest}</button>
            </div>
          </div>
        </div>
      )}

      {openJob && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/70 p-4"
          onClick={() => setOpenJob(null)}>
          <div className={cardCls + " mt-8 w-full max-w-2xl"} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-2xl text-[#f4eee2]">{openJob.title}</div>
                <div className="text-sm text-slate-400">
                  {openJob.expertName} · {statusLabel(copy, openJob.status)}
                </div>
              </div>
              <button type="button" className={ghostBtn} onClick={() => setOpenJob(null)}>× {copy.close}</button>
            </div>
            <p className="mt-2 whitespace-pre-wrap text-sm text-slate-300">{openJob.brief}</p>
            {openJob.budgetSen ? <div className="mt-1 text-xs text-slate-400">{copy.budget}: {rm(openJob.budgetSen)}</div> : null}
            {openJob.deadline ? <div className="text-xs text-slate-400">{copy.deadline}: {openJob.deadline}</div> : null}
            {openJob.quoteNote && <p className="mt-2 text-sm text-slate-300">{copy.quote}: {openJob.quoteNote}</p>}
            <JobMoney copy={copy} job={openJob} />
            {openJob.contactRevealed && openJob.contact ? (
              <div className="mt-3 rounded-xl bg-slate-900 p-3 text-sm text-slate-200">
                {copy.contact}: {openJob.contact.email}
                {openJob.contact.phone ? " · " + openJob.contact.phone : ""}
                {openJob.contact.whatsapp ? " · WhatsApp " + openJob.contact.whatsapp : ""}
              </div>
            ) : (
              <div className="mt-3 text-xs text-slate-500">{copy.contactMasked}</div>
            )}
            <div className="mt-3 flex flex-wrap gap-2">
              {openJob.status === "QUOTED" && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "accept", {})}>{copy.acceptQuote}</button>
              )}
              {openJob.status === "ACCEPTED" && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "pay", { kind: "DEPOSIT" })}>
                  {copy.payDeposit} {rm(openJob.depositSen)}
                </button>
              )}
              {(openJob.status === "DELIVERED" || openJob.status === "CONFIRMED")
                && !openJob.balancePaidAt && openJob.balanceSen > 0 && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "pay", { kind: "BALANCE" })}>
                  {copy.payBalance} {rm(openJob.balanceSen)}
                </button>
              )}
              {openJob.status === "DELIVERED" && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "confirm", {})}>{copy.confirmDelivery}</button>
              )}
            </div>
            <h3 className="mt-5 text-sm font-semibold text-[#f1dba4]">{copy.messages}</h3>
            <MessageThread copy={copy} messages={openJob.messages || []} />
            <div className="mt-3 flex gap-2">
              <input className={inputCls} placeholder={copy.message} value={msgText}
                onChange={(e) => setMsgText(e.target.value)} />
              <button type="button" className={goldBtn}
                disabled={busy !== "" || !msgText.trim()}
                onClick={() => jobAction(openJob, "message", { body: msgText },
                  () => setMsgText(""))}>{copy.send}</button>
            </div>
            {openJob.depositPaidAt && openJob.status !== "DISPUTED"
              && openJob.status !== "CANCELLED" && (
              <div className="mt-5 border-t border-slate-800 pt-4">
                <label className={labelCls}>{copy.dispute}</label>
                <div className="flex gap-2">
                  <input className={inputCls} placeholder={copy.disputeReason} value={disputeText}
                    onChange={(e) => setDisputeText(e.target.value)} />
                  <button type="button" className={ghostBtn}
                    disabled={busy !== "" || disputeText.trim().length < 10}
                    onClick={() => jobAction(openJob, "dispute", { reason: disputeText },
                      () => setDisputeText(""))}>{copy.dispute}</button>
                </div>
              </div>
            )}
            {openJob.status === "CONFIRMED" && !openJob.review && (
              <div className="mt-5 border-t border-slate-800 pt-4">
                <label className={labelCls}>{copy.review}</label>
                <div className="flex flex-wrap gap-2">
                  <select className={inputCls + " max-w-[110px]"} value={reviewForm.rating}
                    onChange={(e) => setReviewForm({ ...reviewForm, rating: Number(e.target.value) })}>
                    {[5, 4, 3, 2, 1].map((n) => <option key={n} value={n}>★ {n}</option>)}
                  </select>
                  <input className={inputCls + " flex-1"} placeholder={copy.reviewText}
                    value={reviewForm.text}
                    onChange={(e) => setReviewForm({ ...reviewForm, text: e.target.value })} />
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(openJob, "review", reviewForm)}>{copy.submitReview}</button>
                </div>
              </div>
            )}
            {openJob.review && (
              <p className="mt-4 text-sm text-slate-300">
                {copy.review}: ★ {openJob.review.rating} — {openJob.review.text}
              </p>
            )}
          </div>
        </div>
      )}
    </section>
  );
}
