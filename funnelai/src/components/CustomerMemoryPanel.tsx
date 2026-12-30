import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { SkeletonRows } from "./Skeleton";
import { SavingDots } from "./Busy";

/**
 * Chatbot profile: what the bot remembers about this customer (shared across
 * merged channels for this business only). Staff can edit, opt the customer
 * out, or delete the memory. IC/payment/medical detail is rejected server-side.
 */
export function CustomerMemoryPanel({ company, waUser, t }: {
  company: string;
  waUser: string;
  t: Record<string, string>;
}) {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const [factsText, setFactsText] = useState("");
  const [language, setLanguage] = useState("");
  const [bookingSummary, setBookingSummary] = useState("");
  const [staffNote, setStaffNote] = useState("");
  const [snap, setSnap] = useState("");
  const [proposalText, setProposalText] = useState<Record<string, string>>({});

  const apply = useCallback((d: any) => {
    setData(d);
    setFactsText(String(d.factsText || ""));
    setLanguage(String(d.language || ""));
    setBookingSummary(String(d.bookingSummary || ""));
    setStaffNote(String(d.staffNote || ""));
    setSnap([d.factsText || "", d.language || "", d.bookingSummary || "", d.staffNote || ""].join("\n"));
  }, []);

  const load = useCallback(() => {
    if (!company || !waUser) { setLoading(false); return; }
    setLoading(true);
    api("/api/bot/" + company + "/customer-memory?waUser=" + encodeURIComponent(waUser))
      .then((d) => { apply(d); setError(""); })
      .catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => setLoading(false));
  }, [company, waUser, apply]);

  useEffect(() => { setData(null); setNote(""); }, [company, waUser]);
  useEffect(load, [load]);

  const dirty = [factsText, language, bookingSummary, staffNote].join("\n") !== snap;

  async function act(key: string, run: () => Promise<any>, doneNote: string) {
    if (busy) return;
    setBusy(key);
    setError("");
    setNote("");
    try {
      const result = await run();
      if (result && typeof result === "object" && "exists" in result) apply(result);
      else load();
      setNote(doneNote);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setBusy("");
    }
  }

  return (
    <div className="mt-4 rounded-2xl border border-slate-800 bg-slate-900 p-3 text-left">
      <h3 className="text-sm font-semibold text-[#f4eee2]">{t.custMemoryTitle || "Customer memory"}</h3>
      <p className="mt-1 text-xs text-slate-400">
        {t.custMemoryLead || "Auto-drafted from this customer's chats, bookings and details — approve, edit or reject. The customer never writes this. Shared across linked channels for this business only; never IC, payment or medical detail."}
      </p>
      {loading && !data ? <SkeletonRows count={3} className="mt-3" /> : (
        <>
          {error && (
            <p className="mt-2 flex flex-wrap items-center gap-2 text-sm text-red-300" role="status">
              <span>{error}</span>
              <button type="button" className={"rounded border border-slate-600 px-2 py-0.5 text-xs text-slate-100 " + hoverSlate}
                onClick={load}>{t.retry || "Retry"}</button>
            </p>
          )}
          {note && <p className="mt-2 text-sm text-emerald-300" role="status">{note}</p>}
          {data && !data.optOut && Array.isArray(data.proposals) && data.proposals.length > 0 && (
            <div className="mt-3 space-y-2">
              <h4 className="text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">
                {(t.custMemoryProposals || "Auto-drafted proposals ({n})").replace("{n}", String(data.proposals.length))}
              </h4>
              {data.proposals.map((item: any) => {
                const key = String(item.id);
                const text = proposalText[key] ?? item.content ?? "";
                return (
                  <div key={key} className="rounded-xl border border-[rgba(216,180,106,.3)] bg-[#0f1a31] p-2.5">
                    <p className="flex flex-wrap gap-2 text-xs text-slate-400">
                      <span className="font-semibold text-slate-200">{item.title}</span>
                      <span>{item.source}</span>
                      {item.sourceRef && <span className="break-all">{String(item.sourceRef)}</span>}
                    </p>
                    <textarea rows={2} value={text}
                      onChange={(e) => setProposalText((prev) => ({ ...prev, [key]: e.target.value }))}
                      className="mt-2 w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
                    <div className="mt-2 flex flex-wrap gap-2">
                      <button type="button" disabled={busy !== "" || text.trim() === ""}
                        className="rounded-full bg-gold-grad px-3 py-1.5 text-xs font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60"
                        onClick={() => act("proposal-" + key, async () => {
                          await api("/api/bot/" + company + "/customer-memory/proposals/" + item.id + "/approve", {
                            method: "POST", body: JSON.stringify({ content: text.trim() })
                          });
                          return null;
                        }, t.custMemorySaved || "Customer memory saved.")}>
                        {t.memoryApprove || "Approve as memory"}
                      </button>
                      <button type="button" disabled={busy !== ""}
                        className={"rounded border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate}
                        onClick={() => act("proposal-reject-" + key, async () => {
                          await api("/api/bot/" + company + "/customer-memory/proposals/" + item.id + "/reject", {
                            method: "POST", body: JSON.stringify({})
                          });
                          return null;
                        }, t.custMemoryProposalRejected || "Proposal rejected.")}>
                        {t.digestReject || "Reject"}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
          {data && data.optOut ? (
            <div className="mt-3">
              <p className="text-sm text-amber-200">
                {t.custMemoryOptedOut || "Memory is off for this customer. The bot does not remember preferences or booking history."}
              </p>
              <button type="button" disabled={busy !== ""}
                className={"mt-2 rounded border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate}
                onClick={() => act("optin", () => api("/api/bot/" + company + "/customer-memory/opt-out", {
                  method: "POST", body: JSON.stringify({ waUser, optOut: false })
                }), t.custMemoryOptedIn || "Memory turned back on.")}>
                {t.custMemoryOptIn || "Turn memory back on"}
              </button>
            </div>
          ) : (
            <div className="mt-3 space-y-2">
              {!data || !data.exists ? (
                <p className="text-xs text-slate-500">{t.custMemoryEmpty || "Nothing remembered yet. Add a preference below or let the bot learn from chats."}</p>
              ) : (
                <p className="text-xs text-slate-500">
                  {[
                    data.customerId ? (t.custMemoryShared || "Shared across linked channels") : "",
                    data.interactionCount ? (t.custMemoryChats || "{n} previous chats").replace("{n}", String(data.interactionCount)) : "",
                    data.lastBooking ? (t.custMemoryLastBooking || "Last booking") + ": " + String(data.lastBooking) : ""
                  ].filter(Boolean).join(" · ")}
                </p>
              )}
              <label className="block text-xs text-slate-400">
                {t.custMemoryFacts || "Preferences (one Key=value per line)"}
                <textarea value={factsText} onChange={(e) => setFactsText(e.target.value)} rows={4}
                  placeholder={"Preferred day=Sunday\nInterest=Facial"}
                  className="mt-1 w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
              </label>
              <div className="grid gap-2 sm:grid-cols-2">
                <label className="block text-xs text-slate-400">
                  {t.custMemoryLanguage || "Preferred language"}
                  <select value={language} onChange={(e) => setLanguage(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100">
                    <option value="">—</option>
                    <option value="en">English</option>
                    <option value="ms">Bahasa Malaysia</option>
                    <option value="zh">中文</option>
                  </select>
                </label>
                <label className="block text-xs text-slate-400">
                  {t.custMemoryStaffNote || "Staff correction note"}
                  <input value={staffNote} onChange={(e) => setStaffNote(e.target.value)}
                    placeholder={t.custMemoryStaffNotePlaceholder || "e.g. Prefers Sundays, not Saturdays"}
                    className="mt-1 w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
                </label>
              </div>
              <label className="block text-xs text-slate-400">
                {t.custMemoryBookingHistory || "Booking history summary"}
                <textarea value={bookingSummary} onChange={(e) => setBookingSummary(e.target.value)} rows={2}
                  className="mt-1 w-full rounded-xl border border-slate-700 bg-[#121826] px-3 py-2 text-sm text-slate-100" />
              </label>
              <div className="flex flex-wrap gap-2 pt-1">
                <button type="button" disabled={!dirty || busy !== ""}
                  className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60"
                  onClick={() => act("save", () => api("/api/bot/" + company + "/customer-memory", {
                    method: "PUT",
                    body: JSON.stringify({ waUser, factsText, language, bookingSummary, staffNote, optOut: false })
                  }), t.custMemorySaved || "Customer memory saved.")}>
                  {busy === "save" ? (t.memorySaving || "Saving") : (t.custMemorySave || "Save memory")}
                  {busy === "save" && <SavingDots />}
                </button>
                <button type="button" disabled={busy !== ""}
                  className={"rounded border border-slate-600 px-3 py-2 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate}
                  onClick={() => {
                    if (!window.confirm(t.custMemoryOptOutConfirm || "Turn off memory for this customer? Remembered preferences and booking history will be cleared.")) return;
                    act("optout", () => api("/api/bot/" + company + "/customer-memory/opt-out", {
                      method: "POST", body: JSON.stringify({ waUser, optOut: true })
                    }), t.custMemoryOptedOutNote || "Memory turned off and cleared.");
                  }}>
                  {t.custMemoryOptOut || "Opt out of memory"}
                </button>
                <button type="button" disabled={busy !== "" || !data || !data.exists}
                  className={"rounded border border-red-400/50 px-3 py-2 text-xs text-red-200 disabled:opacity-60 " + hoverSlate}
                  onClick={() => {
                    if (!window.confirm(t.custMemoryDeleteConfirm || "Delete this customer's memory for this business? Conversation and bookings stay.")) return;
                    act("delete", async () => {
                      await api("/api/bot/" + company + "/customer-memory?waUser=" + encodeURIComponent(waUser),
                        { method: "DELETE" });
                      return null;
                    }, t.custMemoryDeleted || "Customer memory deleted.");
                  }}>
                  {t.custMemoryDelete || "Delete memory"}
                </button>
              </div>
            </div>
          )}
        </>
      )}
    </div>
  );
}
