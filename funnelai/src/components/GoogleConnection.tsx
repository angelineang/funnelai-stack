import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { lastSyncedLabel } from "../lib/lastSynced";
import { BusyLine, BusySpinner } from "./Busy";
import { SkeletonBlock, SkeletonRows } from "./Skeleton";

const GOOGLE_FEATURES = [
  { id: "calendar", labelKey: "googleFeatureCalendar", label: "Booking calendar", descKey: "googleFeatureCalendarDesc", desc: "Push confirmed bookings to Google Calendar and block busy times." },
  { id: "gsc", labelKey: "googleFeatureSeo", label: "Search Console (SEO)", descKey: "googleFeatureSeoDesc", desc: "Website performance in Google Search for Analytics SEO." },
  { id: "gbp", labelKey: "googleFeatureGbp", label: "Business Profile", descKey: "googleFeatureGbpDesc", desc: "Maps/Search listing rating, reviews, views and calls." }
] as const;

/**
 * Dashboard is the only Google connection control point. Owner/admin
 * actions live in the card's top-right menu: direct Reconnect first (no
 * Disconnect first), Manage connection, then secondary Disconnect. The
 * popup holds the full unified controls: tick Calendar / Search Console /
 * Business Profile, per-feature status + Disable, Connect/Reconnect and
 * Disconnect. Staff see status only. Existing tokens and backend APIs
 * are unchanged — this only moves the UI.
 */
