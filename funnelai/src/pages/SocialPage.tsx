import { type FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { MetaConnectGuide, isMetaPlatform } from "../components/MetaConnect";
import { SkeletonBlock, SkeletonRows } from "../components/Skeleton";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { fieldKey } from "../lib/fieldKey";
import { hoverSlate, hoverSlateMid, hoverTeal } from "../lib/hover";
import { MediaJobs } from "./MediaJobs";
import { SocialAutomation } from "./SocialAutomation";
import { ImageStudio } from "../components/ImageStudio";
import { platformLabel } from "../lib/platforms";
import { showEnableInstagramFromFacebook } from "../lib/socialPlatforms";
import type { Lang } from "../lib/types";

const fallbackPlatforms = [
  { id: "facebook", code: "FACEBOOK", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: false },
  { id: "instagram", code: "INSTAGRAM", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: false },
  { id: "tiktok", code: "TIKTOK", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: true },
  { id: "xhs", code: "XHS", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: true },
  { id: "telegram", code: "TELEGRAM", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: true },
  { id: "facebook-groups", code: "FACEBOOK_GROUPS", state: "not-connected", connected: false, accountName: "", schedulable: false, recordOnly: false },
  { id: "linkedin", code: "LINKEDIN", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: true },
  { id: "x", code: "X", state: "not-connected", connected: false, accountName: "", schedulable: false, recordOnly: false },
  { id: "youtube-shorts", code: "YOUTUBE_SHORTS", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: true },
  { id: "google-business", code: "GOOGLE_BUSINESS", state: "not-connected", connected: false, accountName: "", schedulable: true, recordOnly: true }
];

function SafeThumb({ src, alt, platform, className, onClick }: {
  src: string; alt: string; platform: string; className: string; onClick?: () => void;
}) {
  const [failed, setFailed] = useState(false);
  const ig = String(platform || "").toUpperCase() === "INSTAGRAM";
  if (!src || failed) {
    return (
      <div aria-label={alt} title={alt}
        className={className + " flex shrink-0 items-center justify-center border border-slate-800 text-sm font-bold "
          + (ig ? "bg-pink-950 text-pink-200" : "bg-blue-950 text-blue-200")}>
        {ig ? "IG" : "f"}
      </div>
    );
  }
  return (
    <img src={src} alt={alt} loading="lazy" referrerPolicy="no-referrer"
      className={className + " shrink-0 object-cover" + (onClick ? " cursor-zoom-in" : "")}
      onClick={onClick} onError={() => setFailed(true)} />
  );
}

function socialTabClass(on: boolean) {
  return "rounded-full px-3 py-1 text-sm " + (on
    ? "bg-gold-grad font-bold text-[#1a1206] shadow-gold"
    : "border border-[rgba(216,180,106,.3)] text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]");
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

export function Social({ company, t, lang }: { company: string; t: Record<string, string>; lang: Lang }) {
  const [caption, setCaption] = useState("");
  const [campaign, setCampaign] = useState("");
  const [platform, setPlatform] = useRememberedTab("socialPlatform", "FACEBOOK", ["FACEBOOK", "INSTAGRAM", "TIKTOK", "XHS", "TELEGRAM", "FACEBOOK_GROUPS", "LINKEDIN", "X", "THREADS", "YOUTUBE"] as const);
  const [scheduleDate, setScheduleDate] = useState("");
  const [scheduleTime, setScheduleTime] = useState("");
  const [mediaUrl, setMediaUrl] = useState("");
  const [locale, setLocale] = useState(lang === "ms" ? "ms" : lang === "zh" ? "zh" : "en");
  const [posts, setPosts] = useState<any[]>([]);
  const [platforms, setPlatforms] = useState<any[]>(fallbackPlatforms);
  const [replyText, setReplyText] = useState("");
  const [reply, setReply] = useState("");
  const [comments, setComments] = useState<any[]>([]);
  // Infinite scroll: backend pages of 20 for posts and comments.
  const [postsPage, setPostsPage] = useState(0);
  const [postsHasMore, setPostsHasMore] = useState(false);
  const [postsTotal, setPostsTotal] = useState(0);
  const [commentsPage, setCommentsPage] = useState(0);
  const [commentsHasMore, setCommentsHasMore] = useState(false);
  const [commentsTotal, setCommentsTotal] = useState(0);
  const [loadingMore, setLoadingMore] = useState("");
  const loadingMoreRef = useRef("");
  const [loadMoreError, setLoadMoreError] = useState("");
  // Mirrors for sentinel callbacks: observer/scroll handlers are attached once
  // via callback refs, so they must read current values from refs, not closures.
  const companyRef = useRef(company);
  companyRef.current = company;
  const postsPageRef = useRef(0);
  const postsHasMoreRef = useRef(false);
  const commentsPageRef = useRef(0);
  const commentsHasMoreRef = useRef(false);
  const commentTabRef = useRef("All");
  const sentinelCleanupRef = useRef<Record<string, () => void>>({});
  const [authorDiagnostic, setAuthorDiagnostic] = useState<any>(null);
  const [autoReply, setAutoReply] = useState("not-connected");
  const [autoReplyEnabled, setAutoReplyEnabled] = useState(false);
  const [autoPostLive, setAutoPostLive] = useState(false);
  const [autoPostEnabled, setAutoPostEnabled] = useState(false);
  const [autoPostWeek, setAutoPostWeek] = useState<any[]>([]);
  const [autoPostHour, setAutoPostHour] = useState(9);
  const [autoPostMinute, setAutoPostMinute] = useState(0);
  const [autoPostContent, setAutoPostContent] = useState("");
  const [autoPostDays, setAutoPostDays] = useState<number[]>([1, 2, 3, 4, 5, 6, 7]);
  const [autoPostOpen, setAutoPostOpen] = useState(false);
  const [autoPostFormContent, setAutoPostFormContent] = useState("");
  const [autoPostFormTime, setAutoPostFormTime] = useState("09:00");
  const [autoPostFormDays, setAutoPostFormDays] = useState<number[]>([1, 2, 3, 4, 5, 6, 7]);
  const [autoPostFormError, setAutoPostFormError] = useState("");
  const [facebookConnected, setFacebookConnected] = useState(false);
  const [instagramConnected, setInstagramConnected] = useState(false);
  const [pendingComments, setPendingComments] = useState(0);
  const [pendingFbComments, setPendingFbComments] = useState(0);
  const [pendingIgComments, setPendingIgComments] = useState(0);
  const [commentTab, setCommentTab] = useRememberedTab("socialCommentTab", "All", ["All", "FACEBOOK", "INSTAGRAM"] as const);
  const [commentDrafts, setCommentDrafts] = useState<Record<number, string>>({});
  const [tab, setTab] = useRememberedTab("socialTab", "posts", ["posts", "comments", "automation", "autopost", "video", "voice"] as const);
  const [postPlatform, setPostPlatform] = useRememberedTab("socialPostPlatform", "ALL", ["ALL", "FACEBOOK", "INSTAGRAM", "TIKTOK", "XHS", "LINKEDIN", "X", "YOUTUBE_SHORTS", "YOUTUBE", "TELEGRAM", "GOOGLE_BUSINESS", "FACEBOOK_GROUPS", "THREADS"] as const);
  const [postSearch, setPostSearch] = useState("");
  const [postStatus, setPostStatus] = useState("ALL");
  const [automationPending, setAutomationPending] = useState(0);
  const [commandText, setCommandText] = useState("");
  const [commandNote, setCommandNote] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [platformsLoading, setPlatformsLoading] = useState(true);
  const [openMenu, setOpenMenu] = useState("");
  const [selectedPost, setSelectedPost] = useState<any | null>(null);
  const [postComments, setPostComments] = useState<any[]>([]);
  const [postCommentsLoading, setPostCommentsLoading] = useState(false);
  const [postCommentsError, setPostCommentsError] = useState("");
  const [likersOpen, setLikersOpen] = useState(false);
  const [likers, setLikers] = useState<any[]>([]);
  const [likersLoading, setLikersLoading] = useState(false);
  const [likersError, setLikersError] = useState("");
  const [likersMeta, setLikersMeta] = useState<any>(null);
  const [postInsights, setPostInsights] = useState<any>(null);
  const [postInsightsOpen, setPostInsightsOpen] = useState(false);
  const [postInsightsLoading, setPostInsightsLoading] = useState(false);
  const [postInsightsError, setPostInsightsError] = useState("");
  const postInsightsCache = useRef<Map<string, any>>(new Map());
  const [enlargedImage, setEnlargedImage] = useState("");
  const [replyOpen, setReplyOpen] = useState(false);
  const [scheduleOpen, setScheduleOpen] = useState(false);
  const [focusComment, setFocusComment] = useState<number | null>(null);
  const [channelBusy, setChannelBusy] = useState("");
  const [igEnableError, setIgEnableError] = useState("");
  const [metaGuide, setMetaGuide] = useState("");
  const [connectForm, setConnectForm] = useState("");
  const [connectValue, setConnectValue] = useState("");
  const scheduledAt = scheduleDate
    ? `${scheduleDate}T${scheduleTime || "09:00"}`
    : "";
  const allowConnect = canConnectAccounts();
  const facebookPlatformConnected = facebookConnected || platforms.some((row) => row.id === "facebook" && row.connected === true);
  const action = useActionLock();
  const scheduleInitial = useRef({
    platform: "FACEBOOK",
    scheduleDate: "",
    scheduleTime: "",
    mediaUrl: "",
    locale: lang === "ms" ? "ms" : lang === "zh" ? "zh" : "en",
    campaign: "",
    caption: ""
  });
  const scheduleDirty = fieldKey([platform, scheduleDate, scheduleTime, mediaUrl, locale, campaign, caption]) !== fieldKey([
    scheduleInitial.current.platform,
    scheduleInitial.current.scheduleDate,
    scheduleInitial.current.scheduleTime,
    scheduleInitial.current.mediaUrl,
    scheduleInitial.current.locale,
    scheduleInitial.current.campaign,
    scheduleInitial.current.caption
  ]);
  const replyDirty = replyText.trim() !== "";
  const fieldClass = "w-full rounded-lg border border-slate-800 bg-[#0b1220] px-3 py-2.5 text-sm text-slate-100 outline-none transition placeholder:text-slate-500 focus:border-teal-700 [color-scheme:dark]";
  const labelClass = "mb-1.5 block text-[11px] font-medium uppercase tracking-[0.14em] text-slate-500";
  const days = lang === "ms"
    ? ["Isn", "Sel", "Rab", "Kha", "Jum", "Sab", "Ahd"]
    : lang === "zh"
      ? ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]
      : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

  function mergeRows(fresh: any[], old: any[]) {
    const seen = new Set(fresh.map((row) => String(row.id)));
    return [...fresh, ...old.filter((row) => !seen.has(String(row.id)))];
  }

  const loadMorePosts = useCallback(async () => {
    if (loadingMoreRef.current || !postsHasMoreRef.current) return;
    loadingMoreRef.current = "posts";
    setLoadingMore("posts");
    setLoadMoreError("");
    try {
      const next = postsPageRef.current + 1;
      const body = await api("/api/social/" + companyRef.current + "/posts?page=" + next + "&size=20");
      setPosts((old) => mergeRows(old, Array.isArray(body?.posts) ? body.posts : []));
      postsPageRef.current = next;
      setPostsPage(next);
      postsHasMoreRef.current = body?.hasMore === true;
      setPostsHasMore(postsHasMoreRef.current);
      if (typeof body?.total === "number") setPostsTotal(body.total);
    } catch (err) {
      setLoadMoreError(err instanceof Error ? err.message : String(err));
    } finally {
      loadingMoreRef.current = "";
      setLoadingMore("");
    }
  }, []);

  const loadMoreComments = useCallback(async () => {
    if (loadingMoreRef.current || !commentsHasMoreRef.current) return;
    loadingMoreRef.current = "comments";
    setLoadingMore("comments");
    setLoadMoreError("");
    try {
      const next = commentsPageRef.current + 1;
      const platform = commentTabRef.current === "All" ? "" : "&platform=" + commentTabRef.current;
      const body = await api("/api/social/" + companyRef.current + "/comments?page=" + next + "&size=20" + platform);
      setComments((old) => mergeRows(old, Array.isArray(body?.comments) ? body.comments : []));
      commentsPageRef.current = next;
      setCommentsPage(next);
      commentsHasMoreRef.current = body?.hasMore === true;
      setCommentsHasMore(commentsHasMoreRef.current);
      if (typeof body?.total === "number") setCommentsTotal(body.total);
    } catch (err) {
      setLoadMoreError(err instanceof Error ? err.message : String(err));
    } finally {
      loadingMoreRef.current = "";
      setLoadingMore("");
    }
  }, []);

  // Callback-ref sentinel: attaches the moment the node mounts (the old
  // effect ran before load() set hasMore, and its viewport-root observer was
  // clipped by the portal's inner <main> scroll container, so scrolling the
  // page never fired it). Root the observer at the real scroll container and
  // also listen to its scroll events as a fallback.
  const attachSentinel = useCallback((kind: "posts" | "comments") => (node: HTMLDivElement | null) => {
    const prev = sentinelCleanupRef.current[kind];
    if (prev) { prev(); delete sentinelCleanupRef.current[kind]; }
    if (!node) return;
    const load = kind === "posts" ? loadMorePosts : loadMoreComments;
    let root: HTMLElement | null = node.parentElement;
    while (root && root !== document.body) {
      const style = window.getComputedStyle(root);
      if ((style.overflowY === "auto" || style.overflowY === "scroll") && root.scrollHeight > root.clientHeight) break;
      root = root.parentElement;
    }
    if (!root || root === document.body) root = node.closest("main");
    const check = () => {
      const rect = node.getBoundingClientRect();
      const rootRect = root ? root.getBoundingClientRect() : { bottom: window.innerHeight };
      if (rect.top <= rootRect.bottom + 600) load();
    };
    const observer = new IntersectionObserver((entries) => {
      if (entries.some((entry) => entry.isIntersecting)) load();
    }, { root: root || null, rootMargin: "600px 0px" });
    observer.observe(node);
    const scroller: HTMLElement | Window = root || window;
    scroller.addEventListener("scroll", check, { passive: true });
    window.addEventListener("resize", check);
    // Fire once on mount in case the sentinel is already near the fold, and
    // keep checking briefly while the first page/hasMore settles.
    check();
    const timers = [300, 1000, 2500].map((ms) => window.setTimeout(check, ms));
    sentinelCleanupRef.current[kind] = () => {
      observer.disconnect();
      scroller.removeEventListener("scroll", check);
      window.removeEventListener("resize", check);
      timers.forEach((timer) => window.clearTimeout(timer));
    };
  }, [loadMorePosts, loadMoreComments]);
  const postsSentinelRef = useCallback(attachSentinel("posts"), [attachSentinel]);
  const commentsSentinelRef = useCallback(attachSentinel("comments"), [attachSentinel]);

  async function load() {
    let social: any = null;
    let dash: any = null;
    let socialError = "";
    try {
      social = await api("/api/social/" + company);
    } catch (err) {
      socialError = err instanceof Error ? err.message : String(err);
    }
    if (social) {
      setPosts(social.posts || []);
      postsPageRef.current = 0;
      setPostsPage(0);
      postsHasMoreRef.current = social.postsHasMore === true;
      setPostsHasMore(postsHasMoreRef.current);
      setPostsTotal(typeof social.postsTotal === "number" ? social.postsTotal : (social.posts || []).length);
      setComments(Array.isArray(social.comments) ? social.comments : []);
      commentsPageRef.current = 0;
      setCommentsPage(0);
      commentsHasMoreRef.current = social.commentsHasMore === true;
      setCommentsHasMore(commentsHasMoreRef.current);
      setCommentsTotal(typeof social.commentsTotal === "number" ? social.commentsTotal : (social.comments || []).length);
      setAuthorDiagnostic(social.authorDiagnostic || null);
      setAutoReply(String(social.autoReply || "not-connected"));
      setAutoReplyEnabled(social.autoReplyEnabled === true);
      setAutoPostLive(social.autoPostLive === true);
      setAutoPostEnabled(social.autoPostEnabled === true);
      setAutoPostWeek(Array.isArray(social.autoPostWeek) ? social.autoPostWeek : []);
      setAutoPostHour(typeof social.autoPostHour === "number" ? social.autoPostHour : 9);
      setAutoPostMinute(typeof social.autoPostMinute === "number" ? social.autoPostMinute : 0);
      setAutoPostContent(String(social.autoPostContent || ""));
      if (Array.isArray(social.autoPostDays) && social.autoPostDays.length > 0) {
        setAutoPostDays(social.autoPostDays.map((d: any) => Number(d)));
      }
      setFacebookConnected(social.facebookConnected === true);
      setInstagramConnected(social.instagramConnected === true);
      setPendingComments(typeof social.pendingComments === "number" ? social.pendingComments : 0);
      setPendingFbComments(typeof social.pendingFacebookComments === "number" ? social.pendingFacebookComments : 0);
      setPendingIgComments(typeof social.pendingInstagramComments === "number" ? social.pendingInstagramComments : 0);
      setAutomationPending(typeof social.automationPendingMatched === "number" ? social.automationPendingMatched : 0);
    }
    // Posts/comments/latest/auto-post are in (or failed); platforms still
    // wait on the dashboard call below and keep their own skeleton.
    setInitialLoading(false);
    try {
      dash = await api("/api/dashboard/" + company);
    } catch {
      dash = null;
    }
    const catalog = social && social.platforms && social.platforms.some((row: any) => row.code)
      ? social.platforms
      : fallbackPlatforms;
    const byId = new Map<string, any>((dash && dash.platforms ? dash.platforms : []).map((row: any) => [row.id, row]));
    setPlatforms(catalog.map((row: any) => {
      const live = byId.get(row.id);
      const linked = live ? live.connected === true : row.connected === true;
      return {
        ...row,
        connected: linked,
        accountName: String((live && live.accountName) || row.accountName || ""),
        value: live ? live.value : row.value,
        metric: live ? live.metric : row.metric,
        lastSyncedAt: live ? live.lastSyncedAt : null,
        historical: live ? live.historical === true : false,
        connectionNote: live ? live.connectionNote : null,
        state: linked ? "connected" : "not-connected"
      };
    }));
    setPlatformsLoading(false);
    setError(socialError && !dash ? socialError : "");
  }
  useEffect(() => {
    setInitialLoading(true);
    setPlatformsLoading(true);
    load().catch((err) => { setInitialLoading(false); setPlatformsLoading(false); setError(String(err.message || err)); });
  }, [company]);

  useEffect(() => {
    if ((tab !== "posts" && tab !== "comments" && tab !== "automation") || (!facebookConnected && !instagramConnected) || !company) return;
    let stopped = false;
    let inflight = false;
    async function pollComments() {
      if (stopped || inflight || document.hidden) return;
      inflight = true;
      try {
        const body = await api("/api/social/" + company + "/comments/sync", { method: "POST" });
        if (stopped) return;
        setComments((old) => mergeRows(Array.isArray(body?.comments) ? body.comments : [], old));
      if (body?.authorDiagnostic) setAuthorDiagnostic(body.authorDiagnostic);
        if (body?.authorDiagnostic) setAuthorDiagnostic(body.authorDiagnostic);
        if (Array.isArray(body?.posts)) setPosts((old) => mergeRows(body.posts, old));
        if (typeof body?.pendingComments === "number") setPendingComments(body.pendingComments);
        if (typeof body?.pendingFacebookComments === "number") setPendingFbComments(body.pendingFacebookComments);
        if (typeof body?.pendingInstagramComments === "number") setPendingIgComments(body.pendingInstagramComments);
        setAutoReply(String(body?.autoReply || "not-connected"));
        setAutoReplyEnabled(body?.autoReplyEnabled === true);
      } catch {
        /* the next poll tries again */
      } finally {
        inflight = false;
      }
    }
    pollComments();
    const timer = window.setInterval(pollComments, 30000);
    return () => {
      stopped = true;
      window.clearInterval(timer);
    };
  }, [company, tab, facebookConnected, instagramConnected]);

  useEffect(() => { commentTabRef.current = commentTab; }, [commentTab]);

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

  async function connectPlatform(id: string) {
    if (channelBusy) return;
    setError("");
    setNote("");
    if (id === "telegram") {
      setConnectValue("");
      setConnectForm("telegram");
      return;
    }
    if (isMetaPlatform(id)) {
      setMetaGuide(id);
      return;
    }
    setChannelBusy(id);
    try {
      const started = await api("/api/channels/" + company + "/" + id + "/start");
      if (started.url) {
        window.location.href = started.url;
        return;
      }
      setError("Cannot open the business login.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot connect this channel");
    } finally {
      setChannelBusy("");
    }
  }

  async function submitTelegram(event: FormEvent) {
    event.preventDefault();
    const value = connectValue.trim();
    if (!value || channelBusy) return;
    setChannelBusy("telegram");
    setError("");
    try {
      await api("/api/channels/" + company + "/telegram", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ token: value })
      });
      setConnectForm("");
      setConnectValue("");
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot connect this channel");
    } finally {
      setChannelBusy("");
    }
  }

  async function disconnectPlatform(id: string) {
    if (channelBusy) return;
    const ask = id === "facebook"
      ? (t.disconnectFacebookAsk || "Disconnect Facebook and Instagram together? Both logins will be removed, even if Instagram was connected separately. Historical posts, sessions and leads are kept and labelled last synced.")
      : (t.disconnectAsk || "Disconnect this account? Historical posts, sessions and leads are kept and labelled last synced.");
    if (!window.confirm(ask)) return;
    setChannelBusy(id);
    setError("");
    try {
      await api("/api/channels/" + company + "/" + id, { method: "DELETE" });
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot disconnect this channel");
    } finally {
      setChannelBusy("");
    }
  }

  async function runCommand(event: FormEvent) {
    event.preventDefault();
    const text = commandText.trim();
    if (!text) return;
    setError("");
    if (!action.start("command")) return;
    try {
      const saved = await api("/api/social/" + company + "/command", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text })
      });
      const parts = [saved.note, saved.video && saved.video.note].filter((part) => part);
      setCommandNote(parts.join(" "));
      setCommandText("");
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "That command did not run");
    } finally {
      action.finish();
    }
  }

  async function schedule(event: FormEvent) {
    event.preventDefault();
    if (!scheduleDirty) return;
    setError("");
    if (platform === "INSTAGRAM" && !mediaUrl.trim()) {
      setError(t.igMedia);
      return;
    }
    if (!action.start("schedule")) return;
    try {
      const payload: Record<string, string> = {
        tenantCode: company,
        platform,
        caption,
        campaign,
        locale
      };
      if (mediaUrl.trim()) payload.mediaUrl = mediaUrl.trim();
      if (scheduledAt) payload.scheduledAt = new Date(scheduledAt).toISOString();
      const saved = await api("/api/social/schedule", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      if (saved.status === "NOT_SENT") setNote(t.notSentDetail);
      const initial = scheduleInitial.current;
      setPlatform(initial.platform as typeof platform);
      setScheduleDate(initial.scheduleDate);
      setScheduleTime(initial.scheduleTime);
      setMediaUrl(initial.mediaUrl);
      setLocale(initial.locale);
      setCampaign(initial.campaign);
      setCaption(initial.caption);
      setScheduleOpen(false);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Schedule failed");
    } finally {
      action.finish();
    }
  }

  async function sendOneReply(event: FormEvent) {
    event.preventDefault();
    if (!replyDirty) return;
    if (!action.start("reply")) return;
    setError("");
    try {
      const body = await api("/api/social/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, platform, text: replyText })
      });
      setReply(body.answer || "");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Reply failed");
    } finally {
      action.finish();
    }
  }

  async function enableInstagramFromFacebook() {
    if (!action.start("igFromFb")) return;
    setError("");
    setIgEnableError("");
    setNote("");
    let enabled = false;
    try {
      const body = await api("/api/social/" + company + "/instagram/from-facebook", { method: "POST" });
      enabled = true;
      setInstagramConnected(true);
      await load();
      setInstagramConnected(true);
      setNote((t.instagramEnabledFromFacebook || "Instagram enabled from Facebook Page") + (body?.accountName ? ": " + body.accountName : "") + ". " + (t.instagramSyncStarted || "Instagram posts, comments and DMs are syncing."));
    } catch (err) {
      // Show Meta/backend reason exactly; do not replace it with a generic login prompt.
      setIgEnableError(err instanceof Error ? err.message : String(err || "Instagram enable failed"));
    } finally {
      action.finish();
    }
    if (enabled) {
      // Backend already starts IG sync; refresh comments/posts once the lock is free.
      await syncComments();
    }
  }

  async function syncComments() {
    if (!action.start("syncComments")) return;
    setError("");
    try {
      const body = await api("/api/social/" + company + "/comments/sync", { method: "POST" });
      setComments((old) => mergeRows(Array.isArray(body?.comments) ? body.comments : [], old));
      if (body?.authorDiagnostic) setAuthorDiagnostic(body.authorDiagnostic);
      if (Array.isArray(body?.posts)) setPosts((old) => mergeRows(body.posts, old));
      if (typeof body?.pendingComments === "number") setPendingComments(body.pendingComments);
        if (typeof body?.pendingFacebookComments === "number") setPendingFbComments(body.pendingFacebookComments);
        if (typeof body?.pendingInstagramComments === "number") setPendingIgComments(body.pendingInstagramComments);
      setInstagramConnected(body?.instagramConnected === true);
      setAutoReply(String(body?.autoReply || autoReply));
      setAutoReplyEnabled(body?.autoReplyEnabled === true);
      setFacebookConnected(body?.facebookConnected === true);
      setNote((t.commentsSynced || "Comments synced.") + (body?.synced != null ? " (" + body.synced + ")" : ""));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Sync failed");
    } finally {
      action.finish();
    }
  }

  async function toggleAutoReply() {
    if (!facebookConnected) return;
    if (!action.start("autoReply")) return;
    setError("");
    try {
      const body = await api("/api/social/" + company + "/auto-reply", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ enabled: !autoReplyEnabled })
      });
      setAutoReply(String(body?.autoReply || "off"));
      setAutoReplyEnabled(body?.autoReplyEnabled === true);
      setFacebookConnected(body?.facebookConnected === true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Auto-reply update failed");
    } finally {
      action.finish();
    }
  }

  function openAutoPostSetup() {
    setAutoPostFormContent(autoPostContent);
    setAutoPostFormTime(String(autoPostHour).padStart(2, "0") + ":" + String(autoPostMinute).padStart(2, "0"));
    setAutoPostFormDays(autoPostDays.length > 0 ? [...autoPostDays] : [1, 2, 3, 4, 5, 6, 7]);
    setAutoPostFormError("");
    setAutoPostOpen(true);
  }

  async function saveAutoPostSetup(event: FormEvent) {
    event.preventDefault();
    if (autoPostFormContent.trim() === "") {
      setAutoPostFormError(t.autoPostContentRequired || "Describe the content first, so the AI knows what to post.");
      return;
    }
    if (!/^\d{2}:\d{2}$/.test(autoPostFormTime)) {
      setAutoPostFormError(t.autoPostTimeRequired || "Set a posting time.");
      return;
    }
    if (autoPostFormDays.length === 0) {
      setAutoPostFormError(t.autoPostDaysRequired || "Choose at least one weekday.");
      return;
    }
    if (!action.start("autoPost")) return;
    setError("");
    setAutoPostFormError("");
    try {
      const parts = autoPostFormTime.split(":");
      const body = await api("/api/social/" + company + "/auto-post", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          enabled: true,
          days: [...autoPostFormDays].sort((a, b) => a - b),
          hour: Number(parts[0]),
          minute: Number(parts[1]),
          content: autoPostFormContent.trim()
        })
      });
      applyAutoPostBody(body);
      setAutoPostOpen(false);
    } catch (err) {
      setAutoPostFormError(err instanceof Error ? err.message : "Auto-post update failed");
    } finally {
      action.finish();
    }
  }

  async function turnOffAutoPost() {
    if (!action.start("autoPost")) return;
    setError("");
    try {
      const body = await api("/api/social/" + company + "/auto-post", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ enabled: false })
      });
      applyAutoPostBody(body);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Auto-post update failed");
    } finally {
      action.finish();
    }
  }

  async function toggleAutoPostDay(isoDay: number) {
    if (!facebookConnected || !autoPostEnabled) return;
    if (!action.start("autoPostDay-" + isoDay)) return;
    setError("");
    try {
      const current = new Set(
        (autoPostWeek.filter((d) => d.enabled).map((d) => Number(d.isoDay)) as number[])
      );
      if (current.has(isoDay)) current.delete(isoDay);
      else current.add(isoDay);
      const days = Array.from(current).sort((a, b) => a - b);
      const body = await api("/api/social/" + company + "/auto-post", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ enabled: true, days, hour: autoPostHour })
      });
      applyAutoPostBody(body);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Auto-post day update failed");
    } finally {
      action.finish();
    }
  }

  function applyAutoPostBody(body: any) {
    setAutoPostLive(body?.autoPostLive === true);
    setAutoPostEnabled(body?.autoPostEnabled === true);
    setAutoPostWeek(Array.isArray(body?.autoPostWeek) ? body.autoPostWeek : []);
    setAutoPostHour(typeof body?.autoPostHour === "number" ? body.autoPostHour : 9);
    setAutoPostMinute(typeof body?.autoPostMinute === "number" ? body.autoPostMinute : 0);
    if (typeof body?.autoPostContent === "string") setAutoPostContent(body.autoPostContent);
    if (Array.isArray(body?.autoPostDays) && body.autoPostDays.length > 0) {
      setAutoPostDays(body.autoPostDays.map((d: any) => Number(d)));
    }
    setFacebookConnected(body?.facebookConnected === true);
  }

  // Post pop-out thread: fetch this post's comments + replies already sent.
  // Seed instantly from already-loaded comments, then replace with the
  // per-post fetch (the comments list is paged, so it may not hold them all).
  async function loadPostComments(post: any) {
    if (!post || post.id == null) return;
    setPostCommentsLoading(true);
    setPostCommentsError("");
    try {
      const body = await api("/api/social/" + company + "/posts/" + post.id + "/comments");
      setPostComments(Array.isArray(body?.comments) ? body.comments : []);
    } catch (err) {
      setPostCommentsError(err instanceof Error ? err.message : String(err));
    } finally {
      setPostCommentsLoading(false);
    }
  }

  // Insights load lazily on button click only (Meta call can be slow), so the
  // pop-out itself opens instantly. Cached per post for reopen.
  async function loadPostInsights(post: any) {
    if (!post || post.id == null) return;
    const cached = postInsightsCache.current.get(String(post.id));
    if (cached) {
      setPostInsights(cached);
      return;
    }
    if (post.insightsJson) {
      try { setPostInsights({ available: true, ...JSON.parse(String(post.insightsJson)) }); } catch { /* live fetch below */ }
    }
    setPostInsightsLoading(true);
    setPostInsightsError("");
    try {
      const body = await api("/api/social/" + company + "/posts/" + post.id + "/insights");
      setPostInsights(body || null);
      if (body) postInsightsCache.current.set(String(post.id), body);
    } catch (err) {
      setPostInsightsError(err instanceof Error ? err.message : String(err));
    } finally {
      setPostInsightsLoading(false);
    }
  }

  function togglePostInsights() {
    if (!selectedPost || selectedPost.id == null) return;
    if (postInsightsOpen) {
      setPostInsightsOpen(false);
      return;
    }
    setPostInsightsOpen(true);
    loadPostInsights(selectedPost).catch(() => undefined);
  }

  // Likers are fetched on click only (FB reactions; IG API has no liker list).
  async function toggleLikers() {
    if (!selectedPost || selectedPost.id == null) return;
    if (likersOpen) {
      setLikersOpen(false);
      return;
    }
    setLikersOpen(true);
    if (likersMeta && !likersError) return;
    setLikersLoading(true);
    setLikersError("");
    try {
      const body = await api("/api/social/" + company + "/posts/" + selectedPost.id + "/likers");
      setLikers(Array.isArray(body?.likers) ? body.likers : []);
      setLikersMeta(body || null);
    } catch (err) {
      setLikersError(err instanceof Error ? err.message : String(err));
    } finally {
      setLikersLoading(false);
    }
  }

  useEffect(() => {
    setLikersOpen(false);
    setLikers([]);
    setLikersError("");
    setLikersMeta(null);
    setPostInsights(null);
    setPostInsightsOpen(false);
    setPostInsightsError("");
    if (!selectedPost) {
      setPostComments([]);
      setPostCommentsError("");
      return;
    }
    const seeded = comments.filter((c) => selectedPost.externalPostId
      && String(c.externalPostId || "") === String(selectedPost.externalPostId));
    setPostComments(seeded);
    loadPostComments(selectedPost).catch(() => undefined);
    // Post insights intentionally not fetched here: top-right button loads lazily.
    // Only refetch when a different post opens; comments seed is best-effort.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedPost?.id]);

  async function replyToComment(commentId: number, manualText?: string) {
    if (!action.start("commentReply-" + commentId)) return;
    setError("");
    try {
      await api("/api/social/comments/" + commentId + "/reply", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, text: manualText || undefined })
      });
      setCommentDrafts((d) => ({ ...d, [commentId]: "" }));
      await load();
      if (selectedPost?.id != null) await loadPostComments(selectedPost);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Comment reply failed");
    } finally {
      action.finish();
    }
  }

  function autoReplyBadge() {
    if (autoReply === "live") return { label: t.live || "Live", tone: "border border-gold-500/40 bg-gold-500/10 text-gold-200" };
    if (autoReply === "off") return { label: t.off || "Off", tone: "border border-slate-700 text-slate-400" };
    return { label: t.notConnected || "Not connected", tone: "border border-slate-700 text-slate-400" };
  }

  function platformName(code: string) {
    const match = platforms.find((row) => row.code === code);
    return match ? (platformLabel[match.id] || match.id) : code;
  }

  function postWhen(value: unknown) {
    if (value == null || String(value).trim() === "") return "—";
    const date = new Date(String(value));
    if (Number.isNaN(date.getTime())) return String(value);
    const parts = new Intl.DateTimeFormat("en-CA", {
      timeZone: "Asia/Kuala_Lumpur", year: "numeric", month: "2-digit", day: "2-digit",
      hour: "2-digit", minute: "2-digit", hour12: false
    }).formatToParts(date);
    const get = (k: string) => parts.find((x) => x.type === k)?.value || "";
    return get("year") + "-" + get("month") + "-" + get("day") + " " + get("hour") + ":" + get("minute");
  }

  function externalPostHref(post: any) {
    if (post?.permalink && /^https?:\/\//i.test(String(post.permalink))) return String(post.permalink);
    const id = post?.externalPostId == null ? "" : String(post.externalPostId).trim();
    if (!id) return "";
    if (/^https?:\/\//i.test(id)) return id;
    const platform = String(post?.platform || "").toUpperCase();
    if (platform === "FACEBOOK" || platform === "FACEBOOK_GROUPS") {
      const parts = id.split("_");
      if (parts.length === 2 && parts[0] && parts[1]) {
        return "https://www.facebook.com/" + parts[0] + "/posts/" + parts[1];
      }
      return "https://www.facebook.com/" + encodeURIComponent(id);
    }
    if (platform === "INSTAGRAM") {
      // Numeric media id is not a shortcode; only the stored permalink works.
      return "";
    }
    return "";
  }

  useEffect(() => {
    if (!selectedPost && !replyOpen && !scheduleOpen) return;
    function onKey(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      if (selectedPost) setSelectedPost(null);
      else if (scheduleOpen) setScheduleOpen(false);
      else setReplyOpen(false);
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [selectedPost, replyOpen, scheduleOpen]);

  useEffect(() => {
    if (focusComment == null) return;
    const node = document.getElementById("comment-" + focusComment);
    if (node) node.scrollIntoView({ block: "nearest" });
  }, [focusComment, comments]);

  function actionTime(value: unknown) {
    const ms = Date.parse(value == null ? "" : String(value));
    return Number.isNaN(ms) ? 0 : ms;
  }

  const latestActions = (() => {
    const items: any[] = [];
    posts.forEach((post) => {
      items.push({
        id: "post-" + post.id,
        kind: "post",
        at: post.postedAt || post.scheduledAt || post.createdAt || "",
        title: platformName(post.platform),
        detail: String(post.caption || "").trim() || post.utmCampaign || "—",
        status: String(post.status || ""),
        post
      });
    });
    comments.forEach((row) => {
      const status = String(row.replyStatus || "");
      const hasReply = String(row.replyText || "").trim() !== "" || status === "REPLIED" || status === "FAILED";
      if (row.fromPage || !hasReply) return;
      items.push({
        id: "reply-" + row.id,
        kind: "reply",
        at: row.repliedAt || row.commentedAt || "",
        title: row.authorName || row.authorId || (String(row.platform || "").toUpperCase() === "INSTAGRAM" ? (t.instagramUser || "Instagram user") : (t.facebookUser || "Facebook user")),
        detail: String(row.replyText || row.message || "").trim() || "—",
        status,
        comment: row
      });
    });
    items.sort((a, b) => actionTime(b.at) - actionTime(a.at));
    return items.slice(0, 10);
  })();

  function openActivity(item: any) {
    if (item.kind === "post") {
      setSelectedPost(item.post);
      return;
    }
    setFocusComment(Number(item.comment?.id));
    setScheduleOpen(false);
    setTab("comments");
  }

  const postPlatformOrder = ["FACEBOOK", "INSTAGRAM", "TIKTOK", "XHS", "LINKEDIN", "X", "YOUTUBE_SHORTS", "YOUTUBE", "TELEGRAM", "GOOGLE_BUSINESS", "FACEBOOK_GROUPS", "THREADS"];
  const postPlatformCodes = postPlatformOrder.filter((code) =>
    platforms.some((row) => String(row.code || "").toUpperCase() === code)
    || posts.some((post) => String(post.platform || "").toUpperCase() === code));
  const postPlatformLabel = (code: string) => code === "ALL" ? "All"
    : code === "YOUTUBE_SHORTS" || code === "YOUTUBE" ? "YouTube"
    : code === "GOOGLE_BUSINESS" ? "Google"
    : code === "XHS" ? "XHS"
    : platformName(code);
  const postPlatformColour: Record<string, string> = {
    ALL: "#d8b46a", FACEBOOK: "#1877f2", INSTAGRAM: "#e1306c", TIKTOK: "#25f4ee",
    XHS: "#ff2442", LINKEDIN: "#0a66c2", X: "#e7e9ea", YOUTUBE_SHORTS: "#ff0000",
    YOUTUBE: "#ff0000", TELEGRAM: "#229ed9", GOOGLE_BUSINESS: "#4285f4",
    FACEBOOK_GROUPS: "#1877f2", THREADS: "#e7e9ea"
  };
  const visiblePosts = posts.filter((post) => {
    const code = String(post.platform || "").toUpperCase();
    if (postPlatform !== "ALL" && code !== postPlatform) return false;
    if (postStatus !== "ALL" && String(post.status || "").toUpperCase() !== postStatus) return false;
    const q = postSearch.trim().toLowerCase();
    if (q && !(String(post.caption || "") + " " + String(post.utmCampaign || "") + " " + platformName(code)).toLowerCase().includes(q)) return false;
    return true;
  });
  const loadError = error ? (
    <p className="flex flex-wrap items-center gap-2 text-sm text-red-300">
      {error}
      <button type="button" className="rounded-full border border-red-500/40 px-3 py-1 text-xs font-semibold text-red-200 hover:bg-red-950/40"
        onClick={() => { setInitialLoading(posts.length === 0 && comments.length === 0); setPlatformsLoading(true); load().catch(() => undefined); }}>
        {lang === "zh" ? "重试" : lang === "ms" ? "Cuba lagi" : "Retry"}
      </button>
    </p>
  ) : null;

  return (
    <section className="space-y-6">
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          <h1 className="text-4xl leading-none text-[#f4eee2]">{t.social}</h1>
          <p className="mt-1 max-w-3xl text-sm leading-6 text-slate-400">{t.socialIntro}</p>
        </div>
        {tab === "posts" && (
          <button
            type="button"
            className={"inline-flex shrink-0 items-center rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-4 py-2 text-sm font-medium font-bold text-[#1a1206] "}
            onClick={() => { setReplyOpen(false); setScheduleOpen(true); }}
          >
            {t.schedule || "Schedule post"}
          </button>
        )}
      </header>
      <div className="flex flex-wrap gap-2" role="tablist">
        <button type="button" role="tab" aria-selected={tab === "posts"} className={socialTabClass(tab === "posts")} onClick={() => setTab("posts")}>{t.socialTabPosts || "Posts"}</button>
        <button type="button" role="tab" aria-selected={tab === "comments"} className={socialTabClass(tab === "comments")} onClick={() => setTab("comments")}>
          {t.socialTabComments || "Comments"}
          {pendingComments > 0 && <span className="ml-1.5 rounded-full bg-red-600 px-1.5 py-px text-[10px] font-bold text-white">{pendingComments > 9 ? "9+" : pendingComments}</span>}
        </button>
        <button type="button" role="tab" aria-selected={tab === "automation"} className={socialTabClass(tab === "automation")} onClick={() => setTab("automation")}>
          {t.socialTabAutomation || "Automation"}
          {automationPending > 0 && <span className="ml-1.5 rounded-full bg-red-600 px-1.5 py-px text-[10px] font-bold text-white">{automationPending > 9 ? "9+" : automationPending}</span>}
        </button>
        <button type="button" role="tab" aria-selected={tab === "autopost"} className={socialTabClass(tab === "autopost")} onClick={() => setTab("autopost")}>{t.autoPost || "Auto-post"}</button>
        <button type="button" role="tab" aria-selected={tab === "video"} className={socialTabClass(tab === "video")} onClick={() => setTab("video")}>{t.videoJobs}</button>
        <button type="button" role="tab" aria-selected={tab === "voice"} className={socialTabClass(tab === "voice")} onClick={() => setTab("voice")}>{t.voiceJobs || "Voice jobs"}</button>
      </div>
      {tab === "video" && <MediaJobs kind="video" company={company} t={t} />}
      {tab === "voice" && <MediaJobs kind="voice" company={company} t={t} />}
      {tab === "posts" && (
      <div className="grid items-start gap-6 xl:grid-cols-[minmax(0,1fr)_22rem]">
      <div className="min-w-0 space-y-6">
      <form onSubmit={runCommand} className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-5">
        <h2 className="text-base font-medium text-slate-100">{t.oneCommand || "One command"}</h2>
        <label className="mt-4 block">
          <span className={labelClass}>{t.oneCommand || "One command"}</span>
          <input className={fieldClass} value={commandText} placeholder={t.oneCommandHint || "15s video and post Monday to Wednesday"} onChange={(e) => setCommandText(e.target.value)} />
        </label>
        <div className="mt-4 flex justify-end">
          <button className={"inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-4 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-60 "} type="submit" disabled={commandText.trim() === "" || action.busy !== ""}>
            {action.busy === "command" && <BusySpinner onDark />}
            {action.busy === "command" ? t.actionWorking : (t.oneCommandRun || "Run")}
            {action.busy === "command" && <SavingDots />}
          </button>
        </div>
        {commandNote && <p className="mt-3 text-sm text-slate-400">{commandNote}</p>}
      </form>
      {loadError}
      <section className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-5 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]">
        <div className="flex items-center justify-between gap-3">
          <h2 className="text-base font-medium text-slate-100">{t.posts}</h2>
          {initialLoading && posts.length === 0
            ? <SkeletonBlock className="h-5 w-10" />
            : <span className="rounded-full border border-slate-700 px-2.5 py-0.5 text-xs text-slate-400">{posts.length}{postsTotal > posts.length ? " / " + postsTotal : ""}</span>}
        </div>
        <div className="mt-4 flex flex-wrap gap-1.5" role="tablist" aria-label="Post platform">
          {["ALL", ...postPlatformCodes].map((code) => {
            const count = code === "ALL" ? posts.length
              : posts.filter((post) => String(post.platform || "").toUpperCase() === code).length;
            const on = postPlatform === code;
            return (
              <button key={code} type="button" role="tab" aria-selected={on}
                className={"rounded-full px-3 py-1.5 text-xs font-semibold transition "
                  + (on ? "text-[#1a1206]" : "border border-slate-700 text-slate-300 hover:bg-slate-800")}
                style={on ? { background: postPlatformColour[code] || "#d8b46a" } : { borderColor: (postPlatformColour[code] || "#475569") + "66" }}
                onClick={() => setPostPlatform(code as typeof postPlatform)}>
                <span className="mr-1.5 inline-block h-2 w-2 rounded-full align-middle" style={{ background: on ? "#1a1206" : (postPlatformColour[code] || "#d8b46a") }} />
                {postPlatformLabel(code)} <span className="opacity-75">{count}</span>
              </button>
            );
          })}
        </div>
        <div className="mt-3 flex flex-wrap gap-2">
          <input className={fieldClass + " min-w-48 flex-1"} value={postSearch} placeholder="Search posts"
            onChange={(e) => setPostSearch(e.target.value)} />
          <select className={fieldClass + " w-auto"} value={postStatus} onChange={(e) => setPostStatus(e.target.value)} aria-label="Post status">
            <option value="ALL">All status</option>
            <option value="POSTED">Posted</option>
            <option value="SCHEDULED">Scheduled</option>
            <option value="NOT_SENT">Not sent</option>
            <option value="FAILED">Failed</option>
          </select>
        </div>
        {initialLoading && posts.length === 0 ? (
          <SkeletonRows count={4} className="mt-4" />
        ) : (
        <ul className="mt-4 divide-y divide-slate-800 overflow-hidden rounded-xl border border-slate-800">
          {[...visiblePosts]
            .sort((a, b) => actionTime(b.postedAt || b.scheduledAt || b.createdAt) - actionTime(a.postedAt || a.scheduledAt || a.createdAt))
            .map((post) => {
            const status = String(post.status || "");
            const tone = status === "NOT_SENT"
              ? "bg-amber-950/70 text-amber-200"
              : status === "FAILED"
                ? "bg-red-950/70 text-red-200"
                : status === "POSTED"
                  ? "bg-emerald-950 text-emerald-200"
                  : "bg-teal-950/70 text-teal-200";
            const statusLabel = status === "NOT_SENT" ? t.notSent : (status.toLowerCase() || "—");
            const preview = String(post.caption || "").trim() || post.utmCampaign || "—";
            const href = externalPostHref(post);
            const thumb = post.mediaUrl && /^https?:\/\//i.test(String(post.mediaUrl)) ? String(post.mediaUrl) : "";
            const pendingOnPost = comments.filter((c) => String(c.externalPostId || "") === String(post.externalPostId || "")
              && !c.fromPage && String(c.replyStatus || "PENDING") === "PENDING").length;
            return (
              <li key={post.id} className="bg-[#0b1426]">
                <div className="flex gap-3 px-4 py-3">
                  {(thumb || post.source === "facebook-feed" || post.source === "instagram-media") && (
                    <SafeThumb src={thumb} alt={preview} platform={String(post.platform || "")}
                      className="h-16 w-16 rounded-lg"
                      onClick={thumb ? () => setEnlargedImage(thumb) : undefined} />
                  )}
                  <button
                    type="button"
                    className={"min-w-0 flex-1 text-left transition-colors " + hoverSlate}
                    onClick={() => setSelectedPost(post)}
                  >
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                      <span className="text-sm text-slate-100">{platformName(post.platform)}</span>
                      <span className={"rounded-full px-2 py-0.5 text-[11px] font-medium " + tone}>{statusLabel}</span>
                      {post.source && post.source !== "antcore" && (
                        <span className="rounded-full border border-gold-500/40 px-2 py-0.5 text-[11px] text-gold-200">{post.source}</span>
                      )}
                      <span className="text-xs text-slate-500">{postWhen(post.postedAt || post.scheduledAt)}</span>
                      {typeof post.likeCount === "number" && (
                        <span className="text-xs text-slate-400">♥ {post.likeCount} likes</span>
                      )}
                      {typeof post.commentCount === "number" && (
                        <span className="text-xs text-slate-400">{post.commentCount} comments</span>
                      )}
                      {pendingOnPost > 0 && (
                        <span className="rounded-full bg-red-600 px-2 py-0.5 text-[11px] font-bold text-white">{pendingOnPost} {t.pendingReply || "Pending reply"}</span>
                      )}
                    </div>
                    <div className="mt-1 line-clamp-2 whitespace-pre-wrap text-xs text-slate-400">{preview}</div>
                    {status === "NOT_SENT" && <div className="mt-1 text-xs text-amber-200/90">{t.notSentDetail}</div>}
                    {status !== "NOT_SENT" && post.errorMessage && <div className="mt-1 text-xs text-red-300">{post.errorMessage}</div>}
                  </button>
                  {href && (
                    <a href={href} target="_blank" rel="noreferrer" className="shrink-0 self-start text-xs text-teal-300 hover:underline">↗</a>
                  )}
                </div>
              </li>
            );
          })}
          {visiblePosts.length === 0 && <li className="bg-[#0b1426] px-4 py-6 text-center text-sm text-slate-500">No {postPlatform === "ALL" ? "" : postPlatformLabel(postPlatform) + " "}posts{postSearch || postStatus !== "ALL" ? " match this search/status" : " yet"}.</li>}
        </ul>
        )}
        <div ref={postsSentinelRef} data-page={postsPage} className="py-3 text-center text-xs text-slate-500">
          {loadingMore === "posts" ? (t.loadingMore || "Loading more…") : postsHasMore ? (
            <button type="button" onClick={() => loadMorePosts()} className="rounded-full border border-gold-500/40 px-4 py-1.5 text-xs font-medium text-gold-200 hover:bg-gold-500/10">
              {(t.loadMore || "Load more")} · {posts.length}{postsTotal > posts.length ? " / " + postsTotal : ""}
            </button>
          ) : posts.length > 0 ? (t.noMorePosts || "No more posts") : ""}
          {loadMoreError && loadingMore !== "posts" && <span className="mt-1 block text-red-300">{loadMoreError}</span>}
        </div>
      </section>
      </div>
      <div className="space-y-6">
      <aside className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-4" aria-label={t.latestActions || "Latest 10"}>
        <div className="flex items-center justify-between gap-2">
          <h2 className="text-sm font-medium text-slate-100">{t.latestActions || "Latest 10"}</h2>
          <button type="button" className={"rounded-lg bg-teal-700 px-3 py-1.5 text-xs text-white " + hoverTeal} onClick={() => { setScheduleOpen(false); setReplyOpen(true); }}>
            {t.openReply || "Reply"}
          </button>
        </div>
        {initialLoading && latestActions.length === 0 ? (
          <SkeletonRows count={4} className="mt-3" />
        ) : (
        <ol className="mt-3 max-h-72 space-y-1 overflow-y-auto">
          {latestActions.map((item) => (
            <li key={item.id}>
              <button type="button" className={"flex w-full gap-2 rounded-lg px-2 py-1.5 text-left " + hoverSlate} onClick={() => openActivity(item)}>
                <span className={"mt-0.5 h-fit shrink-0 rounded px-1.5 py-0.5 text-[10px] font-medium " + (item.kind === "reply" ? "bg-teal-950 text-teal-200" : "bg-slate-800 text-slate-300")}>
                  {item.kind === "reply" ? (t.aiReply || "AI reply") : (t.postAction || "Post")}
                </span>
                <span className="min-w-0">
                  <span className="block truncate text-xs text-slate-100">{item.title}</span>
                  <span className="block truncate text-[11px] text-slate-400">{item.detail}</span>
                  <span className="block text-[10px] text-slate-500">{postWhen(item.at)} · {item.status === "NOT_SENT" ? (t.notSent || "Not sent") : (String(item.status || "—").toLowerCase())}</span>
                </span>
              </button>
            </li>
          ))}
          {latestActions.length === 0 && <li className="px-2 py-3 text-xs text-slate-500">{t.latestEmpty || "No posts or AI replies yet."}</li>}
        </ol>
        )}
      </aside>
      <div className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-5 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]">
        <h2 className="text-base font-medium text-slate-100">Platforms</h2>
        {platformsLoading ? (
          <SkeletonRows count={5} className="mt-4" />
        ) : (
        <ul className="mt-4 rounded-xl border border-slate-800">
          {platforms.map((row) => {
            const linked = row.connected === true;
            const detail = linked ? String(row.accountName || "")
              : (t.notConnected || "Not connected")
                + (row.accountName ? " · " + row.accountName : "")
                + (Number(row.value) > 0 ? " · " + row.value + " " + (t.posts || "posts") + " · " + (t.historicalLastSynced || "historical") + (row.lastSyncedAt ? " · " + (t.lastSynced || "last synced") + " " + new Date(row.lastSyncedAt).toLocaleString() : "") : "");
            return (
              <li key={row.id} className={"grid grid-cols-[minmax(0,1fr)_auto_2rem] items-center gap-x-2 border-b border-slate-800 bg-[#0b1426] px-3 py-2.5 last:border-b-0" + (openMenu === row.id ? " relative z-20" : "")}>
                <div className="min-w-0">
                  <div className="truncate text-sm text-slate-100">{platformLabel[row.id] || row.id}</div>
                  <div className={"truncate text-xs " + (linked && detail ? "text-slate-400" : "text-slate-500")}>{detail || "\u00a0"}</div>
                  {row.connectionNote && <div className="text-[11px] leading-4 text-amber-200/90">{row.connectionNote}</div>}
                </div>
                <div>
                  {linked ? (
                    <span className="inline-flex h-8 items-center justify-center gap-1.5 rounded-full border border-gold-500/40 bg-gold-500/10 px-2.5 text-xs font-medium text-gold-200">
                      <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-emerald-400" aria-hidden="true" />
                      {t.connected || "Connected"}
                    </span>
                  ) : allowConnect ? (
                    <button
                      type="button"
                      className={"inline-flex h-8 items-center justify-center rounded-full bg-gold-grad px-3 text-xs font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60"}
                      disabled={channelBusy !== ""}
                      onClick={() => connectPlatform(row.id)}
                    >
                      {channelBusy === row.id ? t.actionWorking : t.connect}
                    </button>
                  ) : (
                    <span className="inline-flex h-8 items-center justify-center text-xs text-slate-500">{t.notConnected}</span>
                  )}
                </div>
                <div className="relative flex justify-center" data-channel-menu>
                  <button
                    type="button"
                    className={"rounded px-1 text-base leading-none text-slate-300 " + hoverSlate}
                    aria-label={platformLabel[row.id] || row.id}
                    aria-haspopup="menu"
                    aria-expanded={openMenu === row.id}
                    onClick={() => setOpenMenu(openMenu === row.id ? "" : row.id)}
                  >
                    ⋮
                  </button>
                  {openMenu === row.id && (
                    <div role="menu" className="absolute right-0 top-full z-20 mt-1 min-w-[9rem] rounded-lg border border-slate-700 bg-[#0b1426] py-1 shadow-xl">
                      <button
                        type="button"
                        role="menuitem"
                        className={"block w-full px-3 py-1.5 text-left text-xs disabled:cursor-not-allowed disabled:text-slate-500 disabled:opacity-60 " + (linked && allowConnect ? "text-red-300 hover:bg-slate-800" : "")}
                        disabled={!linked || !allowConnect || channelBusy !== ""}
                        onClick={() => {
                          if (!linked || !allowConnect) return;
                          setOpenMenu("");
                          disconnectPlatform(row.id);
                        }}
                      >
                        {channelBusy === row.id ? t.actionWorking : (t.disconnect || "Disconnect")}
                      </button>
                    </div>
                  )}
                </div>
                {showEnableInstagramFromFacebook({ platformId: row.id, instagramConnected: linked, facebookConnected: facebookPlatformConnected, allowConnect }) && (
                  <div className="col-span-3 pb-1 pt-1">
                    <button
                      type="button"
                      className="flex w-full items-center justify-center gap-2 rounded-full bg-pink-700 px-3 py-2 text-xs font-bold text-white shadow hover:bg-pink-600 disabled:opacity-60"
                      disabled={action.busy !== "" || channelBusy !== ""}
                      onClick={enableInstagramFromFacebook}
                    >
                      {action.busy === "igFromFb" && <BusySpinner onDark />}
                      {action.busy === "igFromFb" ? t.actionWorking : (t.enableInstagramFromFacebook || "Enable Instagram from Facebook Page")}
                    </button>
                    <p className="mt-1.5 text-center text-[11px] leading-4 text-slate-400">
                      {t.enableInstagramFromFacebookHint || "Uses the Instagram account already linked to your connected Facebook Page — no Instagram login or 2FA."}
                    </p>
                  </div>
                )}
              </li>
            );
          })}
        </ul>
        )}
        {igEnableError && <p className="mt-3 rounded-lg border border-red-500/40 bg-red-950/40 px-3 py-2 text-sm leading-5 text-red-200">{igEnableError}</p>}
        {note && <p className="mt-3 text-sm text-slate-300">{note}</p>}
      </div>
      </div>
      </div>
      )}
      {tab === "comments" && (
      <div className="space-y-6">
      {loadError}
      {note && <p className="text-sm text-slate-300">{note}</p>}
      <section className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-5 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-base font-medium text-slate-100">{t.pageComments || "Page comments"}</h2>
          <div className="flex items-center gap-2">
            {pendingComments > 0 && (
              <span className="rounded-full bg-red-600 px-2.5 py-0.5 text-xs font-bold text-white">
                {pendingComments > 10 ? "10+" : pendingComments} {t.pendingReply || "Pending reply"}
              </span>
            )}
            {initialLoading && comments.length === 0
              ? <SkeletonBlock className="h-5 w-10" />
              : <span className="rounded-full border border-slate-700 px-2.5 py-0.5 text-xs text-slate-400">{comments.length}{commentsTotal > comments.length ? " / " + commentsTotal : ""}</span>}
            <button
              type="button"
              className={"inline-flex items-center gap-2 rounded-full border border-slate-700 px-3.5 py-1.5 text-xs font-semibold text-slate-200 disabled:opacity-60 " + hoverSlateMid}
              onClick={() => { setScheduleOpen(false); setReplyOpen(true); }}
            >
              {t.autoReply || "AI auto-reply"}
            </button>
            <button
              type="button"
              className={"inline-flex items-center gap-2 rounded-full bg-gold-grad px-3.5 py-1.5 text-xs font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60"}
              disabled={action.busy !== ""}
              onClick={() => syncComments()}
            >
              {action.busy === "syncComments" && <BusySpinner onDark />}
              {action.busy === "syncComments" ? t.actionWorking : (t.refreshFeed || "Refresh posts & comments")}
            </button>
          </div>
        </div>
        <p className="mt-1 text-xs text-slate-500">{t.realFeedNote || "Real Facebook Page posts + Instagram media (when connected). Pending comments first, like Business Suite."}</p>
        {authorDiagnostic && Number(authorDiagnostic.stillAnonymous || 0) > 0 && authorDiagnostic.reason && (
          <p className="mt-2 rounded-lg border border-amber-500/40 bg-amber-950/40 px-3 py-2 text-xs text-amber-100">
            {String(authorDiagnostic.reason)}
            {authorDiagnostic.lastError ? " (" + String(authorDiagnostic.lastError) + ")" : ""}
          </p>
        )}
        {!initialLoading && !instagramConnected && (
          <div className="mt-2 flex flex-wrap items-center gap-2">
            <p className="text-xs text-amber-200/90">{t.igConnectForComments || "Connect Instagram to fetch its posts and comments here."}</p>
            <button
              type="button"
              className="inline-flex items-center gap-2 rounded-full bg-pink-700 px-3 py-1.5 text-xs font-bold text-white disabled:opacity-60"
              disabled={action.busy !== ""}
              onClick={enableInstagramFromFacebook}
            >
              {action.busy === "igFromFb" && <BusySpinner onDark />}
              {t.enableInstagramFromFacebook || "Enable Instagram from Facebook Page"}
            </button>
            {igEnableError && <p className="w-full rounded-lg border border-red-500/40 bg-red-950/40 px-3 py-2 text-sm leading-5 text-red-200">{igEnableError}</p>}
          </div>
        )}
        <div className="mt-3 flex flex-wrap gap-1.5">
          {[
            { id: "All", label: t.allMessages || "All", pending: pendingComments },
            { id: "FACEBOOK", label: t.facebookComments || "Facebook comments", pending: pendingFbComments },
            { id: "INSTAGRAM", label: t.instagramComments || "Instagram comments", pending: pendingIgComments }
          ].map((chip) => (
            <button key={chip.id} type="button" onClick={() => {
                  setCommentTab(chip.id as typeof commentTab);
                  const platform = chip.id === "All" ? "" : "&platform=" + chip.id;
                  api("/api/social/" + company + "/comments?page=0&size=20" + platform)
                    .then((body: any) => {
                      setComments(Array.isArray(body?.comments) ? body.comments : []);
                      commentsPageRef.current = 0; setCommentsPage(0);
                      commentsHasMoreRef.current = body?.hasMore === true; setCommentsHasMore(commentsHasMoreRef.current);
                      if (typeof body?.total === "number") setCommentsTotal(body.total);
                    }).catch(() => {});
                }}
              className={"inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-semibold " + (commentTab === chip.id ? "border-[#d8b46a] bg-gold-grad text-[#1a1206] shadow-gold" : "border-[rgba(216,180,106,.3)] text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]")}>
              {chip.label}
              {chip.pending > 0 && <span className="rounded-full bg-red-600 px-1.5 py-px text-[10px] font-bold text-white">{chip.pending > 9 ? "9+" : chip.pending}</span>}
            </button>
          ))}
        </div>
        {initialLoading && comments.length === 0 ? (
          <SkeletonRows count={4} className="mt-4" />
        ) : (() => {
          const isPending = (row: any) => !row.fromPage && (String(row.replyStatus || "PENDING") === "PENDING" || String(row.replyStatus || "") === "FAILED");
          const inTab = (row: any) => commentTab === "All"
            || String(row.platform || "FACEBOOK").toUpperCase() === commentTab;
          const trulyEmpty = (row: any) => !String(row.authorName || "").trim() && !String(row.authorId || "").trim() && !String(row.message || "").trim() && !String(row.attachmentUrl || "").trim();
          const pending = comments.filter((row) => inTab(row) && isPending(row) && !trulyEmpty(row));
          const done = comments.filter((row) => inTab(row) && !isPending(row) && !trulyEmpty(row));
          const renderRow = (row: any) => {
            const status = String(row.replyStatus || "PENDING");
            const tone = status === "REPLIED"
              ? "bg-emerald-950 text-emerald-200"
              : status === "FAILED"
                ? "bg-red-950/70 text-red-200"
                : status === "SKIPPED"
                  ? "bg-slate-800 text-slate-400"
                  : "bg-amber-950/80 text-amber-200";
            const busyKey = "commentReply-" + row.id;
            const plat = String(row.platform || "FACEBOOK").toUpperCase();
            const draft = commentDrafts[Number(row.id)] || "";
            return (
              <li key={row.id} id={"comment-" + row.id} className={"bg-[#0b1426] px-4 py-3" + (focusComment === Number(row.id) ? " ring-1 ring-inset ring-teal-500" : "") + (isPending(row) ? " border-l-2 border-l-amber-400" : "")}>
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                  <span className={"rounded-full px-2 py-0.5 text-[11px] font-bold " + (plat === "INSTAGRAM" ? "bg-pink-950 text-pink-200" : "bg-blue-950 text-blue-200")}>
                    {plat === "INSTAGRAM" ? "Instagram" : "Facebook"}
                  </span>
                  {row.authorAvatarUrl && /^https?:\/\//i.test(String(row.authorAvatarUrl)) && (
                    <img src={String(row.authorAvatarUrl)} alt="" referrerPolicy="no-referrer"
                      className="h-7 w-7 rounded-full object-cover" loading="lazy"
                      onError={(e) => { (e.currentTarget as HTMLImageElement).style.display = "none"; }} />
                  )}
                  <span className="text-sm text-slate-100">{row.authorName || row.authorId || (plat === "INSTAGRAM" ? (t.instagramUser || "Instagram user") : (t.facebookUser || "Facebook user"))}</span>
                  <span className={"rounded-full px-2 py-0.5 text-[11px] font-medium " + tone}>{status.toLowerCase()}</span>
                  <span className="text-xs text-slate-500">{postWhen(row.commentedAt)}</span>
                </div>
                {row.attachmentUrl && /^https?:\/\//i.test(String(row.attachmentUrl)) ? (
                  <div className="mt-2 flex items-start gap-3">
                    <SafeThumb src={String(row.attachmentUrl)} alt={String(row.message || "[Sticker]")}
                      platform={plat} className="h-24 w-24 rounded-xl bg-[#0b1220]"
                      onClick={() => setEnlargedImage(String(row.attachmentUrl))} />
                    {!/^\[(Sticker|Photo attachment|GIF attachment|Attachment)\]/.test(String(row.message || "")) && (
                      <p className="text-sm leading-6 text-slate-300">{row.message}</p>
                    )}
                  </div>
                ) : (
                  <p className="mt-1 text-sm leading-6 text-slate-300">{row.message || t.attachmentOnlyComment || "[Attachment]"}</p>
                )}
                {row.replyText && <p className="mt-1 text-xs leading-5 text-teal-200/90">{t.replyLabel || "Reply"}: {row.replyText}</p>}
                {row.errorMessage && <p className="mt-1 text-xs text-red-300">{row.errorMessage}</p>}
                {isPending(row) && (
                  <div className="mt-2 flex flex-wrap items-center gap-2">
                    <input
                      className="min-w-[220px] flex-1 rounded-lg border border-slate-800 bg-[#0b1220] px-3 py-1.5 text-sm text-slate-100 outline-none placeholder:text-slate-500 focus:border-teal-700"
                      placeholder={t.commentReplyPlaceholder || "Write a reply…"}
                      value={draft}
                      onChange={(e) => setCommentDrafts((d) => ({ ...d, [Number(row.id)]: e.target.value }))}
                      onKeyDown={(e) => { if (e.key === "Enter" && draft.trim()) replyToComment(Number(row.id), draft.trim()); }}
                    />
                    <button
                      type="button"
                      className={"inline-flex items-center gap-2 rounded-lg bg-gold-grad px-3 py-1.5 text-xs font-bold text-[#1a1206] disabled:opacity-60"}
                      disabled={action.busy !== "" || !draft.trim()}
                      onClick={() => replyToComment(Number(row.id), draft.trim())}
                    >
                      {action.busy === busyKey && <BusySpinner onDark />}
                      {t.sendReply || "Send reply"}
                    </button>
                    <button
                      type="button"
                      className={"inline-flex items-center gap-2 rounded-lg bg-teal-700 px-3 py-1.5 text-xs text-white disabled:opacity-60 " + hoverTeal}
                      disabled={action.busy !== ""}
                      onClick={() => replyToComment(Number(row.id))}
                    >
                      {action.busy === busyKey && <BusySpinner onDark />}
                      {action.busy === busyKey ? t.actionWorking : (t.aiReply || "AI reply")}
                    </button>
                  </div>
                )}
              </li>
            );
          };
          return (
            <>
              <h3 className="mt-4 text-xs font-bold uppercase tracking-[0.14em] text-amber-200">
                {t.pendingReply || "Pending reply"} · {pending.length}
              </h3>
              <ul className="mt-2 divide-y divide-slate-800 overflow-hidden rounded-xl border border-slate-800">
                {pending.map(renderRow)}
                {pending.length === 0 && (
                  <li className="bg-[#0b1426] px-4 py-4 text-center text-sm text-slate-500">
                    {facebookConnected || instagramConnected ? (t.commentsEmpty || "No comments synced yet.") : (t.autoReplyOff || "Auto-reply is not connected.")}
                  </li>
                )}
              </ul>
              {done.length > 0 && (
                <>
                  <h3 className="mt-5 text-xs font-bold uppercase tracking-[0.14em] text-slate-500">
                    {t.repliedSkipped || "Replied / skipped"} · {done.length}
                  </h3>
                  <ul className="mt-2 divide-y divide-slate-800 overflow-hidden rounded-xl border border-slate-800">
                    {done.map(renderRow)}
                  </ul>
                </>
              )}
            </>
          );
        })()}
        <div ref={commentsSentinelRef} data-page={commentsPage} className="py-3 text-center text-xs text-slate-500">
          {loadingMore === "comments" ? (t.loadingMore || "Loading more…") : commentsHasMore ? (
            <button type="button" onClick={() => loadMoreComments()} className="rounded-full border border-gold-500/40 px-4 py-1.5 text-xs font-medium text-gold-200 hover:bg-gold-500/10">
              {(t.loadMore || "Load more")} · {comments.length}{commentsTotal > comments.length ? " / " + commentsTotal : ""}
            </button>
          ) : comments.length > 0 ? (t.noMoreComments || "No more comments") : ""}
          {loadMoreError && loadingMore !== "comments" && <span className="mt-1 block text-red-300">{loadMoreError}</span>}
        </div>
      </section>
      </div>
      )}
      {tab === "automation" && (
        <SocialAutomation
          company={company}
          lang={lang}
          posts={posts}
          facebookConnected={facebookConnected}
          instagramConnected={instagramConnected}
          onChanged={() => { load().catch(() => undefined); }}
        />
      )}
      {tab === "autopost" && (
      <div className="space-y-6">
      {loadError}
      <section className="rounded-2xl border border-slate-800 bg-[#0f1a31] p-5 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]">
          <div className="flex items-start justify-between gap-3">
            <h2 className="text-base font-medium text-slate-100">{t.autoPost}</h2>
            {initialLoading && autoPostWeek.length === 0 && !autoPostEnabled
              ? <SkeletonBlock className="h-5 w-16 shrink-0" />
              : (
                <span className={"shrink-0 rounded-full px-2.5 py-0.5 text-[11px] " + (autoPostLive ? "border border-gold-500/40 bg-gold-500/10 text-gold-200" : "border border-slate-700 text-slate-400")}>
                  {autoPostLive ? (t.live || "Live") : (t.inactive || "Inactive")}
                </span>
              )}
          </div>
          {initialLoading && autoPostWeek.length === 0 && !autoPostEnabled ? (
            <SkeletonRows count={3} className="mt-4" />
          ) : (
          <>
          <p className="mt-2 text-sm leading-6 text-slate-400">
            {facebookConnected
              ? (t.autoPostReady || "When live, antcore schedules one AI Facebook post on selected weekdays (Asia/Kuala_Lumpur). Uses the Page token from Facebook Connect.")
              : (t.autoPostConnectFirst || "Connect your Facebook Page first, then turn on auto-post.")}
          </p>
          {(autoPostEnabled || autoPostContent.trim() !== "") && (
            <div className="mt-3 rounded-xl border border-slate-800 bg-[#0b1426] px-4 py-3 text-sm text-slate-300">
              <div>
                {autoPostDays.slice().sort((a, b) => a - b).map((d) => days[d - 1]).join(" · ")}
                {" — " + String(autoPostHour).padStart(2, "0") + ":" + String(autoPostMinute).padStart(2, "0") + " MYT"}
              </div>
              {autoPostContent.trim() !== "" && (
                <p className="mt-1 line-clamp-2 text-slate-400">{autoPostContent}</p>
              )}
            </div>
          )}
          <div className="mt-4 flex flex-wrap items-center gap-2">
            <button
              type="button"
              className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60"
              disabled={!facebookConnected || action.busy !== ""}
              onClick={() => openAutoPostSetup()}
            >
              {autoPostEnabled
                ? (t.editAutoPostSettings || "Edit settings")
                : (t.turnOnAutoPost || "Turn on auto-post")}
            </button>
            {autoPostEnabled && (
              <button
                type="button"
                className={"inline-flex items-center gap-2 rounded-full border border-slate-700 px-4 py-2 text-sm text-slate-200 disabled:opacity-60 " + hoverSlateMid}
                disabled={action.busy !== ""}
                onClick={() => turnOffAutoPost()}
              >
                {action.busy === "autoPost" && <BusySpinner onDark />}
                {action.busy === "autoPost" ? t.actionWorking : (t.turnOffAutoPost || "Turn off auto-post")}
              </button>
            )}
          </div>
          <div className="mt-4 grid grid-cols-7 overflow-hidden rounded-xl border border-slate-800">
            {days.map((day, index) => {
              const isoDay = index + 1;
              const cell = autoPostWeek.find((row) => Number(row.isoDay) === isoDay) || {};
              const on = (cell.selected ?? cell.enabled) === true;
              const hasPost = cell.hasPost === true;
              return (
                <button
                  key={day}
                  type="button"
                  className={"border-r border-slate-800 bg-[#0b1426] px-1 py-3 text-center last:border-r-0 disabled:opacity-60 " + (autoPostEnabled && facebookConnected ? hoverSlate : "")}
                  disabled={!autoPostEnabled || !facebookConnected || action.busy !== ""}
                  onClick={() => toggleAutoPostDay(isoDay)}
                >
                  <div className="text-[11px] font-medium uppercase tracking-wide text-slate-300">{day}</div>
                  <div className={"mx-auto mt-2 h-1.5 w-1.5 rounded-full " + (on ? (hasPost ? "bg-emerald-400" : "bg-teal-400") : "bg-slate-600")} />
                  <div className={"mt-2 text-[10px] " + (on ? "text-teal-300" : "text-slate-500")}>
                    {on && autoPostEnabled ? (hasPost ? (t.posted || "posted") : (t.live || "Live")) : on ? (t.selected || "Selected") : (t.inactive || "Inactive")}
                  </div>
                </button>
              );
            })}
          </div>
          </>
          )}
      </section>
      </div>
      )}
      {enlargedImage && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-slate-950/85 p-6"
          onClick={() => setEnlargedImage("")} role="dialog" aria-modal="true" aria-label="Enlarged image">
          <button type="button" aria-label={t.close || "Close"}
            className="absolute right-5 top-5 rounded-full bg-slate-800 px-3 py-1 text-lg text-slate-100"
            onClick={() => setEnlargedImage("")}>×</button>
          <img src={enlargedImage} alt="" referrerPolicy="no-referrer"
            className="max-h-[86vh] max-w-[92vw] rounded-2xl object-contain"
            onClick={(e) => e.stopPropagation()} onError={() => setEnlargedImage("")} />
        </div>
      )}
      {autoPostOpen && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setAutoPostOpen(false)}
        >
          <form
            onSubmit={saveAutoPostSetup}
            role="dialog"
            aria-modal="true"
            aria-labelledby="social-auto-post-title"
            className="flex max-h-[min(42rem,86vh)] w-full max-w-xl flex-col overflow-hidden rounded-2xl border border-gold-500/30 bg-[#0f1a31] shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-center justify-between gap-3 border-b border-slate-800 px-4 py-3">
              <h2 id="social-auto-post-title" className="text-base font-medium text-slate-100">
                {autoPostEnabled ? (t.editAutoPostSettings || "Edit settings") : (t.turnOnAutoPost || "Turn on auto-post")}
              </h2>
              <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate} aria-label={t.close || "Close"} onClick={() => setAutoPostOpen(false)}>×</button>
            </div>
            <div className="overflow-y-auto px-4 py-4">
              <label className="block">
                <span className={labelClass}>{t.autoPostContentLabel || "Describe the content"}</span>
                <textarea
                  className={fieldClass + " min-h-[7.5rem] resize-y"}
                  value={autoPostFormContent}
                  placeholder={t.autoPostContentHint || "e.g. Promote our lunch set and new menu, warm friendly tone, in English and Chinese. Mention WhatsApp booking."}
                  onChange={(e) => setAutoPostFormContent(e.target.value)}
                />
              </label>
              <div className="mt-4 grid gap-4 sm:grid-cols-2">
                <label className="block">
                  <span className={labelClass}>{(t.autoPostTimeLabel || "Posting time") + " (Asia/Kuala_Lumpur)"}</span>
                  <input className={fieldClass} type="time" value={autoPostFormTime} onChange={(e) => setAutoPostFormTime(e.target.value)} />
                </label>
                <div>
                  <span className={labelClass}>{t.autoPostDaysLabel || "Weekdays"}</span>
                  <div className="flex flex-wrap gap-1.5">
                    {days.map((day, index) => {
                      const isoDay = index + 1;
                      const on = autoPostFormDays.indexOf(isoDay) >= 0;
                      return (
                        <button
                          key={day}
                          type="button"
                          aria-pressed={on}
                          className={"rounded-full px-3 py-1.5 text-xs font-medium transition " + (on ? "bg-gold-grad text-[#1a1206] shadow-gold" : "border border-slate-700 text-slate-300 " + hoverSlate)}
                          onClick={() => setAutoPostFormDays(on ? autoPostFormDays.filter((d) => d !== isoDay) : [...autoPostFormDays, isoDay])}
                        >
                          {day}
                        </button>
                      );
                    })}
                  </div>
                </div>
              </div>
              {autoPostFormError && <p className="mt-3 text-sm text-red-300">{autoPostFormError}</p>}
              <div className="mt-5 flex flex-wrap justify-end gap-2">
                <button
                  type="button"
                  className={"rounded-full border border-slate-700 px-4 py-2 text-sm text-slate-200 " + hoverSlateMid}
                  onClick={() => setAutoPostOpen(false)}
                >
                  {t.cancel || "Cancel"}
                </button>
                <button
                  className="inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60"
                  type="submit"
                  disabled={action.busy !== ""}
                >
                  {action.busy === "autoPost" && <BusySpinner onDark />}
                  {action.busy === "autoPost"
                    ? t.actionWorking
                    : autoPostEnabled
                      ? (t.save || "Save")
                      : (t.turnOnAutoPost || "Turn on auto-post")}
                  {action.busy === "autoPost" && <SavingDots />}
                </button>
              </div>
              {action.busy === "autoPost" && <BusyLine label={t.actionWorking} />}
            </div>
          </form>
        </div>
      )}
      {scheduleOpen && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setScheduleOpen(false)}
        >
        <form
          onSubmit={schedule}
          role="dialog"
          aria-modal="true"
          aria-labelledby="social-schedule-title"
          className="flex max-h-[min(40rem,78vh)] w-full max-w-xl flex-col overflow-hidden rounded-2xl border border-slate-700 bg-[#0f1a31] shadow-2xl"
          onClick={(event) => event.stopPropagation()}
        >
          <div className="flex items-center justify-between gap-3 border-b border-slate-800 px-4 py-3">
            <h2 id="social-schedule-title" className="text-base font-medium text-slate-100">{t.schedule || "Schedule post"}</h2>
            <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate} aria-label={t.close || "Close"} onClick={() => setScheduleOpen(false)}>×</button>
          </div>
          <div className="overflow-y-auto px-4 py-4">
            <div className="grid gap-4 sm:grid-cols-2">
              <label className="block">
                <span className={labelClass}>Platforms</span>
                <select className={fieldClass} value={platform} onChange={(e) => setPlatform(e.target.value as typeof platform)}>
                  {platforms.filter((row) => row.schedulable !== false && row.code).map((row) => (
                    <option key={row.code} value={row.code}>{platformLabel[row.id] || row.id}</option>
                  ))}
                </select>
              </label>
              <label className="block">
                <span className={labelClass}>EN / BM / ZH</span>
                <select className={fieldClass} value={locale} onChange={(e) => setLocale(e.target.value)}>
                  <option value="en">EN</option>
                  <option value="ms">BM</option>
                  <option value="zh">ZH</option>
                </select>
              </label>
              <label className="block">
                <span className={labelClass}>{t.when} · {lang === "ms" ? "Tarikh" : lang === "zh" ? "日期" : "Date"}</span>
                <input className={fieldClass} type="date" value={scheduleDate} min={new Date().toISOString().slice(0, 10)} onChange={(e) => setScheduleDate(e.target.value)} />
              </label>
              <label className="block">
                <span className={labelClass}>{lang === "ms" ? "Masa" : lang === "zh" ? "时间" : "Time"}</span>
                <input className={fieldClass} type="time" value={scheduleTime} onChange={(e) => setScheduleTime(e.target.value)} />
              </label>
              <label className="block sm:col-span-2">
                <span className={labelClass}>{t.media}{platform === "INSTAGRAM" ? " *" : ""}</span>
                <input className={fieldClass} placeholder="https://" value={mediaUrl} onChange={(e) => setMediaUrl(e.target.value)} />
              </label>
              <div className="sm:col-span-2">
                <ImageStudio company={company} surface="SOCIAL" onApprove={(url) => setMediaUrl(url)} />
              </div>
              <label className="block sm:col-span-2">
                <span className={labelClass}>{t.campaign}</span>
                <input className={fieldClass} value={campaign} onChange={(e) => setCampaign(e.target.value)} />
              </label>
              <label className="block sm:col-span-2">
                <span className={labelClass}>{t.caption}</span>
                <textarea className={fieldClass + " min-h-[7.5rem] resize-y"} value={caption} onChange={(e) => setCaption(e.target.value)} />
              </label>
            </div>
            {error && <p className="mt-3 text-sm text-red-300">{error}</p>}
            <div className="mt-5 flex justify-end">
              <button className={"inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-4 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-60 "} type="submit" disabled={!scheduleDirty || action.busy !== ""}>
                {action.busy === "schedule" && <BusySpinner onDark />}
                {action.busy === "schedule" ? t.actionWorking : t.schedule}
                {action.busy === "schedule" && <SavingDots />}
              </button>
            </div>
            {action.busy === "schedule" && <BusyLine label={t.actionWorking} />}
          </div>
        </form>
        </div>
      )}
      {replyOpen && (
        <div
          role="dialog"
          aria-modal="false"
          aria-labelledby="social-reply-title"
          className="fixed bottom-4 right-4 z-50 flex max-h-[min(36rem,62vh)] w-[min(32rem,calc(100vw-2rem))] flex-col overflow-hidden rounded-2xl border border-slate-700 bg-[#0f1a31] shadow-[0_24px_80px_-24px_rgba(0,0,0,0.85)]"
        >
        <div className="flex items-center justify-between gap-3 border-b border-slate-800 px-4 py-3">
          <h2 id="social-reply-title" className="text-base font-medium text-slate-100">{t.autoReply}</h2>
          <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate} aria-label={t.close || "Close"} onClick={() => setReplyOpen(false)}>×</button>
        </div>
        <div className="overflow-y-auto px-4 py-4">
        <section>
          <div className="flex justify-end">
            <span className={"shrink-0 rounded-full px-2.5 py-0.5 text-[11px] " + autoReplyBadge().tone}>{autoReplyBadge().label}</span>
          </div>
          <p className="mt-2 text-sm leading-6 text-slate-400">
            {facebookConnected
              ? (t.autoReplyReady || "Pull Page comments and reply with the company AI. Uses the Page token from Facebook Connect.")
              : (t.autoReplyOff || "Auto-reply is not connected.")}
          </p>
          <div className="mt-4 flex flex-wrap gap-2">
            <button
              type="button"
              className={"inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-slate-800 px-3 py-2 text-sm text-slate-100 disabled:opacity-60 " + hoverSlateMid}
              disabled={!facebookConnected || action.busy !== ""}
              onClick={() => syncComments()}
            >
              {action.busy === "syncComments" && <BusySpinner onDark />}
              {action.busy === "syncComments" ? t.actionWorking : (t.syncComments || "Sync comments")}
            </button>
            <button
              type="button"
              className={"inline-flex items-center gap-2 rounded-lg px-3 py-2 text-sm text-white disabled:opacity-60 " + (autoReplyEnabled ? "bg-slate-700 " + hoverSlateMid : "bg-teal-600 " + hoverTeal)}
              disabled={!facebookConnected || action.busy !== ""}
              onClick={() => toggleAutoReply()}
            >
              {action.busy === "autoReply" && <BusySpinner onDark />}
              {action.busy === "autoReply"
                ? t.actionWorking
                : autoReplyEnabled
                  ? (t.turnOffAutoReply || "Turn off auto-reply")
                  : (t.turnOnAutoReply || "Turn on auto-reply")}
            </button>
          </div>
          <form className="mt-5 border-t border-slate-800 pt-4" onSubmit={sendOneReply}>
            <p className="text-sm text-slate-500">{t.oneReply}</p>
            <label className="mt-3 block">
              <span className={labelClass}>{t.draftComment || "Draft a reply"}</span>
              <textarea className={fieldClass + " min-h-[5.5rem] resize-y"} value={replyText} onChange={(e) => setReplyText(e.target.value)} />
            </label>
            <div className="mt-3 flex justify-end">
              <button className={"inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-slate-800 px-4 py-2 text-sm text-slate-100 disabled:opacity-60 " + hoverSlateMid} type="submit" disabled={!replyDirty || action.busy !== ""}>
                {action.busy === "reply" && <BusySpinner onDark />}
                {action.busy === "reply" ? t.actionWorking : t.send}
                {action.busy === "reply" && <SavingDots />}
              </button>
            </div>
            {action.busy === "reply" && <BusyLine label={t.actionWorking} />}
            {reply && <p className="mt-3 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card px-4 py-3 text-sm leading-6 text-slate-200">{reply}</p>}
          </form>
        </section>
        </div>
        </div>
      )}
      {selectedPost && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setSelectedPost(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="social-post-detail-title"
            className="mt-16 w-full max-w-2xl rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 id="social-post-detail-title" className="text-lg text-slate-100">
                  {t.postDetail || "Post detail"}
                </h3>
                <p className="mt-1 text-xs text-slate-500">
                  {platformName(selectedPost.platform)
                    + " · "
                    + (String(selectedPost.status || "").toLowerCase() || "—")}
                </p>
              </div>
              <div className="flex shrink-0 items-center gap-2">
                <button
                  type="button"
                  onClick={() => togglePostInsights()}
                  aria-expanded={postInsightsOpen}
                  className="inline-flex items-center gap-1.5 rounded-full border border-[rgba(216,180,106,.55)] px-3 py-1.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]"
                >
                  {postInsightsLoading && <BusySpinner onDark />}
                  {lang === "zh" ? "帖子数据" : lang === "ms" ? "Insights pos" : "Post insights"}
                  <span aria-hidden="true">{postInsightsOpen ? "▴" : "▾"}</span>
                </button>
                <button
                  type="button"
                  className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate}
                  aria-label={t.close || "Close"}
                  onClick={() => setSelectedPost(null)}
                >
                  ×
                </button>
              </div>
            </div>
            <dl className="mt-4 space-y-3 text-sm">
              <div>
                <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.campaign || "Campaign"}</dt>
                <dd className="mt-1 text-slate-200">{selectedPost.utmCampaign || "—"}</dd>
              </div>
              <div>
                <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.caption || "Caption"}</dt>
                <dd className="mt-1 whitespace-pre-wrap text-slate-100">{selectedPost.caption || "—"}</dd>
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <div>
                  <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.when || "Scheduled time"}</dt>
                  <dd className="mt-1 text-slate-200">{postWhen(selectedPost.scheduledAt)}</dd>
                </div>
                <div>
                  <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.postedAt || "Posted at"}</dt>
                  <dd className="mt-1 text-slate-200">{postWhen(selectedPost.postedAt)}</dd>
                </div>
              </div>
              {selectedPost.ctaWhatsappLink && (
                <div>
                  <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.whatsappCta || "WhatsApp link"}</dt>
                  <dd className="mt-1 break-all text-slate-200">
                    <a className="text-teal-300 underline decoration-teal-700/60 hover:text-teal-200" href={String(selectedPost.ctaWhatsappLink)} target="_blank" rel="noreferrer">
                      {selectedPost.ctaWhatsappLink}
                    </a>
                  </dd>
                </div>
              )}
              {selectedPost.errorMessage && (
                <div>
                  <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.postError || "Error"}</dt>
                  <dd className="mt-1 whitespace-pre-wrap text-red-300">{selectedPost.errorMessage}</dd>
                </div>
              )}
              <div className="grid gap-3 sm:grid-cols-2">
                <div>
                  <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.postLocale || "Locale"}</dt>
                  <dd className="mt-1 text-slate-200">{selectedPost.locale || "—"}</dd>
                </div>
                <div>
                  <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{t.createdAt || "Created"}</dt>
                  <dd className="mt-1 text-slate-200">{postWhen(selectedPost.createdAt)}</dd>
                </div>
              </div>
            </dl>
            {(selectedPost.mediaUrl || externalPostHref(selectedPost)) && (
              <div className="mt-4 flex flex-wrap gap-2">
                {selectedPost.mediaUrl && /^https?:\/\//i.test(String(selectedPost.mediaUrl)) && (
                  <a className="rounded-full border border-[rgba(216,180,106,.45)] px-3 py-1.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]"
                    href={String(selectedPost.mediaUrl)} target="_blank" rel="noreferrer">
                    {lang === "zh" ? "查看媒体" : lang === "ms" ? "Lihat media" : "View media"}
                  </a>
                )}
                {externalPostHref(selectedPost) && (
                  <a className="rounded-full bg-gold-grad px-3 py-1.5 text-xs font-bold text-[#1a1206] hover:brightness-105"
                    href={externalPostHref(selectedPost)} target="_blank" rel="noreferrer">
                    {lang === "zh" ? "打开帖子" : lang === "ms" ? "Buka pos" : "Open post"}
                  </a>
                )}
              </div>
            )}
            {postInsightsOpen && (
            <div className="mt-5 border-t border-slate-800 pt-4">
              <div className="flex flex-wrap items-center gap-2">
                <h4 className="text-sm font-medium text-slate-100">
                  {lang === "zh" ? "帖子数据" : lang === "ms" ? "Insights pos" : "Post insights"}
                </h4>
                {postInsights?.mediaType && <span className="rounded-full bg-slate-800 px-2 py-0.5 text-[11px] text-gold-200">{String(postInsights.mediaType)}</span>}
                {postInsightsLoading && <BusySpinner onDark />}
                {postInsights?.syncedAt && <span className="text-[11px] text-slate-500">{new Date(String(postInsights.syncedAt)).toLocaleString()}</span>}
              </div>
              {postInsightsError && <p className="mt-2 break-words text-xs text-red-300">{postInsightsError}</p>}
              {postInsights?.message && <p className="mt-2 break-words text-xs leading-5 text-amber-300">{String(postInsights.message)}</p>}
              {postInsights?.metrics && Object.keys(postInsights.metrics).length > 0 ? (
                <div className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-3">
                  {([
                    ["views", lang === "zh" ? "浏览" : "Views"],
                    ["reach", lang === "zh" ? "触达" : "Reach"],
                    ["interactions", lang === "zh" ? "互动" : lang === "ms" ? "Interaksi" : "Interactions"],
                    ["clicks", lang === "zh" ? "点击" : lang === "ms" ? "Klik" : "Clicks"],
                    ["saved", lang === "zh" ? "收藏" : lang === "ms" ? "Disimpan" : "Saved"],
                    ["shares", lang === "zh" ? "分享" : lang === "ms" ? "Kongsi" : "Shares"],
                    ["likes", lang === "zh" ? "赞" : lang === "ms" ? "Suka" : "Likes"],
                    ["comments", lang === "zh" ? "评论" : lang === "ms" ? "Komen" : "Comments"],
                    ["replies", lang === "zh" ? "回复" : lang === "ms" ? "Balasan" : "Replies"],
                    ["tapsForward", lang === "zh" ? "向前点按" : "Taps forward"],
                    ["tapsBack", lang === "zh" ? "向后点按" : "Taps back"],
                    ["exits", lang === "zh" ? "退出" : "Exits"],
                    ["follows", lang === "zh" ? "关注" : "Follows"],
                    ["profileVisits", lang === "zh" ? "主页访问" : "Profile visits"],
                    ["videoViews", lang === "zh" ? "视频浏览" : "Video views"]
                  ] as [string, string][]).filter(([key]) => typeof postInsights.metrics[key] === "number").map(([key, label]) => (
                    <div key={key} className="rounded-lg bg-[#0b1426] px-3 py-2">
                      <div className="text-[11px] font-medium uppercase tracking-wider text-slate-500">{label}</div>
                      <div className="mt-0.5 text-lg font-semibold tabular-nums text-white">{Number(postInsights.metrics[key]).toLocaleString()}</div>
                    </div>
                  ))}
                </div>
              ) : !postInsightsLoading && !postInsightsError && !postInsights?.message ? (
                <p className="mt-2 text-sm text-slate-500">
                  {lang === "zh" ? "还没有帖子数据。" : lang === "ms" ? "Belum ada insights pos." : "No post insights yet."}
                </p>
              ) : null}
              {postInsights?.metricErrors
                && Object.keys(postInsights.metricErrors).filter((k) => k !== "follows" && k !== "profileVisits").length > 0 && (
                <p className="mt-2 break-words text-xs leading-5 text-amber-300">
                  {(lang === "zh" ? "部分指标无法同步：" : lang === "ms" ? "Sebahagian metrik tidak dapat disegerakkan: " : "Some metrics could not sync: ")
                    + Object.keys(postInsights.metricErrors).filter((k) => k !== "follows" && k !== "profileVisits").join(", ")}
                </p>
              )}
              {((Array.isArray(postInsights?.unavailableMetrics) && postInsights.unavailableMetrics.length > 0)
                || (postInsights?.metricErrors
                  && Object.keys(postInsights.metricErrors).some((k) => k === "follows" || k === "profileVisits"))) && (
                <p className="mt-2 break-words text-xs leading-5 text-slate-500">
                  {lang === "zh"
                    ? "Meta 不提供此帖子类型的关注/主页访问数据（Reels 无此指标）。"
                    : lang === "ms"
                      ? "Meta tidak menyediakan data follows/profile visits untuk jenis pos ini (tiada untuk Reels)."
                      : "Meta doesn't provide follows / profile visits for this post type (not available for Reels)."}
                </p>
              )}
              {postInsightsLoading && !postInsights?.metrics && (
                <SkeletonRows count={2} className="mt-2" />
              )}
            </div>
            )}
            <div className="mt-5 border-t border-slate-800 pt-4">
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                <h4 className="text-sm font-medium text-slate-100">
                  {t.socialTabComments || "Comments"}
                  {postComments.length > 0 ? " · " + postComments.length : ""}
                </h4>
                {typeof selectedPost.likeCount === "number" && (
                  <button type="button" onClick={() => toggleLikers()} aria-expanded={likersOpen}
                    className="rounded-full border border-[rgba(216,180,106,.35)] px-2 py-0.5 text-xs text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]">
                    ♥ {selectedPost.likeCount} {lang === "zh" ? "赞" : lang === "ms" ? "suka" : "likes"} {likersOpen ? "▴" : "▾"}
                  </button>
                )}
                {typeof selectedPost.commentCount === "number" && (
                  <span className="text-xs text-slate-400">{selectedPost.commentCount} comments</span>
                )}
                {postCommentsLoading && <BusySpinner onDark />}
              </div>
              {postCommentsError && <p className="mt-2 text-xs text-red-300">{postCommentsError}</p>}
              {likersOpen && (
                <div className="mt-3 rounded-xl border border-slate-800 bg-[#0b1426] px-4 py-3">
                  <p className="text-xs font-medium uppercase tracking-[0.14em] text-slate-500">
                    {lang === "zh" ? "点赞的人" : lang === "ms" ? "Yang menyukai" : "Liked by"}
                  </p>
                  {likersLoading && likers.length === 0 && (
                    <SkeletonRows count={2} className="mt-2" />
                  )}
                  {!likersLoading && likersError && <p className="mt-2 text-sm text-red-300">{likersError}</p>}
                  {!likersLoading && !likersError && likersMeta && likersMeta.available === false && (
                    <p className="mt-2 text-sm leading-6 text-slate-400">{String(likersMeta.message || "")}</p>
                  )}
                  {!likersLoading && !likersError && likersMeta && likersMeta.available !== false && likers.length === 0 && (
                    <p className="mt-2 text-sm text-slate-500">
                      {lang === "zh" ? "还没有人点赞。" : lang === "ms" ? "Belum ada yang menyukai." : "No likes yet."}
                    </p>
                  )}
                  {likers.length > 0 && (
                    <ul className="mt-2 max-h-[35vh] divide-y divide-slate-800 overflow-y-auto">
                      {likers.map((row: any, i: number) => (
                        <li key={String(row.id || row.name || i)} className="flex items-center gap-3 py-2">
                          {row.avatarUrl && /^https?:\/\//i.test(String(row.avatarUrl)) ? (
                            <img src={String(row.avatarUrl)} alt="" referrerPolicy="no-referrer" loading="lazy"
                              className="h-8 w-8 rounded-full object-cover"
                              onError={(e) => { (e.currentTarget as HTMLImageElement).style.display = "none"; }} />
                          ) : (
                            <span className="flex h-8 w-8 items-center justify-center rounded-full bg-slate-800 text-xs font-bold text-slate-300">
                              {String(row.name || "?").slice(0, 1).toUpperCase()}
                            </span>
                          )}
                          {row.profileUrl && /^https?:\/\//i.test(String(row.profileUrl)) ? (
                            <a className="text-sm text-teal-300 underline decoration-teal-700/60 hover:text-teal-200"
                              href={String(row.profileUrl)} target="_blank" rel="noreferrer">{row.name}</a>
                          ) : (
                            <span className="text-sm text-slate-100">{row.name}</span>
                          )}
                          {row.type && String(row.type).toUpperCase() !== "LIKE" && (
                            <span className="rounded-full bg-slate-800 px-2 py-0.5 text-[11px] text-slate-300">
                              {String(row.type).toLowerCase()}
                            </span>
                          )}
                        </li>
                      ))}
                    </ul>
                  )}
                  {!likersLoading && likersMeta && likersMeta.hasMore && (
                    <p className="mt-2 text-xs text-slate-500">
                      {(lang === "zh" ? "显示前 " : lang === "ms" ? "Menunjukkan " : "Showing first ")
                        + likers.length
                        + (lang === "zh" ? " / 共 " : lang === "ms" ? " daripada " : " of ")
                        + String(likersMeta.total ?? selectedPost.likeCount ?? likers.length)}
                    </p>
                  )}
                </div>
              )}
              {postCommentsLoading && postComments.length === 0 && (
                <SkeletonRows count={3} className="mt-3" />
              )}
              {!postCommentsLoading && postComments.length === 0 && !postCommentsError && (
                <p className="mt-3 rounded-xl border border-slate-800 bg-[#0b1426] px-4 py-4 text-center text-sm text-slate-500">
                  {t.noCommentsYet || "No comments yet"}
                </p>
              )}
              {postComments.length > 0 && (
                <ul className="mt-3 max-h-[45vh] divide-y divide-slate-800 overflow-y-auto rounded-xl border border-slate-800">
                  {postComments.map((row: any) => {
                    const status = String(row.replyStatus || "PENDING");
                    const pending = !row.fromPage && (status === "PENDING" || status === "FAILED");
                    const tone = row.fromPage
                      ? "bg-slate-800 text-slate-300"
                      : status === "REPLIED"
                        ? "bg-emerald-950 text-emerald-200"
                        : status === "FAILED"
                          ? "bg-red-950/70 text-red-200"
                          : status === "SKIPPED"
                            ? "bg-slate-800 text-slate-400"
                            : "bg-amber-950/80 text-amber-200";
                    const busyKey = "commentReply-" + row.id;
                    const plat = String(row.platform || selectedPost.platform || "FACEBOOK").toUpperCase();
                    const draft = commentDrafts[Number(row.id)] || "";
                    return (
                      <li key={row.id} className={"bg-[#0b1426] px-4 py-3" + (pending ? " border-l-2 border-l-amber-400" : "")}>
                        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                          {row.authorAvatarUrl && /^https?:\/\//i.test(String(row.authorAvatarUrl)) && (
                            <img src={String(row.authorAvatarUrl)} alt="" referrerPolicy="no-referrer"
                              className="h-7 w-7 rounded-full object-cover" loading="lazy"
                              onError={(e) => { (e.currentTarget as HTMLImageElement).style.display = "none"; }} />
                          )}
                          <span className="text-sm text-slate-100">{row.authorName || row.authorId || (plat === "INSTAGRAM" ? (t.instagramUser || "Instagram user") : (t.facebookUser || "Facebook user"))}</span>
                          <span className={"rounded-full px-2 py-0.5 text-[11px] font-medium " + tone}>
                            {row.fromPage ? (t.pageLabel || "Page") : pending ? (t.pendingReply || "Pending reply") : status.toLowerCase()}
                          </span>
                          <span className="text-xs text-slate-500">{postWhen(row.commentedAt)}</span>
                        </div>
                        {row.attachmentUrl && /^https?:\/\//i.test(String(row.attachmentUrl)) ? (
                          <div className="mt-2 flex items-start gap-3">
                            <SafeThumb src={String(row.attachmentUrl)} alt={String(row.message || "[Sticker]")}
                              platform={plat} className="h-24 w-24 rounded-xl bg-[#0b1220]"
                              onClick={() => setEnlargedImage(String(row.attachmentUrl))} />
                            {!/^\[(Sticker|Photo attachment|GIF attachment|Attachment)\]/.test(String(row.message || "")) && (
                              <p className="text-sm leading-6 text-slate-300">{row.message}</p>
                            )}
                          </div>
                        ) : (
                          <p className="mt-1 text-sm leading-6 text-slate-300">{row.message || t.attachmentOnlyComment || "[Attachment]"}</p>
                        )}
                        {row.replyText && (
                          <div className="mt-2 rounded-lg border border-teal-800/60 bg-teal-950/40 px-3 py-2">
                            <p className="text-[11px] font-medium uppercase tracking-[0.14em] text-teal-300">
                              {t.replyLabel || "Reply"}{row.repliedAt ? " · " + postWhen(row.repliedAt) : ""}
                            </p>
                            <p className="mt-1 whitespace-pre-wrap text-sm leading-6 text-teal-100">{row.replyText}</p>
                          </div>
                        )}
                        {row.errorMessage && <p className="mt-1 text-xs text-red-300">{row.errorMessage}</p>}
                        {pending && (
                          <div className="mt-2 flex flex-wrap items-center gap-2">
                            <input
                              className="min-w-[200px] flex-1 rounded-lg border border-slate-800 bg-[#0b1220] px-3 py-1.5 text-sm text-slate-100 outline-none placeholder:text-slate-500 focus:border-teal-700"
                              placeholder={t.commentReplyPlaceholder || "Write a reply…"}
                              value={draft}
                              onChange={(e) => setCommentDrafts((d) => ({ ...d, [Number(row.id)]: e.target.value }))}
                              onKeyDown={(e) => { if (e.key === "Enter" && draft.trim()) replyToComment(Number(row.id), draft.trim()); }}
                            />
                            <button
                              type="button"
                              className="inline-flex items-center gap-2 rounded-lg bg-gold-grad px-3 py-1.5 text-xs font-bold text-[#1a1206] disabled:opacity-60"
                              disabled={action.busy !== "" || !draft.trim()}
                              onClick={() => replyToComment(Number(row.id), draft.trim())}
                            >
                              {action.busy === busyKey && <BusySpinner onDark />}
                              {t.sendReply || "Send reply"}
                            </button>
                            <button
                              type="button"
                              className={"inline-flex items-center gap-2 rounded-lg bg-teal-700 px-3 py-1.5 text-xs text-white disabled:opacity-60 " + hoverTeal}
                              disabled={action.busy !== ""}
                              onClick={() => replyToComment(Number(row.id))}
                            >
                              {action.busy === busyKey && <BusySpinner onDark />}
                              {action.busy === busyKey ? t.actionWorking : (t.aiReply || "AI reply")}
                            </button>
                          </div>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
            <button
              type="button"
              className={"mt-5 rounded border border-slate-600 bg-slate-900 px-3 py-2 text-sm text-slate-100 " + hoverSlate}
              onClick={() => setSelectedPost(null)}
            >
              {t.close || "Close"}
            </button>
          </div>
        </div>
      )}
      {connectForm === "telegram" && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => { if (channelBusy === "") setConnectForm(""); }}
        >
          <form
            role="dialog"
            aria-modal="true"
            className="mt-16 w-full max-w-md rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl"
            onClick={(event) => event.stopPropagation()}
            onSubmit={submitTelegram}
          >
            <h3 className="text-lg text-slate-100">{platformLabel.telegram || "Telegram"}</h3>
            <div className="mt-3 space-y-2 text-sm text-slate-300">
              <p>{t.telegramWhy}</p>
              <p>{t.telegramHow}</p>
              <p>{t.telegramAfter}</p>
            </div>
            <label className="mt-4 block text-xs text-slate-400" htmlFor="social-telegram-token">{t.telegramToken || "Bot token"}</label>
            <input
              id="social-telegram-token"
              className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm"
              type="password"
              autoComplete="off"
              value={connectValue}
              onChange={(event) => setConnectValue(event.target.value)}
            />
            <button className={"mt-3 rounded-full bg-gold-grad px-4 py-1.5 text-sm font-semibold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60"} type="submit" disabled={channelBusy !== "" || connectValue.trim() === ""}>
              {channelBusy !== "" ? t.actionWorking : t.save}
            </button>
          </form>
        </div>
      )}
      {metaGuide !== "" && (
        <MetaConnectGuide company={company} platform={metaGuide} t={t} onClose={() => setMetaGuide("")} onError={setError} />
      )}
    </section>
  );
}
