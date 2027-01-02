import { useCallback, useEffect, useState } from "react";
import { api } from "../lib/api";
import {
  arrayBufferToBase64Url,
  currentPushSubscription,
  pushSupported,
  subscribePush,
  subscriptionKeyMatches
} from "../lib/pwa";
import type { Lang } from "../lib/types";

/** Team inbox UI inside Chatbot (one home): assignment, canned replies,
 *  first-response SLA, collision presence, PWA push opt-in. Plain EN/MS/ZH. */

export function teamLabels(lang: Lang) {
  if (lang === "ms") return {
    teamInbox: "Inbox pasukan", all: "Semua", mine: "Chat saya", unassigned: "Belum ditugaskan",
    assignedTo: "Ditugaskan kepada", unassign: "Tiada tugasan", assignMe: "Tugaskan kepada saya",
    sla: "SLA balas pertama", slaOk: "Dalam sasaran", slaWarning: "Hampir lewat", slaBreached: "Sudah lewat",
    waiting: "menunggu", minutes: "min", target: "Sasaran (minit)", save: "Simpan", saved: "Disimpan.",
    report: "Laporan SLA setiap staf (30 hari)", staff: "Staf", firstResponses: "Balasan pertama",
    avg: "Purata", within: "Dalam SLA", breached: "Lewat", openAssigned: "Ditugaskan",
    noReport: "Belum ada balasan pertama direkodkan. Balasan staf pertama dalam serahan manusia akan muncul di sini.",
    canned: "Balasan siap", cannedPicker: "Pilih balasan siap…", insert: "Masukkan",
    manageCanned: "Urus balasan siap", addCanned: "Tambah balasan siap", edit: "Sunting",
    del: "Padam", cancel: "Batal", title: "Tajuk", shortcut: "Pintasan (cth: thanks)",
    bodyEn: "English", bodyMs: "Bahasa Malaysia", bodyZh: "中文",
    noCanned: "Belum ada balasan siap.", seed: "Tambah set permulaan EN/MS/ZH",
    history: "Sejarah tugasan", noHistory: "Belum ada sejarah tugasan untuk chat ini.",
    viewing: "sedang melihat chat ini", typing: "sedang menaip balasan",
    collision: "Elakkan balas serentak — semak dahulu.",
    push: "Notifikasi push (PWA)", pushSub: "Hidupkan pada peranti ini. Tiada aplikasi native — ini aplikasi web yang dipasang.",
    enable: "Hidupkan pada peranti ini", disable: "Matikan pada peranti ini", test: "Hantar ujian",
    permUnsupported: "Pelayar ini tidak menyokong Web Push. Di iPhone, tambah ke skrin utama dahulu (iOS 16.4+), kemudian buka dari sana.",
    permDenied: "Notifikasi disekat oleh pelayar. Benarkan notifikasi untuk tapak ini dalam tetapan pelayar, kemudian cuba lagi. Push tidak hidup.",
    permDefault: "Belum dibenarkan lagi. Tekan Hidupkan — pelayar akan tanya kebenaran.",
    permGrantedNoDevice: "Kebenaran pelayar diberi, tetapi peranti ini belum melanggan push. Tekan Hidupkan untuk selesai.",
    permOn: "Push hidup pada peranti ini ✓", permOff: "Push mati pada peranti ini",
    notConfigured: "Push belum dapat dihidupkan di pelayan.",
    handover: "Serahan manusia", newLead: "Lead baharu", booking: "Permintaan tempahan", payment: "Pembayaran diterima",
    working: "Memproses…", loadError: "Tidak dapat memuatkan inbox pasukan."
  };
  if (lang === "zh") return {
    teamInbox: "团队收件箱", all: "全部", mine: "我的对话", unassigned: "未分配",
    assignedTo: "分配给", unassign: "未分配", assignMe: "分配给我",
    sla: "首次回复 SLA", slaOk: "在目标内", slaWarning: "快超时", slaBreached: "已超时",
    waiting: "已等待", minutes: "分钟", target: "目标（分钟）", save: "保存", saved: "已保存。",
    report: "每位员工 SLA 报告（30 天）", staff: "员工", firstResponses: "首次回复",
    avg: "平均", within: "达标", breached: "超时", openAssigned: "已分配",
    noReport: "还没有首次回复记录。转人工后的第一次员工回复会出现在这里。",
    canned: "快捷回复", cannedPicker: "选择快捷回复…", insert: "插入",
    manageCanned: "管理快捷回复", addCanned: "新增快捷回复", edit: "编辑",
    del: "删除", cancel: "取消", title: "标题", shortcut: "快捷键（例如 thanks）",
    bodyEn: "English", bodyMs: "Bahasa Malaysia", bodyZh: "中文",
    noCanned: "还没有快捷回复。", seed: "添加 EN/MS/ZH 入门套装",
    history: "分配历史", noHistory: "这个对话还没有分配历史。",
    viewing: "正在看这个对话", typing: "正在输入回复",
    collision: "避免同时回复 — 请先确认。",
    push: "推送通知 (PWA)", pushSub: "在此设备开启。没有原生 App — 这是安装式网页应用。",
    enable: "在此设备开启", disable: "在此设备关闭", test: "发送测试",
    permUnsupported: "此浏览器不支持 Web Push。iPhone 请先添加到主屏幕 (iOS 16.4+)，再从主屏幕打开。",
    permDenied: "浏览器已阻止通知。请在浏览器站点设置中允许通知，然后重试。推送未开启。",
    permDefault: "尚未允许。点“开启” — 浏览器会询问权限。",
    permGrantedNoDevice: "浏览器权限已允许，但此设备尚未订阅推送。点“开启”完成。",
    permOn: "此设备推送已开启 ✓", permOff: "此设备推送已关闭",
    notConfigured: "服务器尚无法启用推送。",
    handover: "转人工", newLead: "新 Lead", booking: "预约请求", payment: "已收到付款",
    working: "处理中…", loadError: "无法加载团队收件箱。"
  };
  return {
    teamInbox: "Team inbox", all: "All", mine: "My chats", unassigned: "Unassigned",
    assignedTo: "Assigned to", unassign: "Unassigned", assignMe: "Assign to me",
    sla: "First-response SLA", slaOk: "Within target", slaWarning: "Due soon", slaBreached: "Overdue",
    waiting: "waiting", minutes: "min", target: "Target (minutes)", save: "Save", saved: "Saved.",
    report: "SLA report per staff (30 days)", staff: "Staff", firstResponses: "First responses",
    avg: "Average", within: "Within SLA", breached: "Breached", openAssigned: "Assigned",
    noReport: "No first responses recorded yet. The first staff reply in a handover will appear here.",
    canned: "Canned replies", cannedPicker: "Pick a canned reply…", insert: "Insert",
    manageCanned: "Manage canned replies", addCanned: "Add canned reply", edit: "Edit",
    del: "Delete", cancel: "Cancel", title: "Title", shortcut: "Shortcut (e.g. thanks)",
    bodyEn: "English", bodyMs: "Bahasa Malaysia", bodyZh: "中文",
    noCanned: "No canned replies yet.", seed: "Add EN/MS/ZH starter set",
    history: "Assignment history", noHistory: "No assignment history for this chat yet.",
    viewing: "is viewing this chat", typing: "is typing a reply",
    collision: "Avoid replying at the same time — check first.",
    push: "Push notifications (PWA)", pushSub: "Enable on this device. No native app — this is the installable web app.",
    enable: "Enable on this device", disable: "Disable on this device", test: "Send test",
    permUnsupported: "This browser does not support Web Push. On iPhone, add to home screen first (iOS 16.4+), then open from there.",
    permDenied: "Notifications are blocked by the browser. Allow notifications for this site in browser settings, then try again. Push is not on.",
    permDefault: "Not allowed yet. Tap Enable — the browser will ask for permission.",
    permGrantedNoDevice: "Browser permission is granted, but this device is not subscribed yet. Tap Enable to finish.",
    permOn: "Push is on for this device ✓", permOff: "Push is off for this device",
    notConfigured: "Push cannot be enabled on the server yet.",
    handover: "Human handover", newLead: "New lead", booking: "Booking request", payment: "Payment received",
    working: "Working…", loadError: "Could not load the team inbox."
  };
}

