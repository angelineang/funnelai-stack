import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { SkeletonRows } from "./Skeleton";
import { SavingDots } from "./Busy";

/**
 * Train bot > Memory tab: Muse-style curated long-term memory.
 * Distilled business facts by category topic file, versioned with
 * supersede-on-edit, plus the correction/unanswered proposals queue
 * (staff approve before anything is saved as memory).
 */

export const MEMORY_CATEGORIES = ["POLICIES", "PRICING", "SERVICES", "TONE", "OPERATIONS", "GENERAL"];

export function categoryLabel(category: string, t: Record<string, string>) {
  const key = "memoryCat" + String(category || "GENERAL").charAt(0)
    + String(category || "GENERAL").slice(1).toLowerCase();
  return t[key] || category;
}

function sourceLabel(source: string, t: Record<string, string>) {
  if (source === "CORRECTION") return t.memorySourceCorrection || "Staff correction";
  if (source === "KNOWLEDGE") return t.memorySourceKnowledge || "From knowledge document";
  if (source === "UNANSWERED") return t.memorySourceUnanswered || "Unanswered question";
  if (source === "SETUP") return t.memorySourceSetup || "From business setup";
  if (source === "CUSTOMER_CHAT") return t.memorySourceCustomerChat || "From customer chat";
  if (source === "BOOKING") return t.memorySourceBooking || "From bookings";
  if (source === "LEAD") return t.memorySourceLead || "From customer details";
  return t.memorySourceManual || "Manual";
}

function dateLabel(value: any) {
  if (!value) return "";
  return String(value).slice(0, 10);
}

