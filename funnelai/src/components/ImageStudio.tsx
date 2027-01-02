import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import { BusySpinner } from "./Busy";

/**
 * AI image studio (Gemini) shared by Social Publisher and Manage ads.
 * Generate / edit / resize produce a preview; nothing attaches until
 * the owner taps Approve. Remove-background / upscale only appear when
 * that optional provider is configured. Not set up = plain note, no
 * fake preview.
 */
export function ImageStudio({ company, surface, onApprove }: {
  company: string;
  surface: "SOCIAL" | "ADS";
  onApprove: (approvedUrl: string) => void | Promise<void>;
}) {
  const [status, setStatus] = useState<any>(null);
  const [prompt, setPrompt] = useState("");
  const [size, setSize] = useState("1:1");
  const [operation, setOperation] = useState("generate");
  const [sourceUrl, setSourceUrl] = useState("");
  const [preview, setPreview] = useState<any>(null);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const base = "/api/images/" + encodeURIComponent(company);

  const load = useCallback(() => {
    api(base + "/status").then(setStatus).catch(() => setStatus(null));
  }, [base]);
  useEffect(load, [load]);

  const ops = status && status.operations ? status.operations : {};
  const configured = !!(status && status.configured);
  const history: any[] = status && Array.isArray(status.history) ? status.history : [];

  async function generate() {
    setBusy("generate"); setError("");
    try {
      const row = await api(base + "/generate", {
        method: "POST",
        body: JSON.stringify({ surface, operation, prompt, size, sourceUrl })
      });
      setPreview(row); load();
    } catch (err: any) {
      setError(String(err.message || err));
    } finally { setBusy(""); }
  }

  async function decide(action: "approve" | "discard") {
    if (!preview) return;
    setBusy(action); setError("");
    try {
      const row = await api(base + "/" + preview.id + "/" + action, { method: "POST" });
      if (action === "approve" && row.approvedUrl) {
        await onApprove(window.location.origin + row.approvedUrl);
      }
      setPreview(null); load();
    } catch (err: any) {
      setError(String(err.message || err));
    } finally { setBusy(""); }
  }

  const field = "w-full rounded-lg border border-slate-700 bg-[#0b1020] px-3 py-2 text-sm text-slate-100";
  return (
    <div className="rounded-xl border border-[rgba(216,180,106,.35)] bg-[#0f1a31] p-3">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm font-medium text-[#f1dba4]">AI image studio</p>
        <span className={"rounded-full px-2 py-0.5 text-[11px] " + (configured ? "bg-emerald-500/15 text-emerald-200" : "bg-slate-700/60 text-slate-300")}>
          {configured ? "On" : "Not set up yet"}
        </span>
      </div>
      {!configured && (
        <p className="mt-1 text-xs leading-5 text-slate-400">
          {(status && status.note) || "AI image studio is not set up yet. You can still add an image link or upload as usual."}
        </p>
      )}
      {configured && <>
        <div className="mt-2 grid gap-2 sm:grid-cols-3">
          <select className={field} value={operation} onChange={(e) => setOperation(e.target.value)} aria-label="Image action">
            <option value="generate">Generate image</option>
            {ops.edit && <option value="edit">Edit image</option>}
            {ops.resize && <option value="resize">Resize image</option>}
            {ops.removeBackground && <option value="removeBackground">Remove background</option>}
            {ops.upscale && <option value="upscale">Upscale</option>}
          </select>
          <select className={field} value={size} onChange={(e) => setSize(e.target.value)} aria-label="Image size">
            <option value="1:1">Square 1:1</option>
            <option value="4:5">Portrait 4:5</option>
            <option value="9:16">Story/Reel 9:16</option>
            <option value="16:9">Wide 16:9</option>
          </select>
          <span className="flex items-center text-xs text-slate-400">
            Est. RM{Number(status.costRmPerImage || 0).toFixed(2)} / image · {status.usedToday || 0}/{status.dailyQuota || 0} today
          </span>
        </div>
        {operation !== "generate" && (
          <input className={field + " mt-2"} value={sourceUrl} onChange={(e) => setSourceUrl(e.target.value)}
            placeholder="Paste the image link to work on (https://…)" />
        )}
        {(operation === "generate" || operation === "edit") && (
          <textarea className={field + " mt-2 min-h-[4rem]"} value={prompt} onChange={(e) => setPrompt(e.target.value)}
            placeholder={operation === "edit"
              ? "What should change? e.g. make the background ivory, keep the product"
              : "Describe the image, e.g. clean clinic promo, ivory and gold, no text"} />
        )}
        <button type="button" disabled={busy !== "" || ((operation === "generate" || operation === "edit") && !prompt.trim())
            || (operation !== "generate" && !sourceUrl.trim())}
          onClick={generate}
          className="mt-2 inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40">
          {busy === "generate" && <BusySpinner />}
          {busy === "generate" ? "Making image…" : "Generate preview"}
        </button>
        {preview && preview.previewUrl && (
          <div className="mt-3">
            <img src={preview.previewUrl} alt="Generated preview" className="max-h-64 w-full rounded-lg object-cover" />
            <p className="mt-1 text-xs text-slate-400">Preview only — nothing is used until you approve.</p>
            <div className="mt-2 flex flex-wrap gap-2">
              <button type="button" disabled={busy !== ""} onClick={() => decide("approve")}
                className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-1.5 text-xs font-semibold text-[#1a1206] disabled:opacity-40">
                {busy === "approve" && <BusySpinner />}Approve &amp; use
              </button>
              <button type="button" disabled={busy !== ""} onClick={generate}
                className="rounded-full border border-slate-600 px-4 py-1.5 text-xs text-slate-200 disabled:opacity-40">Regenerate</button>
              <button type="button" disabled={busy !== ""} onClick={() => decide("discard")}
                className="rounded-full border border-slate-600 px-4 py-1.5 text-xs text-slate-200 disabled:opacity-40">Discard</button>
            </div>
          </div>
        )}
        {history.length > 0 && (
          <div className="mt-3">
            <p className="text-xs text-slate-400">Recent images</p>
            <div className="mt-1 flex flex-wrap gap-2">
              {history.slice(0, 8).map((row: any) => (
                <span key={row.id} className="rounded-full border border-slate-700 px-2 py-0.5 text-[11px] text-slate-300">
                  {row.surface === "ADS" ? "Ad" : "Post"} · {String(row.status || "").toLowerCase()}
                </span>
              ))}
            </div>
          </div>
        )}
      </>}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
    </div>
  );
}