export function cannedBody(row: any, lang: Lang): string {
  const first = lang === "ms" ? row.bodyMs : lang === "zh" ? row.bodyZh : row.bodyEn;
  return String(first || row.bodyEn || row.bodyMs || row.bodyZh || "");
}

export function slaChipText(sla: any, lang: Lang): string {
  const c = teamLabels(lang);
  if (!sla || sla.state === "none") return "";
  const mins = Math.floor(Number(sla.waitingSeconds || 0) / 60);
  const state = sla.state === "breached" ? c.slaBreached : sla.state === "warning" ? c.slaWarning : c.slaOk;
  return c.sla + ": " + state + " · " + c.waiting + " " + mins + " " + c.minutes
    + " / " + sla.targetMinutes + " " + c.minutes;
}

const chip = "rounded-full border px-2.5 py-1 text-[11px] font-semibold";
const goldBtn = "rounded-full bg-gold-grad px-3.5 py-1.5 text-xs font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.45)] px-3.5 py-1.5 text-xs font-semibold text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)] disabled:opacity-60";
const inputCls = "w-full rounded-xl border border-slate-700 bg-[rgba(6,11,22,.6)] px-3 py-2 text-sm text-slate-100 outline-none focus:border-[#d8b46a]";

export function CannedPicker({ canned, lang, onPick }: {
  canned: any[]; lang: Lang; onPick: (text: string) => void;
}) {
  const c = teamLabels(lang);
  const [picked, setPicked] = useState("");
  if (!canned || canned.length === 0) return null;
  const row = canned.find((item) => String(item.id) === picked);
  return (
    <div className="flex flex-wrap items-center gap-2">
      <select aria-label={c.canned} value={picked} onChange={(e) => setPicked(e.target.value)}
        className="min-w-0 flex-1 rounded-full border border-[rgba(216,180,106,.35)] bg-[#0f1a31] px-3 py-2 text-sm text-[#f4eee2]">
        <option value="">{c.cannedPicker}</option>
        {canned.map((item) => (
          <option key={String(item.id)} value={String(item.id)}>
            {item.shortcut ? "/" + item.shortcut + " · " : ""}{item.title}
          </option>
        ))}
      </select>
      <button type="button" className={ghostBtn} disabled={!row}
        onClick={() => { if (row) onPick(cannedBody(row, lang)); }}>
        {c.insert}
      </button>
    </div>
  );
}

