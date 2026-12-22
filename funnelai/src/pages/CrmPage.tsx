import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { DisabledHint } from "../components/DisabledHint";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverActive, hoverSlate } from "../lib/hover";
import { reorderItem } from "../lib/moveItem";
import { MaskedIc, isSensitiveLabel } from "../components/SensitiveId";
import { channelIdText, maskChannelId, realContact } from "../lib/channelId";
import { WalletCardButtons } from "../components/WalletPanel";
import { walletCopy } from "../lib/wallet";
import type { Lang } from "../lib/types";

function LeadPayments({ company, leadId, t }: { company: string; leadId: unknown; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  useEffect(() => {
    if (!leadId) { setData(null); return; }
    let live = true;
    api("/api/payments/" + company + "/lead/" + leadId)
      .then((out: any) => { if (live) setData(out); })
      .catch(() => { if (live) setData(null); });
    return () => { live = false; };
  }, [company, leadId]);
  if (!leadId || !data) return null;
  const rows: any[] = data.payments || [];
  return (
    <div className="mt-3 rounded bg-slate-900 p-3">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="font-medium text-[#f4e4b8]">{t.paymentHistory || "Payment history"}</span>
        <span className="text-xs text-slate-400">{t.paymentTotalPaid || "Total paid (net)"}: RM{Number(data.totalPaidRm || 0).toFixed(2)}</span>
      </div>
      {rows.length === 0 ? (
        <p className="mt-1 text-xs text-slate-500">{t.paymentHistoryEmpty || "No payments for this customer yet."}</p>
      ) : (
        <ul className="mt-2 space-y-1 text-xs text-slate-300">
          {rows.map((p: any) => (
            <li key={p.id} className="flex flex-wrap gap-x-2">
              <span>{p.title}</span>
              <span className="text-[#f4e4b8]">RM{Number(p.amountRm || 0).toFixed(2)}</span>
              <span>{p.kind} · {p.status}{p.mock ? " · MOCK" : ""}</span>
              {p.paidAt && <span className="text-slate-500">{stampWhen(p.paidAt)}</span>}
              {p.invoiceUrl && <a className="text-teal-300 underline" href={p.invoiceUrl} target="_blank" rel="noreferrer">Invoice</a>}
              {p.receiptUrl && <a className="text-teal-300 underline" href={p.receiptUrl} target="_blank" rel="noreferrer">Receipt</a>}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function stampWhen(value: unknown) {
  const date = new Date(String(value || ""));
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleString("en-GB", { timeZone: "Asia/Kuala_Lumpur", day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" });
}

function RewardCup({ light }: { light?: boolean }) {
  const ink = light ? "#f6e7b8" : "#1c1408";
  return (
    <svg viewBox="0 0 32 32" className="h-7 w-7" aria-hidden="true">
      <circle cx="14" cy="16" r="7.5" fill="none" stroke={ink} strokeWidth="1.6" />
      <circle cx="14" cy="16" r="3.6" fill={ink} />
      <path d="M21.2 13.2c2.4.5 3.8 2 3.8 3.8s-1.4 3.3-3.8 3.8" fill="none" stroke={ink} strokeWidth="1.6" strokeLinecap="round" />
    </svg>
  );
}

function VirtualStampCard({
  card,
  title,
  detail,
  busy,
  addLabel,
  onStamp
}: {
  card: any;
  title: string;
  detail: string;
  busy: boolean;
  addLabel: string;
  onStamp: () => void;
}) {
  const goal = Math.max(0, Number(card.goal) || 0);
  const stamps = Math.min(goal, Math.max(0, Number(card.stamps) || 0));
  const cols = goal > 0 && goal < 5 ? goal : 5;
  return (
    <div className="w-full min-w-0 max-w-md">
      <h3 className="break-words text-center text-2xl font-semibold uppercase leading-tight tracking-wide text-[#f4e4b8] sm:text-3xl">{title}</h3>
      <div className="mt-4 rounded-[1.6rem] bg-[#f6e7b8] px-4 py-5 text-[#1c1408] shadow-[0_18px_40px_-24px_rgba(246,231,184,0.85)] sm:px-5">
        {detail && <p className="text-center text-sm font-medium">{detail}</p>}
        <div
          className={"grid justify-items-center gap-x-1.5 gap-y-3 sm:gap-x-2 " + (detail ? "mt-4" : "")}
          style={{ gridTemplateColumns: "repeat(" + cols + ", minmax(0, 1fr))" }}
          aria-label={stamps + " of " + goal}
        >
          {Array.from({ length: goal }, (_, index) => {
            const filled = index < stamps;
            const reward = goal > 0 && index === goal - 1;
            if (reward) {
              return (
                <span key={index} className={"flex aspect-square h-auto w-full max-w-11 items-center justify-center rounded-full border-2 border-[#1c1408] " + (filled ? "bg-[#1c1408]" : "bg-transparent")}>
                  <RewardCup light={filled} />
                </span>
              );
            }
            return <span key={index} className={"aspect-square h-auto w-full max-w-11 rounded-full border-2 border-[#1c1408] " + (filled ? "bg-[#1c1408]" : "bg-transparent")} />;
          })}
        </div>
      </div>
      <div className="mt-2 flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
        <span className="min-w-0 text-xs text-slate-400">{stamps} / {goal}{card.month ? " · " + card.month : ""}</span>
        <button type="button" className="shrink-0 whitespace-nowrap rounded-full bg-gold-grad px-3 py-1.5 text-xs font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50" disabled={busy || card.full} onClick={onStamp}>+ {addLabel}</button>
      </div>
    </div>
  );
}

function cardPromo(card: any, promos: any[]) {
  return promos.find((row) => String(row.id) === String(card && card.promotionId || "")) || null;
}

function promoKind(t: Record<string, string>, category: unknown) {
  if (category === "birthday") return t.promoBirthday || "Birthday promo";
  if (category === "stamp") return t.promoStamp || "Stamp card promo";
  if (category === "other") return t.promoOther || "Other";
  return t.promoGeneral || "General promo";
}

function tagKey(rows: any[]) {
  return rows.map((row) => [row?.id || "", row?.label || "", row?.phrases || "", row?.explicitOnly ? "1" : "0"].join("\t")).join("\n");
}

export function Crm({ company, t, lang, initialTab, initialSource }: { company: string; t: Record<string, string>; lang?: Lang; initialTab?: "prospects" | "requests"; initialSource?: string }) {
  const [tab, setTab] = useState<"prospects" | "requests" | "integration">(initialTab || "prospects");
  const [requests, setRequests] = useState<any[]>([]);
  const [leads, setLeads] = useState<any[]>([]);
  const [sourceFilter, setSourceFilter] = useState(initialSource || "");
  const [selected, setSelected] = useState<any>(null);
  const [messages, setMessages] = useState<any[]>([]);
  const [reply, setReply] = useState("");
  const [promos, setPromos] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [card, setCard] = useState<any>(null);
  const [customerCards, setCustomerCards] = useState<any[]>([]);
  const [stampHistory, setStampHistory] = useState<any[]>([]);
  const [programs, setPrograms] = useState<any[]>([]);
  const [stampForm, setStampForm] = useState({ event: "", goal: "10", reward: "", month: "", promotionId: "" });
  const [stampAdding, setStampAdding] = useState(false);
  const [caller, setCaller] = useState("");
  const [transcript, setTranscript] = useState("");
  const [tagRows, setTagRows] = useState<any[]>([]);
  const [tagSnap, setTagSnap] = useState("");
  const [dragFrom, setDragFrom] = useState<number | null>(null);
  const [dragOver, setDragOver] = useState<number | null>(null);
  const action = useActionLock();
  const confirmGate = useConfirm(t.usersCancel || "Cancel");
  const tagDirty = tagKey(tagRows) !== tagSnap;
  const tagSelectedCount = tagRows.filter((row) => row.selected).length;
  const replyDirty = reply.trim() !== "";
  const stampPromo = card ? cardPromo(card, promos) : null;

  async function loadRequests() {
    const data = await api("/api/bookings/" + company);
    setRequests((data.bookings || []).filter((row: any) => row.status !== "SUPERSEDED"));
  }
  async function confirmRequest(id: number) {
    if (!action.start("confirm-" + id)) return;
    setError("");
    setNote("");
    try {
      await api("/api/bookings/" + company + "/" + id + "/confirm", { method: "POST" });
      await loadRequests();
      setNote(t.bookingConfirmedNote || "Confirmed. The customer was told in the same chat.");
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }
  async function rejectRequest(id: number) {
    if (!action.start("reject-" + id)) return;
    setError("");
    setNote("");
    try {
      await api("/api/bookings/" + company + "/" + id + "/reject", { method: "POST" });
      await loadRequests();
      setNote(t.bookingRejectedNote || "Rejected. The customer was told in the same chat.");
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }
  async function loadLeads() {
    const data = await api("/api/leads/" + company);
    setLeads(data.leads || []);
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
  async function loadInbox(waUser: string) {
    const data = await api("/api/inbox/" + company + "?waUser=" + encodeURIComponent(waUser));
    setMessages(data.messages || []);
  }

  useEffect(() => {
    Promise.all([loadLeads(), loadPromos(), loadTags()]).catch((err) => setError(String(err.message || err)));
    if (initialTab === "requests") {
      loadRequests().catch((err) => setError(String(err.message || err)));
    }
  }, [company]);

  async function loadCard(waUser: string, programId?: string) {
    const query = "?waUser=" + encodeURIComponent(waUser) + (programId ? "&programId=" + encodeURIComponent(programId) : "");
    const data = await api("/api/loyalty/" + company + query);
    const saved = (data.program && data.program.programs) || [];
    const enrolled = (Array.isArray(data.cards) ? data.cards : []).filter((row: any) => row && row.id && row.id !== "default");
    setPrograms(saved);
    setCustomerCards(enrolled);
    setStampHistory(Array.isArray(data.history) ? data.history : []);
    const open = (row: any) => row && (!row.status || row.status === "active");
    const picked = programId
      ? enrolled.find((row: any) => String(row.id) === programId && open(row)) || enrolled.find(open)
      : enrolled.find(open);
    setCard(picked || null);
  }

  async function chooseLead(lead: any) {
    setSelected(lead);
    setCard(null);
    setCustomerCards([]);
    setStampHistory([]);
    setCaller(lead.phone || "");
    setError("");
    try {
      await Promise.all([loadInbox(lead.waUser), loadCard(lead.waUser)]);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }

  async function changeStamp() {
    if (!selected) return;
    if (!action.start("stamp")) return;
    setError("");
    try {
      const next = await api("/api/loyalty/" + company + "/stamp", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selected.waUser, programId: card && card.id, notify: true })
      });
      setNote(next.message || t.saved);
      if (next.notifyError) setError(String(next.notifyError));
      await loadCard(selected.waUser, card && card.id);
      await loadLeads();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function addCollection() {
    const event = stampForm.event.trim();
    if (!event) return;
    if (!action.start("collection")) return;
    setError("");
    try {
      const goal = Number(stampForm.goal);
      const kept = programs.filter((row) => row.id && row.id !== "default");
      const next = kept.concat([{
        id: "",
        name: event,
        event,
        goal: Number.isFinite(goal) ? goal : 10,
        reward: "",
        month: stampForm.month,
        promotionId: stampForm.promotionId
      }]);
      const data = await api("/api/loyalty/" + company, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          programs: next.map((row) => ({
            id: row.id || "",
            name: row.name || row.event,
            event: row.event || row.name,
            goal: row.goal,
            reward: row.reward || "",
            month: row.month || "",
            promotionId: row.promotionId || ""
          }))
        })
      });
      const saved = (data.program && data.program.programs) || [];
      setPrograms(saved);
      setStampForm({ event: "", goal: "10", reward: "", month: "", promotionId: "" });
      setStampAdding(false);
      const added = saved[saved.length - 1];
      if (selected && added && added.id) {
        await api("/api/loyalty/" + company + "/apply", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ waUser: selected.waUser, programId: added.id })
        });
        await loadCard(selected.waUser, added.id);
      }
      setNote(t.saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function bookCall() {
    if (!caller.trim() || !transcript.trim()) return;
    if (!action.start("phone")) return;
    setError("");
    try {
      const result = await api("/api/phone/" + company + "/calls", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ caller: caller.trim(), transcript: transcript.trim() })
      });
      setNote(result.reply || t.saved);
      setTranscript("");
      await loadLeads();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function sendReply() {
    if (!selected || !reply.trim()) return;
    if (!action.start("reply")) return;
    setError("");
    try {
      await api("/api/inbox/" + company + "/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selected.waUser, text: reply.trim() })
      });
      setReply("");
      await loadInbox(selected.waUser);
      await loadLeads();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  async function resumeBot() {
    if (!selected) return;
    if (!action.start("resume")) return;
    setError("");
    try {
      const lead = await api("/api/inbox/" + company + "/handover/clear", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ waUser: selected.waUser })
      });
      setSelected({ ...selected, ...lead });
      await loadLeads();
      setNote(t.resumeBot);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  function requestDeactivatePromo(id: number) {
    if (action.held()) return;
    confirmGate.ask({
      ...confirmCopy(t, "deactivate", 1),
      run: () => deactivatePromo(id)
    });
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
    } finally {
      action.finish();
    }
  }

  function patchTag(index: number, patch: Record<string, unknown>) {
    setTagRows(tagRows.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }

  async function saveTags() {
    if (!tagDirty) return;
    if (!action.start("tags")) return;
    setError("");
    setNote("");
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
    } finally {
      action.finish();
    }
  }

  const tabClass = (active: boolean) =>
    "px-4 py-2 text-sm font-medium border-b-2 transition-colors " +
    (active ? "border-teal-400 text-teal-300" : "border-transparent text-slate-400 hover:text-slate-200");

  return (
    <section>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{t.crm}</h1>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      {note && <p className="mt-2 text-sm text-emerald-300">{note}</p>}

      {/* Tab bar */}
      <div className="mt-4 flex border-b border-slate-700">
        <button type="button" className={tabClass(tab === "prospects")} onClick={() => setTab("prospects")}>
          {t.leads || "Prospects"}
        </button>
        <button type="button" className={tabClass(tab === "requests")} onClick={() => { setTab("requests"); loadRequests().catch((err) => setError(String(err.message || err))); }}>
          {t.bookingRequests || "Booking requests"}
        </button>
        <button type="button" className={tabClass(tab === "integration")} onClick={() => setTab("integration")}>
          {t.crmIntegration || "CRM Integration"}
        </button>
      </div>

      {tab === "requests" && (
        <div className="mt-4 overflow-x-auto rounded-xl border border-slate-800 bg-slate-950">
          {requests.length === 0 && <p className="p-4 text-sm text-slate-500">{t.bookingEmpty || "No booking requests yet."}</p>}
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

      {/* Prospects tab — leads list + WhatsApp inbox */}
      {tab === "prospects" && <div className="mt-4 grid min-w-0 gap-4 xl:grid-cols-3">
        <div className="min-w-0 rounded-xl border border-slate-800 bg-slate-950 p-4">
          <h2 className="text-sm text-slate-300">{t.leads}</h2>
          <div className="mt-2 flex flex-wrap gap-1">
            {[["", t.leadSourceAll || "All"], ["facebook", t.leadSourceFacebook || "Facebook"], ["instagram", t.leadSourceInstagram || "Instagram"], ["whatsapp", t.leadSourceWhatsapp || "WhatsApp"]].map(([value, label]) => (
              <button key={value || "all"} type="button" onClick={() => setSourceFilter(value)}
                className={"rounded-full px-2.5 py-1 text-xs " + (sourceFilter === value ? "bg-gold-grad font-semibold text-[#1a1206]" : "bg-slate-800 text-slate-300")}>
                {label} ({value ? leads.filter((l) => (l.channel || "whatsapp") === value).length : leads.length})
              </button>
            ))}
          </div>
          <ul className="mt-3 max-h-[28rem] space-y-2 overflow-y-auto text-sm">
            {leads.filter((lead) => !sourceFilter || (lead.channel || "whatsapp") === sourceFilter).length === 0 && <li className="text-slate-500">{sourceFilter === "facebook" ? (t.noFacebookLeads || t.noLeads) : t.noLeads}</li>}
            {leads.filter((lead) => !sourceFilter || (lead.channel || "whatsapp") === sourceFilter).map((lead) => (
              <li key={lead.waUser}>
                <button
                  type="button"
                  className={"w-full rounded px-3 py-2 text-left " + (selected?.waUser === lead.waUser ? `bg-slate-800 ${hoverActive}` : `bg-slate-900 ${hoverSlate}`)}
                  onClick={() => chooseLead(lead)}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-medium">{lead.name || realContact(lead) || maskChannelId(lead.waUser)}</span>
                    {lead.handover && <span className="rounded bg-amber-500/20 px-2 py-0.5 text-xs text-amber-300">{t.handoverBadge}</span>}
                    {lead.booking?.booked && <span className="rounded bg-emerald-500/20 px-2 py-0.5 text-xs text-emerald-300">{t.bookedChip}</span>}
                  </div>
                  <div className="mt-1 text-xs text-slate-400">{t.leadType}: {lead.leadType || "—"} · {lead.status}{lead.source ? " · " + lead.source : (lead.channel === "facebook" ? " · Facebook" : "")}</div>
                  {(lead.tags || []).length > 0 && (
                    <div className="mt-1 flex flex-wrap gap-1">
                      {(lead.tags || []).map((tag: string) => (
                        <span key={tag} className="rounded bg-slate-800 px-1.5 py-0.5 text-[10px] text-slate-300">{tag}</span>
                      ))}
                    </div>
                  )}
                </button>
              </li>
            ))}
          </ul>
        </div>

        <div className="min-w-0 rounded-xl border border-slate-800 bg-slate-950 p-4 xl:col-span-2">
          <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
            <h2 className="text-sm text-slate-300">{t.crmInbox}</h2>
            <button
              type="button"
              className="shrink-0 whitespace-nowrap rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-1.5 text-xs font-medium font-bold text-[#1a1206] disabled:opacity-60"
              disabled={!selected || action.busy !== ""}
              onClick={() => setStampAdding(true)}
            >
              {t.stampAddCard || "Add stamp card"}
            </button>
          </div>
          {!selected ? (
            <p className="mt-3 text-sm text-slate-500">{t.selectLead}</p>
          ) : (
            <>
              <div className="mt-2 flex flex-wrap items-center gap-2 text-sm">
                <span>{selected.name || realContact(selected) || maskChannelId(selected.waUser)}</span>{channelIdText(selected) && <span className="text-xs text-slate-400">{channelIdText(selected)}</span>}
                {selected.booking?.booked && <span className="rounded bg-emerald-500/20 px-2 py-0.5 text-xs text-emerald-300">{t.bookedChip}{selected.booking.slotLabel ? ": " + selected.booking.slotLabel : ""}</span>}
                {selected.booking?.remindedAt && <span className="rounded bg-sky-500/20 px-2 py-0.5 text-xs text-sky-200">{t.reminderSent}</span>}
                {selected.handover && <span className="rounded bg-amber-500/20 px-2 py-0.5 text-xs text-amber-300">{t.handoverBadge}: {selected.handoverReason || "—"}</span>}
                {selected.handover && <span className="text-xs text-amber-100/80">{t.handoverStays}</span>}
                {selected.handover && (
                  <button type="button" className={"inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-2 py-1 text-xs font-medium font-bold text-[#1a1206] disabled:opacity-70 "} disabled={action.busy !== ""} onClick={resumeBot}>
                    {action.busy === "resume" && <BusySpinner />}
                    {action.busy === "resume" ? t.actionWorking : t.resumeBot}
                    {action.busy === "resume" && <SavingDots />}
                  </button>
                )}
              </div>
              <StoredAnswers lead={selected} title={t.answers} company={company} t={t} />
              <LeadPayments company={company} leadId={selected.id} t={t} />
              {Array.isArray(selected.booking?.answers) && selected.booking.answers.length > 0 && (
                <dl className="mt-2 grid gap-1 text-xs text-slate-400 sm:grid-cols-2">
                  {selected.booking.answers.map((row: any) => (
                    <div key={row.field || row.question}>
                      <dt className="text-slate-500">{row.question || row.field}</dt>
                      <dd>{isSensitiveLabel(row.field) || isSensitiveLabel(row.question) ? <MaskedIc company={company} waUser={String(selected.waUser || "")} masked={row.answer} t={t} /> : row.answer}</dd>
                    </div>
                  ))}
                </dl>
              )}
              <div className="mt-3 max-h-72 space-y-2 overflow-y-auto rounded bg-slate-900 p-3 text-sm">
                {messages.map((m) => {
                  const promoMsg = m.question === "[promo]" || m.emotion === "promo";
                  const reminderMsg = m.question === "[reminder]" || m.emotion === "reminder";
                  return (
                  <div key={m.id} className="border-b border-slate-800 pb-2 last:border-0">
                    {m.question && m.question !== "[staff]" && !promoMsg && !reminderMsg && <div className="text-slate-300">Customer: {m.question}</div>}
                    {m.answer && !promoMsg && !reminderMsg && <div className={m.staff ? "text-teal-300" : "text-slate-400"}>{m.staff ? "Staff" : "Bot"}: {String(m.answer).replace(/^\[staff\]\s*/, "")}</div>}
                    {promoMsg && <div className="whitespace-pre-wrap text-teal-300">{t.promoSent}: {String(m.answer || "")}</div>}
                    {reminderMsg && <div className="whitespace-pre-wrap text-sky-200">{t.reminderSent}: {String(m.answer || "")}</div>}
                  </div>
                  );
                })}
              </div>
              <div className="mt-3 flex gap-2">
                <input
                  className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
                  placeholder={t.replyPlaceholder}
                  value={reply}
                  onChange={(e) => setReply(e.target.value)}
                  onKeyDown={(e) => { if (e.key === "Enter") sendReply(); }}
                />
                <button type="button" className={"inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 "} disabled={!replyDirty || action.busy !== ""} onClick={sendReply}>
                  {action.busy === "reply" && <BusySpinner />}
                  {action.busy === "reply" ? t.actionWorking : t.send}
                  {action.busy === "reply" && <SavingDots />}
                </button>
              </div>
              {(action.busy === "reply" || action.busy === "resume") && <BusyLine label={t.actionWorking} />}
              {card && (
                <div className="mt-4">
                  {customerCards.filter((row) => !row.status || row.status === "active").length > 1 && (
                    <select
                      className="mb-3 w-full max-w-md rounded border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-slate-100"
                      value={card.id || ""}
                      onChange={(e) => { if (selected) void loadCard(selected.waUser, e.target.value); }}
                    >
                      {customerCards.filter((row) => !row.status || row.status === "active").map((program) => (
                        <option key={program.id} value={program.id}>
                          {(program.event || program.name) + " · " + program.goal}
                        </option>
                      ))}
                    </select>
                  )}
                  <VirtualStampCard
                    card={card}
                    title={(stampPromo && stampPromo.title) || card.event || card.name || t.stampCard || "Stamp card"}
                    detail={(stampPromo && stampPromo.details) || card.reward || ""}
                    busy={action.busy !== ""}
                    addLabel={t.addStamp || "Add stamp"}
                    onStamp={() => { void changeStamp(); }}
                  />
                  <div className="mt-4 w-full min-w-0 max-w-md rounded-[20px] border border-[rgba(216,180,106,.3)] bg-[linear-gradient(160deg,#1c2c4e_0%,#101c35_55%,#0b1426_100%)] p-4 shadow-card">
                    <h3 className="break-words text-sm font-bold text-[#f4eee2]">{walletCopy(lang || "en").addToWallet}</h3>
                    <p className="mt-1 break-words text-xs leading-relaxed text-slate-400">{walletCopy(lang || "en").sub}</p>
                    <div className="mt-3 min-w-0">
                      <WalletCardButtons
                        company={company}
                        lang={lang || "en"}
                        waUser={String(selected.waUser || "")}
                        programId={String(card.id || "")}
                      />
                    </div>
                  </div>
                </div>
              )}
              {!card && customerCards.some((row) => row.status === "expired") && (
                <p className="mt-4 text-sm text-slate-400">{t.promoExpired || "Expired"}</p>
              )}
              {stampHistory.some((row) => row && row.kind === "redeem") && (
                <div className="mt-4 max-w-md">
                  <div className="text-xs text-slate-400">{t.stampClaimHistory || "Claim history"}</div>
                  <ul className="mt-1 space-y-1 text-xs text-slate-300">
                    {stampHistory.filter((row) => row && row.kind === "redeem").map((row) => (
                      <li key={row.id}>
                        {stampWhen(row.createdAt)}{" · "}{t.stampClaimed || "Claimed"}{" · "}{row.event || t.stampCard}
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </>
          )}
          <div className="mt-4 rounded-xl border border-slate-800 bg-slate-900 p-3">
            <div className="text-sm text-slate-200">{t.phoneBook}</div>
            <input className="mt-2 w-full rounded border border-slate-700 bg-slate-950 px-3 py-2 text-sm" placeholder={t.phoneCaller} value={caller} onChange={(e) => setCaller(e.target.value)} />
            <textarea className="mt-2 w-full rounded border border-slate-700 bg-slate-950 px-3 py-2 text-sm" rows={3} placeholder={t.phoneTranscript} value={transcript} onChange={(e) => setTranscript(e.target.value)} />
            <button type="button" className={"mt-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 "} disabled={action.busy !== "" || !caller.trim() || !transcript.trim()} onClick={() => { void bookCall(); }}>{t.phoneBook}</button>
          </div>
        </div>
      </div>}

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
        {tagRows.length === 0 && <p className="mt-3 text-sm text-slate-500">{t.crmTagsEmpty}</p>}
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
      {stampAdding && selected && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => {
            setStampAdding(false);
            setStampForm({ event: "", goal: "10", reward: "", month: "", promotionId: "" });
          }}
        >
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="crm-stamp-add-title"
          className="max-h-[min(40rem,78vh)] w-full max-w-md overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
          onClick={(event) => event.stopPropagation()}
        >
          <div className="flex items-start justify-between gap-3">
            <h2 id="crm-stamp-add-title" className="text-sm font-medium text-white">{t.stampAddCard || "Add stamp card"}</h2>
            <button
              type="button"
              className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
              aria-label={t.close || "Close"}
              onClick={() => {
                setStampAdding(false);
                setStampForm({ event: "", goal: "10", reward: "", month: "", promotionId: "" });
              }}
            >
              ×
            </button>
          </div>
          <p className="mt-1 text-xs text-slate-400">{selected.name || realContact(selected) || maskChannelId(selected.waUser)}</p>
          <select
            className="mt-3 w-full rounded border border-slate-700 bg-[#0f1a31] px-2 py-2 text-sm text-slate-100"
            value={stampForm.promotionId}
            onChange={(e) => {
              const promo = promos.find((row) => String(row.id) === e.target.value);
              setStampForm({
                ...stampForm,
                promotionId: e.target.value,
                event: promo ? String(promo.title || "") : "",
                goal: promo && promo.stampGoal ? String(promo.stampGoal) : stampForm.goal
              });
            }}
          >
            <option value="">{t.stampEvent || "Event"}</option>
            {promos.filter((promo) => promo.category === "stamp").map((promo) => (
              <option key={promo.id} value={promo.id}>
                {promo.title}{promo.stampGoal ? " · " + promo.stampGoal : ""}{promo.expired ? " · " + (t.promoExpired || "Expired") : ""}
              </option>
            ))}
          </select>
          <input className="mt-2 w-full rounded border border-slate-700 bg-[#0f1a31] px-2 py-2 text-sm text-slate-100" placeholder={t.stampGoal || "Stamps"} value={stampForm.goal} onChange={(e) => setStampForm({ ...stampForm, goal: e.target.value })} />
          <button
            type="button"
            className={"mt-3 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-xs font-medium font-bold text-[#1a1206] disabled:opacity-60 " + hoverSlate}
            disabled={action.busy !== "" || !stampForm.promotionId || !stampForm.event.trim()}
            onClick={() => { void addCollection(); }}
          >
            {action.busy === "collection" ? (t.actionWorking || "Working") : (t.stampAdd || "Add")}
          </button>
        </div>
        </div>
      )}
      {confirmGate.dialog}
    </section>
  );
}

function StoredAnswers({ lead, title, company, t }: { lead: any; title: string; company: string; t: Record<string, string> }) {
  const profile = lead.profile || {};
  const rows = Object.keys(profile)
    .filter((key) => profile[key])
    .map((key) => ({ key, value: String(profile[key]) }));
  let custom: Record<string, string> = {};
  if (lead.customAnswers) {
    try {
      custom = JSON.parse(lead.customAnswers);
    } catch {
      custom = {};
    }
  }
  Object.keys(custom).forEach((key) => {
    if (custom[key]) rows.push({ key, value: String(custom[key]) });
  });
  if (rows.length === 0) return null;
  return (
    <div className="mt-2 w-full text-xs text-slate-400">
      <div className="mb-1 text-slate-300">{title}</div>
      <dl className="grid gap-1 sm:grid-cols-2">
        {rows.map((row) => (
          <div key={row.key}>
            <dt className="text-slate-500">{row.key}</dt>
            <dd>{isSensitiveLabel(row.key) ? <MaskedIc company={company} waUser={String(lead.waUser || "")} masked={row.value} t={t} /> : row.value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}
