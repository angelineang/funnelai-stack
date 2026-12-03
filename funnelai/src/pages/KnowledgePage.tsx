import { useEffect, useRef, useState } from "react";
import { formatKnowledgeDate, formatKnowledgeSize, groupKnowledge, isKnowledgeFile, sortKnowledgeByDate, type KnowledgeRecord } from "../groupKnowledge";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverEmerald, hoverSlate } from "../lib/hover";

function tierRank(code: string) {
  if (code === "VIP") return 2;
  if (code === "PREMIUM") return 1;
  return 0;
}

function knowledgeDetails(row: KnowledgeRecord) {
  if (!isKnowledgeFile(row)) return "";
  const name = row.fileName || row.source;
  const size = formatKnowledgeSize(row.fileSize);
  if (name && size) return name + " · " + size;
  return name || size;
}

export function Knowledge({ company, t }: { company: string; t: Record<string, string> }) {
  const [rows, setRows] = useState<KnowledgeRecord[]>([]);
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [textSnap, setTextSnap] = useState("\n");
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [quota, setQuota] = useState<{ used: number; included: number | null; paid: boolean; plan: string; unlimited: boolean } | null>(null);
  const [plansOpen, setPlansOpen] = useState(false);
  const [saving, setSaving] = useState<"" | "text" | "file">("");
  const [selected, setSelected] = useState<string[]>([]);
  const [dateOrder, setDateOrder] = useState<"asc" | "desc">("desc");
  const [deletingIds, setDeletingIds] = useState<string[]>([]);
  const knowledgeLock = useRef("");
  const listToken = useRef(0);
  const loadGen = useRef(0);
  const upgrade = useActionLock();
  const textNow = title + "\n" + content;
  const textDirty = (title.trim() !== "" || content.trim() !== "") && textNow !== textSnap;
  const deleting = deletingIds.length > 0;
  const selectionDeleting = deleting && selected.length > 0 && deletingIds.length === selected.length && deletingIds.every((id) => selected.includes(id));
  const locked = saving !== "" || deleting || upgrade.busy !== "";
  const visible = sortKnowledgeByDate(rows, dateOrder);
  const allSelected = visible.length > 0 && visible.every((row) => selected.includes(row.id));
  const someSelected = visible.some((row) => selected.includes(row.id));

  async function load() {
    const token = listToken.current;
    const gen = ++loadGen.current;
    const data = await api("/api/knowledge/" + company);
    if (token !== listToken.current || gen !== loadGen.current) return;
    const chunks = data.chunks || [];
    const next = groupKnowledge(chunks);
    setRows(next);
    setSelected((prev) => prev.filter((id) => next.some((row) => row.id === id)));
    setQuota({
      used: typeof data.used === "number" ? data.used : chunks.length,
      included: typeof data.included === "number" ? data.included : data.unlimited === true ? null : 10,
      paid: data.paid === true,
      plan: data.plan || "REGULAR",
      unlimited: data.unlimited === true
    });
  }

  useEffect(() => {
    setQuota(null);
    setSelected([]);
    setDateOrder("desc");
    listToken.current += 1;
    load().catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

  const reading = saving === "file" || rows.some((row) => row.status === "EXTRACTING");
  useEffect(() => {
    if (!reading) return;
    const kick = window.setTimeout(() => {
      load().catch(() => {});
    }, 300);
    const timer = window.setInterval(() => {
      load().catch(() => {});
    }, 800);
    return () => {
      window.clearTimeout(kick);
      window.clearInterval(timer);
    };
  }, [reading, company]);

  async function saveText() {
    if (!textDirty || knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "text";
    setError("");
    setNote("");
    setSaving("text");
    try {
      const data = await api("/api/ingest", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, title, content, source: "manual" })
      });
      setContent("");
      setTextSnap(title + "\n");
      setNote(t.saved + (data.chunks ? " · " + data.chunks : ""));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setSaving("");
      listToken.current += 1;
      try {
        await load();
      } catch (err) {
        setError((current) => current || (err instanceof Error ? err.message : String(err)));
      }
    }
  }

  async function upload() {
    if (!file || knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "file";
    setError("");
    setNote("");
    setSaving("file");
    try {
      const form = new FormData();
      form.set("tenantCode", company);
      form.set("title", title || file.name);
      form.set("file", file);
      const data = await api("/api/ingest/file", { method: "POST", body: form });
      setFile(null);
      setNote(t.saved + (data.chunks ? " · " + data.chunks : ""));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setSaving("");
      listToken.current += 1;
      try {
        await load();
      } catch (err) {
        setError((current) => current || (err instanceof Error ? err.message : String(err)));
      }
    }
  }

  function toggleSelected(id: string) {
    setSelected((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : prev.concat(id)));
  }

  function toggleAll() {
    if (allSelected) {
      const ids = visible.map((row) => row.id);
      setSelected((prev) => prev.filter((id) => ids.indexOf(id) < 0));
      return;
    }
    setSelected(visible.map((row) => row.id));
  }

  function toggleDateOrder() {
    setDateOrder((dir) => (dir === "asc" ? "desc" : "asc"));
  }

  async function removeRows(targets: KnowledgeRecord[]) {
    if (!targets.length || knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "delete";
    setError("");
    setNote("");
    const rowIds = targets.map((row) => row.id);
    setDeletingIds(rowIds);
    const tokens: string[] = [];
    for (let i = 0; i < targets.length; i++) {
      const row = targets[i];
      if (row.documentKey) tokens.push(row.documentKey);
      else for (let n = 0; n < row.chunkIds.length; n++) tokens.push(String(row.chunkIds[n]));
    }
    try {
      await api("/api/knowledge/" + company + "/delete", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ids: tokens })
      });
      setSelected((prev) => prev.filter((id) => rowIds.indexOf(id) < 0));
      listToken.current += 1;
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setDeletingIds([]);
    }
  }

  async function subscribe(plan: string) {
    if (knowledgeLock.current || !upgrade.start(plan)) return;
    setError("");
    setNote("");
    try {
      const data = await api("/api/knowledge/" + company + "/subscribe", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ plan })
      });
      if (data.checkoutUrl) {
        window.location.href = data.checkoutUrl;
        return;
      }
      setError("Card payment is not ready.");
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      upgrade.finish();
    }
  }

  return (
    <section>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold">{t.knowledge}</h1>
          <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.knowledgeIntro}</p>
        </div>
        <button type="button" className={"rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 " + hoverEmerald} onClick={() => setPlansOpen(true)}>
          {t.knowledgeSubscribe}
        </button>
      </div>
      {quota && (
        <p className="mt-2 text-sm text-slate-300">
          {quota.unlimited
            ? t.knowledgeCountPaid.replace("{n}", String(quota.used))
            : t.knowledgeCount.replace("{n}", String(quota.used)).replace("{max}", String(quota.included))}
        </p>
      )}
      {plansOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={() => { if (!upgrade.held()) setPlansOpen(false); }}>
          <div className="mt-16 w-full max-w-lg rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl" onClick={(event) => event.stopPropagation()}>
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-lg">{t.knowledgeSubscribe}</h2>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 " + hoverSlate} aria-label="Close" onClick={() => { if (!upgrade.held()) setPlansOpen(false); }}>×</button>
            </div>
            <p className="mt-3 text-sm text-slate-400">{t.tierMonthly}</p>
            {upgrade.busy !== "" && <BusyLine label={t.actionUpgrading} />}
            <div className="mt-4 grid gap-2">
              {[
                { id: "REGULAR", title: t.knowledgeRegular, detail: t.knowledgeRegularDetail },
                { id: "PREMIUM", title: t.knowledgePremium, detail: t.knowledgePremiumDetail },
                { id: "VIP", title: t.knowledgeVip, detail: t.knowledgeVipDetail }
              ].map((plan) => {
                const current = quota && quota.plan ? quota.plan : "REGULAR";
                const higher = tierRank(plan.id) > tierRank(current);
                return (
                  <div key={plan.id} className={`rounded-xl border px-3 py-3 ${current === plan.id ? "border-teal-400 bg-teal-950" : "border-slate-800 bg-slate-900"}`}>
                    <div className="flex items-center justify-between gap-3">
                      <div className="font-medium">{plan.title}{current === plan.id ? " · " + t.knowledgeCurrent : ""}</div>
                      {higher && (
                        <button type="button" className={"inline-flex shrink-0 items-center gap-2 rounded bg-emerald-400 px-3 py-1 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={locked} onClick={() => subscribe(plan.id)}>
                          {upgrade.busy === plan.id && <BusySpinner />}
                          {upgrade.busy === plan.id ? t.actionUpgrading : t.tierUpgrade}
                          {upgrade.busy === plan.id && <SavingDots />}
                        </button>
                      )}
                    </div>
                    <div className="text-sm text-slate-400">{plan.detail}</div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <input
          className="w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
          placeholder={t.knowledgeTitle}
          value={title}
          onChange={(e) => setTitle(e.target.value)}
        />
        <textarea
          className="mt-3 h-36 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
          placeholder={t.knowledgeText}
          value={content}
          onChange={(e) => setContent(e.target.value)}
        />
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={!textDirty || locked} onClick={saveText}>
          {saving === "text" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
          {saving === "text" ? t.knowledgeSaving : t.knowledgeSave}
          {saving === "text" && <SavingDots />}
        </button>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <label className="block text-sm text-slate-300">{t.knowledgeFile}</label>
        <input
          className="mt-2 block text-sm"
          type="file"
          accept=".pdf,.doc,.docx,.jpg,.jpeg,.png,.txt"
          onChange={(e) => setFile(e.target.files?.[0] || null)}
        />
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded bg-emerald-400 px-3 py-2 text-sm font-medium text-slate-950 disabled:opacity-70 " + hoverEmerald} disabled={locked || !file} onClick={upload}>
          {saving === "file" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
          {saving === "file" ? t.knowledgeSaving : t.knowledgeUpload}
          {saving === "file" && <SavingDots />}
        </button>
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.knowledgeStored}</h2>
          {rows.length > 0 && (
            <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={selected.length === 0 || locked} onClick={() => removeRows(visible.filter((row) => selected.includes(row.id)))}>
              {selectionDeleting && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
              {selectionDeleting ? t.knowledgeDeleting : t.deleteSelected}
              {selectionDeleting && <SavingDots />}
            </button>
          )}
        </div>
        {saving !== "" && (
          <div className="mt-3 flex items-center gap-2 rounded-lg border border-teal-800 bg-teal-950 px-3 py-2 text-sm text-teal-100" role="status">
            <span className="h-4 w-4 animate-spin rounded-full border-2 border-teal-200 border-t-transparent" aria-hidden="true" />
            <span>{t.knowledgeSaving}<SavingDots /></span>
          </div>
        )}
        {deleting && (
          <div className="mt-3 flex items-center gap-2 rounded-lg border border-teal-800 bg-teal-950 px-3 py-2 text-sm text-teal-100" role="status">
            <span className="h-4 w-4 animate-spin rounded-full border-2 border-teal-200 border-t-transparent" aria-hidden="true" />
            <span>{t.knowledgeDeleting}<SavingDots /></span>
          </div>
        )}
        <div className="mt-3 overflow-x-auto">
          <table className="w-full min-w-[56rem] border-collapse text-left text-sm">
            <thead>
              <tr className="border-b border-slate-800 text-xs uppercase tracking-wide text-slate-400">
                <th className="w-10 px-2 py-2 font-medium">
                  <input
                    type="checkbox"
                    checked={allSelected}
                    aria-label={t.knowledgeSelectAll}
                    disabled={locked || visible.length === 0}
                    ref={(node) => { if (node) node.indeterminate = !allSelected && someSelected; }}
                    onChange={toggleAll}
                  />
                </th>
                <th className="px-2 py-2 font-medium">{t.knowledgeColType || "Type"}</th>
                <th className="px-2 py-2 font-medium">{t.knowledgeTitle}</th>
                <th className="px-2 py-2 font-medium">{t.knowledgeColStatus || "Status"}</th>
                <th className="px-2 py-2 font-medium">{t.knowledgeColDetails || "Details"}</th>
                <th className="px-2 py-2 font-medium">{t.knowledgeColChunks || "Chunks"}</th>
                <th className="px-2 py-2 font-medium" aria-sort={dateOrder === "asc" ? "ascending" : "descending"}>
                  <button
                    type="button"
                    className="text-left text-xs uppercase tracking-wide text-teal-200"
                    aria-label={(t.knowledgeColDate || "Date added") + ", " + (dateOrder === "asc" ? (t.knowledgeOldest || "Oldest first") : (t.knowledgeNewest || "Newest first"))}
                    onClick={toggleDateOrder}
                  >
                    {t.knowledgeColDate || "Date added"}
                    <span aria-hidden="true">{dateOrder === "asc" ? " ↑" : " ↓"}</span>
                  </button>
                  <div className="mt-1 text-[10px] font-normal normal-case tracking-normal text-teal-200">
                    {dateOrder === "asc" ? (t.knowledgeOldest || "Oldest first") : (t.knowledgeNewest || "Newest first")}
                  </div>
                </th>
                <th className="px-2 py-2 font-medium">{t.knowledgeDelete}</th>
              </tr>
            </thead>
            <tbody>
              {visible.length === 0 && (
                <tr>
                  <td className="px-2 py-3 text-slate-500" colSpan={8}>{t.knowledgeEmpty}</td>
                </tr>
              )}
              {visible.map((row) => {
                const rowDeleting = deletingIds.includes(row.id);
                const file = isKnowledgeFile(row);
                return (
                  <tr key={row.id} className="border-t border-slate-800 align-top">
                    <td className="px-2 py-2">
                      <input type="checkbox" checked={selected.includes(row.id)} aria-label={row.title} disabled={locked} onChange={() => toggleSelected(row.id)} />
                    </td>
                    <td className="px-2 py-2">
                      <span className="rounded-full border border-slate-500 px-2 py-0.5 text-[10px] font-semibold tracking-wide text-slate-200">
                        {file ? t.knowledgeBadgeFile : t.knowledgeBadgeText}
                      </span>
                    </td>
                    <td className="px-2 py-2 font-medium text-slate-100">{row.title}</td>
                    <td className="px-2 py-2">
                      {row.status === "EXTRACTING" && (
                        <span className="rounded-full border border-amber-300/80 bg-amber-400/15 px-2 py-0.5 text-[10px] font-semibold tracking-wide text-amber-200">
                          {t.knowledgeExtracting}
                        </span>
                      )}
                      {row.status === "FAILED" && (
                        <div>
                          <span className="rounded-full border border-red-400/80 bg-red-500/15 px-2 py-0.5 text-[10px] font-semibold tracking-wide text-red-300">
                            {t.knowledgeFailed}
                          </span>
                          {row.error && <p className="mt-1 max-w-xs whitespace-pre-wrap break-words text-xs font-normal normal-case tracking-normal text-red-300">{row.error}</p>}
                        </div>
                      )}
                    </td>
                    <td className="px-2 py-2 break-all text-xs text-slate-300">{knowledgeDetails(row)}</td>
                    <td className="px-2 py-2 tabular-nums text-slate-200">{row.parts}</td>
                    <td className="px-2 py-2 whitespace-nowrap text-slate-300">{formatKnowledgeDate(row.createdAt)}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"inline-flex items-center gap-2 rounded-lg border border-slate-500 bg-transparent px-3 py-1 text-xs text-slate-100 disabled:opacity-70 " + hoverSlate} disabled={locked} onClick={() => removeRows([row])}>
                        {rowDeleting && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                        {rowDeleting ? t.knowledgeDeleting : t.knowledgeDelete}
                        {rowDeleting && <SavingDots />}
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  );
}
