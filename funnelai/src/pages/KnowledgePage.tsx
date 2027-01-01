import { useEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { formatKnowledgeDate, formatKnowledgeHover, formatKnowledgeSize, groupKnowledge, knowledgeFileName, knowledgeKind, type KnowledgeKind, sortKnowledgeByDate, type KnowledgeRecord } from "../groupKnowledge";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { BotEvalPanel } from "../components/BotEvalPanel";
import { confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { DisabledHint } from "../components/DisabledHint";
import { SkeletonBlock, SkeletonRows } from "../components/Skeleton";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

function tierRank(code: string) {
  if (code === "VIP") return 2;
  if (code === "PREMIUM") return 1;
  return 0;
}

const COPY = {
  en: { fileName: "File name", source: "Source", added: "Added", sectionsLabel: "Sections", version: "Version", noFile: "No file — typed note / starter content", manualSource: "Typed note", counts: "{docs} knowledge items · {plan} plan", intro: "Add a file or a note. The bot answers customers using what you add here.", addNote: "Add note", addFile: "Add file", knows: "What the bot knows", colName: "Name", colFileName: "File name", colType: "Type", colSize: "Size", colVersion: "Version", filterAll: "All", typeFile: "File", typeNote: "Text note", typeStarter: "Starter", noMatch: "No items match this filter.", colAdded: "Added", colAction: "Action", uploadNewer: "Upload newer version", sections: "{n} section(s)", knowsCount: "The bot knows {n} item(s).", advanced: "Advanced", advancedHint: "Check bot answers, conflicting info and deleted items. Most people never need this.", checkAnswers: "Check bot answers", conflicts: "Conflicting info — newest is used", conflictsLead: "Some documents disagree. The bot already uses the newest value. Delete the older document if it should not stay.", conflictSummary: "{n} conflicting info — the newest is used.", seeAdvanced: "See Advanced", deleted: "Deleted items", deletedHint: "Items removed or replaced, kept for reference." },
  ms: { fileName: "Nama fail", source: "Sumber", added: "Ditambah", sectionsLabel: "Bahagian", version: "Versi", noFile: "Tiada fail — nota ditaip / kandungan permulaan", manualSource: "Nota ditaip", counts: "{docs} item pengetahuan · pelan {plan}", intro: "Tambah fail atau nota. Bot menjawab pelanggan menggunakan apa yang anda tambah di sini.", addNote: "Tambah nota", addFile: "Tambah fail", knows: "Apa yang bot tahu", colName: "Nama", colFileName: "Nama fail", colType: "Jenis", colSize: "Saiz", colVersion: "Versi", filterAll: "Semua", typeFile: "Fail", typeNote: "Nota teks", typeStarter: "Permulaan", noMatch: "Tiada item sepadan dengan penapis ini.", colAdded: "Ditambah", colAction: "Tindakan", uploadNewer: "Muat naik versi baharu", sections: "{n} bahagian", knowsCount: "Bot tahu {n} item.", advanced: "Lanjutan", advancedHint: "Semak jawapan bot, info bercanggah dan item dipadam. Kebanyakan orang tidak memerlukannya.", checkAnswers: "Semak jawapan bot", conflicts: "Info bercanggah — yang terbaru digunakan", conflictsLead: "Sesetengah dokumen tidak sependapat. Bot sudah menggunakan nilai terbaru. Padam dokumen lama jika tidak patut kekal.", conflictSummary: "{n} info bercanggah — yang terbaru digunakan.", seeAdvanced: "Lihat Lanjutan", deleted: "Item dipadam", deletedHint: "Item yang dibuang atau diganti, disimpan untuk rujukan." },
  zh: { fileName: "文件名", source: "来源", added: "添加日期", sectionsLabel: "部分", version: "版本", noFile: "无文件 — 手写笔记 / 入门内容", manualSource: "手写笔记", counts: "{docs} 项知识 · {plan} 配套", intro: "添加文件或笔记。机器人会用你在这里添加的内容回答客户。", addNote: "添加笔记", addFile: "添加文件", knows: "机器人知道什么", colName: "名称", colFileName: "文件名", colType: "类型", colSize: "大小", colVersion: "版本", filterAll: "全部", typeFile: "文件", typeNote: "文字笔记", typeStarter: "入门内容", noMatch: "没有符合此筛选的项目。", colAdded: "添加日期", colAction: "操作", uploadNewer: "上传新版本", sections: "{n} 个部分", knowsCount: "机器人知道 {n} 项。", advanced: "高级", advancedHint: "检查机器人回答、冲突信息和已删除项目。大多数人不需要用到。", checkAnswers: "检查机器人回答", conflicts: "冲突信息 — 使用最新版本", conflictsLead: "有些文件内容不一致。机器人已经使用最新值。如旧文件不应保留，请删除它。", conflictSummary: "{n} 项冲突信息 — 使用最新版本。", seeAdvanced: "查看高级", deleted: "已删除项目", deletedHint: "已移除或替换的项目，保留作参考。" }
};

function cleanConflict(message: string) {
  const raw = String(message || "");
  const m = raw.match(/(price|number) changed from (.+?) to (.+?)\./i);
  let title = raw.split(":")[0].replace(/\.(docx|pdf|txt|md)$/i, "").replace(/_/g, " ").trim();
  if (title.length > 48) title = title.slice(0, 47) + "…";
  if (m) return (title ? title + ": " : "") + m[1].toLowerCase() + " changed from " + m[2].replace(/\([^)]*\)/g, "").trim() + " to " + m[3].replace(/\([^)]*\)/g, "").trim() + ".";
  const cleaned = raw.replace(/\([^)]*\.(docx|pdf|txt|md)[^)]*\)/gi, "").replace(/\s+/g, " ").trim();
  return cleaned.length > 180 ? cleaned.slice(0, 179) + "…" : cleaned;
}

