import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { platformLabel } from "../lib/platforms";
import { BusyLine, BusySpinner } from "./Busy";

/** Platforms that authorize through Meta (Facebook Login / Login for Business). */
export function isMetaPlatform(platform: string) {
  return platform === "facebook" || platform === "instagram" || platform === "facebook-groups";
}

/**
 * Pre-connect guidance. Meta authorizes the personal profile that admins the
 * Page/business portfolio — never the Page profile itself. If the browser is
 * currently acting as the Page, Meta forces a switch to that personal profile
 * (forced_account_switch) before showing business/Page selection.
 */
export function MetaConnectGuide({ company, platform, t, onClose }: {
  company: string;
  platform: string;
  t: Record<string, string>;
  onClose: () => void;
  onError: (message: string) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const name = platformLabel[platform] || platform;

  async function begin() {
    if (busy) return;
    setBusy(true);
    setError("");
    let redirecting = false;
    try {
      const started = await api("/api/channels/" + company + "/" + platform + "/start");
      if (started.url) {
        // Keep the loading state up while the browser navigates to Meta;
        // resetting busy here would re-enable the button mid-redirect.
        redirecting = true;
        window.location.href = started.url;
        return;
      }
      setError(t.metaConnectFailed || "Cannot open the Meta login.");
    } catch (err) {
      setError(err instanceof Error ? err.message : (t.metaConnectFailed || "Cannot open the Meta login."));
    } finally {
      if (!redirecting) setBusy(false);
    }
  }

  return (
    <div className="fixed inset-0 z-[70] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8" onClick={() => { if (!busy) onClose(); }}>
      <div
        role="dialog"
        aria-modal="true"
        aria-busy={busy}
        aria-label={(t.metaGuideTitle || "Connect") + " " + name}
        className="mt-16 w-full max-w-md rounded-2xl border border-[rgba(216,180,106,.35)] bg-[#0c1220] p-4 shadow-2xl"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-3">
          <h3 className="text-lg text-slate-100">{(t.metaGuideTitle || "Connect") + " " + name}</h3>
          <button type="button" disabled={busy} className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 disabled:opacity-60 " + hoverSlate} aria-label="Close" onClick={() => { if (!busy) onClose(); }}>×</button>
        </div>
        <ol className="mt-3 list-decimal space-y-2 pl-5 text-sm text-slate-300">
          <li>{t.metaGuideProfile || "Meta connects through the personal Facebook profile that admins your Page and business portfolio — not the Page profile itself."}</li>
          <li>{t.metaGuideSwitch || "If Facebook asks you to switch accounts, switch to that personal admin profile, then choose your business portfolio and Page in the next Meta screens. That is the correct route; your Page is selected after the switch."}</li>
          <li>{t.metaGuide2fa || "If Meta opens a 2FA / identity checkpoint, finish it in that same window and wait for Meta to return here — do not close the window or press Back, or the connect session is lost. It stays valid for 60 minutes. For Instagram, if the Facebook Page is already connected you can skip this login: use Enable Instagram from Facebook Page in Social Publisher."}</li>
          <li>{t.metaGuideGrant || "Allow everything Meta asks during connection, so messages and comments can sync."}</li>
          <li>{t.metaGuidePick || "If you manage several Pages, Antcore will ask you to pick which Page to connect here."}</li>
          <li>{t.metaGuideVerify || "After connecting, check the channel shows Connected with your Page/account name. A login without a selected Page is not connected yet."}</li>
        </ol>
        <p className="mt-3 text-sm text-amber-200/90">{t.metaGuideFeatureUnavailable || "If Meta shows Feature unavailable, please contact Antcore support, then connect again."}</p>
        <div className="mt-3 flex flex-wrap gap-4">
          <a className="text-sm font-semibold text-amber-200 underline-offset-2 hover:underline" href="https://business.facebook.com/settings" target="_blank" rel="noreferrer">{t.metaGuideOpenSettings || "Open Meta Business Settings"} ↗</a>
          <a className="text-sm font-semibold text-amber-200 underline-offset-2 hover:underline" href="https://developers.facebook.com/apps/" target="_blank" rel="noreferrer">{t.metaGuideOpenApps || "Open Meta for Developers"} ↗</a>
        </div>
        {busy && <BusyLine label={t.metaConnecting || "Connecting to Meta"} />}
        {busy && <p className="mt-2 text-xs text-slate-400">{t.metaConnectingHint || "Opening Meta login — please wait and do not close this window."}</p>}
        {error && <p role="alert" className="mt-3 rounded-xl bg-[#0b1020] px-3 py-2 text-sm text-rose-300">{error}</p>}
        <div className="mt-4 flex justify-end gap-2">
          <button type="button" className={"rounded bg-slate-800 px-3 py-1.5 text-sm text-slate-200 disabled:opacity-60 " + hoverSlate} disabled={busy} onClick={onClose}>
            {t.cancel || "Cancel"}
          </button>
          <button type="button" aria-busy={busy} className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-1.5 text-sm font-bold text-[#1a1206] shadow-gold disabled:opacity-60" disabled={busy} onClick={begin}>
            {busy && <BusySpinner />}
            {busy ? (t.metaConnecting || "Connecting to Meta") + "…" : (t.metaGuideContinue || "Continue to Meta")}
          </button>
        </div>
      </div>
    </div>
  );
}

/** Page picker shown after Meta login when the admin manages several Pages. */
export function MetaPagePicker({ company, platform, selection, t, onClose, onConnected }: {
  company: string;
  platform: string;
  selection: string;
  t: Record<string, string>;
  onClose: () => void;
  onConnected: () => void;
  onError: (message: string) => void;
}) {
  const [pages, setPages] = useState<any[] | null>(null);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const name = platformLabel[platform] || platform;

  useEffect(() => {
    let live = true;
    api("/api/channels/" + company + "/" + platform + "/pages?selection=" + encodeURIComponent(selection))
      .then((rows) => { if (live) setPages(Array.isArray(rows) ? rows : []); })
      .catch((err) => {
        if (!live) return;
        setPages([]);
        setError(/gateway|504|502|timeout|timed out/i.test(err instanceof Error ? err.message : "")
          ? (t.metaPickTimeout || "This is taking longer than usual. Your Page may already be connected — close this, refresh Dashboard to check, or click Connect again.")
          : (err instanceof Error ? err.message : (t.metaPickFailed || "Page selection expired. Click Connect again.")));
      });
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, platform, selection]);

  function plainError(err: unknown) {
    const raw = err instanceof Error ? err.message : "";
    if (/gateway|504|502|timeout|timed out/i.test(raw)) {
      return t.metaPickTimeout || "This is taking longer than usual. Your Page may already be connected — close this, refresh Dashboard to check, or click Connect again.";
    }
    return raw || (t.metaPickFailed || "Page selection expired. Click Connect again.");
  }

  async function pick(pageId: string) {
    if (busy) return;
    setBusy(pageId);
    setError("");
    try {
      await api("/api/channels/" + company + "/" + platform + "/select-page", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ selection, pageId })
      });
      onConnected();
      onClose();
    } catch (err) {
      setError(plainError(err));
    } finally {
      setBusy("");
    }
  }

  return (
    <div className="fixed inset-0 z-[70] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8" onClick={() => { if (!busy) onClose(); }}>
      <div
        role="dialog"
        aria-modal="true"
        aria-busy={pages === null || busy !== ""}
        aria-label={t.metaPickTitle || "Choose a Page"}
        className="mt-16 w-full max-w-md rounded-2xl border border-[rgba(216,180,106,.35)] bg-[#0c1220] p-4 shadow-2xl"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-3">
          <h3 className="text-lg text-slate-100">{t.metaPickTitle || "Choose a Page"}</h3>
          <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate} aria-label="Close" onClick={() => { if (!busy) onClose(); }}>×</button>
        </div>
        <p className="mt-2 text-sm text-slate-300">
          {(t.metaPickBody || "Meta returned several Pages for this login. Pick the Page to connect to this company.") + " (" + name + ")"}
        </p>
        {pages === null && <p className="mt-4 flex items-center gap-2 text-sm text-slate-400" role="status"><BusySpinner onDark />{t.loading || "Loading…"}</p>}
        {error && <p role="alert" className="mt-3 rounded-xl bg-[#0b1020] px-3 py-2 text-sm text-rose-300">{error}</p>}
        {pages !== null && pages.length === 0 && (
          <p className="mt-4 text-sm text-red-300">{t.metaPickEmpty || "No Page was returned. Click Connect again and select your business and Page in Meta."}</p>
        )}
        {pages !== null && pages.length > 0 && (
          <ul className="mt-4 space-y-2">
            {pages.map((page: any) => (
              <li key={page.id}>
                <button
                  type="button"
                  className={"w-full rounded-xl border border-slate-700 bg-[#101624] px-3 py-2 text-left disabled:opacity-60 " + hoverSlate}
                  disabled={busy !== ""}
                  onClick={() => pick(String(page.id))}
                >
                  <span className="block text-sm text-slate-100">{page.name || page.id}</span>
                  {page.detail && <span className="block text-xs text-slate-400">{page.detail}</span>}
                  {busy === String(page.id) && <span className="mt-1 flex items-center gap-2 text-xs text-[#f1dba4]"><BusySpinner onDark />{(t.metaSaving || "Saving connection — sync continues in the background") + "…"}</span>}
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