function PushOptIn({ company, lang }: { company: string; lang: Lang }) {
  const c = teamLabels(lang);
  const [status, setStatus] = useState<any>(null);
  const [deviceOn, setDeviceOn] = useState<boolean | null>(null);
  const [permission, setPermission] = useState<string>(
    typeof Notification !== "undefined" ? Notification.permission : "unsupported");
  const [busy, setBusy] = useState("");
  const [note, setNote] = useState("");
  const supported = pushSupported();

  const refresh = useCallback(async () => {
    let body: any = null;
    try {
      body = await api("/api/pwa/" + company);
      setStatus(body);
    } catch { /* keep honest unknown state below */ }
    try {
      const sub = await currentPushSubscription();
      const key = body && body.vapidPublicKey;
      setDeviceOn(!!sub && (!key || subscriptionKeyMatches(sub, key)));
    } catch { setDeviceOn(false); }
    if (typeof Notification !== "undefined") setPermission(Notification.permission);
  }, [company]);

  useEffect(() => { void refresh(); }, [refresh]);

  const prefs = (status && status.preferences) || { handover: true, newLead: true, booking: true, payment: true };
  const types = [
    { id: "handover", label: c.handover },
    { id: "newLead", label: c.newLead },
    { id: "booking", label: c.booking },
    { id: "payment", label: c.payment }
  ];

  async function savePref(type: string, value: boolean) {
    setBusy(type); setNote("");
    try {
      const body = await api("/api/pwa/" + company + "/preferences", {
        method: "PUT", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ [type]: value, lang })
      });
      setStatus((cur: any) => ({ ...(cur || {}), ...body }));
      setNote(c.saved);
    } catch (err: any) { setNote(String((err && err.message) || err)); }
    finally { setBusy(""); }
  }

  async function enable() {
    setBusy("enable"); setNote("");
    try {
      if (!supported) throw new Error(c.permUnsupported);
      const result = await Notification.requestPermission();
      setPermission(result);
      if (result !== "granted") throw new Error(c.permDenied);
      let key = status && status.vapidPublicKey;
      if (!key) {
        const pub = await api("/api/pwa/vapid-public-key").catch(() => null);
        key = pub && pub.vapidPublicKey;
      }
      if (!key) throw new Error(c.notConfigured);
      const sub = await subscribePush(key);
      const body = await api("/api/pwa/" + company + "/subscribe", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          endpoint: sub.endpoint,
          keys: {
            p256dh: arrayBufferToBase64Url(sub.getKey("p256dh")),
            auth: arrayBufferToBase64Url(sub.getKey("auth"))
          }
        })
      });
      await api("/api/pwa/" + company + "/preferences", {
        method: "PUT", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ lang })
      }).catch(() => null);
      setStatus((cur: any) => ({ ...(cur || {}), ...body }));
      setDeviceOn(true);
      setNote(c.permOn);
    } catch (err: any) { setNote(String((err && err.message) || err)); }
    finally { setBusy(""); }
  }

  async function disable() {
    setBusy("disable"); setNote("");
    try {
      const sub = await currentPushSubscription();
      if (sub) {
        await api("/api/pwa/" + company + "/unsubscribe", {
          method: "POST", headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ endpoint: sub.endpoint })
        }).catch(() => null);
        await sub.unsubscribe().catch(() => false);
      }
      setDeviceOn(false);
      setNote(c.permOff);
      void refresh();
    } finally { setBusy(""); }
  }

  async function test() {
    setBusy("test"); setNote("");
    try {
      const body = await api("/api/pwa/" + company + "/test", { method: "POST" });
      setNote(Number(body.sent || 0) > 0 ? c.permOn : String(body.message || c.permOff));
    } catch (err: any) { setNote(String((err && err.message) || err)); }
    finally { setBusy(""); }
  }

  const stateText = !supported ? c.permUnsupported
    : permission === "denied" ? c.permDenied
    : deviceOn ? c.permOn
    : permission === "granted" ? c.permGrantedNoDevice
    : c.permDefault;

  return (
    <div>
      <h4 className="text-sm font-bold text-[#f4eee2]">{c.push}</h4>
      <p className="mt-1 text-xs text-slate-400">{c.pushSub}</p>
      <p className={"mt-2 rounded-xl border px-3 py-2 text-xs leading-5 "
        + (deviceOn ? "border-emerald-500/40 bg-emerald-500/10 text-emerald-200"
          : permission === "denied" || !supported ? "border-rose-500/40 bg-rose-500/10 text-rose-200"
          : "border-[rgba(216,180,106,.35)] bg-[rgba(216,180,106,.07)] text-amber-100")}>
        {stateText}
        {status && status.configured !== true ? " " + c.notConfigured : ""}
      </p>
      <div className="mt-2 flex flex-wrap gap-2">
        {deviceOn
          ? <button type="button" className={ghostBtn} disabled={busy !== ""} onClick={() => { void disable(); }}>{c.disable}</button>
          : <button type="button" className={goldBtn} disabled={busy !== "" || !supported} onClick={() => { void enable(); }}>{busy === "enable" ? c.working : c.enable}</button>}
        <button type="button" className={ghostBtn} disabled={busy !== ""} onClick={() => { void test(); }}>{c.test}</button>
      </div>
      <div className="mt-3 grid grid-cols-2 gap-2">
        {types.map((row) => (
          <label key={row.id} className="flex cursor-pointer items-center gap-2 rounded-xl border border-slate-800 bg-[#0b1426]/60 px-3 py-2 text-xs text-slate-200">
            <input type="checkbox" className="h-4 w-4 accent-[#d8b46a]"
              checked={prefs[row.id] !== false} disabled={busy !== ""}
              onChange={(e) => { void savePref(row.id, e.target.checked); }} />
            {row.label}
          </label>
        ))}
      </div>
      {note && <p className="mt-2 text-xs text-slate-300">{note}</p>}
    </div>
  );
}

