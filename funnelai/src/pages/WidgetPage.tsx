import { useEffect, useRef, useState } from "react";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { domainsToText, widgetCopy } from "../lib/widget";
import type { Lang } from "../lib/types";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";
const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

export function WidgetPage({ company, lang }: { company: string; lang: Lang }) {
  const s = widgetCopy(lang);
  const [data, setData] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const [copied, setCopied] = useState("");
  const [form, setForm] = useState<any>({});
  const [savedForm, setSavedForm] = useState<any>({});
  const busyRef = useRef("");

  function apply(out: any) {
    setData(out);
    const nextForm = {
      widgetEnabled: !!out.widgetEnabled,
      bookingPageEnabled: !!out.bookingPageEnabled,
      color: out.color || "#0b1426",
      accent: out.accent || "#d8b46a",
      logoUrl: out.logoUrl || "",
      greeting: out.greeting || "",
      consentText: out.consentText || "",
      domains: domainsToText(out.domains)
    };
    setForm(nextForm);
    setSavedForm(JSON.parse(JSON.stringify(nextForm)));
  }

  async function load() {
    try {
      apply(await api("/api/widget/" + company));
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      setInitialLoading(false);
    }
  }

  useEffect(() => {
    setError("");
    setData(null);
    setInitialLoading(true);
    void load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  async function save(patch?: any) {
    if (busyRef.current) return;
    busyRef.current = "save";
    setBusy("save");
    setError("");
    try {
      const out = await api("/api/widget/" + company, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ...form, ...(patch || {}) })
      });
      apply(out);
      setNote(s.saved);
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      busyRef.current = "";
      setBusy("");
    }
  }

  async function rotate() {
    if (busyRef.current) return;
    busyRef.current = "rotate";
    setBusy("rotate");
    try {
      apply(await api("/api/widget/" + company + "/rotate-key", { method: "POST" }));
      setNote(s.saved);
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      busyRef.current = "";
      setBusy("");
    }
  }

  function copyText(id: string, text: string) {
    const done = () => { setCopied(id); setTimeout(() => setCopied(""), 2000); };
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(done).catch(done);
    } else {
      done();
    }
  }

  if (!data) {
    return (
      <div className="mx-auto max-w-5xl space-y-5">
        <div>
          <h1 className="text-2xl font-bold text-[#f5eedd]">{s.title}</h1>
          <p className="mt-1 text-sm text-slate-400">{s.sub}</p>
        </div>
        {error ? (
          <div className="flex flex-wrap items-center gap-3 rounded-xl border border-red-500/40 bg-red-950/40 p-3 text-sm text-red-200">
            <span>{error}</span>
            <button type="button" className={ghostBtn} onClick={() => { setError(""); setInitialLoading(true); void load(); }}>
              {(s as any).retry || "Retry"}
            </button>
          </div>
        ) : initialLoading ? (
          <>
            <div className="grid gap-5 md:grid-cols-2">
              <section className={cardCls}><SkeletonRows count={5} /></section>
              <section className={cardCls}><SkeletonRows count={5} /></section>
            </div>
            <section className={cardCls}>
              <h2 className="text-sm font-bold uppercase tracking-wide text-[#f1dba4]">{s.analytics}</h2>
              <SkeletonCards count={6} gridClassName="mt-4 grid grid-cols-2 gap-3 md:grid-cols-3" />
              <SkeletonRows count={3} className="mt-4" />
            </section>
          </>
        ) : null}
      </div>
    );
  }
  const a = (data && data.analytics) || {};
  const stats: Array<[string, any]> = [
    [s.leads, a.leads || 0],
    [s.leads30, a.leads30d || 0],
    [s.bookings, a.bookings || 0],
    [s.pending, a.pendingBookings || 0],
    [s.handovers, a.handovers || 0],
    [s.conversion, (a.conversionPct || 0) + "%"]
  ];

  return (
    <div className="mx-auto max-w-5xl space-y-5">
      <div>
        <h1 className="text-2xl font-bold text-[#f5eedd]">{s.title}</h1>
        <p className="mt-1 text-sm text-slate-400">{s.sub}</p>
      </div>
      {error && <div className="rounded-xl border border-red-500/40 bg-red-950/40 p-3 text-sm text-red-200">{error}</div>}
      {note && <div className="rounded-xl border border-[rgba(216,180,106,.4)] bg-[#14213c] p-3 text-sm text-[#f1dba4]">{note}</div>}
      {data && !data.calendarEnabled && (
        <div className="rounded-xl border border-amber-500/40 bg-amber-950/30 p-3 text-sm text-amber-200">{s.calendarOff}</div>
      )}

      <div className="grid gap-5 md:grid-cols-2">
        <section className={cardCls}>
          <div className="space-y-4">
            {([
              ["widgetEnabled", s.widgetOn],
              ["bookingPageEnabled", s.bookingOn]
            ] as Array<[string, string]>).map(([field, label]) => (
              <div key={field} className="flex items-center justify-between gap-3">
                <span className="text-sm font-semibold text-slate-100">{label}</span>
                <button
                  type="button"
                  className={form[field] ? goldBtn : ghostBtn}
                  disabled={busy !== ""}
                  onClick={() => { const next = !form[field]; setForm({ ...form, [field]: next }); save({ [field]: next }); }}
                >
                  {form[field] ? s.on : s.off}
                </button>
              </div>
            ))}
          </div>

          <h2 className="mt-6 text-sm font-bold uppercase tracking-wide text-[#f1dba4]">{s.branding}</h2>
          <div className="mt-3 grid grid-cols-2 gap-3">
            <div>
              <label className={labelCls}>{s.color}</label>
              <input type="color" className="h-10 w-full rounded border border-slate-700 bg-slate-900" value={form.color || "#0b1426"}
                onChange={(e) => setForm({ ...form, color: e.target.value })} />
            </div>
            <div>
              <label className={labelCls}>{s.accent}</label>
              <input type="color" className="h-10 w-full rounded border border-slate-700 bg-slate-900" value={form.accent || "#d8b46a"}
                onChange={(e) => setForm({ ...form, accent: e.target.value })} />
            </div>
          </div>
          <div className="mt-3 space-y-3">
            <div>
              <label className={labelCls}>{s.logo}</label>
              <input className={inputCls} value={form.logoUrl || ""} placeholder="https://…/logo.png"
                onChange={(e) => setForm({ ...form, logoUrl: e.target.value })} />
            </div>
            <div>
              <label className={labelCls}>{s.greeting}</label>
              <input className={inputCls} value={form.greeting || ""}
                onChange={(e) => setForm({ ...form, greeting: e.target.value })} />
            </div>
            <div>
              <label className={labelCls}>{s.consent}</label>
              <textarea className={inputCls} rows={2} value={form.consentText || ""}
                onChange={(e) => setForm({ ...form, consentText: e.target.value })} />
            </div>
            <div>
              <label className={labelCls}>{s.domains}</label>
              <textarea className={inputCls} rows={3} value={form.domains || ""} placeholder={"example.com\n*.example.com"}
                onChange={(e) => setForm({ ...form, domains: e.target.value })} />
              <p className="mt-1 text-xs text-slate-400">{s.domainsHint}</p>
            </div>
          </div>
          <button type="button" className={goldBtn + " mt-4"}
            disabled={submitDisabled({ busy, dirty: isDirty(savedForm, form),
              valid: !(form.logoUrl || "").trim() || /^https:\/\//i.test((form.logoUrl || "").trim()) })}
            onClick={() => save()}>
            {s.save}
          </button>
        </section>

        <section className={cardCls}>
          <h2 className="text-sm font-bold uppercase tracking-wide text-[#f1dba4]">{s.preview}</h2>
          <div className="mt-3 rounded-[20px] border border-[rgba(216,180,106,.35)] p-4" style={{ background: form.color || "#0b1426" }}>
            <div className="flex items-center gap-3">
              {form.logoUrl ? <img src={form.logoUrl} alt="" className="h-10 w-10 rounded-full bg-white object-cover" /> : null}
              <div className="font-bold text-[#f5eedd]">{company}</div>
            </div>
            <div className="mt-3 max-w-[85%] rounded-2xl rounded-bl bg-[#16233d] px-3 py-2 text-sm text-[#f5eedd]">
              {form.greeting || "Hi! How can we help?"}
            </div>
            <div className="mt-2 ml-auto max-w-[70%] rounded-2xl rounded-br px-3 py-2 text-sm font-semibold text-[#1a1206]"
              style={{ background: form.accent || "#d8b46a" }}>
              …
            </div>
          </div>

          <h2 className="mt-6 text-sm font-bold uppercase tracking-wide text-[#f1dba4]">{s.install}</h2>
          <p className="mt-1 text-xs text-slate-400">{s.installHint}</p>
          <pre className="mt-2 overflow-x-auto whitespace-pre-wrap break-all rounded-xl bg-slate-950 p-3 text-xs text-[#f1dba4]">
            {data ? data.snippet : ""}
          </pre>
          <button type="button" className={goldBtn + " mt-2"} onClick={() => copyText("snippet", data ? data.snippet : "")}>
            {copied === "snippet" ? s.copied : s.copy}
          </button>

          <h2 className="mt-6 text-sm font-bold uppercase tracking-wide text-[#f1dba4]">{s.bookingLink}</h2>
          <div className="mt-2 flex flex-wrap items-center gap-2">
            <a className="break-all text-sm text-[#d8b46a] underline" href={data ? data.bookingUrl : "#"} target="_blank" rel="noreferrer">
              {data ? data.bookingUrl : ""}
            </a>
            <button type="button" className={ghostBtn} onClick={() => copyText("booking", data ? data.bookingUrl : "")}>
              {copied === "booking" ? s.copied : s.copy}
            </button>
          </div>
          <div className="mt-6 border-t border-slate-800 pt-4">
            <button type="button" className={ghostBtn} disabled={busy !== ""} onClick={rotate}>{s.rotate}</button>
            <p className="mt-1 text-xs text-slate-400">{s.rotateHint}</p>
          </div>
        </section>
      </div>

      <section className={cardCls}>
        <h2 className="text-sm font-bold uppercase tracking-wide text-[#f1dba4]">{s.analytics}</h2>
        <div className="mt-4 grid grid-cols-2 gap-3 md:grid-cols-3">
          {stats.map(([label, value]) => (
            <div key={label} className="rounded-2xl border border-[rgba(216,180,106,.2)] bg-[#0b1426] p-4">
              <div className="text-2xl font-bold text-[#f5eedd]">{value}</div>
              <div className="mt-1 text-xs text-slate-400">{label}</div>
            </div>
          ))}
        </div>
        <h3 className="mt-6 text-sm font-semibold text-slate-100">{s.recent}</h3>
        {(!a.recentLeads || a.recentLeads.length === 0) && <p className="mt-2 text-sm text-slate-400">{s.noLeads}</p>}
        <ul className="mt-2 divide-y divide-slate-800">
          {(a.recentLeads || []).map((lead: any, i: number) => (
            <li key={i} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
              <span className="text-slate-100">{lead.name || "—"}{lead.phone ? " · " + lead.phone : ""}</span>
              <span className="text-xs text-slate-400">
                {lead.source || ""}{lead.handover ? " · 🙋" : ""}{lead.status ? " · " + lead.status : ""}
              </span>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}