export function MemoryPanel({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [showHistory, setShowHistory] = useState(false);
  const [busy, setBusy] = useState("");
  const [editing, setEditing] = useState<any>(null);
  const [historyFor, setHistoryFor] = useState<any>(null);
  const [versions, setVersions] = useState<any[] | null>(null);
  const [manualOpen, setManualOpen] = useState(false);

  // Add form
  const [addCategory, setAddCategory] = useState("GENERAL");
  const [addTitle, setAddTitle] = useState("");
  const [addContent, setAddContent] = useState("");
  const [addEffective, setAddEffective] = useState("");
  const addDirty = addTitle.trim() !== "" && addContent.trim() !== "";

  // Proposal edits keyed by proposal key
  const [proposalText, setProposalText] = useState<Record<string, string>>({});
  const [proposalCat, setProposalCat] = useState<Record<string, string>>({});

  const load = useCallback(() => {
    if (!company) { setLoading(false); return; }
    setLoading(true);
    api("/api/bot/" + company + "/tenant-memory?includeHistory=" + (showHistory ? "true" : "false"))
      .then((d) => { setData(d); setError(""); })
      .catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => setLoading(false));
  }, [company, showHistory]);

  useEffect(() => { setData(null); }, [company]);
  useEffect(load, [load]);

  async function act(key: string, run: () => Promise<any>, doneNote?: string) {
    if (busy) return;
    setBusy(key);
    setError("");
    setNote("");
    try {
      await run();
      if (doneNote) setNote(doneNote);
      load();
      window.dispatchEvent(new Event("learning-digest-changed"));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setBusy("");
    }
  }

  const memories: any[] = data && Array.isArray(data.memories) ? data.memories : [];
  const proposals: any[] = data && Array.isArray(data.proposals) ? data.proposals : [];
  const grouped = MEMORY_CATEGORIES
    .map((category) => ({ category, rows: memories.filter((m) => m.category === category) }))
    .filter((group) => group.rows.length > 0);

  return (
    <div className="mt-4 space-y-4">
      <div className="rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-4 shadow-lift">
        <h2 className="text-lg text-[#f4eee2]">
          {t.memoryProposals || "Facts to check"} ({proposals.length})
        </h2>
        <p className="mt-1 text-xs text-[#f1dba4]">
          {t.memoryExplain || "Facts the bot must get right. Approve only if correct."}
        </p>
        <p className="mt-1 text-sm text-slate-400">
          {t.memoryProposalsLead || "Most info stays in Knowledge — you do not need to approve everything. Reject anything unclear."}
        </p>
        <p className="mt-1 text-xs text-[#f1dba4]">
          {t.memoryHoursNote || "Opening and rest hours come from Booking calendar settings — you do not need to add them here."}
        </p>
        {proposals.length > 1 && (
          <button type="button" disabled={busy !== ""}
            className={"mt-3 rounded border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate}
            onClick={() => act("reject-all", async () => {
              for (const item of proposals) {
                if (item.kind === "seed" && item.id != null) {
                  await api("/api/bot/" + company + "/tenant-memory/seed-proposals/" + item.id + "/reject", { method: "POST", body: JSON.stringify({}) });
                } else if (item.id != null) {
                  await api("/api/bot/" + company + "/suggestions/" + item.id + "/reject", { method: "POST", body: JSON.stringify({}) });
                }
              }
            }, t.memoryRejectedAll || "Cleared. Nothing was saved as memory.")}>
            {t.memoryRejectAll || "Reject all"}
          </button>
        )}
        {loading && !data ? (
          <SkeletonRows count={3} className="mt-4" />
        ) : proposals.length === 0 ? (
          <p className="mt-3 text-sm text-slate-400">{t.memoryProposalsEmpty || "Nothing to check. The bot uses your Knowledge documents and Booking calendar settings."}</p>
        ) : (
          <div className="mt-3 space-y-3">
            {proposals.map((item) => {
              const key = String(item.kind || "suggestion") + ":" + String(item.id ?? item.question);
              const text = proposalText[key] ?? item.suggestedAnswer ?? "";
              const category = proposalCat[key] ?? item.suggestedCategory ?? "GENERAL";
              return (
                <div key={key} className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-3">
                  <p className="flex flex-wrap items-center gap-2 text-xs">
                    <span className="rounded-full border border-[rgba(216,180,106,.4)] bg-[rgba(216,180,106,.1)] px-2 py-0.5 font-semibold text-[#f6e2ad]">
                      {sourceLabel(item.source, t)}
                    </span>
                    {item.sourceRef && String(item.sourceRef).includes("title:") && (
                      <span className="text-slate-500">
                        {(t.memoryFromDocument || "From your document:") + " " + String(item.sourceRef).split("title:")[1]}
                      </span>
                    )}
                    <span className="text-slate-400">×{item.hitCount || 1}</span>
                    {item.sensitive && (
                      <span className="text-amber-300">{t.memorySensitiveWarn || "Contains sensitive detail — remove it before saving."}</span>
                    )}
                  </p>
                  <p className="mt-2 break-words text-sm font-semibold text-slate-100">{item.question}</p>
                  {item.botAnswer ? (
                    <p className="mt-1 break-words text-sm text-slate-400">
                      {(t.digestBotSaid || "Bot said:") + " " + item.botAnswer}
                    </p>
                  ) : null}
                  <div className="mt-2 flex flex-wrap gap-2">
                    <select aria-label={t.memoryCategory || "Category"} value={category}
                      onChange={(e) => setProposalCat((prev) => ({ ...prev, [key]: e.target.value }))}
                      className="rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100">
                      {MEMORY_CATEGORIES.map((c) => (
                        <option key={c} value={c}>{categoryLabel(c, t)}</option>
                      ))}
                    </select>
                  </div>
                  <textarea rows={2} value={text}
                    onChange={(e) => setProposalText((prev) => ({ ...prev, [key]: e.target.value }))}
                    placeholder={t.memoryProposalPlaceholder || "Write the correct fact to remember…"}
                    className="mt-2 w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
                  <div className="mt-2 flex flex-wrap gap-2">
                    <button type="button" disabled={busy !== "" || text.trim() === ""}
                      className="rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60"
                      onClick={() => act("proposal-" + key, async () => {
                        if (item.kind === "seed" && item.id != null) {
                          await api("/api/bot/" + company + "/tenant-memory/seed-proposals/" + item.id + "/approve", {
                            method: "POST",
                            body: JSON.stringify({ category, title: item.suggestedTitle || item.question, content: text.trim() })
                          });
                        } else if (item.id != null) {
                          await api("/api/bot/" + company + "/tenant-memory/proposals/" + item.id + "/approve", {
                            method: "POST",
                            body: JSON.stringify({ category, title: item.suggestedTitle || item.question, content: text.trim() })
                          });
                        } else {
                          await api("/api/bot/" + company + "/tenant-memory/proposals/approve-unanswered", {
                            method: "POST",
                            body: JSON.stringify({ question: item.question, category, title: item.suggestedTitle || item.question, content: text.trim() })
                          });
                        }
                      }, t.memorySaved || "Memory saved. New replies use it first.")}>
                      {t.memoryApprove || "Approve as memory"}
                    </button>
                    <button type="button" disabled={busy !== ""}
                      className={"rounded border border-slate-600 px-3 py-2 text-sm text-slate-100 disabled:opacity-60 " + hoverSlate}
                      onClick={() => act("proposal-reject-" + key, async () => {
                        if (item.kind === "seed" && item.id != null) {
                          await api("/api/bot/" + company + "/tenant-memory/seed-proposals/" + item.id + "/reject", {
                            method: "POST", body: JSON.stringify({})
                          });
                        } else if (item.id != null) {
                          await api("/api/bot/" + company + "/suggestions/" + item.id + "/reject", {
                            method: "POST", body: JSON.stringify({})
                          });
                        } else {
                          await api("/api/bot/" + company + "/suggestions/reject-unanswered", {
                            method: "POST", body: JSON.stringify({ question: item.question })
                          });
                        }
                      })}>
                      {t.digestReject || "Reject"}
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      <div className="rounded-[20px] border border-[rgba(216,180,106,.35)] bg-card-grad p-4 shadow-lift">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0">
            <h2 className="text-lg text-[#f4eee2]">{t.memoryTitle || "Curated memory"}</h2>
            <p className="mt-1 max-w-3xl text-sm text-slate-400">
              {t.memoryLead || "Knowledge = documents the bot searches. Memory = confirmed facts the bot trusts first. Proposals below are auto-drafted from your setup, knowledge, corrections and chats — just approve, edit or reject. You do not need to write memory from scratch."}
            </p>
            {data && (data.seedCreated > 0 || proposals.length > 0) && (
              <p className="mt-1 text-xs text-[#f1dba4]">
                {(t.memorySeedNote || "Auto-drafted proposals: {n} waiting. Nothing is trusted until you approve it.")
                  .replace("{n}", String(proposals.length))}
              </p>
            )}
          </div>
          <label className="flex shrink-0 items-center gap-2 text-xs text-slate-300">
            <input type="checkbox" checked={showHistory} onChange={(e) => setShowHistory(e.target.checked)} />
            {t.memoryShowHistory || "Show superseded / deleted"}
          </label>
        </div>

        {error && (
          <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-red-300" role="status">
            <span>{error}</span>
            <button type="button" className={"rounded border border-slate-600 px-3 py-1 text-xs text-slate-100 " + hoverSlate}
              onClick={load}>{t.retry || "Retry"}</button>
          </p>
        )}
        {note && <p className="mt-3 text-sm text-emerald-300" role="status">{note}</p>}

        <div className="mt-4">
          <button type="button" className={"text-xs text-slate-400 underline-offset-2 hover:underline " + hoverSlate}
            onClick={() => setManualOpen((open) => !open)}>
            {manualOpen ? (t.memoryManualHide || "Hide manual add") : (t.memoryManualShow || "Add manually (optional)")}
          </button>
        </div>
        {manualOpen && (
        <div className="mt-2 grid gap-2 rounded-2xl border border-slate-800 bg-[#0f1a31] p-3 sm:grid-cols-[10rem_1fr_9rem]">
          <select aria-label={t.memoryCategory || "Category"} value={addCategory}
            onChange={(e) => setAddCategory(e.target.value)}
            className="rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100">
            {MEMORY_CATEGORIES.map((category) => (
              <option key={category} value={category}>{categoryLabel(category, t)}</option>
            ))}
          </select>
          <input value={addTitle} onChange={(e) => setAddTitle(e.target.value)}
            placeholder={t.memoryTitlePlaceholder || "Fact title, e.g. Parking"}
            className="rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
          <input type="date" aria-label={t.memoryEffective || "Effective date"} value={addEffective}
            onChange={(e) => setAddEffective(e.target.value)}
            className="rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
          <textarea value={addContent} onChange={(e) => setAddContent(e.target.value)} rows={2}
            placeholder={t.memoryContentPlaceholder || "The current fact, e.g. Free parking behind the shop."}
            className="rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100 sm:col-span-3" />
          <div className="sm:col-span-3">
            <button type="button" disabled={!addDirty || busy !== ""}
              className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60"
              onClick={() => act("add", async () => {
                await api("/api/bot/" + company + "/tenant-memory", {
                  method: "POST",
                  body: JSON.stringify({ category: addCategory, title: addTitle.trim(), content: addContent.trim(), effectiveAt: addEffective || null })
                });
                setAddTitle(""); setAddContent(""); setAddEffective("");
              }, t.memorySaved || "Memory saved. New replies use it first.")}>
              {busy === "add" ? (t.memorySaving || "Saving") : (t.memoryAdd || "Add memory")}
              {busy === "add" && <SavingDots />}
            </button>
            <span className="ml-3 text-xs text-slate-500">
              {t.memoryNoSensitive || "Never store IC numbers, card details, passwords or customer medical detail here."}
            </span>
          </div>
        </div>

        )}
        {loading && !data ? (
          <SkeletonRows count={4} className="mt-4" />
        ) : memories.length === 0 ? (
          <p className="mt-4 text-sm text-slate-400">
            {t.memoryEmpty || "No confirmed memory yet. Approve an auto-drafted proposal below and the bot will trust that fact first, ahead of knowledge documents."}
          </p>
        ) : (
          <div className="mt-4 space-y-4">
            {grouped.map((group) => (
              <div key={group.category}>
                <h3 className="text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">
                  {categoryLabel(group.category, t)} ({group.rows.length})
                </h3>
                <ul className="mt-2 space-y-2">
                  {group.rows.map((row) => (
                    <li key={row.id} className="rounded-2xl border border-slate-800 bg-slate-900 px-3 py-2.5">
                      <p className="flex flex-wrap items-center gap-2">
                        <span className="min-w-0 flex-1 break-words font-medium text-slate-100">{row.title}</span>
                        <span className="rounded-full bg-[rgba(216,180,106,.15)] px-2 py-0.5 text-[10px] font-bold text-[#f1dba4]">
                          v{row.version}
                        </span>
                        {row.status !== "ACTIVE" && (
                          <span className="rounded-full border border-amber-300/80 bg-amber-400/15 px-2 py-0.5 text-[10px] font-semibold text-amber-200">
                            {row.status === "DELETED"
                              ? (t.memoryDeleted || "Deleted")
                              : (t.memorySuperseded || "Superseded — bot uses newer version")}
                          </span>
                        )}
                      </p>
                      <p className="mt-1 whitespace-pre-wrap break-words text-sm text-slate-300">{row.content}</p>
                      <p className="mt-1 text-xs text-slate-500">
                        {[
                          sourceLabel(row.source, t),
                          row.effectiveAt ? (t.memoryEffective || "Effective") + " " + dateLabel(row.effectiveAt) : "",
                          row.updatedAt ? (t.memoryUpdated || "Updated") + " " + dateLabel(row.updatedAt) : "",
                          "#" + row.id
                        ].filter(Boolean).join(" · ")}
                      </p>
                      <div className="mt-2 flex flex-wrap gap-2">
                        {row.status === "ACTIVE" && (
                          <>
                            <button type="button" disabled={busy !== ""}
                              className={"rounded border border-slate-600 px-3 py-1 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate}
                              onClick={() => setEditing({ ...row })}>{t.usersEdit || "Edit"}</button>
                            <button type="button" disabled={busy !== ""}
                              className={"rounded border border-slate-600 px-3 py-1 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate}
                              onClick={() => act("retire-" + row.id, () =>
                                api("/api/bot/" + company + "/tenant-memory/" + row.id + "/supersede", {
                                  method: "POST", body: JSON.stringify({})
                                }), t.memoryRetired || "Retired. The bot no longer uses this version.")}>
                              {t.memoryRetire || "Retire (supersede)"}
                            </button>
                            <button type="button" disabled={busy !== ""}
                              className={"rounded border border-red-400/50 px-3 py-1 text-xs text-red-200 disabled:opacity-60 " + hoverSlate}
                              onClick={() => {
                                if (!window.confirm(t.memoryDeleteConfirm || "Delete this memory? The bot will stop using it. History is kept for audit.")) return;
                                act("delete-" + row.id, () =>
                                  api("/api/bot/" + company + "/tenant-memory/" + row.id, { method: "DELETE" }),
                                  t.memoryDeletedNote || "Memory deleted.");
                              }}>
                              {t.usersDelete || "Delete"}
                            </button>
                          </>
                        )}
                        <button type="button" disabled={busy !== ""}
                          className={"rounded border border-slate-600 px-3 py-1 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate}
                          onClick={() => {
                            setHistoryFor(row); setVersions(null);
                            api("/api/bot/" + company + "/tenant-memory/" + row.id + "/history")
                              .then((d) => setVersions(Array.isArray(d.versions) ? d.versions : []))
                              .catch((err) => setError(err instanceof Error ? err.message : String(err)));
                          }}>
                          {t.memoryHistory || "Version history"}
                        </button>
                      </div>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        )}
      </div>

      {editing && (
        <MemoryEditModal company={company} t={t} row={editing}
          onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); setNote(t.memorySaved || "Memory saved. New replies use it first."); load(); }} />
      )}
      {historyFor && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4"
          onClick={() => setHistoryFor(null)}>
          <div role="dialog" aria-modal="true" aria-label={t.memoryHistory || "Version history"}
            className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-lift"
            onClick={(event) => event.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <h2 className="break-words text-lg text-slate-100">
                {(t.memoryHistory || "Version history")} — {historyFor.title}
              </h2>
              <button type="button" aria-label="Close" onClick={() => setHistoryFor(null)}
                className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate}>×</button>
            </div>
            {versions === null ? <SkeletonRows count={3} className="mt-4" /> : (
              <ul className="mt-4 space-y-2">
                {versions.map((row) => (
                  <li key={row.id} className="rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-sm">
                    <p className="flex flex-wrap gap-2 text-xs text-slate-400">
                      <span className="font-bold text-[#f1dba4]">v{row.version}</span>
                      <span>{row.status}</span>
                      <span>{sourceLabel(row.source, t)}</span>
                      <span>{dateLabel(row.updatedAt)}</span>
                      {row.effectiveAt && <span>{(t.memoryEffective || "Effective") + " " + dateLabel(row.effectiveAt)}</span>}
                    </p>
                    <p className="mt-1 whitespace-pre-wrap break-words text-slate-200">{row.content}</p>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

function MemoryEditModal({ company, t, row, onClose, onSaved }: {
  company: string;
  t: Record<string, string>;
  row: any;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [category, setCategory] = useState(String(row.category || "GENERAL"));
  const [title, setTitle] = useState(String(row.title || ""));
  const [content, setContent] = useState(String(row.content || ""));
  const [effective, setEffective] = useState(dateLabel(row.effectiveAt));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const dirty = category !== row.category || title !== row.title
    || content !== row.content || effective !== dateLabel(row.effectiveAt);

  async function save() {
    if (!dirty || saving || title.trim() === "" || content.trim() === "") return;
    setSaving(true);
    setError("");
    try {
      await api("/api/bot/" + company + "/tenant-memory/" + row.id, {
        method: "PUT",
        body: JSON.stringify({ category, title: title.trim(), content: content.trim(), effectiveAt: effective || null })
      });
      onSaved();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={onClose}>
      <div role="dialog" aria-modal="true" aria-label={t.memoryEdit || "Edit memory"}
        className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-lift"
        onClick={(event) => event.stopPropagation()}>
        <div className="flex items-start justify-between gap-3">
          <h2 className="text-lg text-slate-100">{t.memoryEdit || "Edit memory"} · v{row.version} → v{Number(row.version || 1) + 1}</h2>
          <button type="button" aria-label="Close" onClick={onClose}
            className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate}>×</button>
        </div>
        <p className="mt-1 text-xs text-slate-400">
          {t.memoryEditLead || "Saving creates a new version and supersedes the old one. The old version stays in history and stops being used."}
        </p>
        {error && <p className="mt-3 text-sm text-red-300" role="status">{error}</p>}
        <div className="mt-4 space-y-2">
          <select aria-label={t.memoryCategory || "Category"} value={category}
            onChange={(e) => setCategory(e.target.value)}
            className="w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100">
            {MEMORY_CATEGORIES.map((c) => (
              <option key={c} value={c}>{categoryLabel(c, t)}</option>
            ))}
          </select>
          <input value={title} onChange={(e) => setTitle(e.target.value)}
            placeholder={t.memoryTitlePlaceholder || "Fact title"}
            className="w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
          <textarea value={content} onChange={(e) => setContent(e.target.value)} rows={4}
            placeholder={t.memoryContentPlaceholder || "The current fact…"}
            className="w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
          <label className="block text-xs text-slate-400">
            {t.memoryEffective || "Effective date"}
            <input type="date" value={effective} onChange={(e) => setEffective(e.target.value)}
              className="mt-1 block rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
          </label>
        </div>
        <div className="mt-4 flex flex-wrap gap-2">
          <button type="button" disabled={!dirty || saving || title.trim() === "" || content.trim() === ""}
            className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60"
            onClick={save}>
            {saving ? (t.memorySaving || "Saving") : (t.memorySaveNewVersion || "Save as new version")}
            {saving && <SavingDots />}
          </button>
          <button type="button" onClick={onClose}
            className={"rounded border border-slate-600 px-3 py-2 text-sm text-slate-100 " + hoverSlate}>
            {t.usersCancel || "Cancel"}
          </button>
        </div>
      </div>
    </div>
  );
}
