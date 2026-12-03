import { useEffect, useRef, useState } from "react";
import { groupKnowledge, type KnowledgeRecord, previewKnowledge } from "../groupKnowledge";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverEmerald, hoverSlate } from "../lib/hover";

function tierRank(code: string) {
  if (code === "VIP") return 2;
  if (code === "PREMIUM") return 1;
  return 0;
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
  const [openIds, setOpenIds] = useState<string[]>([]);
  const [deletingIds, setDeletingIds] = useState<string[]>([]);
  const knowledgeLock = useRef("");
  const upgrade = useActionLock();
  const textNow = title + "\n" + content;
  const textDirty = (title.trim() !== "" || content.trim() !== "") && textNow !== textSnap;
  const deleting = deletingIds.length > 0;
  const selectionDeleting = deleting && selected.length > 0 && deletingIds.length === selected.length && deletingIds.every((id) => selected.includes(id));
  const locked = saving !== "" || deleting || upgrade.busy !== "";
  const allSelected = rows.length > 0 && rows.every((row) => selected.includes(row.id));

  async function load() {
    const data = await api("/api/knowledge/" + company);
    const chunks = data.chunks || [];
    const next = groupKnowledge(chunks);
    setRows(next);
    setSelected((prev) => prev.filter((id) => next.some((row) => row.id === id)));
    setOpenIds((prev) => prev.filter((id) => next.some((row) => row.id === id)));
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
    setOpenIds([]);
    load().catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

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
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setSaving("");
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
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setSaving("");
    }
  }

  function toggleSelected(id: string) {
    setSelected((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : prev.concat(id)));
  }

  function toggleAll() {
    setSelected(allSelected ? [] : rows.map((row) => row.id));
  }

  function toggleOpen(id: string) {
    setOpenIds((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : prev.concat(id)));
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
      setOpenIds((prev) => prev.filter((id) => rowIds.indexOf(id) < 0));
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
            <div className="flex flex-wrap items-center gap-2">
              <label className="flex items-center gap-2 text-xs text-slate-400">
                <input type="checkbox" checked={allSelected} aria-label={t.knowledgeSelectAll} disabled={locked} onChange={toggleAll} />
                {t.knowledgeSelectAll}
              </label>
              <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={selected.length === 0 || locked} onClick={() => removeRows(rows.filter((row) => selected.includes(row.id)))}>
                {selectionDeleting && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                {selectionDeleting ? t.knowledgeDeleting : t.deleteSelected}
                {selectionDeleting && <SavingDots />}
              </button>
            </div>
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
        <ul className="mt-3 space-y-2 text-sm">
          {rows.length === 0 && <li className="text-slate-500">{t.knowledgeEmpty}</li>}
          {rows.map((row, index) => {
            const rowDeleting = deletingIds.includes(row.id);
            const shown = previewKnowledge(row.content);
            const open = openIds.includes(row.id);
            const body = open || !shown.truncated ? row.content : shown.text;
            return (
              <li key={row.id} className="flex items-start gap-2 rounded bg-slate-900 px-3 py-2">
                <input className="mt-1" type="checkbox" checked={selected.includes(row.id)} aria-label={t.deleteSelected} disabled={locked} onChange={() => toggleSelected(row.id)} />
                <div className="min-w-0 flex-1">
                  <div className="font-medium">
                    <span className="mr-2 text-slate-500">{index + 1}.</span>
                    {row.title}
                    {row.parts > 1 && <span className="ml-2 text-xs font-normal text-slate-500">{t.knowledgeParts.replace("{n}", String(row.parts))}</span>}
                  </div>
                  {row.source && row.source !== row.title && row.source !== "manual" && <div className="mt-1 text-xs text-slate-500">{row.source}</div>}
                  {body && <p className={"mt-2 whitespace-pre-wrap break-words text-sm text-slate-300 " + (open ? "max-h-96 overflow-y-auto" : "")}>{body}</p>}
                  {shown.truncated && (
                    <button type="button" className="mt-1 text-xs text-teal-300" aria-expanded={open} onClick={() => toggleOpen(row.id)}>
                      {open ? t.knowledgeHide : t.knowledgeShow}
                    </button>
                  )}
                </div>
                <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={locked} onClick={() => removeRows([row])}>
                  {rowDeleting && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                  {rowDeleting ? t.knowledgeDeleting : t.knowledgeRemove}
                  {rowDeleting && <SavingDots />}
                </button>
              </li>
            );
          })}
        </ul>
      </div>
    </section>
  );
}
