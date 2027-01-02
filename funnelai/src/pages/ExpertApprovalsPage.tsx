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
  const [queueSearch, setQueueSearch] = useState("");
  const [statusTab, setStatusTab] = useState("ALL");
  const [selectedExpertId, setSelectedExpertId] = useState<any>(null);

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
    function onKey(e: KeyboardEvent) { if (e.key === "Escape") setSelectedExpertId(null); }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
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
  const visibleExperts = experts.filter((expert: any) => {
    if (statusTab !== "ALL" && expert.status !== statusTab) return false;
    const q = queueSearch.trim().toLowerCase();
    if (!q) return true;
    const hay = [expert.name, expert.headline, expert.email, expert.location,
      (expert.categories || []).join(" "), (expert.skills || []).join(" ")]
      .join(" ").toLowerCase();
    return hay.indexOf(q) >= 0;
  });
  const selectedExpert = experts.find((e: any) => e.id === selectedExpertId) || null;

  // Only the actions that make sense for the expert's current state.
  function actionsFor(expert: any): string[] {
    if (expert.isSample) return [];
    if (expert.status === "APPROVED") return ["suspend", "request-info", "reject"];
    if (expert.status === "SUSPENDED") return ["reinstate", "reject"];
    if (expert.status === "REJECTED") return ["approve"];
    return ["approve", "request-info", "reject"]; // PENDING / INFO_REQUESTED
  }

  function actionButtons(expert: any) {
    return actionsFor(expert).map((action) => (
      <button key={action} type="button"
        className={action === "approve" || action === "reinstate" ? goldBtn : ghostBtn}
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
    ));
  }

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
          <div className="flex flex-wrap items-center gap-2">
            {["ALL", "PENDING", "INFO_REQUESTED", "APPROVED", "SUSPENDED", "REJECTED"].map((tab) => (
              <button key={tab} type="button"
                className={statusTab === tab ? goldBtn : ghostBtn}
                onClick={() => setStatusTab(tab)}>
                {tab === "ALL" ? copy.queueAll : expertStatusLabel(copy, tab)}
                {" (" + (tab === "ALL" ? experts.length
                  : experts.filter((e: any) => e.status === tab).length) + ")"}
              </button>
            ))}
            <input className={inputCls + " max-w-xs"} placeholder={copy.queueSearch}
              value={queueSearch} onChange={(e) => setQueueSearch(e.target.value)} />
          </div>
          {experts.length === 0 && (
            <div className={cardCls + " text-sm text-slate-300"}>{copy.adminNoExperts}</div>
          )}
          {experts.length > 0 && visibleExperts.length === 0 && (
            <div className={cardCls + " text-sm text-slate-300"}>{copy.queueNoMatch}</div>
          )}
          {visibleExperts.length > 0 && (
            <div className={cardCls + " overflow-x-auto p-0"}>
              <table className="w-full min-w-[900px] text-left text-sm">
                <thead>
                  <tr className="border-b border-slate-700 text-xs uppercase tracking-wide text-[#f1dba4]">
                    <th className="px-4 py-3">{copy.queueExpert}</th>
                    <th className="px-4 py-3">{copy.queueCategory}</th>
                    <th className="px-4 py-3">{copy.queueLocation}</th>
                    <th className="px-4 py-3">{copy.queueRate}</th>
                    <th className="px-4 py-3">{copy.kyc}</th>
                    <th className="px-4 py-3">{copy.queueStatus}</th>
                    <th className="px-4 py-3">{copy.queueActions}</th>
                  </tr>
                </thead>
                <tbody>
                  {visibleExperts.map((expert: any) => (
                    <tr key={expert.id}
                      className="cursor-pointer border-b border-slate-800 text-slate-200 hover:bg-slate-900"
                      onClick={() => setSelectedExpertId(expert.id)}>
                      <td className="px-4 py-3">
                        <div className="font-semibold text-[#f4eee2]">{expert.name}
                          {expert.isSample && <> <Chip>{copy.sample}</Chip></>}
                        </div>
                        <div className="text-xs text-slate-400">{expert.headline}</div>
                      </td>
                      <td className="px-4 py-3">{(expert.categories || []).map((c: string) => categoryLabel(copy, c)).join(" · ") || "—"}</td>
                      <td className="px-4 py-3">{expert.location || "—"}</td>
                      <td className="px-4 py-3">{rateText(copy, expert)}</td>
                      <td className="px-4 py-3">{expert.kycStatus || "—"}</td>
                      <td className="px-4 py-3"><Chip>{expertStatusLabel(copy, expert.status)}</Chip></td>
                      <td className="px-4 py-3" onClick={(e) => e.stopPropagation()}>
                        {expert.isSample
                          ? <span className="text-xs text-slate-500">{copy.sampleNote}</span>
                          : <div className="flex flex-wrap gap-1">{actionButtons(expert)}</div>}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {selectedExpert && (
            <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4"
              role="dialog" aria-modal="true" onClick={() => setSelectedExpertId(null)}>
              <div className="max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.35)] bg-[#0d1830] p-5 shadow-lift"
                onClick={(e) => e.stopPropagation()}>
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <div className="text-xl text-[#f4eee2]">{selectedExpert.name} · {selectedExpert.headline}
                      {selectedExpert.isSample && <> <Chip>{copy.sample}</Chip></>}
                    </div>
                    <div className="mt-1 text-xs text-slate-400">
                      {selectedExpert.email} · {selectedExpert.emailVerified ? copy.emailVerified : copy.emailNotVerified}
                      {" · "}{copy.kyc}: {selectedExpert.kycStatus}
                      {selectedExpert.kycDocType ? " (" + selectedExpert.kycDocType + ")" : ""}
                      {selectedExpert.kycDocRef ? " · " + selectedExpert.kycDocRef : ""}
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    <Chip>{expertStatusLabel(copy, selectedExpert.status)}</Chip>
                    <button type="button" className={ghostBtn} aria-label={copy.queueClose}
                      onClick={() => setSelectedExpertId(null)}>✕</button>
                  </div>
                </div>
                <div className="mt-3 space-y-1 text-sm text-slate-300">
                  <div>{(selectedExpert.categories || []).map((c: string) => categoryLabel(copy, c)).join(" · ")}
                    {" · "}{(selectedExpert.skills || []).join(", ")}
                    {" · "}{selectedExpert.location || "—"} · {rateText(copy, selectedExpert)}</div>
                  {selectedExpert.bio && <p>{selectedExpert.bio}</p>}
                  <div className="text-xs text-slate-500">
                    {(selectedExpert.portfolioUrls || []).map((u: string) => (
                      <a key={u} className="mr-2 text-[#f1dba4] underline" href={u} target="_blank" rel="noreferrer">{u}</a>
                    ))}
                    {selectedExpert.linkedinUrl && (
                      <a className="text-[#f1dba4] underline" href={selectedExpert.linkedinUrl} target="_blank" rel="noreferrer">LinkedIn</a>
                    )}
                  </div>
                  <div className="text-xs text-slate-400">
                    {selectedExpert.payoutBank || "—"} · {selectedExpert.payoutName || "—"} · {selectedExpert.payoutAccountMasked || "—"}
                    {revealed[selectedExpert.id] ? " · " + revealed[selectedExpert.id].payoutAccount : ""}
                  </div>
                  {selectedExpert.adminNote && <div className="text-xs text-amber-200">{selectedExpert.adminNote}</div>}
                </div>
                {selectedExpert.isSample ? (
                  <p className="mt-4 text-sm text-amber-200">{copy.sampleNote}</p>
                ) : (
                  <>
                    <input className={inputCls + " mt-4"} placeholder={copy.adminNote}
                      value={adminNotes[selectedExpert.id] || ""}
                      onChange={(e) => setAdminNotes({ ...adminNotes, [selectedExpert.id]: e.target.value })} />
                    <div className="mt-3 flex flex-wrap gap-2">
                      {actionButtons(selectedExpert)}
                      {selectedExpert.hasResume && (
                        <button type="button" className={ghostBtn} disabled={busy !== ""}
                          onClick={() => run("resume:" + selectedExpert.id, async () => {
                            const token = sessionStorage.getItem("token");
                            const res = await fetch("/api/marketplace/admin/experts/" + selectedExpert.id + "/resume", {
                              headers: token ? { Authorization: "Bearer " + token } : undefined
                            });
                            if (!res.ok) throw new Error("Resume download failed");
                            const url = URL.createObjectURL(await res.blob());
                            const a = document.createElement("a");
                            a.href = url; a.download = selectedExpert.resumeFilename || "expert-resume"; a.click();
                            URL.revokeObjectURL(url);
                          })}>Download resume</button>
                      )}
                      <button type="button" className={ghostBtn} disabled={busy !== ""}
                        onClick={() => run("reveal:" + selectedExpert.id, async () => {
                          const res = await post("/api/marketplace/admin/experts/" + selectedExpert.id + "/reveal-payout", {});
                          setRevealed({ ...revealed, [selectedExpert.id]: res });
                        })}>{copy.revealPayout}</button>
                    </div>
                  </>
                )}
              </div>
            </div>
          )}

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