export function TeamInboxPanel({ company, lang, overview, refresh, selectedWaUser }: {
  company: string; lang: Lang; overview: any; refresh: () => void; selectedWaUser: string;
}) {
  const c = teamLabels(lang);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState("");
  const [note, setNote] = useState("");
  const [editing, setEditing] = useState<any | null>(null);
  const [history, setHistory] = useState<any[]>([]);
  const [slaMinutes, setSlaMinutes] = useState("");

  const canned: any[] = overview && Array.isArray(overview.canned) ? overview.canned : [];
  const report: any[] = overview && Array.isArray(overview.report) ? overview.report : [];

  useEffect(() => {
    if (overview && overview.slaTargetMinutes != null) {
      setSlaMinutes(String(overview.slaTargetMinutes));
    }
  }, [overview && overview.slaTargetMinutes]);

  useEffect(() => {
    if (!open || !selectedWaUser) { setHistory([]); return; }
    let stopped = false;
    api("/api/team-inbox/" + company + "/history?waUser=" + encodeURIComponent(selectedWaUser))
      .then((body: any) => { if (!stopped) setHistory(Array.isArray(body.history) ? body.history : []); })
      .catch(() => { if (!stopped) setHistory([]); });
    return () => { stopped = true; };
  }, [open, company, selectedWaUser, overview]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setOpen(false); };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open]);

  async function saveCanned() {
    if (!editing || busy) return;
    setBusy("canned"); setNote("");
    try {
      const path = "/api/team-inbox/" + company + "/canned" + (editing.id ? "/" + editing.id : "");
      await api(path, {
        method: editing.id ? "PUT" : "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(editing)
      });
      setEditing(null);
      setNote(c.saved);
      refresh();
    } catch (err: any) { setNote(String((err && err.message) || err)); }
    finally { setBusy(""); }
  }

  async function deleteCanned(id: any) {
    setBusy("del" + id); setNote("");
    try {
      await api("/api/team-inbox/" + company + "/canned/" + id, { method: "DELETE" });
      refresh();
    } catch (err: any) { setNote(String((err && err.message) || err)); }
    finally { setBusy(""); }
  }

  async function seed() {
    setBusy("seed"); setNote("");
    try {
      await api("/api/team-inbox/" + company + "/canned/seed", { method: "POST" });
      refresh();
    } catch (err: any) { setNote(String((err && err.message) || err)); }
    finally { setBusy(""); }
  }

  async function saveSla() {
    setBusy("sla"); setNote("");
    try {
      await api("/api/team-inbox/" + company + "/sla", {
        method: "PUT", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ slaTargetMinutes: Number(slaMinutes) })
      });
      setNote(c.saved);
      refresh();
    } catch (err: any) { setNote(String((err && err.message) || err)); }
    finally { setBusy(""); }
  }

  const counts = (overview && overview.counts) || {};
  return (
    <div className="mb-3 shrink-0 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad px-4 py-2.5 shadow-card">
      <div className="flex flex-wrap items-center gap-2">
        <button type="button" aria-expanded={open} onClick={() => setOpen(!open)}
          className={chip + " border-[rgba(216,180,106,.45)] text-[#f1dba4] hover:bg-[rgba(216,180,106,.12)]"}>
          {c.teamInbox}
        </button>
        <span className={chip + " border-slate-700 text-slate-300"}>{c.mine}: {Number(counts.mine || 0)}</span>
        <span className={chip + " border-slate-700 text-slate-300"}>{c.unassigned}: {Number(counts.unassigned || 0)}</span>
        {Number(counts.slaWarning || 0) > 0 && (
          <span className={chip + " border-amber-500/50 bg-amber-500/10 text-amber-200"}>{c.slaWarning}: {counts.slaWarning}</span>
        )}
        {Number(counts.slaBreached || 0) > 0 && (
          <span className={chip + " border-rose-500/50 bg-rose-500/10 text-rose-200"}>{c.slaBreached}: {counts.slaBreached}</span>
        )}
      </div>
      {open && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-slate-950/75 p-3 sm:p-6"
          onClick={() => setOpen(false)}>
        <div role="dialog" aria-modal="true" aria-label={c.teamInbox}
          className="max-h-[92dvh] w-full max-w-4xl overflow-y-auto rounded-[20px] border border-[rgba(216,180,106,.35)] bg-[#0f1a31] p-4 shadow-2xl sm:p-5"
          onClick={(e) => e.stopPropagation()}>
          <div className="mb-3 flex items-center justify-between gap-3">
            <h3 className="text-base font-bold text-[#f4eee2]">{c.teamInbox}</h3>
            <button type="button" aria-label="Close" className={ghostBtn} onClick={() => setOpen(false)}>✕</button>
          </div>
        <div className="grid gap-4 lg:grid-cols-2">
          <div>
            <h4 className="text-sm font-bold text-[#f4eee2]">{c.report}</h4>
            <div className="mt-2 flex flex-wrap items-center gap-2 text-xs text-slate-300">
              <span>{c.sla} · {c.target}</span>
              <input type="number" min={1} max={240} value={slaMinutes}
                onChange={(e) => setSlaMinutes(e.target.value)}
                className="w-20 rounded-full border border-slate-700 bg-[rgba(6,11,22,.6)] px-3 py-1.5 text-sm text-slate-100" />
              <button type="button" className={ghostBtn} disabled={busy !== "" || slaMinutes === ""}
                onClick={() => { void saveSla(); }}>{c.save}</button>
            </div>
            {report.length === 0 || report.every((row) => Number(row.firstResponses30d || 0) === 0) ? (
              <p className="mt-2 text-xs leading-5 text-slate-400">{c.noReport}</p>
            ) : null}
            {report.length > 0 && (
              <div className="mt-2 overflow-x-auto">
                <table className="w-full text-left text-xs text-slate-300">
                  <thead><tr className="text-slate-500">
                    <th className="py-1 pr-2">{c.staff}</th><th className="py-1 pr-2">{c.firstResponses}</th>
                    <th className="py-1 pr-2">{c.avg}</th><th className="py-1 pr-2">{c.within}</th>
                    <th className="py-1 pr-2">{c.breached}</th><th className="py-1">{c.openAssigned}</th>
                  </tr></thead>
                  <tbody>
                    {report.map((row) => (
                      <tr key={String(row.userId)} className="border-t border-slate-800">
                        <td className="py-1.5 pr-2 font-semibold text-slate-100">{row.name}</td>
                        <td className="py-1.5 pr-2">{row.firstResponses30d}</td>
                        <td className="py-1.5 pr-2">{row.avgFirstResponseMinutes == null ? "—" : row.avgFirstResponseMinutes + " " + c.minutes}</td>
                        <td className="py-1.5 pr-2">{row.withinSlaPct == null ? "—" : row.withinSlaPct + "%"}</td>
                        <td className="py-1.5 pr-2">{row.breached30d}</td>
                        <td className="py-1.5">{row.assignedOpen}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            <h4 className="mt-4 text-sm font-bold text-[#f4eee2]">{c.history}</h4>
            {history.length === 0
              ? <p className="mt-1 text-xs text-slate-400">{c.noHistory}</p>
              : <ul className="mt-1 space-y-1 text-xs text-slate-300">
                  {history.map((row) => (
                    <li key={String(row.id)} className="rounded-lg bg-[rgba(6,11,22,.45)] px-2.5 py-1.5">
                      <span className="font-semibold text-slate-100">{row.action}</span>
                      {row.fromName || row.toName ? " · " + (row.fromName || c.unassigned) + " → " + (row.toName || c.unassigned) : ""}
                      {row.actorName ? " · " + row.actorName : ""}
                      {row.responseSeconds != null ? " · " + Math.round(Number(row.responseSeconds) / 60) + " " + c.minutes + (row.slaBreached ? " (" + c.slaBreached + ")" : "") : ""}
                      <span className="block text-slate-500">{row.createdAt ? new Date(row.createdAt).toLocaleString() : ""}</span>
                    </li>
                  ))}
                </ul>}
          </div>
          <div className="space-y-4">
            <div>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h4 className="text-sm font-bold text-[#f4eee2]">{c.manageCanned}</h4>
                <button type="button" className={ghostBtn}
                  onClick={() => setEditing({ title: "", shortcut: "", bodyEn: "", bodyMs: "", bodyZh: "" })}>
                  {c.addCanned}
                </button>
              </div>
              {canned.length === 0 && !editing && (
                <div className="mt-2 text-xs text-slate-400">
                  <p>{c.noCanned}</p>
                  <button type="button" className={goldBtn + " mt-2"} disabled={busy !== ""}
                    onClick={() => { void seed(); }}>{busy === "seed" ? c.working : c.seed}</button>
                </div>
              )}
              <ul className="mt-2 space-y-1.5">
                {canned.map((row) => (
                  <li key={String(row.id)} className="rounded-xl border border-slate-800 bg-[#0b1426]/60 px-3 py-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="min-w-0 flex-1 truncate text-sm font-semibold text-slate-100">
                        {row.shortcut ? "/" + row.shortcut + " · " : ""}{row.title}
                      </span>
                      <button type="button" className={ghostBtn} onClick={() => setEditing({ ...row })}>{c.edit}</button>
                      <button type="button" className={ghostBtn} disabled={busy !== ""}
                        onClick={() => { void deleteCanned(row.id); }}>{c.del}</button>
                    </div>
                    <p className="mt-1 line-clamp-2 text-xs text-slate-400">{cannedBody(row, lang)}</p>
                  </li>
                ))}
              </ul>
              {editing && (
                <div className="mt-3 space-y-2 rounded-xl border border-[rgba(216,180,106,.35)] p-3">
                  <input aria-label={c.title} placeholder={c.title} value={editing.title || ""}
                    onChange={(e) => setEditing({ ...editing, title: e.target.value })} className={inputCls} />
                  <input aria-label={c.shortcut} placeholder={c.shortcut} value={editing.shortcut || ""}
                    onChange={(e) => setEditing({ ...editing, shortcut: e.target.value })} className={inputCls} />
                  {(["bodyEn", "bodyMs", "bodyZh"] as const).map((field) => (
                    <label key={field} className="block text-xs text-slate-400">
                      {field === "bodyEn" ? c.bodyEn : field === "bodyMs" ? c.bodyMs : c.bodyZh}
                      <textarea rows={2} value={editing[field] || ""}
                        onChange={(e) => setEditing({ ...editing, [field]: e.target.value })}
                        className={inputCls + " mt-1"} />
                    </label>
                  ))}
                  <div className="flex gap-2">
                    <button type="button" className={goldBtn} disabled={busy !== ""}
                      onClick={() => { void saveCanned(); }}>{busy === "canned" ? c.working : c.save}</button>
                    <button type="button" className={ghostBtn} onClick={() => setEditing(null)}>{c.cancel}</button>
                  </div>
                </div>
              )}
            </div>
            <PushOptIn company={company} lang={lang} />
          </div>
          {note && <p className="text-xs text-slate-300 lg:col-span-2">{note}</p>}
        </div>
        </div>
        </div>
      )}
    </div>
  );
}
