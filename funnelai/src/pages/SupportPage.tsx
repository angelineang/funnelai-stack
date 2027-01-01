import { useEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import {
  ATTACHMENT_ACCEPT,
  SUPPORT_CATEGORIES,
  SUPPORT_DATASETS,
  SUPPORT_PRIORITIES,
  SUPPORT_STATUSES,
  attachmentError,
  channelsDetailText,
  currentPlanTargets,
  filterQueue,
  formatTargetHours,
  formatMinutes,
  healthLabel,
  slaText,
  supportCopy,
  supportGuides,
  ticketSla
} from "../lib/support";
import { completionPercent, fixPageForHealthCode, pickNextAction } from "../lib/onboarding";
import type { Lang } from "../lib/types";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";
const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

type Tab = "tickets" | "queue" | "help" | "status" | "export" | "audit" | "sla";

function fmtDate(value: any): string {
  if (!value) return "—";
  const d = new Date(value);
  return isNaN(d.getTime()) ? String(value) : d.toLocaleString();
}

function slaChip(sla: any, s: any) {
  const state = sla && sla.state;
  const cls = state === "breached"
    ? "border-red-500/50 bg-red-950/40 text-red-200"
    : state === "at_risk"
      ? "border-amber-500/50 bg-amber-950/30 text-amber-200"
      : "border-emerald-500/40 bg-emerald-950/30 text-emerald-200";
  return <span className={"rounded-full border px-2 py-0.5 text-[11px] font-semibold " + cls}>{slaText(sla, s)}</span>;
}

export function SupportPage({ company, lang, onNavigate }: { company: string; lang: Lang; onNavigate?: (page: string) => void }) {
  const s = supportCopy(lang);
  const [tab, setTab] = useRememberedTab<Tab>("supportTab", "tickets", ["tickets", "queue", "help", "status", "export", "audit", "sla"] as const);
  const [data, setData] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [queueLoading, setQueueLoading] = useState(false);
  const [detailLoading, setDetailLoading] = useState(false);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const [form, setForm] = useState<any>({ subject: "", category: "general", priority: "normal", message: "" });
  const [statusFilter, setStatusFilter] = useState("");
  const [openId, setOpenId] = useState<number>(0);
  const [detail, setDetail] = useState<any>(null);
  const [replyText, setReplyText] = useState("");
  const [helpQuery, setHelpQuery] = useState("");
  const [dataset, setDataset] = useState("all");
  const [auditRows, setAuditRows] = useState<any[] | null>(null);
  const [auditQuery, setAuditQuery] = useState("");
  const [incident, setIncident] = useState<any>({ title: "", body: "", component: "all", severity: "minor", status: "investigating" });
  const [queueFilter, setQueueFilter] = useState("open");
  const [queueData, setQueueData] = useState<any>(null);
  const [helpCategory, setHelpCategory] = useState("");
  const [openGuideId, setOpenGuideId] = useState("");
  const [createFiles, setCreateFiles] = useState<any[]>([]);
  const [replyFiles, setReplyFiles] = useState<any[]>([]);
  const [onboarding, setOnboarding] = useState<any>(null);
  const [onboardingError, setOnboardingError] = useState(false);
  const [, setTick] = useState(0);
  const busyRef = useRef("");

  // SLA countdowns stay honest while the page is open.
  useEffect(() => {
    const timer = window.setInterval(() => setTick((n) => n + 1), 30000);
    return () => window.clearInterval(timer);
  }, []);

  function load() {
    setError("");
    api("/api/support/" + company)
      .then(setData)
      .catch((e: any) => setError(e.message || s.loadError))
      .finally(() => setInitialLoading(false));
  }
  useEffect(() => {
    setData(null);
    setQueueData(null);
    setInitialLoading(true);
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  // Onboarding health card: same state the setup wizard uses, honest error if it cannot load.
  const [onboardingLoading, setOnboardingLoading] = useState(true);
  function loadOnboarding() {
    setOnboardingLoading(true);
    setOnboardingError(false);
    api("/api/onboarding/" + company)
      .then(setOnboarding)
      .catch(() => setOnboardingError(true))
      .finally(() => setOnboardingLoading(false));
  }
  useEffect(() => {
    setOnboarding(null);
    loadOnboarding();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  const isAdminUser = !!(data && data.isAdmin);
  function loadQueue(filter: string) {
    setQueueLoading(true);
    api("/api/support/" + company + "/queue?filter=" + encodeURIComponent(filter))
      .then(setQueueData)
      .catch((e: any) => setError(e.message || s.loadError))
      .finally(() => setQueueLoading(false));
  }
  useEffect(() => {
    if (isAdminUser) loadQueue(queueFilter);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isAdminUser, queueFilter, company]);

  async function pickFiles(files: FileList | null, setFiles: (rows: any[]) => void, current: any[]) {
    if (!files) return;
    const next = current.slice();
    for (let i = 0; i < files.length; i++) {
      const file = files[i];
      const problem = attachmentError(file);
      if (problem) { setError(((s as any)[problem] || problem) + file.name); continue; }
      if (next.length >= 5) { setError(s.attachHint); break; }
      const dataBase64 = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result || "").split(",")[1] || "");
        reader.onerror = () => reject(new Error(s.loadError));
        reader.readAsDataURL(file);
      });
      next.push({ fileName: file.name, mimeType: file.type, sizeBytes: file.size, dataBase64 });
    }
    setFiles(next);
  }

  function filePicker(files: any[], setFiles: (rows: any[]) => void) {
    return (
      <div>
        <label className={labelCls}>{s.attach}</label>
        <input type="file" multiple accept={ATTACHMENT_ACCEPT} className="text-xs text-slate-300"
          onChange={(e) => { pickFiles(e.target.files, setFiles, files); e.target.value = ""; }} />
        <p className="mt-1 text-[11px] text-slate-500">{s.attachHint}</p>
        {files.map((f, i) => (
          <div key={i} className="mt-1 flex items-center justify-between gap-2 rounded border border-slate-700 bg-slate-900 px-2 py-1 text-xs text-slate-200">
            <span className="truncate">{f.fileName} · {Math.max(1, Math.round(f.sizeBytes / 1024))}KB</span>
            <button type="button" className="font-semibold text-[#f1dba4]"
              onClick={() => setFiles(files.filter((_, j) => j !== i))}>{s.removeFile}</button>
          </div>
        ))}
      </div>
    );
  }

  async function downloadAttachment(ticketId: number, attachment: any) {
    try {
      const token = sessionStorage.getItem("token");
      const res = await fetch(
        "/api/support/" + company + "/tickets/" + ticketId + "/attachments/" + attachment.id,
        { headers: token ? { Authorization: "Bearer " + token } : {} }
      );
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.message || s.loadError);
      }
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = attachment.fileName || "attachment";
      a.click();
      URL.revokeObjectURL(url);
    } catch (e: any) {
      setError(e.message || s.loadError);
    }
  }

  async function act(key: string, fn: () => Promise<any>, after?: (out: any) => void) {
    if (busyRef.current) return;
    busyRef.current = key;
    setBusy(key);
    setError("");
    try {
      const out = await fn();
      if (after) after(out);
      setNote(s.saved);
      load();
      if (data && data.isAdmin) loadQueue(queueFilter);
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      busyRef.current = "";
      setBusy("");
    }
  }

  async function openTicket(id: number) {
    if (openId === id) { setOpenId(0); setDetail(null); return; }
    setOpenId(id);
    setDetail(null);
    setDetailLoading(true);
    try {
      setDetail(await api("/api/support/" + company + "/tickets/" + id));
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      setDetailLoading(false);
    }
  }

  async function download(format: string) {
    if (busyRef.current) return;
    busyRef.current = "export";
    setBusy("export");
    setError("");
    try {
      const token = sessionStorage.getItem("token");
      const res = await fetch(
        "/api/support/" + company + "/export?dataset=" + encodeURIComponent(dataset) + "&format=" + format,
        { headers: token ? { Authorization: "Bearer " + token } : {} }
      );
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.message || s.loadError);
      }
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = "antcore-" + company + "-" + dataset + "." + format;
      a.click();
      URL.revokeObjectURL(url);
      setNote(s.saved);
      load();
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      busyRef.current = "";
      setBusy("");
    }
  }

  async function loadAudit() {
    setBusy("audit");
    try {
      const out = await api("/api/support/" + company + "/audit?limit=200&q=" + encodeURIComponent(auditQuery));
      setAuditRows(out.rows || []);
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      setBusy("");
    }
  }
  useEffect(() => {
    if (tab === "audit" && auditRows === null && data && data.isAdmin) loadAudit();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tab, data]);

  const isAdmin = !!(data && data.isAdmin);
  const tickets: any[] = (data && data.tickets) || [];
  const ownTickets = isAdmin ? tickets.filter((t) => t.tenantCode === company) : tickets;
  const shownTickets = statusFilter ? ownTickets.filter((t) => t.status === statusFilter) : ownTickets;
  const queueTickets: any[] = (queueData && queueData.tickets) || [];
  const queueCounts = (queueData && queueData.counts) || {};
  const queueBadge = Number(queueCounts.escalated || 0) + Number(queueCounts.breached || 0);
  const nowMs = Date.now();
  const status = (data && data.status) || {};
  // Audit log is superuser-only; SLA plans tab is internal, shown to nobody.
  const tabs: Array<[Tab, string]> = isAdmin
    ? [["tickets", s.tabTickets], ["queue", s.tabQueue + (queueBadge > 0 ? " (" + queueBadge + ")" : "")],
       ["help", s.tabHelp], ["status", s.tabStatus],
       ["export", s.tabExport], ["audit", s.tabAudit]]
    : [["tickets", s.tabTickets], ["help", s.tabHelp], ["status", s.tabStatus]];

  function renderTicket(t: any, showTenant: boolean) {
    return (
      <div key={t.id} className="rounded-xl border border-slate-700/70 bg-[#0b1426] p-3">
        <button type="button" className="w-full text-left" onClick={() => openTicket(t.id)}>
          <span className="flex flex-wrap items-center gap-2">
            <span className="font-semibold text-slate-100">#{t.id} {t.subject}</span>
            <span className="rounded-full border border-[rgba(216,180,106,.4)] px-2 py-0.5 text-[11px] text-[#f1dba4]">
              {(s as any)["st_" + t.status] || t.status}
            </span>
            {t.escalated && (
              <span className="rounded-full border border-red-500/60 bg-red-950/50 px-2 py-0.5 text-[11px] font-bold text-red-200">
                {s.escalated}
              </span>
            )}
            <span className="text-[11px] uppercase tracking-wide text-slate-400">
              {(s as any)["prio_" + t.priority] || t.priority}
              {showTenant ? " · " + s.company + ": " + (t.tenantName || t.tenantCode || "") : ""}
            </span>
          </span>
          <span className="mt-2 flex flex-wrap gap-2 text-[11px] text-slate-400">
            <span>{s.firstResponse}: {slaChip(ticketSla(t, "response", nowMs), s)}</span>
            <span>{s.resolution}: {slaChip(ticketSla(t, "resolution", nowMs), s)}</span>
            <span>{s.created} {fmtDate(t.createdAt)}</span>
          </span>
          {(t.firstResponseDueAt || t.firstResponseTargetHours != null) && (
            <span className="mt-1 block text-[11px] text-slate-400">
              {s.firstResponseTarget}: {t.firstRespondedAt
                ? fmtDate(t.firstRespondedAt)
                : s.targetBy + " " + fmtDate(t.firstResponseDueAt)}
              {formatTargetHours(t.firstResponseTargetHours, s)
                ? " (" + s.targetWithin + " " + formatTargetHours(t.firstResponseTargetHours, s) + ")"
                : ""}
              {" · "}{s.status}: {(s as any)["st_" + t.status] || t.status}
            </span>
          )}
        </button>
        {openId === t.id && detailLoading && (!detail || detail.id !== t.id) && (
          <SkeletonRows count={3} className="mt-3" />
        )}
        {openId === t.id && detail && detail.id === t.id && (
          <div className="mt-3 space-y-3 border-t border-slate-800 pt-3">
            {(detail.messages || []).map((m: any) => (
              <div key={m.id} className={m.authorRole === "support"
                ? "rounded-lg border border-[rgba(216,180,106,.35)] bg-[#14213c] p-3"
                : "rounded-lg border border-slate-700 bg-slate-900 p-3"}>
                <div className="text-[11px] font-semibold text-[#f1dba4]">
                  {m.authorRole === "support" ? s.supportTeam : s.you}
                  {m.author ? " · " + m.author : ""} · {fmtDate(m.createdAt)}
                </div>
                <p className="mt-1 whitespace-pre-wrap text-sm text-slate-200">{m.body}</p>
                {(m.attachments || []).length > 0 && (
                  <div className="mt-2 space-y-1">
                    {(m.attachments || []).map((a: any) => (
                      <div key={a.id} className="flex items-center justify-between gap-2 rounded border border-slate-700 bg-[#0b1426] px-2 py-1 text-xs text-slate-200">
                        <span className="truncate">{a.fileName} · {Math.max(1, Math.round(Number(a.sizeBytes || 0) / 1024))}KB</span>
                        <button type="button" className="shrink-0 font-semibold text-[#f1dba4]"
                          onClick={() => downloadAttachment(t.id, a)}>{s.downloadFile}</button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            ))}
            <textarea className={inputCls} rows={3} placeholder={s.replyPlaceholder}
              value={replyText} onChange={(e) => setReplyText(e.target.value)} />
            {filePicker(replyFiles, setReplyFiles)}
            <div className="flex flex-wrap items-center gap-2">
              <button type="button" className={goldBtn} disabled={submitDisabled({ busy, dirty: !!replyText, valid: !!replyText.trim() })}
                onClick={() => act("reply", () => api("/api/support/" + company + "/tickets/" + t.id + "/reply", {
                  method: "POST", headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ message: replyText, attachments: replyFiles })
                }), (out) => { setDetail(out); setReplyText(""); setReplyFiles([]); })}>
                {s.reply}
              </button>
              {isAdmin ? (
                <>
                  <select className="rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-xs text-slate-100"
                    value={detail.status} aria-label={s.status}
                    onChange={(e) => act("upd", () => api("/api/support/" + company + "/tickets/" + t.id, {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ status: e.target.value })
                    }), setDetail)}>
                    {SUPPORT_STATUSES.map((st) => <option key={st} value={st}>{(s as any)["st_" + st]}</option>)}
                  </select>
                  <select className="rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-xs text-slate-100"
                    value={detail.priority} aria-label={s.priority}
                    onChange={(e) => act("upd", () => api("/api/support/" + company + "/tickets/" + t.id, {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ priority: e.target.value })
                    }), setDetail)}>
                    {SUPPORT_PRIORITIES.map((pr) => <option key={pr} value={pr}>{(s as any)["prio_" + pr]}</option>)}
                  </select>
                  <input className="w-36 rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-xs text-slate-100"
                    placeholder={s.assignee} defaultValue={detail.assignee || ""}
                    onBlur={(e) => act("upd", () => api("/api/support/" + company + "/tickets/" + t.id, {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ assignee: e.target.value })
                    }), setDetail)} />
                </>
              ) : (
                detail.status === "CLOSED" || detail.status === "RESOLVED" ? (
                  <button type="button" className={ghostBtn} disabled={busy !== ""}
                    onClick={() => act("upd", () => api("/api/support/" + company + "/tickets/" + t.id, {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ status: "OPEN" })
                    }), setDetail)}>{s.reopen}</button>
                ) : (
                  <button type="button" className={ghostBtn} disabled={busy !== ""}
                    onClick={() => act("upd", () => api("/api/support/" + company + "/tickets/" + t.id, {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ status: "CLOSED" })
                    }), setDetail)}>{s.close}</button>
                )
              )}
            </div>
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-[#f5eedd]">{s.title}</h1>
          <p className="mt-1 text-sm text-slate-400">{s.sub}</p>
        </div>
        <button type="button" className={ghostBtn} onClick={load}>{s.refresh}</button>
      </div>
      {error && (
        <div className="flex flex-wrap items-center gap-3 rounded-xl border border-red-500/40 bg-red-950/40 p-3 text-sm text-red-200">
          <span>{error}</span>
          <button type="button" className={ghostBtn} onClick={() => { if (!data) setInitialLoading(true); load(); if (isAdmin) loadQueue(queueFilter); }}>
            {(s as any).retry || s.refresh}
          </button>
        </div>
      )}
      {note && <div className="rounded-xl border border-[rgba(216,180,106,.4)] bg-[#14213c] p-3 text-sm text-[#f1dba4]">{note}</div>}

      <section className={cardCls}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-base font-bold text-[#f5eedd]">{s.setupHealth}</h2>
            {onboardingError ? (
              <p className="mt-1 flex flex-wrap items-center gap-3 text-sm text-amber-200">
                <span>{s.setupLoadError}</span>
                <button type="button" className={ghostBtn} onClick={loadOnboarding}>{(s as any).retry || s.refresh}</button>
              </p>
            ) : !onboarding ? (
              onboardingLoading ? <SkeletonRows count={2} className="mt-2" /> : (
                <button type="button" className={ghostBtn + " mt-2"} onClick={loadOnboarding}>{(s as any).retry || s.refresh}</button>
              )
            ) : (
              <p className="mt-1 text-sm text-slate-300">
                {completionPercent(onboarding) >= 100 || onboarding.completed
                  ? s.setupComplete
                  : s.setupNeedsWork + " · " + completionPercent(onboarding) + "%"}
              </p>
            )}
          </div>
          <div className="flex items-center gap-3">
            {onboarding && (
              <span className="flex h-14 w-14 items-center justify-center rounded-full border-4 border-[rgba(216,180,106,.6)] bg-[#0d1424] text-sm font-bold text-[#f1dba4]">
                {completionPercent(onboarding)}%
              </span>
            )}
            <button type="button" className={ghostBtn}
              onClick={() => onNavigate && onNavigate("onboarding")}>{s.openSetup}</button>
            <a className="text-sm font-semibold text-[#f1dba4] underline" href="/status" target="_blank" rel="noreferrer">
              {s.publicStatus} ↗
            </a>
          </div>
        </div>
        {onboarding && (() => {
          const checks: any[] = (onboarding.health && onboarding.health.checks) || [];
          const failing = checks.filter((c) => c.status === "blocker" || c.status === "warning");
          const next = onboarding.nextAction
            || (onboarding.health && onboarding.health.nextAction)
            || pickNextAction(checks, !!onboarding.completed);
          if (failing.length === 0) {
            return <p className="mt-3 text-sm text-emerald-200">✓ {s.allChecksPass}</p>;
          }
          return (
            <div className="mt-3 space-y-2">
              <p className="text-xs font-semibold uppercase tracking-wide text-amber-200">
                {s.failingChecks} · {s.nextStep}: {healthLabel(lang, next.code)}
              </p>
              {failing.map((check) => (
                <div key={check.code} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-700/70 bg-[#0b1426] px-3 py-2 text-sm">
                  <span className={check.status === "blocker" ? "text-red-200" : "text-amber-200"}>
                    {check.status === "blocker" ? "✕" : "!"} {healthLabel(lang, check.code)}
                    {check.detail ? <span className="text-slate-400"> · {check.detail}</span> : null}
                  </span>
                  <button type="button" className={ghostBtn}
                    onClick={() => onNavigate && onNavigate(check.fixPage || fixPageForHealthCode(check.code))}>
                    {s.fixNow} →
                  </button>
                </div>
              ))}
            </div>
          );
        })()}
      </section>

      {initialLoading && !data && (
        <>
          <SkeletonCards count={3} gridClassName="grid gap-3 sm:grid-cols-3" />
          <SkeletonRows count={4} />
        </>
      )}
      {data && (
      <div className="flex flex-wrap gap-2" role="tablist">
        {tabs.map(([id, label]) => (
          <button key={id} type="button" role="tab" aria-selected={tab === id}
            className={tab === id ? goldBtn : ghostBtn} onClick={() => setTab(id)}>
            {label}
          </button>
        ))}
      </div>
      )}

      {data && tab === "tickets" && (() => {
        const planTargets = currentPlanTargets(data.sla);
        if (!planTargets) return null;
        return (
          <section className={cardCls}>
            <h2 className="text-base font-bold text-[#f5eedd]">
              {s.slaSummary} · {s.currentPlan}: {planTargets.plan}
            </h2>
            <p className="mt-1 text-sm text-slate-400">{s.slaSummaryHint}</p>
            <div className="mt-3 flex flex-wrap gap-2">
              {SUPPORT_PRIORITIES.map((pr) => (
                <span key={pr} className="rounded-full border border-[rgba(216,180,106,.4)] px-3 py-1 text-xs text-[#f1dba4]">
                  {(s as any)["prio_" + pr] || pr}: {s.firstResponse}{" "}
                  {formatTargetHours(planTargets.targets[pr]?.responseHours, s)}
                </span>
              ))}
            </div>
          </section>
        );
      })()}
      {data && tab === "tickets" && (
        <div className="grid gap-5 lg:grid-cols-[1fr_1.4fr]">
          <section className={cardCls}>
            <h2 className="text-base font-bold text-[#f5eedd]">{s.newTicket}</h2>
            <div className="mt-3 space-y-3">
              <div>
                <label className={labelCls}>{s.subject}</label>
                <input className={inputCls} value={form.subject}
                  onChange={(e) => setForm({ ...form, subject: e.target.value })} />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className={labelCls}>{s.category}</label>
                  <select className={inputCls} value={form.category}
                    onChange={(e) => setForm({ ...form, category: e.target.value })}>
                    {SUPPORT_CATEGORIES.map((c) => <option key={c} value={c}>{(s as any)["cat_" + c]}</option>)}
                  </select>
                </div>
                <div>
                  <label className={labelCls}>{s.priority}</label>
                  <select className={inputCls} value={form.priority}
                    onChange={(e) => setForm({ ...form, priority: e.target.value })}>
                    {SUPPORT_PRIORITIES.map((p) => <option key={p} value={p}>{(s as any)["prio_" + p]}</option>)}
                  </select>
                </div>
              </div>
              <div>
                <label className={labelCls}>{s.message}</label>
                <textarea className={inputCls} rows={5} value={form.message}
                  onChange={(e) => setForm({ ...form, message: e.target.value })} />
              </div>
              {filePicker(createFiles, setCreateFiles)}
              <button type="button" className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ subject: "", category: "general", priority: "normal", message: "" }, form), valid: !!form.subject.trim() && !!form.message.trim() })}
                onClick={() => act("create", () => api("/api/support/" + company + "/tickets", {
                  method: "POST", headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ ...form, attachments: createFiles })
                }), () => { setForm({ subject: "", category: "general", priority: "normal", message: "" }); setCreateFiles([]); })}>
                {busy === "create" ? s.sending : s.send}
              </button>
            </div>
          </section>

          <section className={cardCls}>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-base font-bold text-[#f5eedd]">{s.myTickets}</h2>
              <select className="rounded border border-slate-700 bg-slate-900 px-2 py-1 text-xs text-slate-100"
                value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)} aria-label={s.status}>
                <option value="">{s.filterAll}</option>
                {SUPPORT_STATUSES.map((st) => <option key={st} value={st}>{(s as any)["st_" + st]}</option>)}
              </select>
            </div>
            {shownTickets.length === 0 && <p className="mt-3 text-sm text-slate-400">{s.noTickets}</p>}
            <div className="mt-3 space-y-3">
              {shownTickets.map((t) => renderTicket(t, false))}
            </div>
          </section>
        </div>
      )}

      {data && tab === "queue" && isAdmin && (
        <section className={cardCls}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-base font-bold text-[#f5eedd]">{s.adminQueue}</h2>
            <div className="flex flex-wrap gap-2">
              {([["open", s.queueOpen], ["escalated", s.queueEscalated],
                 ["breached", s.queueBreached], ["all", s.queueAll]] as Array<[string, string]>).map(([id, label]) => (
                <button key={id} type="button"
                  className={queueFilter === id ? goldBtn : ghostBtn}
                  onClick={() => setQueueFilter(id)}>
                  {label}{queueCounts[id] != null ? " (" + queueCounts[id] + ")" : ""}
                </button>
              ))}
            </div>
          </div>
          {queueLoading && !queueData ? (
            <SkeletonRows count={4} className="mt-3" />
          ) : filterQueue(queueTickets, queueFilter, nowMs).length === 0
            && <p className="mt-3 text-sm text-slate-400">{s.noTickets}</p>}
          <div className="mt-3 space-y-3">
            {filterQueue(queueTickets, queueFilter, nowMs).map((t) => renderTicket(t, true))}
          </div>
        </section>
      )}

      {data && tab === "help" && (
        <section className={cardCls}>
          <input className={inputCls} placeholder={s.helpSearch} value={helpQuery}
            onChange={(e) => { setHelpQuery(e.target.value); setOpenGuideId(""); }} />
          <div className="mt-3 flex flex-wrap gap-2">
            <button type="button" className={helpCategory === "" ? goldBtn : ghostBtn}
              onClick={() => { setHelpCategory(""); setOpenGuideId(""); }}>{s.helpAllCategories}</button>
            {SUPPORT_CATEGORIES.map((c) => (
              <button key={c} type="button" className={helpCategory === c ? goldBtn : ghostBtn}
                onClick={() => { setHelpCategory(c); setOpenGuideId(""); }}>
                {(s as any)["cat_" + c]}
              </button>
            ))}
          </div>
          {(() => {
            const guides = supportGuides(lang, helpQuery, helpCategory || undefined);
            const open = guides.filter((g) => g.id === openGuideId)[0]
              || supportGuides(lang, "").filter((g) => g.id === openGuideId)[0];
            if (openGuideId && open) {
              return (
                <article className="mt-4 rounded-xl border border-[rgba(216,180,106,.35)] bg-[#0b1426] p-5">
                  <button type="button" className={ghostBtn} onClick={() => setOpenGuideId("")}>
                    {s.backToGuides}
                  </button>
                  <p className="mt-3 text-[11px] font-semibold uppercase tracking-wide text-slate-400">
                    {(s as any)["cat_" + open.category] || open.category}
                  </p>
                  <h3 className="mt-1 text-lg font-bold text-[#f1dba4]">{open.title}</h3>
                  <p className="mt-2 text-sm leading-relaxed text-slate-200">{open.body}</p>
                  <ol className="mt-3 list-decimal space-y-2 pl-5 text-sm leading-relaxed text-slate-300">
                    {open.steps.map((step, i) => <li key={i}>{step}</li>)}
                  </ol>
                </article>
              );
            }
            return (
              <>
                <div className="mt-4 grid gap-4 md:grid-cols-2">
                  {guides.map((g) => (
                    <article key={g.id} className="rounded-xl border border-slate-700/70 bg-[#0b1426] p-4">
                      <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-400">
                        {(s as any)["cat_" + g.category] || g.category}
                      </p>
                      <h3 className="mt-1 font-semibold text-[#f1dba4]">{g.title}</h3>
                      <p className="mt-1 text-sm leading-relaxed text-slate-300">{g.body}</p>
                      <button type="button" className={ghostBtn + " mt-3"}
                        onClick={() => setOpenGuideId(g.id)}>{s.readGuide} →</button>
                    </article>
                  ))}
                </div>
                {guides.length === 0 && <p className="mt-3 text-sm text-slate-400">{s.noGuides}</p>}
              </>
            );
          })()}
        </section>
      )}

      {data && tab === "status" && (
        <section className={cardCls}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-base font-bold text-[#f5eedd]">
              {status.overall === "operational" ? "● " + s.operational
                : status.overall === "outage" ? "● " + s.outage : "● " + s.degraded}
            </h2>
            <a className="text-sm font-semibold text-[#f1dba4] underline" href="/status" target="_blank" rel="noreferrer">
              {s.publicStatus} ↗
            </a>
          </div>
          <div className="mt-4 space-y-3">
            {(status.components || []).map((c: any) => (
              <div key={c.id} className="rounded-xl border border-slate-700/70 bg-[#0b1426] p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="font-semibold text-slate-100">
                    <span className={c.status === "operational" ? "text-emerald-300" : c.status === "degraded" ? "text-amber-300" : "text-red-300"}>●</span>{" "}
                    {(s as any)["comp_" + c.id] || c.id}
                  </span>
                  <span className="text-xs text-slate-400">
                    {s.uptime30}: {c.uptime30dPct == null ? s.collecting : c.uptime30dPct + "%"}
                    {" · "}{c.checks30d || 0} {s.checks} · {c.latencyMs}ms
                  </span>
                </div>
                <div className="mt-2 flex gap-[2px]" aria-hidden="true">
                  {(c.days || []).map((d: any) => (
                    <span key={d.date} title={d.date}
                      className={"h-6 flex-1 rounded-sm " + (d.uptimePct == null ? "bg-slate-700"
                        : d.uptimePct >= 99 ? "bg-emerald-500" : d.uptimePct >= 90 ? "bg-amber-400" : "bg-red-500")} />
                  ))}
                </div>
                <p className="mt-1 text-xs text-slate-500">{channelsDetailText(c, s) || c.detail}</p>
              </div>
            ))}
          </div>
          {data.reliability && (
            <div className="mt-6 rounded-xl border border-[rgba(216,180,106,.35)] bg-[#0b1426] p-4">
              <h3 className="font-bold text-[#f5eedd]">{s.reliabilityTitle}</h3>
              <p className="mt-1 text-sm text-slate-400">{s.reliabilityHint}</p>
              <dl className="mt-3 space-y-2 text-sm text-slate-300">
                <div className="flex flex-wrap justify-between gap-2">
                  <dt className="text-slate-400">{s.reliabilityHealth}</dt>
                  <dd>{status.overall === "operational" ? s.operational
                    : status.overall === "outage" ? s.outage : s.degraded}</dd>
                </div>
                {data.reliability.retryQueue && data.reliability.retryQueue.failedLast7d != null && (
                  <div className="flex flex-wrap justify-between gap-2">
                    <dt className="text-slate-400">{s.reliabilityRetry}</dt>
                    <dd>{data.reliability.retryQueue.failedLast7d}
                      {Number(data.reliability.retryQueue.retryableFailedLast7d || 0) > 0
                        ? " · " + data.reliability.retryQueue.retryableFailedLast7d + " " + s.reliabilityRetryable
                        : ""}</dd>
                  </div>
                )}
                {data.reliability.audit && data.reliability.audit.eventsLast7d != null && (
                  <div className="flex flex-wrap justify-between gap-2">
                    <dt className="text-slate-400">{s.reliabilityAudit}</dt>
                    <dd>{data.reliability.audit.eventsLast7d}
                      {data.reliability.audit.lastEventAt
                        ? " · " + s.reliabilityAuditLast + " " + fmtDate(data.reliability.audit.lastEventAt)
                        : ""}</dd>
                  </div>
                )}
                <div className="flex flex-wrap justify-between gap-2">
                  <dt className="text-slate-400">{s.reliabilityVersion}</dt>
                  <dd>{data.reliability.deployVersion || s.reliabilityVersionUnknown}</dd>
                </div>
              </dl>
              <details className="mt-3">
                <summary className="cursor-pointer text-xs font-semibold text-[#f1dba4]">
                  {s.reliabilityTechnical}
                </summary>
                <div className="mt-2 space-y-1 text-xs text-slate-400">
                  {(status.components || []).map((c: any) => (
                    <p key={c.id}>{(s as any)["comp_" + c.id] || c.id}: {c.status}
                      {" · "}{c.latencyMs}ms · {channelsDetailText(c, s) || c.detail}</p>
                  ))}
                  {data.reliability.inboundQueue && (
                    data.reliability.inboundQueue.available ? (
                      <p>{s.reliabilityQueue}: {data.reliability.inboundQueue.waiting ?? 0} {s.reliabilityQueueWaiting}
                        {" · "}{data.reliability.inboundQueue.retryWaiting ?? 0} {s.reliabilityQueueRetry}
                        {" · "}{data.reliability.inboundQueue.dropped ?? 0} {s.reliabilityQueueDropped}
                        {data.reliability.inboundQueue.lastProcessedAt
                          ? " · " + s.reliabilityQueueLast + " " + fmtDate(data.reliability.inboundQueue.lastProcessedAt)
                          : ""}</p>
                    ) : (
                      <p>{s.reliabilityQueue}: {s.reliabilityQueueDown}</p>
                    )
                  )}
                </div>
              </details>
            </div>
          )}
          <h3 className="mt-6 font-bold text-[#f5eedd]">{s.incidents}</h3>
          {(status.incidents || []).length === 0 && <p className="mt-2 text-sm text-slate-400">{s.noIncidents}</p>}
          <div className="mt-2 space-y-2">
            {(status.incidents || []).map((i: any) => (
              <div key={i.id} className="rounded-xl border border-slate-700/70 bg-[#0b1426] p-3 text-sm">
                <span className="font-semibold text-slate-100">{i.title}</span>
                <span className="ml-2 text-xs uppercase tracking-wide text-amber-200">{i.status} · {i.severity}</span>
                {i.body && <p className="mt-1 text-slate-300">{i.body}</p>}
                <p className="mt-1 text-xs text-slate-500">{fmtDate(i.startedAt)}{i.resolvedAt ? " → " + fmtDate(i.resolvedAt) : ""}</p>
                {isAdmin && i.status !== "resolved" && (
                  <button type="button" className={ghostBtn + " mt-2"} disabled={busy !== ""}
                    onClick={() => act("incident", () => api("/api/support/" + company + "/incidents/" + i.id, {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ status: "resolved" })
                    }))}>{s.resolveIncident}</button>
                )}
              </div>
            ))}
          </div>
          {isAdmin && (
            <div className="mt-5 space-y-3 border-t border-slate-800 pt-4">
              <h3 className="font-bold text-[#f5eedd]">{s.newIncident}</h3>
              <input className={inputCls} placeholder={s.incidentTitle} value={incident.title}
                onChange={(e) => setIncident({ ...incident, title: e.target.value })} />
              <textarea className={inputCls} rows={2} placeholder={s.incidentBody} value={incident.body}
                onChange={(e) => setIncident({ ...incident, body: e.target.value })} />
              <div className="flex flex-wrap gap-2">
                <select className="rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-xs text-slate-100"
                  value={incident.component} aria-label={s.component}
                  onChange={(e) => setIncident({ ...incident, component: e.target.value })}>
                  {["all", "api", "database", "redis", "meta", "stripe", "channels"].map((c) => (
                    <option key={c} value={c}>{(s as any)["comp_" + c]}</option>
                  ))}
                </select>
                <select className="rounded border border-slate-700 bg-slate-900 px-2 py-1.5 text-xs text-slate-100"
                  value={incident.severity} aria-label={s.severity}
                  onChange={(e) => setIncident({ ...incident, severity: e.target.value })}>
                  {["minor", "major", "critical"].map((v) => <option key={v} value={v}>{v}</option>)}
                </select>
                <button type="button" className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ title: "", body: "", component: "all", severity: "minor", status: "investigating" }, incident), valid: !!incident.title.trim() })}
                  onClick={() => act("incident", () => api("/api/support/" + company + "/incidents", {
                    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(incident)
                  }), () => setIncident({ title: "", body: "", component: "all", severity: "minor", status: "investigating" }))}>
                  {s.publish}
                </button>
              </div>
            </div>
          )}
        </section>
      )}

      {data && tab === "export" && (
        !isAdmin ? <section className={cardCls}><p className="text-sm text-slate-300">{s.exportOnRequest}</p></section> : (
          <div className="grid gap-5 lg:grid-cols-2">
            <section className={cardCls}>
              <h2 className="text-base font-bold text-[#f5eedd]">{s.exportTitle}</h2>
              <p className="mt-1 text-sm text-slate-400">{s.exportHint}</p>
              <div className="mt-3 space-y-2 text-sm text-slate-300">
                {SUPPORT_DATASETS.map((d) => (
                  <div key={d} className="flex justify-between border-b border-slate-800 pb-1">
                    <span>{(s as any)["ds_" + d]}</span>
                    <span className="text-slate-400">{((data.export || {}).counts || {})[d] ?? 0} {s.rows}</span>
                  </div>
                ))}
              </div>
              <label className={labelCls + " mt-4"}>{s.dataset}</label>
              <select className={inputCls} value={dataset} onChange={(e) => setDataset(e.target.value)}>
                <option value="all">{s.allData}</option>
                {SUPPORT_DATASETS.map((d) => <option key={d} value={d}>{(s as any)["ds_" + d]}</option>)}
              </select>
              <div className="mt-3 flex flex-wrap gap-2">
                <button type="button" className={goldBtn} disabled={busy !== ""} onClick={() => download("json")}>
                  {s.downloadJson}
                </button>
                <button type="button" className={ghostBtn} disabled={busy !== "" || dataset === "all"}
                  onClick={() => download("csv")}>{s.downloadCsv}</button>
              </div>
            </section>
            <section className={cardCls}>
              <h2 className="text-base font-bold text-[#f5eedd]">{s.backupTitle}</h2>
              {data.backup && (
                <>
                  <p className={"mt-2 rounded-lg border p-3 text-sm " + (data.backup.automatedConfigured
                    ? "border-emerald-500/40 bg-emerald-950/30 text-emerald-200"
                    : "border-amber-500/40 bg-amber-950/30 text-amber-200")}>
                    {data.backup.automatedConfigured ? s.backupConfigured : s.backupNotConfigured}
                  </p>
                  <dl className="mt-3 space-y-1 text-sm text-slate-300">
                    <div className="flex justify-between gap-3"><dt className="text-slate-400">{s.schedule}</dt><dd>{data.backup.schedule || "—"}</dd></div>
                    <div className="flex justify-between gap-3"><dt className="text-slate-400">{s.lastSuccess}</dt><dd>{data.backup.lastSuccessAt ? fmtDate(data.backup.lastSuccessAt) : s.never}</dd></div>
                    <div className="flex justify-between gap-3"><dt className="text-slate-400">{s.location}</dt><dd>{data.backup.location || "—"}</dd></div>
                    <div className="flex justify-between gap-3"><dt className="text-slate-400">{s.lastExport}</dt><dd>{data.backup.lastDataExportAt ? fmtDate(data.backup.lastDataExportAt) : s.never}</dd></div>
                  </dl>
                  <ol className="mt-4 list-decimal space-y-2 pl-5 text-sm leading-relaxed text-slate-300">
                    {(data.backup.instructions || []).map((line: string, i: number) => (
                      <li key={i} className="break-words">{line}</li>
                    ))}
                  </ol>
                </>
              )}
            </section>
          </div>
        )
      )}

      {data && tab === "audit" && isAdmin && (
          <section className={cardCls}>
            <h2 className="text-base font-bold text-[#f5eedd]">{s.auditTitle}</h2>
            <p className="mt-1 text-sm text-slate-400">{s.auditHint}</p>
            <div className="mt-3 flex gap-2">
              <input className={inputCls} placeholder={s.auditSearch} value={auditQuery}
                onChange={(e) => setAuditQuery(e.target.value)}
                onKeyDown={(e) => { if (e.key === "Enter") loadAudit(); }} />
              <button type="button" className={goldBtn} disabled={busy !== ""} onClick={loadAudit}>{s.refresh}</button>
            </div>
            {auditRows === null ? (
              <SkeletonRows count={5} className="mt-4" />
            ) : (
            <div className="mt-4 overflow-x-auto">
              <table className="w-full min-w-[640px] text-left text-xs text-slate-300">
                <thead>
                  <tr className="border-b border-slate-700 text-[#f1dba4]">
                    <th className="py-2 pr-3">{s.when}</th><th className="py-2 pr-3">{s.actor}</th>
                    <th className="py-2 pr-3">{s.action}</th><th className="py-2 pr-3">{s.target}</th>
                    <th className="py-2 pr-3">{s.source}</th><th className="py-2">{s.detail}</th>
                  </tr>
                </thead>
                <tbody>
                  {(auditRows || []).map((r: any, i: number) => (
                    <tr key={i} className="border-b border-slate-800 align-top">
                      <td className="whitespace-nowrap py-2 pr-3">{fmtDate(r.createdAt)}</td>
                      <td className="py-2 pr-3">{r.actor}</td>
                      <td className="py-2 pr-3 font-semibold text-slate-100">{r.action}</td>
                      <td className="py-2 pr-3">{r.target}</td>
                      <td className="py-2 pr-3">{r.source}</td>
                      <td className="py-2">{r.detail}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            )}
          </section>
      )}
    </div>
  );
}
