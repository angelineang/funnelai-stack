import { useEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { fileToBase64, isValidGoogleIssuerId, sanitizeGoogleIssuerId, sourceLabel, walletSetupCopy, type WalletSetupCopy } from "../lib/walletSetup";
import type { Lang } from "../lib/types";
import { SkeletonBlock, SkeletonRows } from "./Skeleton";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

type Platform = "google" | "apple";

/**
 * Superuser Wallet setup, split into independent Google / Apple tabs.
 * Each tab has its own form, Save, Test, status and steps; saving or
 * testing one platform never touches the other (server enforces the
 * platform field scope too). Values are encrypted server-side, env wins,
 * secret values are never echoed back (only set/source).
 */
export function WalletSetupPanel({ lang }: { lang: Lang }) {
  const copy = walletSetupCopy(lang);
  const [tab, setTab] = useRememberedTab<Platform>("walletSetupTab", "google", ["google", "apple"] as const);
  const [status, setStatus] = useState<any>(null);
  const [loadError, setLoadError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);

  async function load() {
    try {
      setStatus(await api("/api/wallet/admin/config"));
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    load().catch((err) => setLoadError(err instanceof Error ? err.message : String(err)));
  }, []);

  const tabBtn = (id: Platform, label: string, ready: boolean) => (
    <button type="button" key={id} onClick={() => setTab(id)}
      className={"rounded-full px-4 py-2 text-sm font-bold transition " + (tab === id
        ? "bg-gold-grad text-[#1a1206] shadow-gold"
        : "border border-slate-600 text-slate-100 " + hoverSlate)}>
      {label}{initialLoading && !status ? "" : " · " + (ready ? copy.ready : copy.notReady)}
    </button>
  );

  return (
    <section className="rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift">
      <h2 className="text-2xl text-[#f4eee2]">{copy.title}</h2>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{copy.sub}</p>
      <p className="mt-1 text-xs text-slate-500">{copy.independent}</p>

      {status && status.encryptionReady === false && (
        <p className="mt-3 rounded-xl border border-amber-500/40 bg-amber-950/30 p-3 text-sm text-amber-200">
          {copy.encryptionMissing}
        </p>
      )}
      {loadError && (
        <p className="mt-3 flex flex-wrap items-center gap-3 rounded-xl border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-200">
          <span>{loadError}</span>
          <button type="button" className={ghostBtn}
            onClick={() => { setLoadError(""); if (!status) setInitialLoading(true); load().catch((err) => setLoadError(err instanceof Error ? err.message : String(err))); }}>
            {(copy as any).retry || "Retry"}
          </button>
        </p>
      )}

      <div className="mt-4 flex flex-wrap gap-2">
        {tabBtn("google", copy.googleSetup, !!(status && status.googleConfigured))}
        {tabBtn("apple", copy.appleSetup, !!(status && status.appleConfigured))}
      </div>
      <details className="mt-3">
        <summary className="cursor-pointer text-xs text-slate-400">{copy.advanced}</summary>
        {initialLoading && !status ? (
          <SkeletonBlock className="mt-2 h-9 w-44 rounded-full" />
        ) : (
        <span className="mt-2 inline-block rounded-full border border-[rgba(216,180,106,.35)] bg-slate-900 px-3 py-2 text-xs text-[#f1dba4]">
          {copy.token}: {status && status.tokenConfigured ? copy.set : copy.notSet}
          {status ? " · " + sourceLabel(copy, status.tokenSource) : ""}
        </span>
        )}
        <p className="mt-1 text-xs text-slate-500">{copy.tokenAuto}</p>
      </details>

      {/* Both panels stay mounted so unsaved input survives tab switches. */}
      <div className={tab === "google" ? "" : "hidden"}>
        <PlatformPanel platform="google" copy={copy} status={status} loading={initialLoading && !status} onStatus={setStatus} reload={load} />
      </div>
      <div className={tab === "apple" ? "" : "hidden"}>
        <PlatformPanel platform="apple" copy={copy} status={status} loading={initialLoading && !status} onStatus={setStatus} reload={load} />
      </div>
    </section>
  );
}

function PlatformPanel({ platform, copy, status, loading, onStatus, reload }: {
  platform: Platform;
  copy: WalletSetupCopy;
  status: any;
  loading: boolean;
  onStatus: (next: any) => void;
  reload: () => Promise<void>;
}) {
  const [form, setForm] = useState<Record<string, string>>({});
  const [fileNames, setFileNames] = useState<Record<string, string>>({});
  const [checks, setChecks] = useState<any[] | null>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState("");
  const busyRef = useRef("");

  function run(key: string, fn: () => Promise<void>) {
    if (busyRef.current) return;
    busyRef.current = key;
    setBusy(key);
    setError("");
    fn().catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => { busyRef.current = ""; setBusy(""); });
  }

  function fieldState(name: string) {
    const field = status && status.fields ? status.fields[name] : null;
    if (!field) return "";
    return (field.set ? copy.set : copy.notSet) + " · " + sourceLabel(copy, field.source)
      + (field.value ? " · " + field.value : "")
      + " · " + field.envName;
  }

  function clearButton(name: string) {
    if (!(status && status.fields && status.fields[name] && status.fields[name].source === "db")) return null;
    return (
      <button type="button" className="text-rose-300 underline" disabled={busy !== ""}
        onClick={() => run("clear:" + name, async () => {
          onStatus(await api("/api/wallet/admin/config", {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ platform, clear: [name] })
          }));
        })}>{copy.clear}</button>
    );
  }

  function textField(name: string, label: string, secret?: boolean) {
    return (
      <div>
        <label className={labelCls}>{label}</label>
        <input className={inputCls} type={secret ? "password" : "text"}
          name={"antcore-wallet-" + platform + "-" + name}
          id={"antcore-wallet-" + platform + "-" + name}
          autoComplete={secret ? "new-password" : "off"}
          data-lpignore="true" data-1p-ignore="true"
          placeholder={copy.keepExisting}
          value={form[name] || ""}
          onChange={(e) => setForm({ ...form, [name]: e.target.value })} />
        <div className="mt-1 flex items-center justify-between gap-2 text-[11px] text-slate-500">
          <span>{fieldState(name)}</span>
          {clearButton(name)}
        </div>
      </div>
    );
  }

  function fileField(name: string, label: string, accept: string) {
    return (
      <div>
        <label className={labelCls}>{label}</label>
        <div className="flex flex-wrap items-center gap-2">
          <label className={ghostBtn + " cursor-pointer"}>
            {copy.upload}
            <input type="file" accept={accept} className="hidden"
              onChange={(e) => {
                const file = e.target.files && e.target.files[0];
                if (!file) return;
                run("file:" + name, async () => {
                  const base64 = await fileToBase64(file);
                  setForm((prev) => ({ ...prev, [name]: base64 }));
                  setFileNames((prev) => ({ ...prev, [name]: file.name }));
                });
              }} />
          </label>
          <span className="text-xs text-slate-400">
            {fileNames[name] ? copy.fileChosen + ": " + fileNames[name] : copy.pasteOrUpload}
          </span>
        </div>
        <textarea className={inputCls + " mt-2"} rows={2} autoComplete="off"
          placeholder={copy.keepExisting}
          value={fileNames[name] ? "" : (form[name] || "")}
          onChange={(e) => {
            setForm({ ...form, [name]: e.target.value });
            setFileNames({ ...fileNames, [name]: "" });
          }} />
        <div className="mt-1 flex items-center justify-between gap-2 text-[11px] text-slate-500">
          <span>{fieldState(name)}</span>
          {clearButton(name)}
        </div>
      </div>
    );
  }

  const dirty = Object.keys(form).some((k) => (form[k] || "").trim() !== "");
  const steps = ((status && status.steps) || []).filter((step: any) =>
    String(step.id || "").indexOf(platform) === 0);
  const connected = !!(status && (platform === "google" ? status.googleConfigured : status.appleConfigured));
  const testOk = checks ? checks.every((check: any) => check.ok) : null;

  return (
    <div className="mt-4">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[rgba(216,180,106,.25)] bg-slate-900 p-4">
        <div>
          <h3 className="text-lg text-[#f4eee2]">{platform === "google" ? copy.googleSetup : copy.appleSetup}
            {" · "}{loading ? "…" : connected ? copy.ready : copy.notReady}</h3>
          <p className="mt-0.5 text-sm text-slate-400">{connected ? copy.connectedNote : copy.notConnectedNote}</p>
          {testOk !== null && (
            <p className={"mt-1 text-sm font-semibold " + (testOk ? "text-emerald-300" : "text-amber-300")}>
              {testOk ? "✓ " + copy.testPassed : "✗ " + copy.testFailed}
            </p>
          )}
        </div>
        <button type="button" className={ghostBtn} disabled={busy !== ""}
          onClick={() => run("test", async () => {
            const res = await api("/api/wallet/admin/test?platform=" + platform, { method: "POST" });
            setChecks(res.checks || []);
            await reload();
          })}>{busy === "test" ? copy.testing : copy.testGoogle}</button>
      </div>
      {error && <p className="mt-3 rounded-xl border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-200">{error}</p>}
      <details className="mt-4">
        <summary className="cursor-pointer text-sm font-semibold text-slate-300">{copy.advanced}</summary>

      {loading ? (
        <SkeletonRows count={4} className="mt-3" />
      ) : platform === "google" ? (
        <div className="mt-2 grid gap-3 md:grid-cols-2">
          <div>
            <label className={labelCls} htmlFor="antcore-google-wallet-issuer-id">{copy.issuerId}</label>
            <input className={inputCls} type="text" inputMode="numeric" pattern="[0-9]*"
              name="antcore-google-wallet-issuer-id" id="antcore-google-wallet-issuer-id"
              autoComplete="off" data-lpignore="true" data-1p-ignore="true"
              placeholder={copy.keepExisting}
              value={form.issuerId || ""}
              onChange={(e) => setForm({ ...form, issuerId: sanitizeGoogleIssuerId(e.target.value) })} />
            {!isValidGoogleIssuerId(form.issuerId || "") && (
              <p className="mt-1 text-xs text-amber-300">{copy.issuerIdInvalid}</p>
            )}
            <div className="mt-1 flex items-center justify-between gap-2 text-[11px] text-slate-500">
              <span>{fieldState("issuerId")}</span>
              {clearButton("issuerId")}
            </div>
          </div>
          {fileField("googleServiceAccountJsonBase64", copy.googleJson, ".json")}
        </div>
      ) : (
        <div className="mt-2 grid gap-3 md:grid-cols-2">
          {textField("passTypeId", copy.passTypeId)}
          {textField("teamId", copy.teamId)}
          {textField("orgName", copy.orgName)}
          {textField("certPassword", copy.certPassword, true)}
          {fileField("certP12Base64", copy.certP12, ".p12,.pfx")}
          {fileField("wwdrPemBase64", copy.wwdr, ".cer,.pem,.crt")}
          {textField("apnsKeyId", copy.apnsKeyId)}
          {fileField("apnsKeyP8Base64", copy.apnsP8, ".p8,.pem")}
        </div>
      )}

      <div className="mt-5 flex flex-wrap gap-2">
        <button type="button" className={goldBtn} disabled={busy !== "" || !dirty || (platform === "google" && !isValidGoogleIssuerId(form.issuerId || ""))}
          onClick={() => run("save", async () => {
            if (platform === "google" && !isValidGoogleIssuerId(form.issuerId || "")) {
              throw new Error(copy.issuerIdInvalid);
            }
            const body: Record<string, string> = { platform };
            Object.keys(form).forEach((k) => {
              if ((form[k] || "").trim() !== "") body[k] = form[k];
            });
            const res = await api("/api/wallet/admin/config", {
              method: "PUT",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify(body)
            });
            onStatus(res);
            setForm({});
            setFileNames({});
            setNote(res.message || copy.saved);
          })}>{platform === "google" ? copy.saveGoogle : copy.saveApple}</button>
      </div>

      {note && <p className="mt-3 rounded-xl border border-emerald-500/40 bg-emerald-950/30 p-3 text-sm text-emerald-200">{note}</p>}
      {checks && (
        <div className="mt-4 space-y-2">
          {checks.map((check: any) => (
            <div key={check.id}
              className={"rounded-xl border p-3 text-sm " + (check.ok
                ? "border-emerald-500/40 bg-emerald-950/20 text-emerald-100"
                : "border-amber-500/40 bg-amber-950/20 text-amber-100")}>
              <b>{check.ok ? "✓" : "✗"} {check.label}</b>
              <div className="mt-0.5 text-xs opacity-90">{check.detail}</div>
            </div>
          ))}
        </div>
      )}

      <h3 className="mt-6 text-lg text-[#f4eee2]">{copy.steps}</h3>
      {loading ? <SkeletonRows count={3} className="mt-2" /> : (
      <ol className="mt-2 space-y-3">
        {steps.map((step: any) => (
          <li key={step.id} className="rounded-xl bg-slate-900 p-3 text-sm text-slate-200">
            <b className="text-[#f1dba4]">{step.title}</b>
            <div className="mt-0.5 text-slate-300">{step.body}</div>
            {step.url && (
              <a className="mt-1 inline-block text-xs text-[#f1dba4] underline"
                href={step.url} target="_blank" rel="noreferrer">
                {copy.openLink}: {step.url}
              </a>
            )}
          </li>
        ))}
      </ol>
      )}
      </details>
    </div>
  );
}
