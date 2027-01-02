import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { lastSyncedLabel } from "../lib/lastSynced";
import { BusyLine, BusySpinner } from "./Busy";
import { SkeletonBlock, SkeletonRows } from "./Skeleton";

export type GoogleGroup = "calendar" | "business";

const GROUP_FEATURES: Record<GoogleGroup, { id: string; labelKey: string; label: string; descKey: string; desc: string }[]> = {
  calendar: [
    { id: "calendar", labelKey: "googleFeatureCalendar", label: "Booking calendar", descKey: "googleFeatureCalendarDesc", desc: "Push confirmed bookings to Google Calendar and block busy times." }
  ],
  business: [
    { id: "gsc", labelKey: "googleFeatureSeo", label: "Search Console (SEO)", descKey: "googleFeatureSeoDesc", desc: "Website performance in Google Search for Analytics SEO." },
    { id: "gbp", labelKey: "googleFeatureGbp", label: "Business Profile", descKey: "googleFeatureGbpDesc", desc: "Maps/Search listing rating, reviews, views and calls." }
  ]
};

/**
 * Dashboard is the only Google connection control point, split into two
 * separate cards: Google Calendar, and Google Business + SEO (Search
 * Console + Business Profile together). Each card has its own
 * Connect/Reconnect/Disconnect, status and last-sync; connecting or
 * disconnecting one never touches the other. Owner/admin actions live in
 * the card's top-right menu and its panel (no duplicate bottom buttons);
 * staff see status only.
 */
