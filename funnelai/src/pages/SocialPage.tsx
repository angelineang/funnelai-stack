import { type FormEvent, useEffect, useRef, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { fieldKey } from "../lib/fieldKey";
import { hoverSlate, hoverSlateMid, hoverTeal } from "../lib/hover";
import { platformLabel } from "../lib/platforms";
import type { Lang } from "../lib/types";

const fallbackPlatforms = [
  { id: "facebook", code: "FACEBOOK", state: "r1-schedule", schedulable: true, recordOnly: false },
  { id: "instagram", code: "INSTAGRAM", state: "r1-schedule", schedulable: true, recordOnly: false },
  { id: "tiktok", code: "TIKTOK", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "xhs", code: "XHS", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "telegram", code: "TELEGRAM", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "facebook-groups", code: "FACEBOOK_GROUPS", state: "not-connected", schedulable: false, recordOnly: false },
  { id: "linkedin", code: "LINKEDIN", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "x", code: "X", state: "not-connected", schedulable: false, recordOnly: false },
  { id: "youtube-shorts", code: "YOUTUBE_SHORTS", state: "not-connected", schedulable: true, recordOnly: true },
  { id: "google-business", code: "GOOGLE_BUSINESS", state: "not-connected", schedulable: true, recordOnly: true }
];

export function Social({ company, t, lang }: { company: string; t: Record<string, string>; lang: Lang }) {
  const [caption, setCaption] = useState("");
  const [campaign, setCampaign] = useState("");
  const [platform, setPlatform] = useState("FACEBOOK");
  const [scheduledAt, setScheduledAt] = useState("");
  const [mediaUrl, setMediaUrl] = useState("");
  const [locale, setLocale] = useState(lang === "ms" ? "ms" : lang === "zh" ? "zh" : "en");
  const [posts, setPosts] = useState<any[]>([]);
  const [platforms, setPlatforms] = useState<any[]>(fallbackPlatforms);
  const [replyText, setReplyText] = useState("");
  const [reply, setReply] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const scheduleInitial = useRef({
    platform: "FACEBOOK",
    scheduledAt: "",
    mediaUrl: "",
    locale: lang === "ms" ? "ms" : lang === "zh" ? "zh" : "en",
    campaign: "",
    caption: ""
  });
  const scheduleDirty = fieldKey([platform, scheduledAt, mediaUrl, locale, campaign, caption]) !== fieldKey([
    scheduleInitial.current.platform,
    scheduleInitial.current.scheduledAt,
    scheduleInitial.current.mediaUrl,
    scheduleInitial.current.locale,
    scheduleInitial.current.campaign,
    scheduleInitial.current.caption
  ]);
  const replyDirty = replyText.trim() !== "";
  const days = lang === "ms"
    ? ["Isn", "Sel", "Rab", "Kha", "Jum", "Sab", "Ahd"]
    : lang === "zh"
      ? ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]
      : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

  async function load() {
    const body = await api("/api/social/" + company);
    setPosts(body.posts || []);
    if (body.platforms && body.platforms.some((row: any) => row.code)) setPlatforms(body.platforms);
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, [company]);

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
      setPlatform(initial.platform);
      setScheduledAt(initial.scheduledAt);
      setMediaUrl(initial.mediaUrl);
      setLocale(initial.locale);
      setCampaign(initial.campaign);
      setCaption(initial.caption);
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

  return (
    <section>
      <h1 className="text-2xl font-semibold">{t.social}</h1>
      <p className="mt-1 text-sm text-slate-400">{t.socialIntro}</p>
      <div className="mt-4 grid gap-4 lg:grid-cols-2">
        <form onSubmit={schedule} className="space-y-2">
          <select className="w-full rounded bg-slate-900 p-2" value={platform} onChange={(e) => setPlatform(e.target.value)}>
            {platforms.filter((row) => row.schedulable !== false && row.code).map((row) => (
              <option key={row.code} value={row.code}>{platformLabel[row.id] || row.id}</option>
            ))}
          </select>
          <label className="block text-sm">{t.when}</label>
          <input className="w-full rounded bg-slate-900 p-2" type="datetime-local" value={scheduledAt} onChange={(e) => setScheduledAt(e.target.value)} />
          <label className="block text-sm">{t.media}{platform === "INSTAGRAM" ? " *" : ""}</label>
          <input className="w-full rounded bg-slate-900 p-2" placeholder="https://" value={mediaUrl} onChange={(e) => setMediaUrl(e.target.value)} />
          <select className="w-full rounded bg-slate-900 p-2" value={locale} onChange={(e) => setLocale(e.target.value)}>
            <option value="en">EN</option>
            <option value="ms">BM</option>
            <option value="zh">ZH</option>
          </select>
          <input className="w-full rounded bg-slate-900 p-2" placeholder={t.campaign} value={campaign} onChange={(e) => setCampaign(e.target.value)} />
          <textarea className="w-full rounded bg-slate-900 p-2" placeholder={t.caption} value={caption} onChange={(e) => setCaption(e.target.value)} />
          <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!scheduleDirty || action.busy !== ""}>
            {action.busy === "schedule" && <BusySpinner onDark />}
            {action.busy === "schedule" ? t.actionWorking : t.schedule}
            {action.busy === "schedule" && <SavingDots />}
          </button>
          {action.busy === "schedule" && <BusyLine label={t.actionWorking} />}
        </form>
        <div>
          <h2 className="text-sm text-slate-300">Platforms</h2>
          <ul className="mt-2 space-y-2 text-sm">
            {platforms.map((row) => (
              <li key={row.id} className="flex items-center justify-between rounded bg-slate-900 px-3 py-2">
                <span>{platformLabel[row.id] || row.id}</span>
                {row.state === "r1-schedule" ? (
                  <span className="text-xs text-teal-300">{t.r1schedule}</span>
                ) : row.recordOnly ? (
                  <span className="text-xs text-amber-200">{t.notSent}</span>
                ) : (
                  <button type="button" className={"rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setNote((platformLabel[row.id] || row.id) + " — " + t.notConnected)}>
                    {t.connect}
                  </button>
                )}
              </li>
            ))}
          </ul>
          {note && <p className="mt-2 text-sm text-slate-300">{note}</p>}
        </div>
      </div>
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      <h2 className="mt-6 text-lg">{t.posts}</h2>
      <ul className="mt-2 space-y-2 text-sm">
        {posts.map((post) => (
          <li key={post.id} className="rounded bg-slate-900 p-3">
            <div>{post.platform} · {post.status === "NOT_SENT" ? t.notSent : (post.status || "").toLowerCase()} · {post.scheduledAt || "—"} · {post.utmCampaign || "—"}</div>
            {post.mediaUrl && <div className="text-slate-400">{post.mediaUrl}</div>}
            {post.status === "NOT_SENT" && <div className="text-amber-200">{t.notSentDetail}</div>}
            {post.status !== "NOT_SENT" && post.errorMessage && <div className="text-red-300">{post.errorMessage}</div>}
          </li>
        ))}
        {posts.length === 0 && <li className="text-slate-500">0</li>}
      </ul>
      <h2 className="mt-6 text-lg">{t.autoPost}</h2>
      <p className="text-sm text-slate-400">{t.autoPostOff}</p>
      <div className="mt-2 grid grid-cols-7 gap-2 text-center text-xs text-slate-500">
        {days.map((day) => (
          <div key={day} className="rounded bg-slate-900 p-2">{day}<div>{t.inactive}</div></div>
        ))}
      </div>
      <h2 className="mt-6 text-lg">{t.autoReply}</h2>
      <p className="text-sm text-slate-400">{t.autoReplyOff}</p>
      <form className="mt-4 max-w-xl space-y-2" onSubmit={sendOneReply}>
        <p className="text-sm text-slate-400">{t.oneReply}</p>
        <textarea className="w-full rounded bg-slate-900 p-2" placeholder="Comment or DM" value={replyText} onChange={(e) => setReplyText(e.target.value)} />
        <button className={"inline-flex items-center gap-2 rounded bg-slate-700 px-4 py-2 disabled:opacity-70 " + hoverSlateMid} type="submit" disabled={!replyDirty || action.busy !== ""}>
          {action.busy === "reply" && <BusySpinner onDark />}
          {action.busy === "reply" ? t.actionWorking : t.send}
          {action.busy === "reply" && <SavingDots />}
        </button>
        {action.busy === "reply" && <BusyLine label={t.actionWorking} />}
        {reply && <p className="rounded bg-slate-900 p-3">{reply}</p>}
      </form>
    </section>
  );
}