function knowledgeAdded(row: KnowledgeRecord) {
  return { added: formatKnowledgeDate(row.createdAt), hover: formatKnowledgeHover(row.createdAt) };
}

function knowledgeTypeLabel(row: KnowledgeRecord, copy: typeof COPY.en) {
  const kind = knowledgeKind(row);
  if (kind === "note") return copy.typeNote;
  if (kind === "starter") return copy.typeStarter;
  const name = knowledgeFileName(row);
  const dot = name.lastIndexOf(".");
  const ext = dot > 0 ? name.slice(dot + 1).trim().toUpperCase() : "";
  return ext ? copy.typeFile + " · " + ext : copy.typeFile;
}

export function Knowledge({ company, t }: { company: string; t: Record<string, string> }) {
  const [rows, setRows] = useState<KnowledgeRecord[]>([]);
  const [conflicts, setConflicts] = useState<any[]>([]);
  const [tombstones, setTombstones] = useState<any[]>([]);
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [textSnap, setTextSnap] = useState("\n");
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [quota, setQuota] = useState<{ used: number; included: number | null; paid: boolean; plan: string; unlimited: boolean } | null>(null);
  const [plansOpen, setPlansOpen] = useState(false);
  const [composer, setComposer] = useState<"" | "text" | "file">("");
  const [saving, setSaving] = useState<"" | "text" | "file">("");
  const [selected, setSelected] = useState<string[]>([]);
  const [deletingIds, setDeletingIds] = useState<string[]>([]);
  const [viewing, setViewing] = useState<KnowledgeRecord | null>(null);
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [kindFilter, setKindFilter] = useRememberedTab("knowledgeFilter", "all", ["all", "file", "note", "starter"] as const);
  const [downloadingId, setDownloadingId] = useState("");
  const knowledgeLock = useRef("");
  const listToken = useRef(0);
  const loadGen = useRef(0);
  const upgrade = useActionLock();
  const confirmGate = useConfirm(t.usersCancel || "Cancel");
  const textNow = title + "\n" + content;
  const textDirty = (title.trim() !== "" || content.trim() !== "") && textNow !== textSnap;
  const deleting = deletingIds.length > 0;
  const selectionDeleting = deleting && selected.length > 0 && deletingIds.length === selected.length && deletingIds.every((id) => selected.includes(id));
  const locked = saving !== "" || deleting || downloadingId !== "" || upgrade.busy !== "";
  const copy = t.knowledgeSave === "Simpan teks" ? COPY.ms : t.knowledgeSave === "保存文字" ? COPY.zh : COPY.en;
  const atLimit = quota != null && !quota.unlimited && quota.included != null && quota.used >= quota.included;
  const visibleRows = kindFilter === "all" ? rows : rows.filter((row) => knowledgeKind(row) === kindFilter);
  const kindCounts = { all: rows.length, file: rows.filter((row) => knowledgeKind(row) === "file").length, note: rows.filter((row) => knowledgeKind(row) === "note").length, starter: rows.filter((row) => knowledgeKind(row) === "starter").length };
  const allSelected = visibleRows.length > 0 && visibleRows.every((row) => selected.includes(row.id));

  function openComposer(kind: "text" | "file") {
    if (atLimit) {
      setError(t.knowledgeLimit);
      setComposer("");
      return;
    }
    setError("");
    setComposer(kind);
  }

  async function load() {
    const token = listToken.current;
    const gen = ++loadGen.current;
    try {
    const data = await api("/api/knowledge/" + company);
    if (token !== listToken.current || gen !== loadGen.current) return;
    const chunks = data.chunks || [];
    const next = sortKnowledgeByDate(groupKnowledge(chunks), "desc");
    setRows(next);
    setConflicts(Array.isArray(data.conflicts) ? data.conflicts : []);
    setTombstones(Array.isArray(data.tombstones) ? data.tombstones : []);
    setSelected((prev) => prev.filter((id) => next.some((row) => row.id === id)));
    setQuota({
      used: typeof data.used === "number" ? data.used : chunks.length,
      included: typeof data.included === "number" ? data.included : data.unlimited === true ? null : 10,
      paid: data.paid === true,
      plan: data.plan || "REGULAR",
      unlimited: data.unlimited === true
    });
    } finally {
      if (gen === loadGen.current) setInitialLoading(false);
    }
  }

  useEffect(() => {
    setInitialLoading(true);
    setRows([]);
    setConflicts([]);
    setTombstones([]);
    setQuota(null);
    setSelected([]);
    setViewing(null);
    listToken.current += 1;
    load().catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, [company]);

  useEffect(() => {
    if (!viewing) return;
    const next = rows.find((row) => row.id === viewing.id);
    if (!next) setViewing(null);
    else if (next !== viewing) setViewing(next);
  }, [rows, viewing]);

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
      setComposer("");
      setNote(typeof data.warning === "string" && data.warning ? data.warning : t.saved);
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      setError(message.indexOf("allowance") >= 0 || message.indexOf("Subscribe") >= 0 ? t.knowledgeLimit : message);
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
      setComposer("");
      setNote(typeof data.warning === "string" && data.warning ? data.warning : t.saved);
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      setError(message.indexOf("allowance") >= 0 || message.indexOf("Subscribe") >= 0 ? t.knowledgeLimit : message);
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

  async function uploadNewer(row: KnowledgeRecord, newer: File) {
    if (knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "file";
    setError(""); setNote(""); setSaving("file");
    try {
      const form = new FormData();
      form.set("tenantCode", company);
      // Same title = same document identity: backend replaces old chunks,
      // bumps version (v2, v3...), tombstones/audits the old version.
      form.set("title", row.title);
      if (row.documentKey) form.set("replaceDocumentKey", row.documentKey);
      form.set("file", newer);
      const data = await api("/api/ingest/file", { method: "POST", body: form });
      setViewing(null);
      setNote(typeof data.warning === "string" && data.warning ? data.warning
        : (t.saved || "Saved") + (data.version ? " · v" + data.version : ""));
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      setError(message.indexOf("allowance") >= 0 || message.indexOf("Subscribe") >= 0 ? t.knowledgeLimit : message);
    } finally {
      knowledgeLock.current = ""; setSaving("");
      listToken.current += 1;
      try { await load(); } catch (err) { setError((current) => current || (err instanceof Error ? err.message : String(err))); }
    }
  }

  function toggleSelected(id: string) {
    setSelected((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : prev.concat(id)));
  }

  function toggleAll() {
    setSelected((prev) => allSelected ? prev.filter((id) => !visibleRows.some((row) => row.id === id)) : Array.from(new Set(prev.concat(visibleRows.map((row) => row.id)))));
  }

  function requestRemove(targets: KnowledgeRecord[]) {
    if (!targets.length || knowledgeLock.current || upgrade.held()) return;
    confirmGate.ask({
      ...confirmCopy(t, "delete", targets.length),
      run: () => removeRows(targets)
    });
  }

  async function downloadFile(row: KnowledgeRecord) {
    if (!row.documentKey || !row.storedFile || knowledgeLock.current || upgrade.held()) return;
    knowledgeLock.current = "download";
    setDownloadingId(row.id);
    setError("");
    try {
      const headers = new Headers();
      const token = sessionStorage.getItem("token");
      if (token) headers.set("Authorization", "Bearer " + token);
      const response = await fetch("/api/knowledge/" + company + "/file/" + encodeURIComponent(row.documentKey), { headers });
      if (!response.ok) {
        let message = response.statusText || "Request failed";
        try {
          const body = await response.json();
          if (body && (body.message || body.error)) message = body.message || body.error;
        } catch {
          /* keep the status text */
        }
        if (response.status === 401) window.dispatchEvent(new Event("funnelai-session-end"));
        throw new Error(message);
      }
      const blob = await response.blob();
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = row.fileName || row.source || "upload";
      document.body.appendChild(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      knowledgeLock.current = "";
      setDownloadingId("");
    }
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
      const deleted = await api("/api/knowledge/" + company + "/delete", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ids: tokens })
      });
      if (deleted && deleted.verifiedRemoved === true) {
        setNote(t.knowledgeDeleteVerified || "Deleted and verified — the bot can no longer find this knowledge. Cached answers were cleared.");
      }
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
          <h1 className="text-4xl leading-none text-[#f4eee2]">{t.knowledge}</h1>
          <p className="mt-1 max-w-3xl text-sm text-slate-400">{copy.intro}</p>
        </div>
        <div className="flex flex-wrap justify-end gap-2">
          <button type="button" className={"rounded border border-slate-600 bg-slate-900 px-3 py-2 text-sm text-slate-100 " + hoverSlate} onClick={() => openComposer("text")}>
            {copy.addNote}
          </button>
          <button type="button" className={"rounded border border-slate-600 bg-slate-900 px-3 py-2 text-sm text-slate-100 " + hoverSlate} onClick={() => openComposer("file")}>
            {copy.addFile}
          </button>
          <button type="button" className={"rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] "} onClick={() => setPlansOpen(true)}>
            {t.knowledgeSubscribe}
          </button>
        </div>
      </div>
      {/* Memory tab hidden from customers (Angeline 2027-01-01): Knowledge only. Backend memory data/APIs stay intact. */}
      {initialLoading && !quota && <SkeletonBlock className="mt-2 h-4 w-48" />}
      {quota && (
        <p className="mt-2 text-sm text-slate-300">
          {copy.counts
            .replace("{docs}", String(rows.length))
            .replace("{plan}", quota.plan === "VIP" ? "VIP" : quota.plan === "PREMIUM" ? "Premium" : "Regular")}
        </p>
      )}
      {plansOpen && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={() => { if (!upgrade.held()) setPlansOpen(false); }}>
          <div className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl" onClick={(event) => event.stopPropagation()}>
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
                        <button type="button" className={"inline-flex shrink-0 items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-1 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 "} disabled={locked} onClick={() => subscribe(plan.id)}>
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
      {(atLimit || error) && (
        <p className="mt-2 flex flex-wrap items-center gap-3 text-sm text-red-300">
          <span>{atLimit ? t.knowledgeLimit : error}</span>
          {error && !atLimit && (
            <button type="button" className={"rounded border border-red-400/50 px-3 py-1 text-xs font-semibold text-red-100 " + hoverSlate}
              onClick={() => { setError(""); if (rows.length === 0) setInitialLoading(true); load().catch((err) => setError(err instanceof Error ? err.message : String(err))); }}>
              {t.retry || "Retry"}
            </button>
          )}
        </p>
      )}
      {note && <p className={"mt-2 text-sm " + (note === t.saved ? "text-emerald-300" : "text-amber-300")} role="status">{note}</p>}

      {composer !== "" && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={() => { if (!locked) setComposer(""); }}>
          <div className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl" onClick={(event) => event.stopPropagation()}>
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-lg">{composer === "text" ? t.knowledgeSave : t.knowledgeUpload}</h2>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 " + hoverSlate} aria-label="Close" onClick={() => { if (!locked) setComposer(""); }}>×</button>
            </div>
            {composer === "text" && (
              <div className="mt-4">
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
                <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 "} disabled={!textDirty || locked} onClick={saveText}>
                  {saving === "text" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
                  {saving === "text" ? t.knowledgeSaving : t.knowledgeSave}
                  {saving === "text" && <SavingDots />}
                </button>
              </div>
            )}
            {composer === "file" && (
              <div className="mt-4">
                <label className="block text-sm text-slate-300">{t.knowledgeFile}</label>
                <input
                  className="mt-2 block text-sm"
                  type="file"
                  accept=".pdf,.doc,.docx,.jpg,.jpeg,.png,.txt"
                  onChange={(e) => setFile(e.target.files?.[0] || null)}
                />
                <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 "} disabled={locked || !file} onClick={upload}>
                  {saving === "file" && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-950 border-t-transparent" aria-hidden="true" />}
                  {saving === "file" ? t.knowledgeSaving : t.knowledgeUpload}
                  {saving === "file" && <SavingDots />}
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold text-slate-200">{copy.knows}</h2>
          {rows.length > 0 && (
            <div className="flex flex-wrap items-center gap-2">
              <label className="flex items-center gap-2 text-xs text-slate-400">
                <input type="checkbox" checked={allSelected} aria-label={t.knowledgeSelectAll} disabled={locked} onChange={toggleAll} />
                {t.knowledgeSelectAll}
              </label>
              <DisabledHint hint={selected.length === 0 ? (t.selectRecordToDelete || "Please select a record to delete") : undefined}>
                <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={selected.length === 0 || locked} onClick={() => requestRemove(rows.filter((row) => selected.includes(row.id)))}>
                  {selectionDeleting && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                  {selectionDeleting ? t.knowledgeDeleting : t.deleteSelected}
                  {selectionDeleting && <SavingDots />}
                </button>
              </DisabledHint>
            </div>
          )}
        </div>
        {rows.length > 0 && (
          <div className="mt-3 flex flex-wrap gap-2" role="group" aria-label={copy.colType}>
            {([["all", copy.filterAll, kindCounts.all], ["file", copy.typeFile, kindCounts.file], ["note", copy.typeNote, kindCounts.note], ["starter", copy.typeStarter, kindCounts.starter]] as Array<["all" | KnowledgeKind, string, number]>).map(([value, label, count]) => (
              <button key={value} type="button" aria-pressed={kindFilter === value} onClick={() => setKindFilter(value)}
                className={"rounded-full border px-3 py-1 text-xs font-semibold " + (kindFilter === value ? "border-[rgba(216,180,106,.7)] bg-[rgba(216,180,106,.16)] text-amber-100" : "border-slate-700 bg-slate-900 text-slate-300 " + hoverSlate)}>
                {label} ({count})
              </button>
            ))}
          </div>
        )}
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
        {initialLoading && rows.length === 0 ? (
          <SkeletonRows count={4} className="mt-3" />
        ) : (
        <div className="mt-3 overflow-x-auto">
        <table className="w-full min-w-[860px] border-collapse text-sm">
          <thead>
            <tr className="border-b border-slate-800 text-left text-xs uppercase tracking-wide text-slate-400">
              <th className="w-10 px-2 py-2"><input type="checkbox" checked={allSelected} aria-label={t.knowledgeSelectAll} disabled={locked || visibleRows.length === 0} onChange={toggleAll} /></th>
              <th className="px-2 py-2 font-semibold">{copy.colName}</th>
              <th className="px-2 py-2 font-semibold">{copy.colFileName}</th>
              <th className="whitespace-nowrap px-2 py-2 font-semibold">{copy.colType}</th>
              <th className="whitespace-nowrap px-2 py-2 font-semibold">{copy.colSize}</th>
              <th className="whitespace-nowrap px-2 py-2 font-semibold">{copy.colVersion}</th>
              <th className="whitespace-nowrap px-2 py-2 font-semibold">{copy.colAdded}</th>
              <th className="whitespace-nowrap px-2 py-2 text-right font-semibold">{copy.colAction}</th>
            </tr>
          </thead>
          <tbody>
          {visibleRows.length === 0 && (
            <tr><td colSpan={8} className="px-2 py-3 text-slate-500">{rows.length === 0 ? t.knowledgeEmpty : copy.noMatch}</td></tr>
          )}
          {visibleRows.map((row) => {
            const rowDeleting = deletingIds.includes(row.id);
            const meta = knowledgeAdded(row);
            return (
              <tr key={row.id} className="cursor-pointer border-b border-slate-800/60 align-top hover:bg-slate-900/60" onClick={() => setViewing(row)}>
                <td className="px-2 py-2" onClick={(event) => event.stopPropagation()}><input type="checkbox" checked={selected.includes(row.id)} aria-label={t.deleteSelected} disabled={locked} onChange={() => toggleSelected(row.id)} /></td>
                <td className="min-w-0 px-2 py-2">
                  <button type="button" className="break-words text-left font-medium text-slate-100 underline-offset-2 hover:underline" onClick={() => setViewing(row)}>{row.title}</button>
                  {row.status === "EXTRACTING" && <span className="ml-2 rounded-full border border-amber-300/80 bg-amber-400/15 px-2 py-0.5 text-[10px] font-semibold text-amber-200">{t.knowledgeExtracting}</span>}
                  {row.superseded && <span className="ml-2 rounded-full border border-amber-300/80 bg-amber-400/15 px-2 py-0.5 text-[10px] font-semibold text-amber-200">{t.knowledgeSuperseded || "Superseded — bot uses newer version"}</span>}
                  {row.status === "FAILED" && <span className="ml-2 rounded-full border border-red-400/80 bg-red-500/15 px-2 py-0.5 text-[10px] font-semibold text-red-300">{t.knowledgeFailed}</span>}
                  {row.status === "FAILED" && row.error && <p className="mt-1 text-xs text-red-300">{row.error}</p>}
                </td>
                <td className="break-all px-2 py-2 text-xs text-slate-400">{knowledgeFileName(row) || "—"}</td>
                <td className="whitespace-nowrap px-2 py-2 text-xs text-slate-300">{knowledgeTypeLabel(row, copy)}</td>
                <td className="whitespace-nowrap px-2 py-2 text-xs text-slate-400">{formatKnowledgeSize(row.fileSize) || "—"}</td>
                <td className="whitespace-nowrap px-2 py-2 text-xs text-slate-400">{row.version != null && row.version > 0 ? "v" + String(row.version) : "—"}</td>
                <td className="whitespace-nowrap px-2 py-2 text-xs text-slate-400"><span title={meta.hover || undefined}>{meta.added || "—"}</span></td>
                <td className="whitespace-nowrap px-2 py-2 text-right" onClick={(event) => event.stopPropagation()}>
                  {row.storedFile && (
                    <button type="button" className={"mr-2 inline-flex items-center gap-2 rounded-lg border border-slate-500 bg-transparent px-3 py-1 text-xs text-slate-100 disabled:opacity-70 " + hoverSlate} disabled={locked || downloadingId !== ""} onClick={() => downloadFile(row)}>
                      {downloadingId === row.id && <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-slate-100 border-t-transparent" aria-hidden="true" />}
                      {t.knowledgeDownload || "Download"}
                    </button>
                  )}
                  <button type="button" className={"inline-flex items-center gap-2 rounded-lg border border-slate-500 bg-transparent px-3 py-1 text-xs text-slate-100 disabled:opacity-70 " + hoverSlate} disabled={locked} onClick={() => requestRemove([row])}>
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
        )}
      </div>
      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <button type="button" aria-expanded={advancedOpen} className="flex w-full flex-wrap items-center justify-between gap-2 text-left" onClick={() => setAdvancedOpen(!advancedOpen)}>
          <span className="text-sm font-semibold text-slate-200">{copy.advanced}</span>
          <span className="text-xs text-slate-400">{advancedOpen ? "▾" : "▸"}</span>
        </button>
        {!advancedOpen && <p className="mt-1 text-xs text-slate-500">{copy.advancedHint}</p>}
        {advancedOpen && (<>
          <BotEvalPanel company={company} t={t} plainTitle={copy.checkAnswers} />
          {conflicts.length > 0 && (
            <div className="mt-4 rounded-xl border border-amber-400/40 bg-amber-950/30 p-4" role="status">
              <h2 className="text-sm font-semibold text-amber-200">{copy.conflicts} ({conflicts.length})</h2>
              <p className="mt-1 text-xs text-amber-100/80">{copy.conflictsLead}</p>
              <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-amber-100">
                {conflicts.slice(0, 10).map((conflict: any, index: number) => (
                  <li key={index} className="break-words">{cleanConflict(String(conflict.message || ""))}</li>
                ))}
              </ul>
            </div>
          )}
          {tombstones.length > 0 && (
            <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
              <h2 className="text-sm text-slate-300">{copy.deleted}</h2>
              <p className="mt-1 text-xs text-slate-500">{copy.deletedHint}</p>
              <ul className="mt-2 space-y-1 text-xs text-slate-400">
                {tombstones.slice(0, 10).map((stone: any, index: number) => (
                  <li key={index} className="break-words">
                    {String(stone.title || stone.source || "Knowledge")}
                    {stone.chunksRemoved ? " · " + String(stone.chunksRemoved) + " sections" : ""}
                    {stone.deletedAt ? " · " + formatKnowledgeDate(String(stone.deletedAt)) : ""}
                  </li>
                ))}
              </ul>
            </div>
          )}
        </>)}
      </div>
      {viewing && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={() => setViewing(null)}>
          <div className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl" onClick={(event) => event.stopPropagation()} role="dialog" aria-modal="true" aria-label={viewing.title}>
            <div className="flex items-start justify-between gap-3">
              <h2 className="break-words text-lg text-slate-100">{viewing.title}</h2>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate} aria-label="Close" onClick={() => setViewing(null)}>×</button>
            </div>
            <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-xs">
              <dt className="font-semibold text-slate-400">{copy.fileName}</dt>
              <dd className="break-all text-slate-200">{knowledgeFileName(viewing) || copy.noFile}</dd>
              <dt className="font-semibold text-slate-400">{copy.source}</dt>
              <dd className="break-all text-slate-200">{viewing.source === "manual" ? copy.manualSource : viewing.source || knowledgeFileName(viewing) || "—"}</dd>
              <dt className="font-semibold text-slate-400">{copy.added}</dt>
              <dd className="text-slate-200">{formatKnowledgeDate(viewing.createdAt) || "—"}</dd>
              <dt className="font-semibold text-slate-400">{copy.sectionsLabel}</dt>
              <dd className="text-slate-200">{String(viewing.pieces.length || viewing.parts || 0)}</dd>
              {viewing.version != null && viewing.version > 0 && (<>
                <dt className="font-semibold text-slate-400">{copy.version}</dt>
                <dd className="text-slate-200">{"v" + String(viewing.version)}</dd>
              </>)}
            </dl>
            <div className="mt-4 max-h-[60vh] space-y-4 overflow-y-auto">
              {viewing.pieces.map((piece, index) => (
                <article key={index}>
                  {piece.title !== "" && <h3 className="text-sm font-medium text-slate-200">{piece.title}</h3>}
                  {piece.content !== "" && <p className={"whitespace-pre-wrap text-sm text-slate-100" + (piece.title !== "" ? " mt-1" : "")}>{piece.content}</p>}
                </article>
              ))}
            </div>
            <div className="mt-4 flex flex-wrap gap-2">
              {viewing.storedFile && (
                <button type="button" className={"rounded border border-slate-600 bg-slate-900 px-3 py-2 text-sm text-slate-100 " + hoverSlate} disabled={downloadingId !== ""} onClick={() => downloadFile(viewing)}>
                  {t.knowledgeDownload || "Download"}
                </button>
              )}
              <label className={"cursor-pointer rounded bg-gold-grad px-3 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 " + (saving === "file" ? "pointer-events-none opacity-60" : "")}>
                {saving === "file" ? t.knowledgeSaving : copy.uploadNewer}
                <input type="file" className="hidden" disabled={saving === "file"}
                  onChange={(event) => { const newer = event.target.files && event.target.files[0]; event.target.value = ""; if (newer) uploadNewer(viewing, newer); }} />
              </label>
              <button type="button" className={"rounded border border-red-400/50 bg-slate-900 px-3 py-2 text-sm text-red-200 " + hoverSlate} onClick={() => requestRemove([viewing])}>
                {t.knowledgeDelete || "Delete"}
              </button>
              <button type="button" className={"rounded border border-slate-600 bg-slate-900 px-3 py-2 text-sm text-slate-100 " + hoverSlate} onClick={() => setViewing(null)}>
                {t.usersCancel || "Cancel"}
              </button>
            </div>
          </div>
        </div>
      )}
      {confirmGate.dialog}
    </section>
  );
}
