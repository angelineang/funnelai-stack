import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import {
  arrayBufferToBase64Url,
  canPromptInstall,
  currentPushSubscription,
  isAndroidDevice,
  isIosDevice,
  isStandalone,
  onInstallPromptChange,
  promptInstall,
  pushSupported,
  pwaCopy,
  subscriptionKeyMatches,
  subscribePush,
  type PushType
} from "../lib/pwa";
import type { Lang } from "../lib/types";
import { SkeletonRows } from "./Skeleton";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.55)] px-4 py-2 text-sm font-bold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)] disabled:opacity-50";

/**
 * Install + push settings for this user. Used on the Mobile page and in
 * Settings & Billing. Per-user type switches save immediately; enabling
 * push subscribes this device (browser permission + server subscription).
 */
export function PwaPanel({ company, lang }: { company: string; lang: Lang }) {
  const c = pwaCopy(lang);
  const [status, setStatus] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [deviceOn, setDeviceOn] = useState<boolean | null>(null);
  const [keyChanged, setKeyChanged] = useState(false);
  const [busy, setBusy] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [installable, setInstallable] = useState(canPromptInstall());
  const standalone = isStandalone();
  const supported = pushSupported();

  const refresh = useCallback(async () => {
    let body: any = null;
    try {
      body = await api("/api/pwa/" + company);
      setStatus(body);
      setLoadError("");
    } catch (err) {
      setStatus((current: any) => current);
      setLoadError(err instanceof Error ? err.message : c.loadError);
    }
    try {
      const sub = await currentPushSubscription();
      const key = body && body.vapidPublicKey;
      const matches = !!sub && (!key || subscriptionKeyMatches(sub, key));
      setDeviceOn(matches);
      setKeyChanged(!!sub && !!key && !matches);
    } catch {
      setDeviceOn(false);
    } finally {
      setInitialLoading(false);
    }
  }, [company, c.loadError]);

  useEffect(() => {
    setStatus(null);
    setDeviceOn(null);
    setInitialLoading(true);
  }, [company]);

  useEffect(() => { void refresh(); }, [refresh]);
  useEffect(() => onInstallPromptChange(() => setInstallable(canPromptInstall())), []);

  const prefs = (status && status.preferences) || { handover: true, newLead: true, booking: true, payment: true };

  async function savePref(type: PushType, value: boolean) {
    setBusy(type);
    setError("");
    try {
      const body = await api("/api/pwa/" + company + "/preferences", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ [type]: value, lang })
      });
      setStatus((current: any) => ({ ...(current || {}), ...body }));
      setMessage(c.saved);
    } catch (err) {
      setError(err instanceof Error ? err.message : c.loadError);
    } finally {
      setBusy("");
    }
  }

  async function enablePush() {
    setBusy("enable");
    setError("");
    setMessage("");
    try {
      if (!supported) throw new Error(c.unsupported);
      const permission = await Notification.requestPermission();
      if (permission !== "granted") throw new Error(c.permissionDenied);
      let key = status && status.vapidPublicKey;
      if (!key) {
        const pub = await api("/api/pwa/vapid-public-key").catch(() => null);
        key = pub && pub.vapidPublicKey;
      }
      if (!key) throw new Error(c.notConfigured);
      const sub = await subscribePush(key);
      const body = await api("/api/pwa/" + company + "/subscribe", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          endpoint: sub.endpoint,
          keys: {
            p256dh: arrayBufferToBase64Url(sub.getKey("p256dh")),
            auth: arrayBufferToBase64Url(sub.getKey("auth"))
          }
        })
      });
      await api("/api/pwa/" + company + "/preferences", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ lang })
      }).catch(() => null);
      setStatus((current: any) => ({ ...(current || {}), ...body }));
      setDeviceOn(true);
      setKeyChanged(false);
      setMessage(c.pushOn);
    } catch (err) {
      setError(err instanceof Error ? err.message : c.loadError);
    } finally {
      setBusy("");
    }
  }

  async function disablePush() {
    setBusy("disable");
    setError("");
    try {
      const sub = await currentPushSubscription();
      if (sub) {
        await api("/api/pwa/" + company + "/unsubscribe", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ endpoint: sub.endpoint })
        }).catch(() => null);
        await sub.unsubscribe().catch(() => false);
      }
      setDeviceOn(false);
      setMessage(c.pushOff);
      void refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : c.loadError);
    } finally {
      setBusy("");
    }
  }

  async function rotateKey() {
    if (!window.confirm(c.rotateConfirm)) return;
    setBusy("rotate");
    setError("");
    setMessage("");
    try {
      const body = await api("/api/pwa/" + company + "/vapid/rotate", { method: "POST" });
      setStatus((current: any) => ({ ...(current || {}), ...body, deviceCount: 0 }));
      setDeviceOn(false);
      setKeyChanged(true);
      setMessage(c.keyRotated);
    } catch (err) {
      setError(err instanceof Error ? err.message : c.loadError);
    } finally {
      setBusy("");
    }
  }

  async function sendTest() {
    setBusy("test");
    setError("");
    setMessage("");
    try {
      const body = await api("/api/pwa/" + company + "/test", { method: "POST" });
      if (Number(body.sent || 0) > 0) setMessage(c.testSent);
      else setError(String(body.message || c.pushOff));
    } catch (err) {
      setError(err instanceof Error ? err.message : c.loadError);
    } finally {
      setBusy("");
    }
  }

  const typeRows: Array<{ id: PushType; label: string; hint: string }> = [
    { id: "handover", label: c.handover, hint: c.handoverHint },
    { id: "newLead", label: c.newLead, hint: c.newLeadHint },
    { id: "booking", label: c.booking, hint: c.bookingHint },
    { id: "payment", label: (c as any).payment || "Payment received", hint: (c as any).paymentHint || "" }
  ];

  return (
    <div className="rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-4 shadow-card sm:p-5">
      <h2 className="font-display text-2xl text-[#f4eee2]">{c.title}</h2>
      <div className="mt-2 h-px w-16 bg-gold-grad" aria-hidden="true" />
      <p className="mt-2 max-w-2xl text-sm text-slate-400">{c.sub}</p>

      <div className="mt-4 flex flex-wrap items-center gap-3">
        {standalone ? (
          <span className="rounded-full border border-[rgba(216,180,106,.45)] bg-[rgba(216,180,106,.1)] px-3 py-1.5 text-sm font-semibold text-[#f1dba4]">{c.installed}</span>
        ) : installable ? (
          <button type="button" className={goldBtn} onClick={() => { void promptInstall(); }}>
            {c.install}
          </button>
        ) : null}
        <img src="/api/pwa/icon/192.png?v=ant3" alt="" className="h-11 w-11 rounded-xl border border-[rgba(216,180,106,.3)]" />
      </div>

      {!standalone && (
        <div className="mt-4 grid gap-3 md:grid-cols-2">
          <div className={"rounded-2xl border p-4 " + (isIosDevice() ? "border-[rgba(216,180,106,.55)] bg-[rgba(216,180,106,.06)]" : "border-slate-800 bg-[#0b1426]/60")}>
            <h3 className="text-sm font-bold text-[#f1dba4]">{c.installIosTitle}</h3>
            <ol className="mt-2 list-decimal space-y-1 pl-5 text-sm text-slate-300">
              {c.installIos.map((step) => <li key={step}>{step}</li>)}
            </ol>
          </div>
          <div className={"rounded-2xl border p-4 " + (isAndroidDevice() ? "border-[rgba(216,180,106,.55)] bg-[rgba(216,180,106,.06)]" : "border-slate-800 bg-[#0b1426]/60")}>
            <h3 className="text-sm font-bold text-[#f1dba4]">{c.installAndroidTitle}</h3>
            <ol className="mt-2 list-decimal space-y-1 pl-5 text-sm text-slate-300">
              {c.installAndroid.map((step) => <li key={step}>{step}</li>)}
            </ol>
          </div>
        </div>
      )}

      <h3 className="mt-6 text-base font-bold text-[#f4eee2]">{c.pushTitle}</h3>
      <p className="mt-1 text-sm text-slate-400">{c.pushSub}</p>

      {status && status.configured !== true && (
        <div className="mt-3 rounded-2xl border border-amber-700/50 bg-[rgba(216,180,106,.06)] p-3 text-sm text-amber-100">
          {c.notConfigured}{" "}
          <span className="font-mono text-xs">{(status.missing || []).join(", ")}</span>
        </div>
      )}
      {status && status.configured === true && (
        <p className="mt-3 text-xs text-slate-400">
          {status.vapidSource === "env" ? c.vapidEnv : c.vapidAuto}
        </p>
      )}
      {keyChanged && (
        <div className="mt-3 rounded-2xl border border-amber-700/50 bg-[rgba(216,180,106,.06)] p-3 text-sm text-amber-100">
          {c.reEnableNeeded}
        </div>
      )}
      {!supported && (
        <div className="mt-3 rounded-2xl border border-slate-700 bg-[#0b1426]/60 p-3 text-sm text-slate-300">
          {c.unsupported}
        </div>
      )}

      {loadError && !status && !initialLoading && (
        <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-red-300">
          <span>{loadError}</span>
          <button type="button" className={ghostBtn} onClick={() => { setLoadError(""); setInitialLoading(true); void refresh(); }}>
            {(c as any).retry || c.refresh || "Retry"}
          </button>
        </p>
      )}
      {initialLoading && !status ? (
        <SkeletonRows count={2} className="mt-3" />
      ) : (
      <>
      <div className="mt-3 flex flex-wrap items-center gap-3">
        <span className={"inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-semibold " + (deviceOn ? "border border-gold-500/40 bg-gold-500/10 text-gold-200" : "bg-slate-800 text-slate-400")}>
          <span className={"h-1.5 w-1.5 rounded-full " + (deviceOn ? "bg-emerald-400" : "bg-slate-500")} aria-hidden="true" />
          {deviceOn ? c.pushOn : c.pushOff}
        </span>
        {status && (
          <span className="text-xs text-slate-400">
            {Number(status.deviceCount || 0)} {c.devices}
          </span>
        )}
        {deviceOn ? (
          <button type="button" className={ghostBtn} disabled={busy !== ""} onClick={() => { void disablePush(); }}>
            {c.disablePush}
          </button>
        ) : (
          <button type="button" className={goldBtn}
            disabled={busy !== "" || !supported || !status || status.configured !== true}
            onClick={() => { void enablePush(); }}>
            {c.enablePush}
          </button>
        )}
        <button type="button" className={ghostBtn}
          disabled={busy !== "" || !status || status.configured !== true}
          onClick={() => { void sendTest(); }}>
          {c.testPush}
        </button>
        {status && status.canRotate === true && status.vapidSource !== "env" && (
          <button type="button" className={ghostBtn} disabled={busy !== ""}
            onClick={() => { void rotateKey(); }}>
            {c.rotateKey}
          </button>
        )}
      </div>
      {status && status.canRotate === true && (
        <p className="mt-2 text-xs text-amber-200/80">{c.rotationWarning}</p>
      )}
      </>
      )}

      {initialLoading && !status ? (
        <SkeletonRows count={3} className="mt-4" />
      ) : (
      <div className="mt-4 divide-y divide-slate-800 rounded-2xl border border-slate-800 bg-[#0b1426]/60">
        {typeRows.map((row) => (
          <label key={row.id} className="flex cursor-pointer items-center gap-3 px-4 py-3">
            <span className="min-w-0 flex-1">
              <span className="block text-sm font-semibold text-slate-100">{row.label}</span>
              <span className="block text-xs text-slate-400">{row.hint}</span>
            </span>
            <input
              type="checkbox"
              className="h-5 w-5 shrink-0 accent-[#d8b46a]"
              checked={prefs[row.id] !== false}
              disabled={busy !== ""}
              onChange={(event) => { void savePref(row.id, event.target.checked); }}
            />
          </label>
        ))}
      </div>
      )}

      {message && <p className="mt-3 text-sm text-emerald-300">{message}</p>}
      {error && <p className="mt-3 text-sm text-red-300">{error}</p>}
    </div>
  );
}
