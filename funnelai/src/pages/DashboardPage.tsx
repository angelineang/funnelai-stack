import { type FormEvent, useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { hoverActive, hoverSlate } from "../lib/hover";
import { platformLabel } from "../lib/platforms";
import { lastSyncedLabel } from "../lib/lastSynced";
import { MetaConnectGuide, MetaPagePicker, isMetaPlatform } from "../components/MetaConnect";
import { GoogleConnectionCard } from "../components/GoogleConnection";
import { checklistDoneCount, completionPercent, isSetupComplete, resumeStep, setupBannerDismissKey, showSetupBanner, showSetupCompleteBanner } from "../lib/onboarding";
import { MaskedIc, isSensitiveLabel } from "../components/SensitiveId";
import { SkeletonBlock, SkeletonCards, SkeletonRows } from "../components/Skeleton";

function shown(value: unknown) {
  if (value == null) return "";
  return String(value);
}
// Never show a bare backend exception class name (e.g. NullPointerException)
// as the whole error; give a friendly message with the detail kept.
function friendlySyncError(raw: unknown, fallback: string) {
  const msg = shown(raw).trim();
  if (!msg) return fallback;
  // Raw DB/Hibernate diagnostics stay in Technical details, never the card.
  if (/DataException|org\.hibernate|SQL \[|could not execute statement/i.test(msg)) {
    return fallback;
  }
  if (/^[A-Za-z]+(Exception|Error)$/.test(msg)) {
    return fallback + " (" + msg + ") — please retry Sync; if it repeats, reconnect Facebook as the Page admin and try again.";
  }
  return msg;
}
// Real contact when captured; otherwise the masked channel ID with its
// label (e.g. "Messenger ID ••••1234") — never a raw PSID.
function contactShown(row: any) {
  if (row && shown(row.contact)) return shown(row.contact);
  if (row && shown(row.channelIdMasked)) {
    return `${shown(row.channelIdLabel) || "ID"} ${shown(row.channelIdMasked)}`;
  }
  return "";
}

function activityTime(value: unknown) {
  if (value == null || String(value).trim() === "") return "";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) return String(value);
  const pad = (n: number) => String(n).padStart(2, "0");
  return date.getFullYear() + "-" + pad(date.getMonth() + 1) + "-" + pad(date.getDate())
    + " " + pad(date.getHours()) + ":" + pad(date.getMinutes());
}

function canConnectAccounts() {
  try {
    const raw = sessionStorage.getItem("roles");
    const roles = raw ? JSON.parse(raw) : [];
    if (!Array.isArray(roles)) return false;
    return roles.indexOf("owner") >= 0 || roles.indexOf("admin") >= 0 || roles.indexOf("superuser") >= 0;
  } catch {
    return false;
  }
}

export function Dashboard({ company, t, onOpenBookingRequests, onOpenFacebookLeads, onNavigate }: { company: string; t: Record<string, string>; onOpenBookingRequests?: () => void; onOpenFacebookLeads?: () => void; onNavigate?: (target: string, waUser?: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [setupLoading, setSetupLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const [setup, setSetup] = useState<any>(null);
  const [setupDismissed, setSetupDismissed] = useState(false);
  const [setupCompleteDismissed, setSetupCompleteDismissed] = useState(false);

  useEffect(() => {
    try {
      setSetupDismissed(localStorage.getItem(setupBannerDismissKey(company, false)) === "1");
      setSetupCompleteDismissed(localStorage.getItem(setupBannerDismissKey(company, true)) === "1");
    } catch {
      setSetupDismissed(false);
      setSetupCompleteDismissed(false);
    }
  }, [company]);

  function dismissSetupBanner(complete: boolean) {
    try {
      localStorage.setItem(setupBannerDismissKey(company, complete), "1");
    } catch {
      /* private mode: dismiss for this view only */
    }
    if (complete) setSetupCompleteDismissed(true);
    else setSetupDismissed(true);
  }
  const [error, setError] = useState("");
  const [step, setStep] = useState("");
  const [detail, setDetail] = useState<{ kind: string; title: string } | null>(null);
  const [detailData, setDetailData] = useState<any>(null);
  const [detailError, setDetailError] = useState("");
  const [openRow, setOpenRow] = useState<number | null>(null);
  const [channelBusy, setChannelBusy] = useState("");
  const [channelError, setChannelError] = useState("");
  const [connectForm, setConnectForm] = useState("");
  const [connectValue, setConnectValue] = useState("");
  const [openMenu, setOpenMenu] = useState("");
  const [metaGuide, setMetaGuide] = useState("");
  const [leadSyncBusy, setLeadSyncBusy] = useState(false);
  const [igSyncBusy, setIgSyncBusy] = useState(false);
  const [igSyncNote, setIgSyncNote] = useState("");
  const [leadSyncNote, setLeadSyncNote] = useState("");
  const [fbSyncFailed, setFbSyncFailed] = useState(false);
  const [igSyncFailed, setIgSyncFailed] = useState(false);
  const [leadSyncElapsed, setLeadSyncElapsed] = useState(0);
  const [leadAdsAccess, setLeadAdsAccess] = useState("");
  const leadSyncStopRef = useRef(false);
  const [pagePick, setPagePick] = useState<{ platform: string; selection: string } | null>(null);
  const companyRef = useRef(company);
  companyRef.current = company;

  useEffect(() => {
    setConnectForm("");
    setConnectValue("");
    setChannelError("");
    setOpenMenu("");
    setData(null);
    setSetup(null);
    setError("");
    setInitialLoading(true);
    setSetupLoading(true);
    api("/api/dashboard/" + company).then(setData).catch((err) => setError(String(err.message || err)))
      .finally(() => setInitialLoading(false));
    api("/api/onboarding/" + company).then(setSetup).catch(() => setSetup(null))
      .finally(() => setSetupLoading(false));
  }, [company]);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const result = params.get("result");
    const channel = params.get("channel");
    if (!channel && !result) return;
    if (result === "choose-page" && channel && params.get("selection")) {
      setPagePick({ platform: channel, selection: String(params.get("selection")) });
    } else if (result && result !== "connected") {
      const name = platformLabel[channel || ""] || "This channel";
      const reason = (params.get("reason") || "").replace(/<EOL>/g, " ").replace(/\s+/g, " ").trim();
      setChannelError(reason
        ? name + " did not connect: " + reason
        : name + " did not connect. Try again.");
    }
    params.delete("channel");
    params.delete("result");
    params.delete("reason");
    params.delete("selection");
    const rest = params.toString();
    window.history.replaceState({}, "", window.location.pathname + (rest ? "?" + rest : ""));
  }, [company]);

  useEffect(() => {
    if (!data || window.location.hash !== "#platform-connections") return;
    const timer = window.setTimeout(() => {
      document.getElementById("platform-connections")?.scrollIntoView({ behavior: "smooth", block: "start" });
    }, 50);
    return () => window.clearTimeout(timer);
  }, [data]);

  useEffect(() => {
    if (!openMenu) return;
    function close(event: MouseEvent) {
      const target = event.target;
      if (target instanceof Element && target.closest("[data-channel-menu]")) return;
      setOpenMenu("");
    }
    const onKey = (event: KeyboardEvent) => { if (event.key === "Escape") setOpenMenu(""); };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", onKey);
    return () => { document.removeEventListener("mousedown", close); document.removeEventListener("keydown", onKey); };
  }, [openMenu]);

  useEffect(() => {
    if (!step) return;
    function onKey(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      if (openRow != null) setOpenRow(null);
      else setStep("");
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [step, openRow]);

  useEffect(() => {
    if (!detail) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape") setDetail(null);
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [detail]);

  function openDetail(kind: string, title: string) {
    setDetail({ kind, title });
    setDetailData(null);
    setDetailError("");
    setDetailLoading(true);
    api("/api/dashboard/" + company + "/detail?kind=" + encodeURIComponent(kind))
      .then(setDetailData)
      .catch((err) => setDetailError(String(err.message || err)))
      .finally(() => setDetailLoading(false));
  }

  function reloadDashboard() {
    setError("");
    setInitialLoading(true);
    setSetupLoading(true);
    api("/api/dashboard/" + company).then(setData).catch((err) => setError(String(err.message || err)))
      .finally(() => setInitialLoading(false));
    api("/api/onboarding/" + company).then(setSetup).catch(() => setSetup(null))
      .finally(() => setSetupLoading(false));
  }

  const setupBanners = (
    <>
      {setupLoading && !setup && <SkeletonBlock className="mt-4 h-20 w-full rounded-[20px]" />}
      {showSetupCompleteBanner(setup, setupCompleteDismissed) && (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.45)] bg-[linear-gradient(90deg,rgba(216,180,106,.18),rgba(216,180,106,.05))] p-4 shadow-card">
          <div className="min-w-56 flex-1">
            <p className="font-semibold text-[#f1dba4]">{t.setupCompleteTitle || "Setup complete — you are live"}</p>
            <p className="mt-0.5 text-sm text-slate-300">{t.setupCompleteBody || "Your setup is 100% complete. Reopen the wizard anytime from Settings & Billing."}</p>
          </div>
          <button type="button"
            className="rounded-full border border-[rgba(216,180,106,.55)] px-4 py-2.5 text-sm font-bold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]"
            onClick={() => onNavigate && onNavigate("onboarding")}>
            {t.setupReopen || "Reopen setup wizard"}
          </button>
          <button type="button" aria-label={t.setupDismiss || "Dismiss"} title={t.setupDismiss || "Dismiss"}
            className="flex h-8 w-8 items-center justify-center rounded-full text-slate-400 transition hover:bg-[rgba(216,180,106,.14)] hover:text-[#f1dba4]"
            onClick={() => dismissSetupBanner(true)}>
            ✕
          </button>
        </div>
      )}
      {showSetupBanner(setup, setupDismissed) && !isSetupComplete(setup) && (
        <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.45)] bg-[linear-gradient(90deg,rgba(216,180,106,.18),rgba(216,180,106,.05))] p-4 shadow-card">
          <div className="min-w-56 flex-1">
            <p className="font-semibold text-[#f1dba4]">{t.setupBannerTitle || "Finish setting up your business"}</p>
            <p className="mt-0.5 text-sm text-slate-300">{t.setupBannerBody || "Complete the 6-step setup so your bot can go live."}</p>
            <div className="mt-2 h-2 max-w-sm overflow-hidden rounded-full bg-slate-800">
              <div className="h-full bg-gold-grad" style={{ width: completionPercent(setup) + "%" }} />
            </div>
            <p className="mt-1 text-xs text-slate-400">
              {completionPercent(setup)}% · {t.setupScore || "Setup score"} {(setup.health && setup.health.score) || 0}/100
              {" · "}{checklistDoneCount(setup)}/5
              {" · "}{t.setupNextStep || "Next: step"} {resumeStep(setup)}/6
            </p>
          </div>
          <button type="button"
            className="rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105"
            onClick={() => onNavigate && onNavigate("onboarding")}>
            {t.setupResume || "Resume setup"} →
          </button>
          <button type="button" aria-label={t.setupDismiss || "Dismiss"} title={t.setupDismiss || "Dismiss"}
            className="flex h-8 w-8 items-center justify-center rounded-full text-slate-400 transition hover:bg-[rgba(216,180,106,.14)] hover:text-[#f1dba4]"
            onClick={() => dismissSetupBanner(false)}>
            ✕
          </button>
        </div>
      )}
    </>
  );
  // Shell-first: layout + skeleton cards render immediately (Analytics
  // dba6b43 pattern); setup banner fills from its own parallel request,
  // KPI/platform sections fill when /api/dashboard returns. No fake zeroes.
  if (!data) {
    return (
      <section>
        <h1 className="text-4xl leading-none text-[#f4eee2]">{t.dashboard}</h1>
        {setupBanners}
        {error && (
          <p className="mt-4 flex flex-wrap items-center gap-3 rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">
            <span>{error}</span>
            <button type="button" className={"rounded border border-rose-300/50 px-3 py-1 text-xs font-semibold " + hoverSlate} onClick={reloadDashboard}>
              {t.retry || "Retry"}
            </button>
          </p>
        )}
        {initialLoading && !error && (
          <>
            <SkeletonCards count={4} gridClassName="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4" />
            <h2 className="mt-6 text-lg">{t.todayOps || "Today"}</h2>
            <SkeletonCards count={6} gridClassName="mt-2 grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6" />
            <h2 className="mt-6 text-lg">{t.funnelPerformance}</h2>
            <SkeletonCards count={5} gridClassName="mt-2 grid grid-cols-2 gap-2 md:grid-cols-5" />
            <h2 id="platform-connections" className="mt-6 scroll-mt-24 text-lg">{t.platformOverview}</h2>
            <SkeletonCards count={6} gridClassName="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3" />
          </>
        )}
      </section>
    );
  }
  const counts = data.funnel?.counts || {};
  const labels = data.funnel?.labels || {};

  async function connectPlatform(platform: string) {
    if (channelBusy) return;
    setChannelError("");
    if (platform === "whatsapp" || platform === "telegram") {
      setConnectValue("");
      setConnectForm(platform);
      return;
    }
    if (isMetaPlatform(platform)) {
      setMetaGuide(platform);
      return;
    }
    setChannelBusy(platform);
    try {
      const started = await api("/api/channels/" + company + "/" + platform + "/start");
      if (started.url) {
        window.location.href = started.url;
        return;
      }
      setChannelError("Cannot open the business login.");
    } catch (err) {
      setChannelError(err instanceof Error ? err.message : "Cannot connect this channel");
    } finally {
      setChannelBusy("");
    }
  }

  // Direct Reconnect for connected platforms: rerun the same connect flow
  // to refresh the login/token — no Disconnect first. OAuth platforms
  // (Facebook, Instagram, Facebook Groups, TikTok, XHS, LinkedIn, X,
  // YouTube Shorts) reopen their provider login; WhatsApp reopens its
  // phone-number-ID form prefilled; Telegram reopens its bot-token form
  // (token must be entered again — it is never shown back).
  function reconnectPlatform(row: any) {
    if (channelBusy) return;
    setOpenMenu("");
    if (row.id === "whatsapp") {
      setConnectValue(String(row.accountName || ""));
      setConnectForm("whatsapp");
      return;
    }
    if (row.id === "telegram") {
      setConnectValue("");
      setConnectForm("telegram");
      return;
    }
    void connectPlatform(row.id);
  }

  async function submitChannelForm(event: FormEvent) {
    event.preventDefault();
    if (!connectForm || channelBusy) return;
    const value = connectValue.trim();
    if (!value) return;
    const platform = connectForm;
    const forCompany = company;
    setChannelBusy(platform);
    setChannelError("");
    try {
      const path = platform === "whatsapp"
        ? "/api/channels/" + forCompany + "/whatsapp"
        : "/api/channels/" + forCompany + "/telegram";
      const body = platform === "whatsapp" ? { phoneNumberId: value } : { token: value };
      await api(path, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body)
      });
      const next = await api("/api/dashboard/" + forCompany);
      if (companyRef.current !== forCompany) return;
      setData(next);
      setConnectForm("");
      setConnectValue("");
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setChannelError(err instanceof Error ? err.message : "Cannot connect this channel");
    } finally {
      if (companyRef.current === forCompany) setChannelBusy("");
    }
  }

  async function syncFacebookLeads() {
    if (leadSyncBusy) return;
    setLeadSyncBusy(true);
    setFbSyncFailed(false);
    setLeadSyncNote("");
    setChannelError("");
    setLeadSyncElapsed(0);
    leadSyncStopRef.current = false;
    const startedAt = Date.now();
    try {
      // Server starts the sync in the background and returns immediately;
      // poll job status instead of holding one long request open.
      await api("/api/social/" + company + "/facebook-leads/sync", { method: "POST" });
      let result: any = null;
      for (let attempt = 0; attempt < 45; attempt++) {
        if (leadSyncStopRef.current) {
          setLeadSyncNote(t.facebookLeadsSyncBackground || "Sync continues in the background — refresh in a minute.");
          return;
        }
        await new Promise((resolve) => setTimeout(resolve, 2000));
        setLeadSyncElapsed(Math.round((Date.now() - startedAt) / 1000));
        const status = await api("/api/social/" + company + "/facebook-leads");
        const job = status.syncJob;
        if (job && job.status === "done") { result = { ...status, ...job }; break; }
        if (job && job.status === "failed") throw new Error(friendlySyncError(job.error, "Facebook lead sync failed"));
        if (!job) { result = status; break; }
      }
      if (!result) {
        setLeadSyncNote(t.facebookLeadsSyncBackground || "Sync continues in the background — refresh in a minute.");
        return;
      }
      const next = await api("/api/dashboard/" + company);
      setData(next);
      if (result.leadAdsAccess) setLeadAdsAccess(String(result.leadAdsAccess));
      // Count only: the gated Lead Ads note is shown once above; appending
      // the backend message here duplicated it on the card.
      setLeadSyncNote((t.facebookLeadsSynced || "Facebook leads synced") + ": " + String(result.facebookLeadCount ?? next.facebookLeadCount ?? 0)
        + (result.leadAdsAccess === "granted"
          ? " · Lead Ads: " + String(result.leadAdsSynced ?? 0)
          : result.leadAdsAccess === "leads_blocked"
            ? " · Lead Ads forms readable, leads blocked — assign Lead Access to antcoreAI for this Page"
            : ""));
    } catch (err) {
      setFbSyncFailed(true);
      setChannelError(err instanceof Error ? err.message : "Facebook lead sync failed");
    } finally {
      setLeadSyncBusy(false);
      setLeadSyncElapsed(0);
    }
  }

  async function syncInstagramLeads() {
    if (igSyncBusy) return;
    setIgSyncBusy(true);
    setIgSyncFailed(false);
    setIgSyncNote("");
    setChannelError("");
    try {
      await api("/api/social/" + company + "/instagram-leads/sync", { method: "POST" });
      for (let i = 0; i < 45; i++) {
        await new Promise((resolve) => setTimeout(resolve, 2000));
        const status = await api("/api/social/" + company + "/instagram-leads");
        const job = status.instagramSyncJob;
        if (job && job.status === "failed") throw new Error(friendlySyncError(job.error, "Instagram sync failed"));
        if (job && job.status === "done") {
          const next = await api("/api/dashboard/" + company);
          setData(next);
          // Honest result, never silent success: a partial sync (e.g. Meta
          // returned 0 conversations or a permission error) must say so.
          const fetched = Number(job.conversationsFetched ?? job.conversations ?? 0);
          const imported = Number(job.conversations ?? 0);
          const messages = Number(job.messagesImported ?? 0);
          setIgSyncNote((t.instagramLeadsSynced || "Instagram leads synced") + ": "
            + String(status.instagramLeadCount ?? next.instagramLeadCount ?? 0)
            + " · " + (t.instagramMetaSharedCounts
              || "Meta shared {fetched} conversation(s); imported {imported} conversation(s) / {messages} message(s).")
              .replace("{fetched}", String(fetched))
              .replace("{imported}", String(imported))
              .replace("{messages}", String(messages)));
          const jobErrors = Array.isArray(job.errors) ? job.errors : [];
          if (status.instagramDmPermission === "missing" || status.instagramDmPermissionMissing) {
            setChannelError(t.instagramDmPermissionMissingPlain
              || "Instagram connected, but message access was not granted during reconnect. Reconnect Facebook on Dashboard and allow Instagram message access. Posts/comments can still sync.");
          } else if (jobErrors.length > 0) {
            setIgSyncFailed(true);
            setChannelError(friendlySyncError(jobErrors[0],
              t.instagramSyncStorageFailedPlain
              || "Instagram sync hit a storage error on our side, so some messages may not have imported. Please sync again; if it repeats, contact support."));
          } else if (fetched === 0 && (job.instagramSyncNote || status.instagramLastSyncNote)) {
            setChannelError(t.instagramDmNotSharedYet
              || "Instagram connected, but Meta is not sharing customer DM content yet. This usually needs Meta App Review approval. Posts/comments can still sync.");
          }
          return;
        }
      }
      setIgSyncNote(t.facebookLeadsSyncBackground || "Sync continues in the background — refresh in a minute.");
    } catch (err) {
      setIgSyncFailed(true);
      setChannelError(friendlySyncError(err instanceof Error ? err.message : "",
        t.instagramSyncStorageFailedPlain
        || "Instagram sync hit a storage error on our side, so some messages may not have imported. Please sync again; if it repeats, contact support."));
    } finally {
      setIgSyncBusy(false);
    }
  }

  async function disconnectPlatform(platform: string) {
    if (channelBusy) return;
    const ask = platform === "facebook"
      ? (t.disconnectFacebookAsk || "Disconnect Facebook and Instagram together? Both logins will be removed, even if Instagram was connected separately. Historical posts, sessions and leads are kept and labelled last synced.")
      : (t.disconnectAsk || "Disconnect this account? Historical posts, sessions and leads are kept and labelled last synced.");
    if (!window.confirm(ask)) return;
    const forCompany = company;
    setChannelBusy(platform);
    setChannelError("");
    try {
      await api("/api/channels/" + forCompany + "/" + platform, { method: "DELETE" });
      const next = await api("/api/dashboard/" + forCompany);
      if (companyRef.current !== forCompany) return;
      setData(next);
    } catch (err) {
      if (companyRef.current !== forCompany) return;
      setChannelError(err instanceof Error ? err.message : "Cannot disconnect this channel");
    } finally {
      if (companyRef.current === forCompany) setChannelBusy("");
    }
  }

  const platforms = data.platforms || [];
  const allowConnect = canConnectAccounts();
  // BOOKING rows are the CRM waiting booking requests (same source of truth);
  // other funnel steps list funnel-event people.
  const people = step === "BOOKING" && Array.isArray(data.bookingRequests)
    ? data.bookingRequests
    : (data.funnelPeople || []).filter((row: any) => row.step === step);
  const stepTitle = step ? (t[funnelCopyKey(step)] || labels[step] || step) : "";
  const person = openRow != null ? people[openRow] : null;
  const leads = Number(data.leadCount);
  const conversion = !Number.isFinite(leads) || leads <= 0
    ? 0
    : (Number.isFinite(Number(data.conversionPercent)) ? String(data.conversionPercent) + "%" : 0);
  return (
    <section>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{t.dashboard}</h1>
      {setupBanners}
      <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <Card label={t.totalLeads} value={data.leadCount} viewLabel={t.dashView || "View"} onClick={() => openDetail("leads", t.totalLeads)} />
        <Card label={t.conversion} value={conversion} hint={t.conversionBasis} viewLabel={t.dashView || "View"} onClick={() => openDetail("conversion", t.conversion)} />
        <Card
          label={t.revenue}
          value={"RM" + Number(data.revenue || 0).toLocaleString("en-MY", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
          hint={data.revenueDetail ? ("Today RM" + Number(data.revenueDetail.todayRm || 0).toFixed(2) + " · Pending RM" + Number(data.revenueDetail.pendingRm || 0).toFixed(2)) : t.revenueNote}
          viewLabel={t.dashView || "View"}
          onClick={() => openDetail("revenue", t.revenue)}
        />
        <Card label={t.aiToday} value={data.aiActionsToday == null ? 0 : data.aiActionsToday} viewLabel={t.dashView || "View"} onClick={() => openDetail("aiActions", t.aiToday)} />
      </div>
      <h2 className="mt-6 text-lg">{t.todayOps || "Today"}</h2>
      <p className="mt-1 text-xs text-slate-500">{(data.today && data.today.zone) || t.todayZone || "Asia/Kuala Lumpur"}</p>
      <div className="mt-2 grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6">
        <Card label={t.todayBookings || "Bookings today"} value={data.today ? data.today.bookings : 0} viewLabel={t.dashView || "View"} onClick={() => openDetail("bookings", t.todayBookings || "Bookings today")} />
        <Card label={t.todayHandovers || "Open handovers"} value={data.today ? data.today.openHandovers : 0} hint={t.todayHandoverHint || "Open now"} viewLabel={t.dashView || "View"} onClick={() => openDetail("handovers", t.todayHandovers || "Open handovers")} />
        <Card label={t.todayPosts || "Posts scheduled today"} value={data.today ? data.today.postsScheduled : 0} viewLabel={t.dashView || "View"} onClick={() => openDetail("posts", t.todayPosts || "Posts scheduled today")} />
        <Card label={t.todayVideos || "Video jobs today"} value={data.today ? data.today.videoJobs : 0} viewLabel={t.dashView || "View"} onClick={() => openDetail("videos", t.todayVideos || "Video jobs today")} />
        <Card label={t.todayStamps || "Stamps today"} value={data.today ? data.today.stamps : 0} viewLabel={t.dashView || "View"} onClick={() => openDetail("stamps", t.todayStamps || "Stamps today")} />
        <Card label={t.todayAi || "AI replies today"} value={data.today ? data.today.aiActions : 0} viewLabel={t.dashView || "View"} onClick={() => openDetail("aiReplies", t.todayAi || "AI replies today")} />
      </div>
      <h2 className="mt-6 text-lg">{t.funnelPerformance}</h2>
      <div className="mt-2 grid grid-cols-2 gap-2 text-sm md:grid-cols-5">
        {Object.keys(counts).map((id) => (
          <button
            key={id}
            type="button"
            aria-pressed={step === id}
            className={`min-w-0 break-words rounded-xl border p-3 text-left ${step === id ? `border-teal-400 bg-teal-950 ${hoverActive}` : `border-slate-800 bg-[#0f1a31] ${hoverSlate}`}`}
            onClick={() => {
              setOpenRow(null);
              setStep(step === id ? "" : id);
            }}
          >
            {t[funnelCopyKey(id)] || labels[id] || id}
            <div className="text-lg">{counts[id]}</div>
          </button>
        ))}
      </div>
      {step && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={() => { setOpenRow(null); setStep(""); }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={stepTitle}
            className="mt-8 w-full max-w-3xl rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 className="text-lg text-slate-100">{stepTitle}</h3>
                {step === "BOOKING" && onOpenBookingRequests && (
                  <button
                    type="button"
                    className="mt-1 text-sm text-teal-300 underline-offset-2 hover:underline"
                    onClick={onOpenBookingRequests}
                  >
                    {t.bookingRequests || "Booking requests"} →
                  </button>
                )}
              </div>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => { setOpenRow(null); setStep(""); }}
              >
                ×
              </button>
            </div>
            {people.length === 0 && <p className="mt-4 text-sm text-slate-500">{t.funnelEmpty}</p>}
            {people.length > 0 && (
              <div className="mt-3 overflow-x-auto">
                <table className="w-full min-w-[36rem] border-collapse text-left text-sm">
                  <thead>
                    <tr className="text-xs text-slate-500">
                      <th className="px-3 py-2 font-medium">{t.bookingName}</th>
                      <th className="px-3 py-2 font-medium">{t.bookingContact}</th>
                      {step === "BOOKING" ? (
                        <>
                          <th className="px-3 py-2 font-medium">{t.bookingTreatment || "Treatment"}</th>
                          <th className="px-3 py-2 font-medium">{t.bookingDate || "Preferred date"}</th>
                          <th className="px-3 py-2 font-medium">{t.bookingTime || "Time"}</th>
                          <th className="px-3 py-2 font-medium">{t.bookingStatus || "Status"}</th>
                        </>
                      ) : (
                        <>
                          <th className="px-3 py-2 font-medium">{t.funnelWhen}</th>
                          <th className="px-3 py-2 font-medium">{t.funnelNote}</th>
                        </>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {people.map((row: any, i: number) => (
                      <tr
                        key={row.id ?? i}
                        tabIndex={0}
                        role="button"
                        title={row.waUser && onNavigate ? (t.dashOpenChat || "Open chat") : undefined}
                        className="cursor-pointer border-t border-slate-800 hover:bg-slate-900 focus:bg-slate-900 focus:outline-none"
                        onClick={() => {
                          // Row click routes to that customer's chat (merged
                          // customer + channel tab resolve in Chatbot by
                          // lead waUser); person detail only as fallback.
                          if (row.waUser && onNavigate) {
                            setOpenRow(null);
                            setStep("");
                            onNavigate("chat", String(row.waUser));
                          } else if (step === "BOOKING" && onOpenBookingRequests) onOpenBookingRequests();
                          else setOpenRow(i);
                        }}
                        onKeyDown={(event) => {
                          if (event.key !== "Enter" && event.key !== " ") return;
                          event.preventDefault();
                          (event.currentTarget as HTMLElement).click();
                        }}
                      >
                        <td className="px-3 py-2">{shown(row.name)}</td>
                        <td className="px-3 py-2">{contactShown(row)}</td>
                        {step === "BOOKING" ? (
                          <>
                            <td className="px-3 py-2">{shown(row.treatment || row.note)}</td>
                            <td className="px-3 py-2">{shown(row.preferredDate) || "—"}</td>
                            <td className="px-3 py-2">{shown(row.preferredTime) || "—"}</td>
                            <td className="px-3 py-2 text-amber-200">{t.bookingWaiting || "Waiting for the team"}</td>
                          </>
                        ) : (
                          <>
                            <td className="whitespace-nowrap px-3 py-2">{activityTime(row.time)}</td>
                            <td className="px-3 py-2">{shown(row.note || row.preferredDate)}</td>
                          </>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}
      {person && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setOpenRow(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={shown(person.name)}
            className="mt-16 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 className="text-lg text-slate-100">{shown(person.name)}</h3>
                <p className="text-sm text-slate-400">{contactShown(person)}</p>
                <p className="text-xs text-slate-500">{activityTime(person.time)}</p>
                {person.waUser && onNavigate && (
                  <button
                    type="button"
                    className="mt-1 text-sm text-gold-200 underline-offset-2 hover:underline"
                    onClick={() => { setOpenRow(null); setStep(""); onNavigate("chat", String(person.waUser)); }}
                  >
                    {t.dashOpenChat || "Open chat"} →
                  </button>
                )}
              </div>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => setOpenRow(null)}
              >
                ×
              </button>
            </div>
            {Array.isArray(person.answers) && person.answers.length > 0 ? (
              <dl className="mt-4 grid gap-3 text-sm sm:grid-cols-2">
                {person.answers.map((row: any) => (
                  <div key={row.field || row.question}>
                    <dt className="text-xs text-slate-500">{shown(row.question || row.field)}</dt>
                    <dd className="break-words">{isSensitiveLabel(row.field) || isSensitiveLabel(row.question) ? <MaskedIc company={company} waUser={shown(person.waUser)} masked={row.answer} t={t} /> : shown(row.answer)}</dd>
                  </div>
                ))}
              </dl>
            ) : (
            <dl className="mt-4 grid gap-3 text-sm sm:grid-cols-2">
              <div><dt className="text-xs text-slate-500">{t.bookingIc}</dt><dd className="break-words"><MaskedIc company={company} waUser={shown(person.waUser)} masked={person.ic} t={t} /></dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingDate}</dt><dd className="break-words">{shown(person.preferredDate)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingConcern}</dt><dd className="break-words">{shown(person.mainConcern)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingOccupation}</dt><dd className="break-words">{shown(person.occupation)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingBudget}</dt><dd className="break-words">{shown(person.budget)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingFound}</dt><dd className="break-words">{shown(person.referralSource)}</dd></div>
              <div><dt className="text-xs text-slate-500">{t.bookingVisit}</dt><dd className="break-words">{shown(person.visitType)}</dd></div>
              <div className="sm:col-span-2"><dt className="text-xs text-slate-500">{t.bookingPrevious}</dt><dd className="break-words">{shown(person.previousTreatments)}</dd></div>
            </dl>
            )}
          </div>
        </div>
      )}
      {detail && (
        <div
          className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
          onClick={() => setDetail(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={detail.title}
            className="mt-8 w-full max-w-3xl rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 className="text-lg text-slate-100">{detail.title}</h3>
                {detailData && <p className="text-xs text-slate-400">{String(detailData.total ?? 0)} · Asia/Kuala_Lumpur</p>}
                <div className="mt-1 flex flex-wrap gap-3">
                  {(detail.kind === "leads" || detail.kind === "conversion") && onNavigate && (
                    <button type="button" className="text-sm text-gold-200 underline-offset-2 hover:underline" onClick={() => onNavigate("crm")}>
                      {t.dashOpenCrm || "Open CRM"} →
                    </button>
                  )}
                  {detail.kind === "bookings" && onOpenBookingRequests && (
                    <button type="button" className="text-sm text-gold-200 underline-offset-2 hover:underline" onClick={onOpenBookingRequests}>
                      {t.dashOpenBookings || "Open Booking requests"} →
                    </button>
                  )}
                  {(detail.kind === "posts" || detail.kind === "videos") && onNavigate && (
                    <button type="button" className="text-sm text-gold-200 underline-offset-2 hover:underline" onClick={() => onNavigate("social")}>
                      {t.dashOpenSocial || "Open Social Publisher"} →
                    </button>
                  )}
                  {detail.kind === "stamps" && onNavigate && (
                    <button type="button" className="text-sm text-gold-200 underline-offset-2 hover:underline" onClick={() => onNavigate("promoSchedule")}>
                      {t.dashOpenPromo || "Open Promo event"} →
                    </button>
                  )}
                  {detail.kind === "revenue" && onNavigate && (
                    <button type="button" className="text-sm text-gold-200 underline-offset-2 hover:underline" onClick={() => onNavigate("billing")}>
                      {t.dashOpenBilling || "Open Settings & Billing"} →
                    </button>
                  )}
                </div>
              </div>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => setDetail(null)}
              >
                ×
              </button>
            </div>
            {detailLoading && !detailData && !detailError && <SkeletonRows count={5} className="mt-4" />}
            {detailError && (
              <p className="mt-4 flex flex-wrap items-center gap-3 text-sm text-red-300">
                <span>{detailError}</span>
                <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate}
                  onClick={() => openDetail(detail.kind, detail.title)}>{t.retry || "Retry"}</button>
              </p>
            )}
            {detailData && detailData.note && <p className="mt-3 text-sm text-slate-300">{shown(detailData.note)}</p>}
            {detailData && Array.isArray(detailData.rows) && detailData.rows.length === 0 && !detailData.note && (
              <p className="mt-4 text-sm text-slate-500">{t.dashDetailEmpty || "Nothing here yet."}</p>
            )}
            {detailData && Array.isArray(detailData.rows) && detailData.rows.length > 0 && (
              <div className="mt-3 max-h-[60vh] overflow-auto">
                <table className="w-full min-w-[36rem] border-collapse text-left text-sm">
                  <thead>
                    <tr className="text-xs text-slate-500">
                      <th className="px-3 py-2 font-medium">{t.bookingName || "Name"}</th>
                      <th className="px-3 py-2 font-medium">{t.bookingContact || "Contact"}</th>
                      <th className="px-3 py-2 font-medium">{t.funnelWhen || "When"}</th>
                      <th className="px-3 py-2 font-medium">{t.funnelNote || "Note"}</th>
                      <th className="px-3 py-2 font-medium">{t.bookingStatus || "Status"}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {detailData.rows.map((row: any, i: number) => (
                      <tr
                        key={row.id ?? i}
                        tabIndex={row.waUser && onNavigate ? 0 : undefined}
                        role={row.waUser && onNavigate ? "button" : undefined}
                        className={"border-t border-slate-800 " + (row.waUser && onNavigate ? "cursor-pointer hover:bg-slate-900 focus:bg-slate-900 focus:outline-none" : "")}
                        title={row.waUser && onNavigate ? (t.dashOpenChat || "Open chat") : undefined}
                        onClick={() => { if (row.waUser && onNavigate) { setDetail(null); onNavigate("chat", String(row.waUser)); } }}
                        onKeyDown={(event) => {
                          if (event.key !== "Enter" && event.key !== " ") return;
                          event.preventDefault();
                          (event.currentTarget as HTMLElement).click();
                        }}
                      >
                        <td className="px-3 py-2">{shown(row.name)}</td>
                        <td className="px-3 py-2">{contactShown(row)}</td>
                        <td className="whitespace-nowrap px-3 py-2">{activityTime(row.time)}</td>
                        <td className="px-3 py-2">{shown(row.note)}</td>
                        <td className="px-3 py-2 text-amber-200">{shown(row.status)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}
      <h2 id="platform-connections" className="mt-6 scroll-mt-24 text-lg">{t.platformOverview}</h2>
      {channelError && connectForm === "" && <p className="mt-2 text-sm text-red-300">{channelError}</p>}
      <ul className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
        {platforms.map((row: any) => row.id === "google-business" ? (
          <>
            <GoogleConnectionCard key="google-calendar" company={company} t={t} allowConnect={allowConnect} group="calendar" />
            <GoogleConnectionCard key="google-business-seo" company={company} t={t} allowConnect={allowConnect} posts={row.value} group="business" />
          </>
        ) : (
          <li key={row.id} className={"relative min-w-0 break-words rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-3" + (openMenu === row.id ? " z-20" : "")}>
            <div className="absolute right-2 top-2" data-channel-menu>
              <button
                type="button"
                className={"rounded px-1.5 py-0.5 text-base leading-none text-slate-300 " + hoverSlate}
                aria-label={platformLabel[row.id] || row.id}
                aria-haspopup="menu"
                aria-expanded={openMenu === row.id}
                disabled={channelBusy !== ""}
                onClick={() => setOpenMenu(openMenu === row.id ? "" : row.id)}
              >
                ⋮
              </button>
              {openMenu === row.id && (
                <div role="menu" className="absolute right-0 z-20 mt-1 min-w-[11rem] rounded-lg border border-slate-700 bg-[#0b1426] py-1 shadow-xl">
                  <button
                    type="button"
                    role="menuitem"
                    className={"block w-full px-3 py-1.5 text-left text-xs font-semibold disabled:cursor-not-allowed disabled:text-slate-500 disabled:opacity-60 " + (row.connectable && allowConnect ? "text-gold-200 hover:bg-slate-800" : "")}
                    disabled={!row.connectable || !allowConnect || channelBusy !== ""}
                    onClick={() => {
                      if (!row.connectable || !allowConnect) return;
                      if (row.connected) reconnectPlatform(row);
                      else { setOpenMenu(""); void connectPlatform(row.id); }
                    }}
                  >
                    {channelBusy === row.id ? t.actionWorking : row.connected ? (t.reconnect || "Reconnect") : t.connect}
                  </button>
                  <button
                    type="button"
                    role="menuitem"
                    className={"block w-full px-3 py-1.5 text-left text-xs disabled:cursor-not-allowed disabled:text-slate-500 disabled:opacity-60 " + (row.connected && row.connectable && allowConnect ? "text-red-300 hover:bg-slate-800" : "")}
                    disabled={!row.connected || !row.connectable || !allowConnect || channelBusy !== ""}
                    onClick={() => {
                      if (!row.connected || !row.connectable || !allowConnect) return;
                      setOpenMenu("");
                      disconnectPlatform(row.id);
                    }}
                  >
                    {channelBusy === row.id ? t.actionWorking : (t.disconnect || "Disconnect")}
                  </button>
                </div>
              )}
            </div>
            <div className="pr-6 text-sm text-slate-300">{platformLabel[row.id] || row.id}</div>
            <div className={"text-lg" + (!row.connected && Number(row.value) > 0 ? " text-slate-500" : "")}>{row.value}</div>
            <div className="text-xs text-slate-500">{row.metric === "messages" ? t.metricMessages : row.metric === "posts" ? t.posts : row.metric}{!row.connected && Number(row.value) > 0 ? " · " + (t.historicalLastSynced || "historical") + (row.lastSyncedAt ? " · " + (t.lastSynced || "last synced") + " " + new Date(row.lastSyncedAt).toLocaleString() : "") : ""}</div>
            {row.connectionNote && <p className="mt-1 text-[11px] leading-4 text-amber-200/90">{row.connectionNote}</p>}
            {row.connected ? (
              <div className="mt-2">
                <span className="inline-flex items-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2 py-0.5 text-xs font-medium text-gold-200">
                  <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" aria-hidden="true" />
                  {t.connected || "Connected"}
                </span>
                {row.accountName && <p className="mt-1 text-xs text-slate-300">{row.accountName}</p>}
                {(() => {
                  const syncing = (row.id === "facebook" && leadSyncBusy)
                    || (row.id === "instagram" && igSyncBusy);
                  const failed = (row.id === "facebook" && fbSyncFailed)
                    || (row.id === "instagram" && igSyncFailed)
                    || row.syncState === "failed";
                  if (syncing || row.syncState === "syncing") {
                    return <p className="mt-0.5 text-[11px] text-slate-400">{t.syncingPlain || "Syncing…"}</p>;
                  }
                  if (failed) {
                    return <p className="mt-0.5 text-[11px] text-rose-300">{row.retryable
                      ? (t.syncFailedPlain || "Last sync failed — try Sync again.")
                      : (t.syncFailedReconnectPlain || "Last sync failed — reconnect this account, then check again.")}</p>;
                  }
                  if (row.syncState === "partial") {
                    return <p className="mt-0.5 text-[11px] text-amber-300">{t.syncPartialPlain || "Last sync only partly finished — try Sync again."}</p>;
                  }
                  const label = lastSyncedLabel(row.lastSyncedAt, t)
                    || lastSyncedLabel(row.lastActivityAt, t, "lastMessageAtPlain", "Last message {time}")
                    || (t.lastSyncUnknown || "Last sync not recorded yet");
                  return <p className="mt-0.5 text-[11px] text-slate-500">{label}</p>;
                })()}
                {row.id === "facebook" && (
                  <div className="mt-2 space-y-1">
                    <button type="button" className="block text-xs font-medium text-gold-200 underline" onClick={() => onOpenFacebookLeads && onOpenFacebookLeads()}>
                      {String(data.facebookLeadCount ?? 0)} {t.facebookLeads || "Facebook leads"} →
                    </button>
                    {allowConnect && (
                      <button type="button" disabled={leadSyncBusy} onClick={syncFacebookLeads}
                        className="rounded-full border border-gold-500/40 bg-gold-500/10 px-3 py-1 text-xs font-medium text-gold-200 disabled:opacity-60">
                        {leadSyncBusy ? (t.actionWorking + (leadSyncElapsed > 0 ? " " + leadSyncElapsed + "s" : ""))
                          : (fbSyncFailed || row.syncState === "failed" || row.syncState === "partial")
                            ? (t.retrySync || "Retry sync") : (t.syncFacebookLeads || "Sync Facebook leads")}
                      </button>
                    )}
                    {leadSyncBusy && (
                      <button type="button" onClick={() => { leadSyncStopRef.current = true; }}
                        className="rounded-full border border-slate-500/40 px-3 py-1 text-xs text-slate-200">
                        {t.facebookLeadsSyncStopWaiting || "Stop waiting"}
                      </button>
                    )}
                    {(leadAdsAccess === "granted" || data.leadAdsAccess === "granted" || Number(data.leadAdsLeadCount ?? 0) > 0)
                      ? <p className="text-[11px] text-emerald-300/90">{t.facebookLeadAdsConnected || "Lead Ads connected · auto-sync on"}</p>
                      : <p className="text-[11px] text-amber-200/80">{t.facebookLeadAdsGated || ""}</p>}
                    {leadSyncNote && <p className="text-[11px] text-slate-300">{leadSyncNote}</p>}
                  </div>
                )}
                {row.id === "instagram" && (
                  <div className="mt-2 space-y-1">
                    <p className="text-xs font-medium text-gold-200">{String(data.instagramLeadCount ?? 0)} {t.instagramLeads || "Instagram leads"}</p>
                    {allowConnect && (
                      <button type="button" disabled={igSyncBusy} onClick={syncInstagramLeads}
                        className="rounded-full border border-gold-500/40 bg-gold-500/10 px-3 py-1 text-xs font-medium text-gold-200 disabled:opacity-60">
                        {igSyncBusy ? t.actionWorking
                          : (igSyncFailed || row.syncState === "failed" || row.syncState === "partial")
                            ? (t.retrySync || "Retry sync") : (t.syncInstagramLeads || "Sync Instagram leads")}
                      </button>
                    )}
                    {igSyncNote && <p className="text-[11px] text-slate-300">{igSyncNote}</p>}
                  </div>
                )}
              </div>
            ) : (
              <p className="mt-1 text-xs text-slate-400">{t.notConnected}{row.accountName ? " · " + row.accountName : ""}</p>
            )}
            {row.connectable && !row.connected && allowConnect && (
              <button
                type="button"
                className={"mt-2 rounded-full bg-gold-grad px-3 py-1 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60"}
                disabled={channelBusy !== ""}
                onClick={() => connectPlatform(row.id)}
              >
                {channelBusy === row.id ? t.actionWorking : t.connect}
              </button>
            )}
          </li>
        ))}
      </ul>
      {connectForm !== "" && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => { if (channelBusy === "") setConnectForm(""); }}
        >
          <form
            role="dialog"
            aria-modal="true"
            aria-label={platformLabel[connectForm] || connectForm}
            className="mt-16 w-full max-w-md rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
            onSubmit={submitChannelForm}
          >
            <div className="flex items-start justify-between gap-3">
              <h3 className="text-lg text-slate-100">{platformLabel[connectForm] || connectForm}</h3>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-sm text-slate-200 " + hoverSlate}
                aria-label="Close"
                onClick={() => { if (channelBusy === "") setConnectForm(""); }}
              >
                ×
              </button>
            </div>
            {connectForm === "telegram" && (
              <div className="mt-3 space-y-2 text-sm text-slate-300">
                <p>{t.telegramWhy}</p>
                <p>{t.telegramHow}</p>
                <p>{t.telegramAfter}</p>
              </div>
            )}
            <label className="mt-4 block text-xs text-slate-400" htmlFor="channel-account">
              {connectForm === "whatsapp" ? "Phone number ID" : (t.telegramToken || "Bot token")}
            </label>
            <input
              id="channel-account"
              className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100"
              type={connectForm === "telegram" ? "password" : "text"}
              autoComplete="off"
              value={connectValue}
              disabled={channelBusy !== ""}
              onChange={(event) => setConnectValue(event.target.value)}
            />
            {channelError && <p className="mt-2 text-sm text-red-300">{channelError}</p>}
            <button
              type="submit"
              className={"mt-3 rounded-full bg-gold-grad px-4 py-1.5 text-sm font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60"}
              disabled={channelBusy !== "" || connectValue.trim() === ""}
            >
              {channelBusy !== "" ? t.actionWorking : t.save}
            </button>
          </form>
        </div>
      )}
      {metaGuide !== "" && (
        <MetaConnectGuide company={company} platform={metaGuide} t={t} onClose={() => setMetaGuide("")} onError={setChannelError} />
      )}
      {pagePick && (
        <MetaPagePicker
          company={company}
          platform={pagePick.platform}
          selection={pagePick.selection}
          t={t}
          onClose={() => setPagePick(null)}
          onError={setChannelError}
          onConnected={() => { api("/api/dashboard/" + company).then(setData).catch(() => {}); }}
        />
      )}
    </section>
  );
}

function funnelCopyKey(step: string) {
  if (!step) return "";
  return "funnel" + step.charAt(0) + step.slice(1).toLowerCase();
}

function Card({ label, value, hint, viewLabel, onClick }: { label: string; value: number | string; hint?: string; viewLabel?: string; onClick?: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="group min-w-0 cursor-pointer rounded-2xl border border-slate-800 bg-[#0f1a31] px-4 py-4 text-left transition hover:border-[rgba(216,180,106,.55)] hover:bg-[#12203c] focus:outline-none focus:ring-2 focus:ring-gold-500/60"
    >
      <div className="flex items-start justify-between gap-2">
        <div className="break-words text-[11px] font-medium uppercase tracking-wider text-slate-400">{label}</div>
        <span className="shrink-0 text-[11px] font-medium text-gold-200/70 transition group-hover:text-gold-200">{viewLabel || "View"} →</span>
      </div>
      <div className="mt-3 break-words text-3xl font-semibold tracking-tight text-white">{value}</div>
      {hint && <p className="mt-2 break-words text-xs text-slate-500">{hint}</p>}
    </button>
  );
}
