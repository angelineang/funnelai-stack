import { useEffect, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { DisabledHint } from "../components/DisabledHint";
import { SkeletonRows } from "../components/Skeleton";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { reorderItem } from "../lib/moveItem";
import { channelIdText, realContact } from "../lib/channelId";
import type { Lang } from "../lib/types";

function promoKind(t: Record<string, string>, category: unknown) {
  if (category === "birthday") return t.promoBirthday || "Birthday promo";
  if (category === "stamp") return t.promoStamp || "Stamp card promo";
  if (category === "other") return t.promoOther || "Other";
  return t.promoGeneral || "General promo";
}

function tagKey(rows: any[]) {
  return rows.map((row) => [row?.id || "", row?.label || "", row?.phrases || "", row?.explicitOnly ? "1" : "0"].join("\t")).join("\n");
}

/** CRM booking requests: dated rows only, newest preferred date first. */
function bookingRequestsForCrm(rows: any[]): any[] {
  const dateKey = (row: any) => {
    const m = String(row?.preferredDate || "").match(/\d{4}-\d{2}-\d{2}/);
    if (m) return m[0];
    const slot = row?.slotStart ? String(row.slotStart).slice(0, 10) : "";
    return /^\d{4}-\d{2}-\d{2}$/.test(slot) ? slot : "";
  };
  return (rows || [])
    .filter((row: any) => row.status !== "SUPERSEDED" && (String(row?.preferredDate || "").trim() !== "" || dateKey(row) !== ""))
    .map((row: any) => row.preferredDate ? row : { ...row, preferredDate: dateKey(row) })
    .sort((a: any, b: any) =>
      (dateKey(b) ? 1 : 0) - (dateKey(a) ? 1 : 0)
      || dateKey(b).localeCompare(dateKey(a))
      || String(b.createdAt || "").localeCompare(String(a.createdAt || ""))
      || Number(b.id || 0) - Number(a.id || 0));
}

/**
 * CRM & Integrations: Booking requests + CRM Integration only.
 * Prospects/conversations live in Chatbot (one home, no duplicate CRM
 * inbox); customer payment history is in the Chatbot profile/captured area.
 */
export function Crm({ company, t, initialTab, tab: controlledTab, onTabChange }: {
  company: string;
  t: Record<string, string>;
  lang?: Lang;
  initialTab?: "requests" | "integration" | "prospects";
  initialSource?: string;
  tab?: "requests" | "integration";
  onTabChange?: (next: "requests" | "integration") => void;
}) {
  const [ownTab, setOwnTab] = useRememberedTab("crmTab",
    initialTab === "integration" ? "integration" : "requests", ["requests", "integration"] as const);
  const tab = controlledTab || ownTab;
  const setTab = onTabChange || setOwnTab;
  const [requests, setRequests] = useState<any[]>([]);
  const [promos, setPromos] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [note, setNote] = useState("");
  const [tagRows, setTagRows] = useState<any[]>([]);
  const [tagSnap, setTagSnap] = useState("");
  const [dragFrom, setDragFrom] = useState<number | null>(null);
  const [dragOver, setDragOver] = useState<number | null>(null);
  const action = useActionLock();
  const confirmGate = useConfirm(t.usersCancel || "Cancel");
  const tagDirty = tagKey(tagRows) !== tagSnap;
  const tagSelectedCount = tagRows.filter((row) => row.selected).length;

  async function loadRequests() {
    const data = await api("/api/bookings/" + company);
    setRequests(bookingRequestsForCrm(data.bookings || []));
  }
  async function confirmRequest(id: number) {
    if (!action.start("confirm-" + id)) return;
    setError(""); setNote("");
    try {
      await api("/api/bookings/" + company + "/" + id + "/confirm", { method: "POST" });
      await loadRequests();
      setNote(t.bookingConfirmedNote || "Confirmed. The customer was told in the same chat.");
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally { action.finish(); }
  }
  async function rejectRequest(id: number) {
    if (!action.start("reject-" + id)) return;
    setError(""); setNote("");
    try {
      await api("/api/bookings/" + company + "/" + id + "/reject", { method: "POST" });
      await loadRequests();
      setNote(t.bookingRejectedNote || "Rejected. The customer was told in the same chat.");
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally { action.finish(); }
  }
  async function loadPromos() {
    const data = await api("/api/promotions/" + company);
    setPromos(data.promotions || []);
  }
  async function loadTags() {
    const data = await api("/api/settings/tags/" + company);
    const tags = data.tags || [];
    setTagRows(tags);
    setTagSnap(tagKey(tags));
  }
  async function reloadInitial() {
    setError("");
    if (requests.length === 0 && promos.length === 0 && tagRows.length === 0) setInitialLoading(true);
    try {
      await Promise.all([loadRequests(), loadPromos(), loadTags()]);
    } catch (err: any) {
      setError(String(err.message || err));
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    void reloadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  function requestDeactivatePromo(id: number) {
    if (action.held()) return;
    confirmGate.ask({ ...confirmCopy(t, "deactivate", 1), run: () => deactivatePromo(id) });
  }
  async function deactivatePromo(id: number) {
    if (!action.start("off:" + id)) return;
    setError("");
    try {
      await api("/api/promotions/" + company + "/" + id, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ active: false })
      });
      await loadPromos();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally { action.finish(); }
  }
  function patchTag(index: number, patch: Record<string, unknown>) {
    setTagRows(tagRows.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }
  async function saveTags() {
    if (!tagDirty) return;
    if (!action.start("tags")) return;
    setError(""); setNote("");
    try {
      const data = await api("/api/settings/tags/" + company, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          tags: tagRows
            .filter((row) => String(row.label || "").trim())
            .map((row) => ({
              id: row.id || "",
              label: row.label,
              phrases: row.phrases || "",
              explicitOnly: !!row.explicitOnly
            }))
        })
      });
      const tags = data.tags || [];
      setTagRows(tags);
      setTagSnap(tagKey(tags));
      setNote(t.saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally { action.finish(); }
  }

  const tabClass = (active: boolean) =>
    "px-4 py-2 text-sm font-medium border-b-2 transition-colors " +
    (active ? "border-[#d8b46a] text-[#f1dba4]" : "border-transparent text-slate-400 hover:text-slate-200");

  return (
    <section>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{t.crm}</h1>
      {error && <p className="mt-2 text-sm text-red-300">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>{t.retry || "Retry"}</button></p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}
      <div className="mt-4 flex border-b border-slate-700">
        <button type="button" className={tabClass(tab === "requests")} onClick={() => { setTab("requests"); loadRequests().catch((err) => setError(String(err.message || err))); }}>
          {t.bookingRequests || "Booking requests"}
        </button>
        <button type="button" className={tabClass(tab === "integration")} onClick={() => setTab("integration")}>
          {t.crmIntegration || "CRM Integration"}
        </button>
      </div>

      {tab === "requests" && (
        <div className="mt-4 overflow-x-auto rounded-xl border border-slate-800 bg-slate-950">
          {initialLoading && requests.length === 0
            ? <div className="p-4"><SkeletonRows count={4} /></div>
            : requests.length === 0 && <p className="p-4 text-sm text-slate-500">{t.bookingEmpty || "No booking requests yet."}</p>}
          {requests.length > 0 && (
            <table className="w-full min-w-[52rem] border-collapse text-left text-sm">
              <thead>
                <tr className="text-xs text-slate-500">
                  <th className="px-3 py-2 font-medium">{t.bookingName || "Name"}</th>
                  <th className="px-3 py-2 font-medium">{t.bookingContact || "Contact"}</th>
                  <th className="px-3 py-2 font-medium">{t.bookingTreatment || "Treatment"}</th>
                  <th className="px-3 py-2 font-medium">{t.bookingDate || "Preferred date"}</th>
                  <th className="px-3 py-2 font-medium">{t.bookingTime || "Time"}</th>
                  <th className="px-3 py-2 font-medium">{t.bookingStatus || "Status"}</th>
                  <th className="px-3 py-2 font-medium"></th>
                </tr>
              </thead>
              <tbody>
                {requests.map((row) => {
                  const waiting = row.status === "SENT_TO_RECEPTIONIST" || row.status === "COLLECTING";
                  const confirmed = row.status === "CONFIRMED" || row.booked;
                  const rejected = row.status === "REJECTED";
                  const expired = row.status === "EXPIRED";
                  return (
                    <tr key={row.id} className="border-t border-slate-800 align-top">
                      <td className="px-3 py-2">{row.name || "—"}</td>
                      <td className="px-3 py-2">{realContact(row) || channelIdText(row) || "—"}</td>
                      <td className="px-3 py-2">{row.treatment || "—"}</td>
                      <td className="px-3 py-2">{row.preferredDate || "—"}</td>
                      <td className="px-3 py-2">{row.preferredTime || "—"}</td>
                      <td className="px-3 py-2">
                        <span className={confirmed ? "text-emerald-300" : rejected ? "text-rose-300" : "text-amber-200"}>
                          {confirmed
                            ? (t.bookingConfirmed || "Confirmed")
                            : rejected
                              ? (t.bookingRejected || "Rejected")
                              : expired
                                ? (t.bookingExpired || "Expired")
                                : (t.bookingWaiting || "Waiting for the team")}
                        </span>
                      </td>
                      <td className="px-3 py-2">
                        {waiting && (
                          <div className="flex flex-wrap gap-2">
                            <button
                              type="button"
                              className={"rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-2 py-1 text-xs font-medium font-bold text-[#1a1206] disabled:opacity-70 "}
                              disabled={action.busy !== ""}
                              onClick={() => confirmRequest(row.id)}
                            >
                              {action.busy === "confirm-" + row.id ? (t.actionWorking || "Working") : (t.bookingConfirm || "Confirm")}
                            </button>
                            <button
                              type="button"
                              className={"rounded bg-slate-800 px-2 py-1 text-xs font-medium text-rose-200 disabled:opacity-70 " + hoverSlate}
                              disabled={action.busy !== ""}
                              onClick={() => rejectRequest(row.id)}
                            >
                              {action.busy === "reject-" + row.id ? (t.actionWorking || "Working") : (t.bookingReject || "Reject")}
                            </button>
                          </div>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          )}
        </div>
      )}


      {/* CRM Integration tab — tags + promotions */}
      {tab === "integration" && <div className="mt-4 space-y-4">
      <div className="rounded-xl border border-slate-800 bg-slate-950 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm text-slate-300">{t.crmTagsTitle}</h2>
          <div className="flex gap-2">
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setTagRows(tagRows.concat([{ id: "", label: "", phrases: "", explicitOnly: false, selected: false }]))}>{t.addRow}</button>
            <DisabledHint hint={tagSelectedCount === 0 ? (t.selectRecordToDelete || "Please select a record to delete") : undefined}>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={tagSelectedCount === 0} onClick={() => {
                if (!tagSelectedCount) return;
                const next = tagRows.filter((row) => !row.selected);
                confirmGate.ask({
                  ...confirmCopy(t, "delete", tagSelectedCount),
                  run: () => setTagRows(next)
                });
              }}>{t.deleteSelected}</button>
            </DisabledHint>
          </div>
        </div>
        <p className="mt-1 text-sm text-slate-400">{t.crmTagsIntro}</p>
        <p className="mt-1 text-xs text-slate-500">{t.crmTagsDragHint || "Drag the handle to change tag order."}</p>
        {initialLoading && tagRows.length === 0
          ? <SkeletonRows count={3} className="mt-3" />
          : tagRows.length === 0 && <p className="mt-3 text-sm text-slate-500">{t.crmTagsEmpty}</p>}
        <ul className="mt-3 space-y-2">
          {tagRows.map((row, index) => (
            <li
              key={"tag-" + index}
              onDragOver={(e) => {
                e.preventDefault();
                e.dataTransfer.dropEffect = "move";
                if (dragOver !== index) setDragOver(index);
              }}
              onDragLeave={() => {
                if (dragOver === index) setDragOver(null);
              }}
              onDrop={(e) => {
                e.preventDefault();
                const from = dragFrom ?? Number(e.dataTransfer.getData("text/plain"));
                if (Number.isFinite(from)) {
                  setTagRows((rows) => reorderItem(rows, from, index));
                }
                setDragFrom(null);
                setDragOver(null);
              }}
              className={
                "flex flex-wrap items-center gap-2 rounded bg-slate-900 p-2 text-sm " +
                (dragOver === index ? "ring-1 ring-teal-500/70 " : "") +
                (dragFrom === index ? "opacity-60 " : "")
              }
            >
              <span
                draggable
                onDragStart={(e) => {
                  setDragFrom(index);
                  e.dataTransfer.effectAllowed = "move";
                  e.dataTransfer.setData("text/plain", String(index));
                }}
                onDragEnd={() => {
                  setDragFrom(null);
                  setDragOver(null);
                }}
                className="cursor-grab select-none px-1 text-slate-500 active:cursor-grabbing"
                title={t.crmTagsDragHint || "Drag to reorder"}
                aria-label={t.crmTagsDragHint || "Drag to reorder"}
              >
                ⋮⋮
              </span>
              <input type="checkbox" checked={!!row.selected} aria-label={t.deleteSelected} onChange={(e) => patchTag(index, { selected: e.target.checked })} />
              <input className="w-40 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.tagLabel} value={row.label || ""} onChange={(e) => patchTag(index, { label: e.target.value })} />
              <input className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-950 px-2 py-1" placeholder={t.phrases} value={row.phrases || ""} onChange={(e) => patchTag(index, { phrases: e.target.value })} />
              <label className="flex items-center gap-1 text-xs text-slate-300">
                <input type="checkbox" checked={!!row.explicitOnly} onChange={(e) => patchTag(index, { explicitOnly: e.target.checked })} />
                {t.explicitOnly}
              </label>
            </li>
          ))}
        </ul>
        <button type="button" className={"mt-3 inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 "} disabled={!tagDirty || action.busy !== ""} onClick={saveTags}>
          {action.busy === "tags" && <BusySpinner />}
          {action.busy === "tags" ? t.knowledgeSaving : t.save}
          {action.busy === "tags" && <SavingDots />}
        </button>
        {action.busy === "tags" && <BusyLine label={t.knowledgeSaving} />}
      </div>

      <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-4">
        <h2 className="text-sm text-slate-300">{t.promotions}</h2>
        {initialLoading && promos.length === 0 && <SkeletonRows count={3} className="mt-3" />}
        <ul className="mt-3 space-y-2 text-sm">
          {promos.map((promo) => (
            <li key={promo.id} className="flex flex-wrap items-center justify-between gap-2 rounded bg-slate-900 px-3 py-2">
              <div>
                <div className="font-medium">{promo.title} <span className="text-xs text-slate-500">· {promoKind(t, promo.category)}</span> {!promo.active && <span className="text-xs text-slate-500">({t.inactive})</span>}</div>
                <div className="text-xs text-slate-400">{promo.details}</div>
                {promo.remarks ? <div className="text-xs text-slate-500">{promo.remarks}</div> : null}
                <div className="text-xs text-slate-500">{promo.startsOn || "—"} → {promo.endsOn || "—"}{promo.expired ? " · " + (t.promoExpired || "Expired") : promo.runningToday ? " · today" : ""}</div>
              </div>
              {promo.active && (
                <button type="button" className={"inline-flex items-center gap-2 rounded bg-slate-800 px-2 py-1 text-xs disabled:opacity-70 " + hoverSlate} disabled={action.busy !== ""} onClick={() => requestDeactivatePromo(promo.id)}>
                  {action.busy === "off:" + promo.id && <BusySpinner onDark />}
                  {action.busy === "off:" + promo.id ? t.actionWorking : t.deactivate}
                  {action.busy === "off:" + promo.id && <SavingDots />}
                </button>
              )}
            </li>
          ))}
        </ul>
        {action.busy.indexOf("off:") === 0 && <BusyLine label={t.actionWorking} />}
      </div>
      </div>}
      {confirmGate.dialog}
    </section>
  );
}
