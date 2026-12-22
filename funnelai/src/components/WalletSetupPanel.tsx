import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { fileToBase64, sourceLabel, walletSetupCopy } from "../lib/walletSetup";
import type { Lang } from "../lib/types";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

/**
 * Superuser Wallet setup: upload Apple p12/WWDR/APNs p8 + Google service
 * account JSON and ids. Values are encrypted server-side, env wins, and
 * secret values are never echoed back (only set/source).
 */
export function WalletSetupPanel({ lang }: { lang: Lang }) {
  const copy = walletSetupCopy(lang);
  const [status, setStatus] = useState<any>(null);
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

  async function load() {
    setStatus(await api("/api/wallet/admin/config"));
  }
  useEffect(() => {
    load().catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, []);

  function fieldState(name: string) {
    const field = status && status.fields ? status.fields[name] : null;
    if (!field) return "";
    return (field.set ? copy.set : copy.notSet) + " · " + sourceLabel(copy, field.source)
      + (field.value ? " · " + field.value : "")
      + " · " + field.envName;
  }

  function textField(name: string, label: string, secret?: boolean) {
    return (
      <div>
        <label className={labelCls}>{label}</label>
        <input className={inputCls} type={secret ? "password" : "text"}
          autoComplete="off"
          placeholder={copy.keepExisting}
          value={form[name] || ""}
          onChange={(e) => setForm({ ...form, [name]: e.target.value })} />
        <div className="mt-1 flex items-center justify-between gap-2 text-[11px] text-slate-500">
          <span>{fieldState(name)}</span>
          {status && status.fields && status.fields[name] && status.fields[name].source === "db" && (
            <button type="button" className="text-rose-300 underline" disabled={busy !== ""}
              onClick={() => run("clear:" + name, async () => {
                setStatus(await api("/api/wallet/admin/config", {
                  method: "PUT",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ clear: [name] })
                }));
              })}>{copy.clear}</button>
          )}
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
                  setForm({ ...form, [name]: base64 });
                  setFileNames({ ...fileNames, [name]: file.name });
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
          {status && status.fields && status.fields[name] && status.fields[name].source === "db" && (
            <button type="button" className="text-rose-300 underline" disabled={busy !== ""}
              onClick={() => run("clear:" + name, async () => {
                setStatus(await api("/api/wallet/admin/config", {
                  method: "PUT",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ clear: [name] })
                }));
              })}>{copy.clear}</button>
          )}
        </div>
      </div>
    );
  }

  const dirty = Object.keys(form).some((k) => (form[k] || "").trim() !== "");

  return (
    <section className="rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift">
      <h2 className="text-2xl text-[#f4eee2]">{copy.title}</h2>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{copy.sub}</p>

      {status && status.encryptionReady === false && (
        <p className="mt-3 rounded-xl border border-amber-500/40 bg-amber-950/30 p-3 text-sm text-amber-200">
          {copy.encryptionMissing}
        </p>
      )}
      {note && <p className="mt-3 rounded-xl border border-emerald-500/40 bg-emerald-950/30 p-3 text-sm text-emerald-200">{note}</p>}
      {error && <p className="mt-3 rounded-xl border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-200">{error}</p>}

      <div className="mt-4 flex flex-wrap gap-2 text-sm">
        <span className="rounded-full border border-[rgba(216,180,106,.35)] bg-slate-900 px-3 py-1 text-[#f1dba4]">
          {copy.token}: {status && status.tokenConfigured ? copy.set : copy.notSet}
          {status ? " · " + sourceLabel(copy, status.tokenSource) : ""}
        </span>
        <span className="rounded-full border border-[rgba(216,180,106,.35)] bg-slate-900 px-3 py-1 text-[#f1dba4]">
          {copy.apple}: {status && status.appleConfigured ? copy.ready : copy.notReady}
        </span>
        <span className="rounded-full border border-[rgba(216,180,106,.35)] bg-slate-900 px-3 py-1 text-[#f1dba4]">
          {copy.google}: {status && status.googleConfigured ? copy.ready : copy.notReady}
        </span>
      </div>
      <p className="mt-1 text-xs text-slate-500">{copy.tokenAuto}</p>

      <h3 className="mt-5 text-lg text-[#f4eee2]">{copy.apple}</h3>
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

      <h3 className="mt-5 text-lg text-[#f4eee2]">{copy.google}</h3>
      <div className="mt-2 grid gap-3 md:grid-cols-2">
        {textField("issuerId", copy.issuerId)}
        {fileField("googleServiceAccountJsonBase64", copy.googleJson, ".json")}
      </div>

      <div className="mt-5 flex flex-wrap gap-2">
        <button type="button" className={goldBtn} disabled={busy !== "" || !dirty}
          onClick={() => run("save", async () => {
            const body: Record<string, string> = {};
            Object.keys(form).forEach((k) => {
              if ((form[k] || "").trim() !== "") body[k] = form[k];
            });
            const res = await api("/api/wallet/admin/config", {
              method: "PUT",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify(body)
            });
            setStatus(res);
            setForm({});
            setFileNames({});
            setNote(res.message || copy.saved);
          })}>{copy.save}</button>
        <button type="button" className={ghostBtn} disabled={busy !== ""}
          onClick={() => run("test", async () => {
            const res = await api("/api/wallet/admin/test", { method: "POST" });
            setChecks(res.checks || []);
            setNote(res.message || "");
            await load();
          })}>{busy === "test" ? copy.testing : copy.test}</button>
      </div>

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
      <ol className="mt-2 space-y-3">
        {((status && status.steps) || []).map((step: any) => (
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
    </section>
  );
}
