import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";

/** Mask a Malaysian IC (keep birthdate part) or generic ID (mask middle). */
export function maskIc(value: unknown): string {
  const raw = value == null ? "" : String(value).trim();
  if (!raw) return "";
  if (raw.indexOf("*") >= 0) return raw;
  const digits = raw.replace(/[^0-9]/g, "");
  if (digits.length === 12 && raw.replace(/[0-9\- ]/g, "") === "") {
    return digits.slice(0, 6) + "-**-****";
  }
  const compact = raw.replace(/\s+/g, "");
  if (compact.length <= 4) return "****";
  return compact.slice(0, 2) + "*".repeat(Math.min(6, compact.length - 4)) + compact.slice(-2);
}

export function isSensitiveLabel(label: unknown): boolean {
  const key = String(label || "").trim().toLowerCase();
  return key === "ic" || key === "nric" || key === "mykad"
    || key.indexOf("passport") >= 0 || key.indexOf("national id") >= 0
    || key.indexOf("identity card") >= 0 || key.indexOf("身份证") >= 0
    || /\bic\b/.test(key) || /\bnric\b/.test(key);
}

/**
 * Masked IC with explicit Show/Hide. Full value is fetched from the audited
 * reveal endpoint only on click, auto re-masks after 15s, and is dropped on
 * unmount/navigation. Without company+waUser it stays masked (list views).
 */
export function MaskedIc({ company, waUser, masked, t }: {
  company?: string;
  waUser?: string;
  masked: unknown;
  t: Record<string, string>;
}) {
  const [full, setFull] = useState("");
  const [busy, setBusy] = useState(false);
  const timer = useRef<number | undefined>(undefined);
  const maskedText = maskIc(masked);
  useEffect(() => () => {
    if (timer.current) window.clearTimeout(timer.current);
  }, []);
  useEffect(() => { setFull(""); }, [company, waUser, maskedText]);
  if (!maskedText) return null;
  const canReveal = Boolean(company && waUser);
  async function toggle() {
    if (full) {
      setFull("");
      if (timer.current) window.clearTimeout(timer.current);
      return;
    }
    if (!canReveal || busy) return;
    setBusy(true);
    try {
      const data = await api("/api/leads/" + encodeURIComponent(String(company))
        + "/" + encodeURIComponent(String(waUser)) + "/ic/reveal", { method: "POST" });
      const value = data && data.ic ? String(data.ic) : "";
      if (value) {
        setFull(value);
        if (timer.current) window.clearTimeout(timer.current);
        timer.current = window.setTimeout(() => setFull(""), 15000);
      }
    } catch {
      setFull("");
    } finally {
      setBusy(false);
    }
  }
  return (
    <span className="inline-flex items-center gap-1.5">
      <span>{full || maskedText}</span>
      {canReveal ? (
        <button
          type="button"
          className="rounded px-1 text-[10px] uppercase tracking-wide text-amber-300/90 transition-colors hover:bg-slate-800 hover:text-amber-200 disabled:opacity-50"
          disabled={busy}
          onClick={() => { void toggle(); }}
        >
          {full ? (t.icHide || "Hide") : (t.icShow || "Show")}
        </button>
      ) : null}
    </span>
  );
}
