import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { isDirty, submitDisabled } from "../lib/dirty";
import { walletCopy } from "../lib/wallet";
import { WalletPanel } from "../components/WalletPanel";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import type { Lang } from "../lib/types";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-50";
const inputCls = "w-full rounded-lg border border-slate-700 bg-[#0d1424] px-3 py-2 text-sm text-slate-100";
const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";
const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

const COLORS: Record<string, string> = {
  navy: "linear-gradient(150deg,#16294f,#0a1630)",
  emerald: "linear-gradient(150deg,#0a5c46,#063c2e)",
  rose: "linear-gradient(150deg,#7a1f3d,#4a1224)",
  charcoal: "linear-gradient(150deg,#2c2c32,#18181c)"
};

type Form = {
  sendEnabled: boolean; pushEnabled: boolean; nearbyEnabled: boolean;
  nearbyText: string; nearbyLat: string; nearbyLng: string;
  cardColor: string; cardName: string; goal: string; reward: string;
};

/** Company-admin Wallet tab: KPI, Apple/Google status, send/push/nearby
 *  toggles, reward design. Platform cert/issuer setup stays superuser-only
 *  in Settings & Billing. */
export function WalletPage({ company, lang }: { company: string; lang: Lang }) {
  const s = walletCopy(lang) as any;
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const busyRef = useRef(false);
  const [form, setForm] = useState<Form>({
    sendEnabled: true, pushEnabled: true, nearbyEnabled: false,
    nearbyText: "", nearbyLat: "", nearbyLng: "",
    cardColor: "navy", cardName: "", goal: "", reward: ""
  });
  const [saved, setSaved] = useState<Form | null>(null);
  const [programId, setProgramId] = useState("");

  function apply(out: any) {
    setData(out);
    const programs = Array.isArray(out.programs) ? out.programs : [];
    if (programs.length > 0) {
      setProgramId((current) => programs.some((row: any) => String(row.id) === current)
        ? current : String(programs[0].id));
    }
    const st = out.settings || {};
    const next: Form = {
      sendEnabled: st.sendEnabled !== false,
      pushEnabled: st.pushEnabled !== false,
      nearbyEnabled: st.nearbyEnabled === true,
      nearbyText: st.nearbyText || "",
      nearbyLat: st.nearbyLat === null || st.nearbyLat === undefined ? "" : String(st.nearbyLat),
      nearbyLng: st.nearbyLng === null || st.nearbyLng === undefined ? "" : String(st.nearbyLng),
      cardColor: st.cardColor || "navy",
      cardName: st.cardName || "",
      goal: st.goal === null || st.goal === undefined ? "" : String(st.goal),
      reward: st.reward || ""
    };
    setForm(next);
    setSaved(next);
  }

  async function reloadInitial() {
    setError("");
    if (!data) setInitialLoading(true);
    try {
      apply(await api("/api/wallet/" + company + "/overview"));
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    void reloadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  async function save() {
    if (busyRef.current) return;
    busyRef.current = true;
    setBusy(true);
    setError("");
    setNote("");
    try {
      const out = await api("/api/wallet/" + company + "/settings", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          sendEnabled: form.sendEnabled,
          pushEnabled: form.pushEnabled,
          nearbyEnabled: form.nearbyEnabled,
          nearbyText: form.nearbyText,
          nearbyLat: form.nearbyLat === "" ? null : Number(form.nearbyLat),
          nearbyLng: form.nearbyLng === "" ? null : Number(form.nearbyLng),
          cardColor: form.cardColor,
          programId,
          cardName: form.cardName,
          goal: form.goal === "" ? null : Number(form.goal),
          reward: form.reward
        })
      });
      apply(out);
      setNote(s.saved);
    } catch (e: any) {
      setError(e.message || s.loadError);
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  const programs: any[] = Array.isArray(data?.programs) ? data.programs : [];
  const selectedProgram = programs.find((row) => String(row.id) === programId) || programs[0] || null;
  const displayName = selectedProgram ? String(selectedProgram.name || selectedProgram.event || "") : form.cardName;
  const displayGoal = selectedProgram ? String(selectedProgram.goal ?? "") : form.goal;
  const displayReward = selectedProgram ? String(selectedProgram.reward || "") : form.reward;
  const kpi = data?.kpi || {};
  const apple = data?.apple || {};
  const google = data?.google || {};
  const goalNum = Math.max(1, Number(displayGoal) || 10);
  const valid = (!form.nearbyEnabled || (form.nearbyLat !== "" && form.nearbyLng !== ""
      && Math.abs(Number(form.nearbyLat)) <= 90 && Math.abs(Number(form.nearbyLng)) <= 180))
    && (form.goal === "" || (Number(form.goal) >= 1 && Number(form.goal) <= 100));

  function toggle(label: string, sub: string, checked: boolean, onChange: (v: boolean) => void) {
    return (
      <div className="flex items-center justify-between gap-3 border-t border-slate-700/60 py-3">
        <div>
          <div className="text-sm font-medium text-slate-100">{label}</div>
          <div className="text-xs text-slate-400">{sub}</div>
        </div>
        <button type="button" role="switch" aria-checked={checked} onClick={() => onChange(!checked)}
          className={"relative h-6 w-11 shrink-0 rounded-full transition " + (checked ? "bg-gold-grad" : "bg-slate-700")}>
          <span className={"absolute top-0.5 h-5 w-5 rounded-full bg-white transition-all " + (checked ? "left-[22px]" : "left-0.5")} />
        </button>
      </div>
    );
  }


  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="font-display text-3xl text-ivory">Wallet</h1>
        <p className="mt-1 max-w-3xl text-sm text-slate-400">{s.sub}</p>
        <p className="mt-1 text-xs text-slate-500">{s.setupByAdmin}</p>
      </div>
      {error && <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>{(s as any).retry || "Retry"}</button></div>}
      {note && <div className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-200">{note}</div>}

      <div id="wallet-scan" className="sticky top-2 z-20 scroll-mt-4">
        <WalletPanel company={company} lang={lang} />
      </div>

      {initialLoading && !data ? (
        <div className="space-y-5">
          <SkeletonCards count={4} gridClassName="grid grid-cols-2 gap-3 xl:grid-cols-4" />
          <SkeletonCards count={2} gridClassName="grid gap-3 md:grid-cols-2" />
          <SkeletonRows count={5} />
        </div>
      ) : data && (<>
      <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        {[
          [s.issued, kpi.issued ?? 0, ""],
          [s.active, kpi.active ?? 0, ""],
          [s.redeemed, kpi.redeemed ?? 0, (kpi.redeemedThisMonth ?? 0) + " " + s.thisMonth],
          [s.expired, kpi.expired ?? 0, ""]
        ].map(([label, value, sub]) => (
          <div key={String(label)} className={cardCls}>
            <div className="text-xs uppercase tracking-wide text-slate-400">{label}</div>
            <div className="mt-1 text-2xl font-semibold text-[#f4e4b8]">{value}</div>
            {sub ? <div className="mt-1 text-xs text-slate-400">{sub}</div> : null}
          </div>
        ))}
      </div>

      <p className="text-xs text-slate-500">{s.tally}: {kpi.issued ?? 0} = {kpi.active ?? 0} + {kpi.redeemed ?? 0} + {kpi.expired ?? 0} · {kpi.totalStamps ?? 0} {s.stamps}</p>

      <div className="flex flex-wrap items-center gap-2 text-xs text-slate-400">
        <span className="font-semibold uppercase tracking-wide">{s.platformStatus}:</span>
        <span>{s.apple} <b className={apple.configured ? "text-emerald-300" : "text-rose-300"}>{apple.configured ? s.ready : s.notReady}</b></span>
        <span aria-hidden="true">·</span>
        <span>{s.google} <b className={google.configured ? "text-emerald-300" : "text-rose-300"}>{google.configured ? s.ready : s.notReady}</b></span>
        <span aria-hidden="true">·</span>
        <span>{apple.pushConfigured ? s.pushReady : s.pushNotReady}</span>
      </div>

      <details className="group">
        <summary className="cursor-pointer list-none rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad px-5 py-4 font-display text-lg text-ivory shadow-lift">
          {s.rewardDesign} <span className="float-right text-sm text-[#d8b46a] group-open:hidden">▸</span><span className="float-right hidden text-sm text-[#d8b46a] group-open:inline">▾</span>
        </summary>
      <div className="mt-5 grid gap-5 lg:grid-cols-5">
        <section className={cardCls + " lg:col-span-3"}>
          <h2 className="font-display text-lg text-ivory">{s.rewardDesign}</h2>
          <p className="mt-1 text-xs text-slate-400">{s.syncedFromPromo}</p>
          {programs.length > 1 && (
            <div className="mt-3 flex flex-wrap gap-2">
              {programs.map((row) => (
                <button key={String(row.id)} type="button"
                  onClick={() => {
                    setProgramId(String(row.id));
                    setForm((old) => ({ ...old, cardColor: String(row.color || "navy") }));
                    setSaved((old) => old ? { ...old, cardColor: String(row.color || "navy") } : old);
                  }}
                  className={"rounded-full border px-3 py-1 text-xs font-semibold "
                    + (String(row.id) === String(selectedProgram?.id)
                      ? "border-[#d8b46a] bg-gold-grad text-[#1a1206]"
                      : "border-[rgba(216,180,106,.35)] text-[#f1dba4]")}>
                  {row.name || row.event}
                </button>
              ))}
            </div>
          )}
          <div className="mt-3 grid gap-3 md:grid-cols-2">
            <label><span className={labelCls}>{s.cardName}</span>
              <input className={inputCls + " opacity-70"} value={displayName} readOnly /></label>
            <label><span className={labelCls}>{s.goal}</span>
              <input type="number" className={inputCls + " opacity-70"} value={displayGoal} readOnly /></label>
            <label className="md:col-span-2"><span className={labelCls}>{s.reward}</span>
              <input className={inputCls + " opacity-70"} value={displayReward} readOnly /></label>
          </div>
          <div className="mt-4">
            <span className={labelCls}>{s.cardColor}</span>
            <div className="flex flex-wrap gap-2">
              {Object.keys(COLORS).map((color) => (
                <button key={color} type="button" onClick={() => setForm({ ...form, cardColor: color })}
                  className={"h-9 w-14 rounded-lg border-2 " + (form.cardColor === color ? "border-[#d8b46a]" : "border-slate-700")}
                  style={{ background: COLORS[color] }} title={color} aria-label={color} />
              ))}
            </div>
          </div>

          <div className="mt-4">
            {toggle(s.sendToggle, s.sendToggleSub, form.sendEnabled,
              (v) => setForm({ ...form, sendEnabled: v }))}
            {toggle(s.pushToggle, s.pushToggleSub, form.pushEnabled,
              (v) => setForm({ ...form, pushEnabled: v }))}
            {toggle(s.nearbyToggle, s.nearbyToggleSub, form.nearbyEnabled,
              (v) => setForm({ ...form, nearbyEnabled: v }))}
          </div>
          {form.nearbyEnabled && (
            <div className="mt-3 grid gap-3 md:grid-cols-3">
              <label><span className={labelCls}>{s.nearbyText}</span>
                <input className={inputCls} value={form.nearbyText}
                  onChange={(e) => setForm({ ...form, nearbyText: e.target.value })} /></label>
              <label><span className={labelCls}>{s.nearbyLat}</span>
                <input type="number" step="any" className={inputCls} value={form.nearbyLat}
                  onChange={(e) => setForm({ ...form, nearbyLat: e.target.value })} /></label>
              <label><span className={labelCls}>{s.nearbyLng}</span>
                <input type="number" step="any" className={inputCls} value={form.nearbyLng}
                  onChange={(e) => setForm({ ...form, nearbyLng: e.target.value })} /></label>
            </div>
          )}
          <button type="button" className={goldBtn + " mt-5"}
            disabled={submitDisabled({ busy: busy ? "save" : "", dirty: isDirty(saved, form), valid })}
            onClick={save}>
            {s.save}
          </button>
        </section>

        <section className="lg:col-span-2">
          <h2 className="mb-3 text-sm font-semibold uppercase tracking-wide text-slate-400">{s.preview}</h2>
          <div className="rounded-[24px] border border-[rgba(216,180,106,.35)] p-5 shadow-lift"
            style={{ background: COLORS[form.cardColor] || COLORS.navy }}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="font-display text-xl text-[#f4eee2]">{data?.tenantName || company}</div>
                <div className="mt-0.5 text-xs uppercase tracking-wide text-[#d8b46a]">
                  {displayName || s.title}
                </div>
              </div>
              <div className="text-right">
                <div className="text-[10px] uppercase tracking-wide text-[#d8b46a]">{s.stamps}</div>
                <div className="text-2xl font-bold text-[#f4eee2]">0 / {goalNum}</div>
              </div>
            </div>
            <div className="mt-4 flex flex-wrap gap-1.5">
              {Array.from({ length: Math.min(goalNum, 20) }).map((_, i) => (
                <span key={i} className="inline-block h-4 w-4 rounded-full border border-slate-500" />
              ))}
            </div>
            {displayReward && (
              <div className="mt-4 text-sm text-[#f4eee2]">
                <span className="text-[10px] uppercase tracking-wide text-[#d8b46a]">{s.reward} </span>
                {displayReward}
              </div>
            )}
            <div className="mt-3 flex items-end justify-between">
              <span className="text-xs text-slate-300">{s.member}</span>
              <span className="flex h-16 w-16 items-center justify-center rounded-lg bg-white text-[10px] font-bold text-slate-800">QR</span>
            </div>
          </div>
          <p className="mt-2 text-xs text-slate-500">{s.adminOnly}</p>
        </section>
      </div>
      </details>

      </>)}
      <a href="#wallet-scan"
        className="fixed bottom-4 left-1/2 z-30 -translate-x-1/2 rounded-full bg-gold-grad px-6 py-3 text-sm font-bold text-[#1a1206] shadow-gold lg:hidden">
        {s.scanTitle}
      </a>
    </div>
  );
}