export function GoogleConnectionCard({
  company,
  t,
  allowConnect,
  posts
}: {
  company: string;
  t: Record<string, string>;
  allowConnect: boolean;
  posts: unknown;
}) {
  const [status, setStatus] = useState<any>(null);
  const [selected, setSelected] = useState<Record<string, boolean>>({ calendar: true, gsc: true, gbp: true });
  const [busy, setBusy] = useState("");
  const [connecting, setConnecting] = useState(false);
  const [connectError, setConnectError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [panelOpen, setPanelOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const cardRef = useRef<HTMLLIElement | null>(null);
  const companyRef = useRef(company);
  companyRef.current = company;

  const checkStatus = () => {
    const forCompany = company;
    return api("/api/oauth/google/hub?company=" + forCompany)
      .then((res: any) => {
        if (companyRef.current !== forCompany) return;
        setStatus(res);
        setLoadError("");
        if (res?.features) {
          setSelected((prev) => {
            const next = { ...prev };
            for (const f of GOOGLE_FEATURES) {
              if (res.features[f.id]?.connected) next[f.id] = true;
              if (res.features[f.id]?.disabled) next[f.id] = false;
            }
            return next;
          });
        }
      })
      .catch((err: any) => {
        if (companyRef.current !== forCompany) return;
        setStatus({ connected: false, features: {} });
        setLoadError(String(err?.message || err || "Could not load Google status."));
      })
      .finally(() => {
        if (companyRef.current === forCompany) setInitialLoading(false);
      });
  };

  useEffect(() => {
    setInitialLoading(true);
    setStatus(null);
    setLoadError("");
    setConnectError("");
    setMenuOpen(false);
    checkStatus();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  // Deep link ?page=dashboard#google-connection opens the panel and
  // scrolls the card into view (Analytics/Calendar "Manage in Dashboard").
  useEffect(() => {
    function openFromHash() {
      if (window.location.hash !== "#google-connection") return;
      setPanelOpen(true);
      window.setTimeout(() => {
        cardRef.current?.scrollIntoView({ behavior: "smooth", block: "center" });
      }, 80);
    }
    openFromHash();
    window.addEventListener("hashchange", openFromHash);
    return () => window.removeEventListener("hashchange", openFromHash);
  }, []);

  useEffect(() => {
    if (!menuOpen) return;
    function close(event: MouseEvent) {
      const target = event.target;
      if (target instanceof Element && target.closest("[data-google-menu]")) return;
      setMenuOpen(false);
    }
    document.addEventListener("mousedown", close);
    return () => document.removeEventListener("mousedown", close);
  }, [menuOpen]);

  useEffect(() => {
    if (!panelOpen) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape" && !connecting) closePanel();
    }
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [panelOpen, connecting]);

  function closePanel() {
    setPanelOpen(false);
    if (window.location.hash === "#google-connection") {
      window.history.replaceState({}, "", window.location.pathname + window.location.search);
    }
  }

  const chosen = GOOGLE_FEATURES.filter((f) => selected[f.id]).map((f) => f.id);
  const connected = status?.connected === true;
  const needsReconnect = status?.needsReconnect === true;
  const configured = status?.configured !== false;
  const showSkeleton = initialLoading && !status;
  const accountEmail = typeof status?.connectedEmail === "string" ? status.connectedEmail : "";
  const accountName = typeof status?.connectedName === "string" ? status.connectedName : "";

  const handleConnect = async () => {
    if (!allowConnect || connecting || chosen.length === 0 || !configured) return;
    setConnecting(true);
    setConnectError("");
    setMenuOpen(false);
    try {
      const res: any = await api("/api/oauth/google/connect-url?company=" + company + "&features=" + chosen.join(","));
      if (!res?.url) throw new Error("not configured");
      const popup = window.open(res.url, "google_oauth", "width=600,height=700,left=200,top=100");
      if (!popup) {
        setConnecting(false);
        setConnectError(t.connectPopupBlocked || "Popup blocked — allow popups for antcore.ai, then try again.");
        setPanelOpen(true);
        return;
      }
      const timer = setInterval(() => {
        if (popup.closed) {
          clearInterval(timer);
          setConnecting(false);
          checkStatus();
        }
      }, 1000);
    } catch {
      setConnecting(false);
      setConnectError(t.googleConnectFailed || "Google connection could not be updated — only the company owner/admin can manage it.");
      setPanelOpen(true);
    }
  };

  const handleDisconnectAll = async () => {
    if (!allowConnect || busy !== "") return;
    if (!window.confirm(t.googleDisconnectAllConfirm || "Disconnect Google for Calendar, Search Console and Business Profile?")) return;
    setBusy("all");
    setMenuOpen(false);
    try {
      setStatus(await api("/api/oauth/google/disconnect-all?company=" + company, { method: "POST" }));
      setSelected({ calendar: true, gsc: true, gbp: true });
    } catch {
      setConnectError(t.googleConnectFailed || "Could not disconnect Google.");
      setPanelOpen(true);
    } finally {
      setBusy("");
    }
  };

  const handleDisable = async (feature: string) => {
    if (!allowConnect || busy !== "") return;
    setBusy(feature);
    try {
      setStatus(await api("/api/oauth/google/disable?company=" + company + "&feature=" + feature, { method: "POST" }));
      setSelected((prev) => ({ ...prev, [feature]: false }));
    } catch {
      setConnectError(t.googleConnectFailed || "Could not update Google feature.");
    } finally {
      setBusy("");
    }
  };

  const statusPill = showSkeleton ? (
    <SkeletonBlock className="h-6 w-28 rounded-full" />
  ) : connected ? (
    <span className={"inline-flex max-w-full items-center gap-1.5 rounded-full border px-2 py-0.5 text-xs font-medium " + (needsReconnect ? "border-amber-400/50 bg-amber-400/10 text-amber-200" : "border-gold-500/40 bg-gold-500/10 text-gold-200")}>
      <span className={"h-1.5 w-1.5 shrink-0 rounded-full " + (needsReconnect ? "bg-amber-400" : "bg-emerald-400")} aria-hidden="true" />
      <span className="min-w-0 break-all">{needsReconnect ? (t.googleNeedsReconnect || "Needs reconnect") : (t.connected || "Connected")}</span>
    </span>
  ) : (
    <span className="inline-flex rounded-full bg-slate-800 px-2 py-0.5 text-xs font-medium text-slate-400">{t.notConnected || "Not connected"}</span>
  );

  return (
    <li
      id="google-connection"
      ref={cardRef}
      className={"relative min-w-0 scroll-mt-24 break-words rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-3 shadow-card" + (menuOpen ? " z-20" : "")}
    >
      {allowConnect && (
        <div className="absolute right-2 top-2" data-google-menu>
          <button
            type="button"
            className={"rounded px-1.5 py-0.5 text-base leading-none text-slate-300 " + hoverSlate}
            aria-label="Google"
            aria-haspopup="menu"
            aria-expanded={menuOpen}
            disabled={connecting || busy !== ""}
            onClick={() => setMenuOpen(!menuOpen)}
          >
            ⋮
          </button>
          {menuOpen && (
            <div role="menu" className="absolute right-0 z-20 mt-1 min-w-[11rem] rounded-lg border border-slate-700 bg-[#0b1426] py-1 shadow-xl">
              {connected ? (
                <button
                  type="button"
                  role="menuitem"
                  className="block w-full px-3 py-1.5 text-left text-xs font-semibold text-gold-200 hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-60"
                  disabled={connecting || chosen.length === 0 || !configured}
                  onClick={() => void handleConnect()}
                >
                  {connecting ? (t.actionWorking || "Working…") : (t.reconnect || "Reconnect")}
                </button>
              ) : (
                <button
                  type="button"
                  role="menuitem"
                  className="block w-full px-3 py-1.5 text-left text-xs font-semibold text-gold-200 hover:bg-slate-800"
                  onClick={() => { setMenuOpen(false); setPanelOpen(true); }}
                >
                  {t.connect || "Connect"}
                </button>
              )}
              <button
                type="button"
                role="menuitem"
                className="block w-full px-3 py-1.5 text-left text-xs text-slate-200 hover:bg-slate-800"
                onClick={() => { setMenuOpen(false); setPanelOpen(true); }}
              >
                {t.manageConnection || "Manage connection"}
              </button>
              {connected && (
                <button
                  type="button"
                  role="menuitem"
                  className="block w-full px-3 py-1.5 text-left text-xs text-red-300 hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-60"
                  disabled={busy !== ""}
                  onClick={() => void handleDisconnectAll()}
                >
                  {busy === "all" ? (t.actionWorking || "Working…") : (t.disconnect || "Disconnect")}
                </button>
              )}
            </div>
          )}
        </div>
      )}

      <div className="pr-6 text-sm text-slate-300">Google</div>
      <div className="text-lg">{posts == null ? 0 : String(posts)}</div>
      <div className="text-xs text-slate-500">{t.posts || "Posts"}</div>
      <p className="mt-1 text-[11px] leading-4 text-slate-400">
        {t.googleCardSubtitle || "Calendar · Search Console · Business Profile"}
      </p>

      <div className="mt-2">{statusPill}</div>
      {connected && accountEmail && (
        <p className="mt-1 break-all text-xs text-slate-300">
          {(accountName ? accountName + " · " : "") + accountEmail}
        </p>
      )}
      {connected && (
        <p className="mt-0.5 text-[11px] text-slate-500">
          {lastSyncedLabel(status?.lastSyncedAt, t) || (t.lastSyncUnknown || "Last sync not recorded yet")}
        </p>
      )}
      {status && !configured && (
        <p className="mt-1 text-[11px] leading-4 text-amber-200/90">
          {t.googleNotConfigured || "Google connection is not set up on the server yet."}
        </p>
      )}
      {loadError && !showSkeleton && (
        <p className="mt-1 flex flex-wrap items-center gap-2 text-[11px] leading-4 text-rose-300">
          <span>{loadError}</span>
          <button
            type="button"
            className="rounded-full border border-rose-300/50 px-2 py-0.5 text-[11px] font-semibold"
            onClick={() => { setLoadError(""); setStatus(null); setInitialLoading(true); checkStatus(); }}
          >
            {t.retry || "Retry"}
          </button>
        </p>
      )}

      {status && (
        <ul className="mt-2 space-y-0.5 text-[11px] text-slate-400">
          {GOOGLE_FEATURES.map((f) => {
            const fs = status?.features?.[f.id];
            const label = fs?.needsReconnect
              ? (t.googleNeedsReconnect || "Needs reconnect")
              : fs?.connected
                ? (t.connected || "Connected")
                : fs?.disabled
                  ? (t.googleFeatureDisabled || "Disabled")
                  : (t.notConnected || "Not connected");
            return (
              <li key={f.id} className="flex items-center gap-1.5">
                <span className={"h-1.5 w-1.5 shrink-0 rounded-full " + (fs?.needsReconnect ? "bg-amber-400" : fs?.connected ? "bg-emerald-400" : "bg-slate-600")} aria-hidden="true" />
                <span className="min-w-0 truncate">{t[f.labelKey] || f.label}</span>
                <span className="ml-auto shrink-0">{label}</span>
              </li>
            );
          })}
        </ul>
      )}

      {/* Connected owner/admin actions are in the top-right menu only.
          Keep a clear Connect CTA when not connected, and View status for
          staff who do not get the menu. */}
      {allowConnect && !connected ? (
        <div className="mt-3">
          <button
            type="button"
            disabled={showSkeleton}
            onClick={() => setPanelOpen(true)}
            className="rounded-full bg-gold-grad px-3 py-1 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60"
          >
            {t.connect || "Connect"}
          </button>
        </div>
      ) : !allowConnect ? (
        <div className="mt-3">
          <button
            type="button"
            onClick={() => setPanelOpen(true)}
            className="rounded-full border border-gold-500/40 bg-gold-500/10 px-3 py-1 text-xs font-medium text-gold-200 transition hover:border-gold-400"
          >
            {t.googleViewStatus || "View status"}
          </button>
        </div>
      ) : null}
      {connecting && !panelOpen && <BusyLine label={t.connectingGoogle || "Connecting to Google"} />}
      {connectError && !panelOpen && (
        <p role="alert" className="mt-2 text-[11px] leading-4 text-rose-300">{connectError}</p>
      )}

      {panelOpen && (
        <div
          className="fixed inset-0 z-[70] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => { if (!connecting) closePanel(); }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label="Google"
            className="mt-10 w-full max-w-xl rounded-[20px] border border-[rgba(216,180,106,.3)] bg-card-grad p-5 shadow-lift"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start gap-3">
              <svg className="mt-1 h-5 w-5 shrink-0 text-[#f4eee2]" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                <path d="M12.545 10.239v3.821h5.445c-.712 2.315-2.647 3.972-5.445 3.972a6.033 6.033 0 1 1 0-12.064c1.498 0 2.866.549 3.921 1.453l2.814-2.814A9.969 9.969 0 0 0 12.545 2C7.021 2 2.543 6.477 2.543 12s4.478 10 10.002 10c8.396 0 10.249-7.85 9.426-11.748l-9.426-.013z" />
              </svg>
              <div className="min-w-0 flex-1">
                <h3 className="font-display text-2xl text-[#f4eee2]">Google</h3>
                <p className="mt-1 text-sm text-slate-400">
                  {t.googleHubSubtitle || "One Google login for Calendar, Search Console and Business Profile. Tick what to enable, connect once — one reconnect fixes all."}
                </p>
              </div>
              <button
                type="button"
                aria-label={t.cancel || "Close"}
                disabled={connecting}
                onClick={closePanel}
                className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full border border-[rgba(216,180,106,.4)] text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)] disabled:opacity-50"
              >
                ×
              </button>
            </div>

            <div className="mt-3">{statusPill}</div>
            {connected && accountEmail && (
              <p className="mt-1 break-all text-sm text-slate-300">
                {(t.analyticsConnectedAs || "Connected as") + " " + (accountName ? accountName + " · " : "") + accountEmail}
              </p>
            )}
            {status && !configured && (
              <p className="mt-2 text-sm text-amber-200/90">
                {t.googleNotConfigured || "Google connection is not set up on the server yet."}
              </p>
            )}
            {loadError && !showSkeleton && (
              <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-rose-300">
                <span>{loadError}</span>
                <button
                  type="button"
                  className="rounded-full border border-rose-300/50 px-3 py-1 text-xs font-semibold"
                  onClick={() => { setLoadError(""); setStatus(null); setInitialLoading(true); checkStatus(); }}
                >
                  {t.retry || "Retry"}
                </button>
              </p>
            )}

            {showSkeleton ? (
              <SkeletonRows count={3} className="mt-4" />
            ) : (
              <div className="mt-4 space-y-2">
                {GOOGLE_FEATURES.map((f) => {
                  const fs = status?.features?.[f.id];
                  return (
                    <div key={f.id} className="flex flex-wrap items-center gap-3 rounded-xl border border-[rgba(216,180,106,.14)] px-3 py-2.5">
                      <label className={"flex min-w-0 flex-1 items-start gap-2.5 " + (allowConnect ? "cursor-pointer" : "")}>
                        <input
                          type="checkbox"
                          className="mt-1 accent-[#d8b46a]"
                          checked={!!selected[f.id]}
                          disabled={!allowConnect || connecting}
                          onChange={(e) => setSelected((prev) => ({ ...prev, [f.id]: e.target.checked }))}
                        />
                        <span className="min-w-0">
                          <span className="block text-sm font-semibold text-[#f4eee2]">{t[f.labelKey] || f.label}</span>
                          <span className="block text-xs text-slate-400">{t[f.descKey] || f.desc}</span>
                          {fs?.connected && (
                            <span className="block text-[11px] text-slate-500">
                              {lastSyncedLabel(fs?.lastSyncedAt, t) || (t.lastSyncUnknown || "Last sync not recorded yet")}
                            </span>
                          )}
                        </span>
                      </label>
                      {fs?.needsReconnect ? (
                        <span className="rounded-full border border-amber-400/50 bg-amber-400/10 px-2.5 py-0.5 text-xs font-medium text-amber-200">{t.googleNeedsReconnect || "Needs reconnect"}</span>
                      ) : fs?.connected ? (
                        <span className="rounded-full border border-emerald-400/40 bg-emerald-400/10 px-2.5 py-0.5 text-xs font-medium text-emerald-200">{t.connected || "Connected"}</span>
                      ) : fs?.disabled ? (
                        <span className="rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">{t.googleFeatureDisabled || "Disabled"}</span>
                      ) : (
                        <span className="rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">{t.notConnected || "Not connected"}</span>
                      )}
                      {allowConnect && fs?.connected && (
                        <button
                          type="button"
                          disabled={busy === f.id || connecting}
                          onClick={() => void handleDisable(f.id)}
                          className="rounded-full border border-slate-600 px-3 py-1 text-xs font-semibold text-slate-300 transition hover:bg-slate-800 disabled:opacity-50"
                        >
                          {busy === f.id ? (t.actionWorking || "Working…") : (t.googleDisableFeature || "Disable")}
                        </button>
                      )}
                    </div>
                  );
                })}
              </div>
            )}

            <p className="mt-3 text-[11px] leading-4 text-slate-500">
              {t.googleHubTestingNote || "While Google verification is pending (Testing mode), Google expires connections after about 7 days. One reconnect here restores every ticked feature. Revoking access inside your Google account disconnects all features at once."}
            </p>

            {allowConnect && (
              <div className="mt-4 flex flex-wrap gap-3">
                <button
                  type="button"
                  onClick={() => void handleConnect()}
                  disabled={connecting || showSkeleton || chosen.length === 0 || !configured}
                  aria-busy={connecting}
                  className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50"
                >
                  {connecting && <BusySpinner />}
                  {connecting
                    ? (t.connectingGoogle || "Connecting to Google") + "…"
                    : connected
                      ? (t.googleReconnectAll || "Reconnect Google (all ticked)")
                      : (t.analyticsConnectGoogle || "Connect Google")}
                </button>
                {connected && (
                  <button
                    type="button"
                    onClick={() => void handleDisconnectAll()}
                    disabled={busy === "all" || connecting}
                    className="inline-flex items-center gap-2 rounded-full border border-rose-400/50 px-5 py-2.5 text-sm font-semibold text-rose-200 transition hover:bg-rose-500/10 disabled:opacity-50"
                  >
                    {busy === "all" ? (t.actionWorking || "Working…") : (t.googleDisconnectAll || "Disconnect all")}
                  </button>
                )}
              </div>
            )}
            {connecting && <BusyLine label={t.connectingGoogle || "Connecting to Google"} />}
            {connecting && (
              <p className="mt-2 text-xs text-slate-400">
                {t.googleConnectingHint || "Finish sign-in in the Google popup — this updates automatically when it closes."}
              </p>
            )}
            {connectError && (
              <p role="alert" className="mt-3 rounded-xl bg-[#0b1020] px-4 py-3 text-sm text-rose-300">{connectError}</p>
            )}
          </div>
        </div>
      )}
    </li>
  );
}
