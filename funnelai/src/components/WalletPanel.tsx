import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import type { Lang } from "../lib/types";
import { walletCopy } from "../lib/wallet";
import { SkeletonRows } from "./Skeleton";

const panel = "rounded-[20px] border border-[rgba(216,180,106,.3)] bg-[linear-gradient(160deg,#1c2c4e_0%,#101c35_55%,#0b1426_100%)] p-5 shadow-card";
const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-xs font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:cursor-default disabled:opacity-50 disabled:shadow-none";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-xs font-bold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)] disabled:cursor-default disabled:opacity-50";
const field = "w-full rounded-xl border border-[rgba(216,180,106,.3)] bg-[rgba(6,11,22,.55)] px-3 py-2 text-sm text-[#f4eee2] outline-none focus:border-[#d8b46a]";

function StatusChip({ ok, label }: { ok: boolean; label: string }) {
  return (
    <span className={"rounded-full px-2.5 py-1 text-[10px] font-bold uppercase tracking-wide "
      + (ok ? "bg-emerald-500/15 text-emerald-300 border border-emerald-400/40"
        : "bg-rose-500/10 text-rose-300 border border-rose-400/40")}>
      {label}
    </span>
  );
}

/** Wallet setup status + staff QR/manual scan, shown on the Promotions page. */
export function WalletPanel({ company, lang, compact }: { company: string; lang: Lang; compact?: boolean }) {
  const s = walletCopy(lang);
  const [status, setStatus] = useState<any | null>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState("");
  const [code, setCode] = useState("");
  const [preview, setPreview] = useState<any | null>(null);
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState("");
  const [cameraOn, setCameraOn] = useState(false);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<any>(null);
  const timerRef = useRef<any>(null);

  const [statusReloadKey, setStatusReloadKey] = useState(0);
  useEffect(() => {
    let live = true;
    if (!status) setInitialLoading(true);
    api("/api/wallet/" + company + "/status")
      .then((body) => { if (live) { setStatus(body); setError(""); } })
      .catch((err) => { if (live) setError(String(err.message || s.loadError)); })
      .finally(() => { if (live) setInitialLoading(false); });
    return () => { live = false; stopCamera(); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, statusReloadKey]);

  function stopCamera() {
    if (timerRef.current) { clearInterval(timerRef.current); timerRef.current = null; }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track: any) => track.stop());
      streamRef.current = null;
    }
    setCameraOn(false);
  }

  async function startCamera() {
    setError("");
    const detectorCtor = (window as any).BarcodeDetector;
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia || !detectorCtor) {
      setError(s.cameraUnsupported);
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment" } });
      streamRef.current = stream;
      setCameraOn(true);
      requestAnimationFrame(() => {
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          videoRef.current.play().catch(() => undefined);
        }
      });
      const detector = new detectorCtor({ formats: ["qr_code"] });
      timerRef.current = setInterval(async () => {
        if (!videoRef.current || busy) return;
        try {
          const codes = await detector.detect(videoRef.current);
          if (codes && codes.length && codes[0].rawValue) {
            const value = String(codes[0].rawValue);
            stopCamera();
            setCode(value);
            check(value);
          }
        } catch {
          // Frame not ready yet; keep scanning.
        }
      }, 350);
    } catch {
      setError(s.cameraDenied);
      stopCamera();
    }
  }

  const busyRef = useRef(false);
  async function check(value?: string) {
    const input = (value != null ? value : code).trim();
    if (!input || busyRef.current) return;
    busyRef.current = true;
    setBusy(true);
    setError("");
    setNote("");
    try {
      const body = await api("/api/wallet/" + company + "/scan", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code: input })
      });
      setPreview(body);
    } catch (err: any) {
      setPreview(null);
      setError(String(err.message || err));
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  async function act(action: string) {
    if (!preview || busyRef.current) return;
    busyRef.current = true;
    setBusy(true);
    setError("");
    try {
      const body = await api("/api/wallet/" + company + "/scan/action", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code: code.trim(), action, notify: true })
      });
      setPreview(body);
      setNote(action === "redeem" ? s.doneRedeem : s.doneStamp);
    } catch (err: any) {
      setError(String(err.message || err));
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  const apple = status && status.apple ? status.apple : {};
  const google = status && status.google ? status.google : {};
  const missing: string[] = [
    ...(status && !status.tokenConfigured ? ["WALLET_TOKEN_SECRET"] : []),
    ...(apple.missing || []),
    ...(google.missing || [])
  ];
  const card = preview && preview.card ? preview.card : null;

  return (
    <div className={panel + (compact ? " mt-0 p-3" : " mt-6")}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        {!compact && (
        <div>
          <h2 className="text-lg font-bold text-[#f4eee2]">{s.title}</h2>
          <p className="mt-1 max-w-3xl text-sm text-slate-400">{s.sub}</p>
        </div>
        )}
        {initialLoading && !status && (
          <div className="w-40 shrink-0"><SkeletonRows count={2} /></div>
        )}
        {status && !compact && (
          <div className="flex flex-col items-end gap-1.5">
            <span className="flex items-center gap-2 text-xs text-slate-300">{s.apple}
              <StatusChip ok={Boolean(apple.configured)} label={apple.configured ? s.ready : s.notReady} /></span>
            <span className="flex items-center gap-2 text-xs text-slate-300">{s.google}
              <StatusChip ok={Boolean(google.configured)} label={google.configured ? s.ready : s.notReady} /></span>
            <span className="text-[11px] text-slate-500">{apple.pushConfigured ? s.pushReady : s.pushNotReady}</span>
          </div>
        )}
      </div>

      {status && missing.length > 0 && (
        <p className="mt-4 rounded-2xl border border-[rgba(216,180,106,.25)] bg-[rgba(6,11,22,.45)] p-4 text-sm text-slate-300">
          {(s as any).setupByAdmin || s.walletSetupNote}
        </p>
      )}

      <div className={compact ? "" : "mt-5 border-t border-[rgba(216,180,106,.18)] pt-4"}>
        <h3 className="text-sm font-semibold text-[#f4eee2]">{s.scanTitle}</h3>
        <p className="mt-1 text-xs text-slate-400">{s.scanHint}</p>
        <div className="mt-3 flex flex-wrap items-center gap-2">
          {!cameraOn
            ? <button type="button" className={goldBtn} onClick={startCamera}>{s.startCamera}</button>
            : <button type="button" className={ghostBtn} onClick={stopCamera}>{s.stopCamera}</button>}
          <input
            className={field + " max-w-xs uppercase"}
            value={code}
            placeholder={s.manualPlaceholder}
            onChange={(e) => { setCode(e.target.value); setPreview(null); setNote(""); }}
            onKeyDown={(e) => { if (e.key === "Enter") check(); }}
          />
          <button type="button" className={ghostBtn} disabled={busy || !code.trim()} onClick={() => check()}>
            {busy ? s.checking : s.check}
          </button>
        </div>
        {cameraOn && (
          <video ref={videoRef} playsInline muted className="mt-3 w-full max-w-md rounded-2xl border border-[rgba(216,180,106,.35)]" />
        )}
        {error && <p className="mt-3 text-sm text-rose-300">{error}
          {!status && <>{" "}<button type="button" className="underline" onClick={() => setStatusReloadKey((k) => k + 1)}>{(s as any).retry || "Retry"}</button></>}
        </p>}
        {note && <p className="mt-3 text-sm text-emerald-300">{note}</p>}
        {preview && card && (
          <div className="mt-4 rounded-2xl border border-[rgba(216,180,106,.3)] bg-[rgba(6,11,22,.5)] p-4">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <div>
                <div className="font-semibold text-[#f4eee2]">{preview.customerName || preview.waUser}</div>
                <div className="text-xs text-slate-400">{card.event || card.name}{card.reward ? " · " + card.reward : ""}</div>
              </div>
              <div className="text-2xl font-bold text-[#f4eee2]">
                {Number(card.stamps) || 0}<span className="text-sm font-medium text-slate-400"> / {Number(card.goal) || 0} {s.stamps}</span>
              </div>
            </div>
            <div className="mt-2 flex gap-1.5">
              {Array.from({ length: Number(card.goal) || 0 }).map((_, index) => (
                <span key={index} className={"inline-block h-3.5 w-3.5 rounded-full border "
                  + (index < (Number(card.stamps) || 0) ? "border-[#d8b46a] bg-[#d8b46a]" : "border-slate-600")} />
              ))}
            </div>
            <p className="mt-2 text-xs text-slate-400">
              {preview.canRedeem ? s.readyToRedeem : s.notFull} · {String(card.status || "")}
            </p>
            <div className="mt-3 flex flex-wrap gap-2">
              <button type="button" className={goldBtn} disabled={busy || !preview.canStamp} onClick={() => act("stamp")}>
                + {s.addStamp}
              </button>
              <button type="button" className={preview.canRedeem ? goldBtn : ghostBtn} disabled={busy || !preview.canRedeem} onClick={() => act("redeem")}>
                {s.redeem}
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

/** Per-customer Add-to-Wallet buttons (CRM stamp section + Chatbot stamp
 *  pop-out). Links load automatically so Apple/Google buttons are always
 *  visible; when a platform is not configured on the server its button is
 *  disabled with the exact setup note + missing .env names, and the customer
 *  landing link can still be copied. Everything wraps — nothing is cut off
 *  on narrow screens. */
export function WalletCardButtons({ company, lang, waUser, programId }: {
  company: string; lang: Lang; waUser: string; programId: string;
}) {
  const s = walletCopy(lang);
  const [links, setLinks] = useState<any | null>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [linksReloadKey, setLinksReloadKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    let live = true;
    setBusy(true);
    if (!links) setInitialLoading(true);
    setError("");
    api("/api/wallet/" + company + "/links", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ waUser, programId })
    })
      .then((body) => { if (live) setLinks(body); })
      .catch((err: any) => { if (live) setError(String(err.message || err)); })
      .finally(() => { if (live) { setBusy(false); setInitialLoading(false); } });
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, waUser, programId, linksReloadKey]);

  const wrapBtn = "min-w-0 max-w-full whitespace-normal break-words text-center leading-snug";
  const appleReady = Boolean(links && links.appleConfigured);
  const googleReady = Boolean(links && links.googleConfigured);
  const missing: string[] = links ? [
    ...(links.tokenConfigured === false ? ["WALLET_TOKEN_SECRET"] : []),
    ...(!appleReady ? (links.appleMissing || []) : []),
    ...(!googleReady ? (links.googleMissing || []) : [])
  ] : [];

  return (
    <div className="w-full min-w-0">
      {initialLoading && !links ? (
        <SkeletonRows count={1} />
      ) : (
      <div className="flex flex-wrap gap-2">
        {appleReady ? (
          <a className={goldBtn + " inline-block " + wrapBtn} href={links.appleUrl}>
            {s.addApple}
          </a>
        ) : (
          <button type="button" disabled title={s.walletSetupNote}
            className={ghostBtn + " " + wrapBtn}>
            {busy && !links ? s.working : s.addApple}
          </button>
        )}
        {googleReady ? (
          <a className={goldBtn + " inline-block " + wrapBtn} href={links.googleUrl}
            target="_blank" rel="noreferrer">
            {s.addGoogle}
          </a>
        ) : (
          <button type="button" disabled title={s.walletSetupNote}
            className={ghostBtn + " " + wrapBtn}>
            {busy && !links ? s.working : s.addGoogle}
          </button>
        )}
        <button
          type="button"
          className={ghostBtn + " " + wrapBtn}
          disabled={!links}
          onClick={() => {
            if (links && navigator.clipboard) {
              navigator.clipboard.writeText(links.landingUrl).catch(() => undefined);
            }
            setCopied(true);
          }}
        >
          {copied ? s.copied : s.copyLink}
        </button>
        {links && (
          <a className={ghostBtn + " inline-block " + wrapBtn} href={links.landingUrl}
            target="_blank" rel="noreferrer">
            {s.openLanding}
          </a>
        )}
      </div>
      )}
      {links && (!appleReady || !googleReady) && (
        <p className="mt-2 break-words text-xs leading-relaxed text-amber-300">
          {s.walletSetupNote}
          {missing.length > 0 && (
            <span className="mt-1 block break-all font-mono text-[11px] text-amber-200/80">
              {s.missing}: {missing.join(", ")}
            </span>
          )}
        </p>
      )}
      {links && links.manualCode && (
        <p className="mt-2 break-words text-xs text-slate-400">
          {s.manualCode}: <b className="tracking-widest text-[#f1dba4]">{links.manualCode}</b>
        </p>
      )}
      {error && <p className="mt-2 break-words text-xs text-rose-300">{error}
        {!links && <>{" "}<button type="button" className="underline" onClick={() => setLinksReloadKey((k) => k + 1)}>{(s as any).retry || "Retry"}</button></>}
      </p>}
    </div>
  );
}
