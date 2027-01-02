import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { walletCopy } from "../lib/wallet";
import { WalletPanel } from "../components/WalletPanel";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import type { Lang } from "../lib/types";

const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";


/** Company-admin Wallet tab: KPI, Apple/Google status, send/push/nearby
 *  toggles, reward design. Platform cert/issuer setup stays superuser-only
 *  in Settings & Billing. */
export function WalletPage({ company, lang }: { company: string; lang: Lang }) {
  const s = walletCopy(lang) as any;
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [note, setNote] = useState("");
  const [, setProgramId] = useState("");

  function apply(out: any) {
    setData(out);
    const programs = Array.isArray(out.programs) ? out.programs : [];
    if (programs.length > 0) {
      setProgramId((current) => programs.some((row: any) => String(row.id) === current)
        ? current : String(programs[0].id));
    }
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


  const programs: any[] = Array.isArray(data?.programs) ? data.programs : [];
  const kpi = data?.kpi || {};
  const apple = data?.apple || {};
  const google = data?.google || {};



  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="font-display text-3xl text-ivory">Wallet</h1>
        <p className="mt-1 max-w-3xl text-sm text-slate-400">{s.sub}</p>
        <p className="mt-1 text-xs text-slate-500">{s.setupByAdmin}</p>
        <p className="mt-1 text-xs text-slate-500">Card name, goal, reward, colour and toggles are edited in Promo event (single source). This tab is scan, status and customer cards only.</p>
        {(() => { const wanted = new URLSearchParams(window.location.search).get("promo");
          const match = wanted ? programs.find((row) => String(row.promotionId) === wanted || String(row.id) === wanted) : null;
          return wanted ? <p className="mt-2 rounded-xl border border-[rgba(216,180,106,.35)] px-3 py-2 text-sm text-[#f1dba4]">
            {match ? ("Promo: " + (match.name || match.event)) : "Promo selected — scan the customer pass below."}{" "}
            <a className="underline" href={"?page=promoSchedule&promo=" + wanted}>Edit promo / Wallet design</a></p> : null; })()}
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


      </>)}
      <a href="#wallet-scan"
        className="fixed bottom-4 left-1/2 z-30 -translate-x-1/2 rounded-full bg-gold-grad px-6 py-3 text-sm font-bold text-[#1a1206] shadow-gold lg:hidden">
        {s.scanTitle}
      </a>
    </div>
  );
}
