import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import {
  categoryLabel, expertStatusLabel, marketCopy, rateText, rm, statusLabel
} from "../lib/marketplace";
import type { Lang } from "../lib/types";
import {
  Chip, JobMoney, cardCls, ghostBtn, goldBtn, inputCls
} from "./MarketplacePage";

/**
 * Platform-superuser Expert approvals — deliberately separate from the
 * tenant Human Marketplace (company-admin browse/hire). Every call hits the
 * superuser-gated /api/marketplace/admin/* APIs; company admins and staff
 * get 403 there and never see this page in the sidebar.
 */
export function ExpertApprovals({ lang }: { lang: Lang }) {
  const copy = marketCopy(lang);
  const [admin, setAdmin] = useState<any>(null);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const busyRef = useRef("");
  const [adminNotes, setAdminNotes] = useState<Record<string, string>>({});
  const [configForm, setConfigForm] = useState<any>({ commissionPercent: 15, depositPercent: 50 });
  const [configSavedForm, setConfigSavedForm] = useState<any>(null);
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

  async function loadAdmin() {
    const res = await api("/api/marketplace/admin/overview");
    setAdmin(res);
    if (res.config) {
      const form = {
        commissionPercent: res.config.commissionPercent,
        depositPercent: res.config.depositPercent
      };
      setConfigForm(form);
      setConfigSavedForm(form);
    }
  }

  async function reloadInitial() {
    setError("");
    if (!admin) setInitialLoading(true);
    try {
      await loadAdmin();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    void reloadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function post(path: string, body: any) {
    return api(path, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body || {})
    });
  }

  const configDirty = !configSavedForm
    || Number(configForm.commissionPercent) !== Number(configSavedForm.commissionPercent)
    || Number(configForm.depositPercent) !== Number(configSavedForm.depositPercent);
  const experts = (admin && admin.experts) || [];
  const jobs = (admin && admin.jobs) || [];

  return (
    <section>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{copy.approvalsTitle}</h1>
      <p className="mt-2 max-w-3xl text-sm text-slate-400">{copy.approvalsSub}</p>

      {note && <p className="mt-3 rounded-xl border border-emerald-500/40 bg-emerald-950/30 p-3 text-sm text-emerald-200">{note}</p>}
      {error && <p className="mt-3 rounded-xl border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-200">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>{(copy as any).retry || "Retry"}</button></p>}
      {initialLoading && !admin && (
        <div className="mt-4 space-y-4">
          <SkeletonCards count={3} gridClassName="grid gap-3 md:grid-cols-3" />
          <SkeletonRows count={4} />
          <SkeletonRows count={3} />
        </div>
      )}

      {admin && (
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
                <button type="button" className={goldBtn} disabled={busy !== "" || !configDirty}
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
                    await loadAdmin();
                  })}>{copy.saveConfig}</button>
              </div>
            </div>
          </div>

          <h2 className="text-xl text-[#f4eee2]">{copy.adminQueue}</h2>
          {experts.length === 0 && (
            <div className={cardCls + " text-sm text-slate-300"}>{copy.adminNoExperts}</div>
          )}
          {experts.map((expert: any) => (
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
                      await loadAdmin();
                    })}>
                    {action === "approve" ? copy.approve
                      : action === "reject" ? copy.reject
                      : action === "request-info" ? copy.requestInfo
                      : action === "suspend" ? copy.suspend : copy.reinstate}
                  </button>
                ))}
                {expert.hasResume && (
                  <button type="button" className={ghostBtn} disabled={busy !== ""}
                    onClick={() => run("resume:" + expert.id, async () => {
                      const token = sessionStorage.getItem("token");
                      const res = await fetch("/api/marketplace/admin/experts/" + expert.id + "/resume", {
                        headers: token ? { Authorization: "Bearer " + token } : undefined
                      });
                      if (!res.ok) throw new Error("Resume download failed");
                      const url = URL.createObjectURL(await res.blob());
                      const a = document.createElement("a");
                      a.href = url; a.download = expert.resumeFilename || "expert-resume"; a.click();
                      URL.revokeObjectURL(url);
                    })}>Download resume</button>
                )}
                <button type="button" className={ghostBtn} disabled={busy !== ""}
                  onClick={() => run("reveal:" + expert.id, async () => {
                    const res = await post("/api/marketplace/admin/experts/" + expert.id + "/reveal-payout", {});
                    setRevealed({ ...revealed, [expert.id]: res });
                  })}>{copy.revealPayout}</button>
              </div>
            </article>
          ))}

          <h2 className="text-xl text-[#f4eee2]">{copy.adminJobs}</h2>
          {jobs.length === 0 && (
            <div className={cardCls + " text-sm text-slate-300"}>{copy.adminNoJobs}</div>
          )}
          {jobs.map((job: any) => (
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
                        await loadAdmin();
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
                      await loadAdmin();
                    })}>{copy.resolveDispute}</button>
                </div>
              )}
            </article>
          ))}
        </div>
      )}
    </section>
  );
}