export function GoogleConnectionCard({
  company,
  t,
  allowConnect,
  posts,
  group
}: {
  company: string;
  t: Record<string, string>;
  allowConnect: boolean;
  posts?: unknown;
  group: GoogleGroup;
}) {
  const features = GROUP_FEATURES[group];
  const cardId = group === "calendar" ? "google-calendar-connection" : "google-business-connection";
  const title = group === "calendar"
    ? (t.googleCalendarTitle || "Google Calendar")
    : (t.googleBusinessSeoTitle || "Google Business + SEO");
  const subtitle = group === "calendar"
    ? (t.googleCalendarSubtitle || "Bookings sync to Google Calendar")
    : (t.googleBusinessSeoSubtitle || "Search Console (SEO) · Business Profile");
  const panelSubtitle = group === "calendar"
    ? (t.googleCalendarPanelSubtitle || "Connect Google Calendar so confirmed bookings appear there and busy times block new bookings. This does not change Google Business + SEO.")
    : (t.googleBusinessSeoPanelSubtitle || "Connect Search Console and Business Profile together for SEO and your Maps/Search listing. This does not change Google Calendar.");
  const connectLabel = group === "calendar"
    ? (t.googleConnectCalendar || "Connect Google Calendar")
    : (t.googleConnectBusinessSeo || "Connect Google Business + SEO");
  const reconnectLabel = group === "calendar"
    ? (t.googleReconnectCalendar || "Reconnect Google Calendar")
    : (t.googleReconnectBusinessSeo || "Reconnect Google Business + SEO");
  const disconnectConfirm = group === "calendar"
    ? (t.googleCalendarDisconnectConfirm || "Disconnect Google Calendar? Google Business + SEO stays connected.")
    : (t.googleBusinessSeoDisconnectConfirm || "Disconnect Google Business + SEO? Google Calendar stays connected.");

  const [status, setStatus] = useState<any>(null);
  const [busy, setBusy] = useState(false);
  const [connecting, setConnecting] = useState(false);
  const [connectError, setConnectError] = useState("");
  const [syncBusy, setSyncBusy] = useState(false);
  const [syncNote, setSyncNote] = useState("");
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
      })
      .catch((err: any) => {
        if (companyRef.current !== forCompany) return;
        setStatus({ connected: false, groups: {}, features: {} });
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
    setSyncNote("");
    setMenuOpen(false);
    checkStatus();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  // Deep links open only this card's panel: Booking Calendar "Manage in
  // Dashboard" -> #google-calendar-connection; Analytics SEO/GBP ->
  // #google-business-connection. Legacy #google-connection opens Business.
  useEffect(() => {
    function openFromHash() {
      const hash = window.location.hash;
      if (hash !== "#" + cardId && !(group === "business" && hash === "#google-connection")) return;
      setPanelOpen(true);
      window.setTimeout(() => {
        cardRef.current?.scrollIntoView({ behavior: "smooth", block: "center" });
      }, 80);
    }
    openFromHash();
    window.addEventListener("hashchange", openFromHash);
    return () => window.removeEventListener("hashchange", openFromHash);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cardId, group]);

  useEffect(() => {
    if (!menuOpen) return;
    function close(event: MouseEvent) {
      const target = event.target;
      if (target instanceof Element && target.closest("[data-google-menu='" + group + "']")) return;
      setMenuOpen(false);
    }
    const onKey = (event: KeyboardEvent) => { if (event.key === "Escape") setMenuOpen(false); };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", onKey);
    return () => { document.removeEventListener("mousedown", close); document.removeEventListener("keydown", onKey); };
  }, [menuOpen, group]);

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
    if (window.location.hash === "#" + cardId || window.location.hash === "#google-connection") {
      window.history.replaceState({}, "", window.location.pathname + window.location.search);
    }
  }

  const groupStatus = status?.groups?.[group];
  const connected = groupStatus?.connected === true;
  const needsReconnect = groupStatus?.needsReconnect === true;
  const configured = status?.configured !== false;
  const showSkeleton = initialLoading && !status;
  const accountEmail = typeof groupStatus?.connectedEmail === "string" ? groupStatus.connectedEmail : "";
  const accountName = typeof groupStatus?.connectedName === "string" ? groupStatus.connectedName : "";

  const handleConnect = async () => {
    if (!allowConnect || connecting || !configured) return;
    setConnecting(true);
    setConnectError("");
    setMenuOpen(false);
    try {
      const res: any = await api("/api/oauth/google/connect-url?company=" + company + "&group=" + group);
      if (!res?.url) throw new Error("not configured");
      const popup = window.open(res.url, "google_oauth_" + group, "width=600,height=700,left=200,top=100");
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

  const handleDisconnect = async () => {
    if (!allowConnect || busy) return;
    if (!window.confirm(disconnectConfirm)) return;
    setBusy(true);
    setMenuOpen(false);
    try {
      setStatus(await api("/api/oauth/google/disconnect-group?company=" + company + "&group=" + group, { method: "POST" }));
    } catch {
      setConnectError(t.googleConnectFailed || "Could not disconnect Google.");
      setPanelOpen(true);
    } finally {
      setBusy(false);
    }
  };

  // Retry sync hits the real per-feature sync endpoints, then re-reads
  // hub status so last-sync / failed state is the server's, not a guess.
  const handleRetrySync = async () => {
    if (!allowConnect || syncBusy) return;
    setSyncBusy(true);
    setSyncNote("");
    try {
      if (group === "calendar") {
        const res: any = await api("/api/calendar/" + company + "/google/sync", { method: "POST" });
        if (res?.error) throw new Error(String(res.error));
      } else {
        // SEO and Business Profile are separate syncs: one failing
        // (e.g. no property chosen yet) must not block the other.
        let failed = false;
        try { await api("/api/analytics/" + company + "/seo/sync", { method: "POST" }); }
        catch { failed = true; }
        try { await api("/api/analytics/" + company + "/gbp/sync", { method: "POST" }); }
        catch { failed = true; }
        if (failed) throw new Error("sync failed");
      }
      await checkStatus();
      setSyncNote(t.syncRetryDonePlain || "Sync finished — status updated above.");
    } catch {
      await checkStatus();
      setSyncNote(t.syncRetryFailedPlain || "Sync failed again — reconnect this account, then retry.");
    } finally {
      setSyncBusy(false);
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
      id={cardId}
      ref={cardRef}
      className={"relative min-w-0 scroll-mt-24 break-words rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad p-3 shadow-card" + (menuOpen ? " z-20" : "")}
    >
      {allowConnect && (
        <div className="absolute right-2 top-2" data-google-menu={group}>
          <button
            type="button"
            className={"rounded px-1.5 py-0.5 text-base leading-none text-slate-300 " + hoverSlate}
            aria-label={title}
            aria-haspopup="menu"
            aria-expanded={menuOpen}
            disabled={connecting || busy}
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
                  disabled={connecting || !configured}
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
                  disabled={busy}
                  onClick={() => void handleDisconnect()}
                >
                  {busy ? (t.actionWorking || "Working…") : (t.disconnect || "Disconnect")}
                </button>
              )}
            </div>
          )}
        </div>
      )}

      <div className="pr-6 text-sm text-slate-300">{title}</div>
      {group === "business" && (
        <>
          <div className="text-lg">{posts == null ? 0 : String(posts)}</div>
          <div className="text-xs text-slate-500">{t.posts || "Posts"}</div>
        </>
      )}
      <p className="mt-1 text-[11px] leading-4 text-slate-400">{subtitle}</p>

      <div className="mt-2">{statusPill}</div>
      {connected && accountEmail && (
        <p className="mt-1 break-all text-xs text-slate-300">
          {(accountName ? accountName + " · " : "") + accountEmail}
        </p>
      )}
      {connected && (
        <p className="mt-0.5 text-[11px] text-slate-500">
          {lastSyncedLabel(groupStatus?.lastSyncedAt, t) || (t.lastSyncUnknown || "Last sync not recorded yet")}
        </p>
      )}
      {connected && groupStatus?.syncState === "failed" && (
        <p className="mt-0.5 text-[11px] text-rose-300">
          {t.syncFailedPlain || "Last sync failed — try Sync again."}
        </p>
      )}
      {connected && allowConnect && (
        <button
          type="button"
          disabled={syncBusy}
          onClick={() => void handleRetrySync()}
          className="mt-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-3 py-1 text-xs font-medium text-gold-200 disabled:opacity-60"
        >
          {syncBusy ? (t.actionWorking || "Working…")
            : groupStatus?.syncState === "failed" ? (t.retrySync || "Retry sync")
            : (t.syncNow || "Sync now")}
        </button>
      )}
      {syncNote && <p className="mt-1 text-[11px] text-slate-300">{syncNote}</p>}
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
          {features.map((f) => {
            const fs = groupStatus?.features?.[f.id] || status?.features?.[f.id];
            const label = fs?.needsReconnect
              ? (t.googleNeedsReconnect || "Needs reconnect")
              : fs?.connected
                ? (t.connected || "Connected")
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

      {/* Owner/admin actions are in the top-right menu + panel only.
          Staff get no menu, so they keep a View status button. */}
      {!allowConnect && (
        <div className="mt-3">
          <button
            type="button"
            onClick={() => setPanelOpen(true)}
            className="rounded-full border border-gold-500/40 bg-gold-500/10 px-3 py-1 text-xs font-medium text-gold-200 transition hover:border-gold-400"
          >
            {t.googleViewStatus || "View status"}
          </button>
        </div>
      )}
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
            aria-label={title}
            className="mt-10 w-full max-w-xl rounded-[20px] border border-[rgba(216,180,106,.3)] bg-card-grad p-5 shadow-lift"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start gap-3">
              <svg className="mt-1 h-5 w-5 shrink-0 text-[#f4eee2]" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                <path d="M12.545 10.239v3.821h5.445c-.712 2.315-2.647 3.972-5.445 3.972a6.033 6.033 0 1 1 0-12.064c1.498 0 2.866.549 3.921 1.453l2.814-2.814A9.969 9.969 0 0 0 12.545 2C7.021 2 2.543 6.477 2.543 12s4.478 10 10.002 10c8.396 0 10.249-7.85 9.426-11.748l-9.426-.013z" />
              </svg>
              <div className="min-w-0 flex-1">
                <h3 className="font-display text-2xl text-[#f4eee2]">{title}</h3>
                <p className="mt-1 text-sm text-slate-400">{panelSubtitle}</p>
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
            {connected && (
              <p className="mt-0.5 text-xs text-slate-500">
                {lastSyncedLabel(groupStatus?.lastSyncedAt, t) || (t.lastSyncUnknown || "Last sync not recorded yet")}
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
              <SkeletonRows count={features.length} className="mt-4" />
            ) : (
              <div className="mt-4 space-y-2">
                {features.map((f) => {
                  const fs = groupStatus?.features?.[f.id] || status?.features?.[f.id];
                  return (
                    <div key={f.id} className="flex flex-wrap items-center gap-3 rounded-xl border border-[rgba(216,180,106,.14)] px-3 py-2.5">
                      <span className="min-w-0 flex-1">
                        <span className="block text-sm font-semibold text-[#f4eee2]">{t[f.labelKey] || f.label}</span>
                        <span className="block text-xs text-slate-400">{t[f.descKey] || f.desc}</span>
                        {fs?.connected && (
                          <span className="block text-[11px] text-slate-500">
                            {lastSyncedLabel(fs?.lastSyncedAt, t) || (t.lastSyncUnknown || "Last sync not recorded yet")}
                          </span>
                        )}
                      </span>
                      {fs?.needsReconnect ? (
                        <span className="rounded-full border border-amber-400/50 bg-amber-400/10 px-2.5 py-0.5 text-xs font-medium text-amber-200">{t.googleNeedsReconnect || "Needs reconnect"}</span>
                      ) : fs?.connected ? (
                        <span className="rounded-full border border-emerald-400/40 bg-emerald-400/10 px-2.5 py-0.5 text-xs font-medium text-emerald-200">{t.connected || "Connected"}</span>
                      ) : (
                        <span className="rounded-full bg-slate-800 px-2.5 py-0.5 text-xs font-medium text-slate-400">{t.notConnected || "Not connected"}</span>
                      )}
                    </div>
                  );
                })}
              </div>
            )}

            <p className="mt-3 text-[11px] leading-4 text-slate-500">
              {t.googleGroupTestingNote || "While Google verification is pending (Testing mode), Google expires connections after about 7 days. Reconnecting this card only restores this card; the other Google card is not affected."}
            </p>

            {allowConnect && (
              <div className="mt-4 flex flex-wrap gap-3">
                <button
                  type="button"
                  onClick={() => void handleConnect()}
                  disabled={connecting || showSkeleton || !configured}
                  aria-busy={connecting}
                  className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50"
                >
                  {connecting && <BusySpinner />}
                  {connecting
                    ? (t.connectingGoogle || "Connecting to Google") + "…"
                    : connected
                      ? reconnectLabel
                      : connectLabel}
                </button>
                {connected && (
                  <button
                    type="button"
                    onClick={() => void handleDisconnect()}
                    disabled={busy || connecting}
                    className="inline-flex items-center gap-2 rounded-full border border-rose-400/50 px-5 py-2.5 text-sm font-semibold text-rose-200 transition hover:bg-rose-500/10 disabled:opacity-50"
                  >
                    {busy ? (t.actionWorking || "Working…") : (t.disconnect || "Disconnect")}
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
