import { useEffect, useState } from "react";
import { BusySpinner } from "../components/Busy";
import { SkeletonBlock, SkeletonCards, SkeletonRows } from "../components/Skeleton";
import { api } from "../lib/api";
import { isDirty, submitDisabled } from "../lib/dirty";
import type { Lang } from "../lib/types";
import { FlowAutomation } from "./FlowAutomation";
import { useRememberedTab } from "../lib/tabMemory";

const card = "rounded-2xl border border-slate-800 bg-[#0f1a31] p-5 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]";
const input = "w-full rounded-lg border border-slate-800 bg-[#0b1220] px-3 py-2.5 text-sm text-slate-100 outline-none transition placeholder:text-slate-500 focus:border-[#d8b46a]/60 [color-scheme:dark]";
const goldBtn = "inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50";
const ghostBtn = "inline-flex items-center gap-2 rounded-full border border-slate-700 px-3.5 py-1.5 text-xs font-semibold text-slate-200 transition hover:bg-slate-800 disabled:opacity-50";
const label = "mb-1.5 block text-[11px] font-medium uppercase tracking-[0.14em] text-slate-500";

const STR: Record<string, Record<string, string>> = {
  en: {
    title: "Comment-to-DM automation",
    intro: "When a Facebook or Instagram comment matches your keyword, Antcore posts your public reply and sends the commenter a private DM with your message and link — then captures them as a CRM lead.",
    triggered: "Triggered", dmSent: "DMs sent", leads: "Leads captured", bookings: "Bookings",
    failed: "failed", rateLimited: "rate-limited", dmLastHour: "DMs in the last hour",
    safeguards: "Safeguards: one DM per comment (dedupe), your own Page/IG account is always skipped, an hourly DM rate limit protects the Page, and Meta only allows a private reply within 7 days of the comment.",
    mockNote: "Mock Meta is on — DMs are simulated, nothing really goes out.",
    fbNotConnected: "Facebook is not connected — Facebook rules will fail until you connect the Page in the Posts tab.",
    igNotConnected: "Instagram is not connected — Instagram rules will fail until you connect it in the Posts tab.",
    newRule: "New rule", editRule: "Edit rule", noRules: "No automation rules yet. Create one — e.g. keyword PRICE → DM your price list link.",
    rules: "Rules", enabled: "On", disabled: "Off", edit: "Edit", del: "Delete",
    deleteAsk: "Delete this rule? Past runs and stats stay in history.",
    confirmDelete: "Yes, delete", cancel: "Cancel", save: "Save rule", saving: "Working…",
    name: "Rule name", nameHint: "e.g. Price list DM",
    channel: "Channel", facebook: "Facebook", instagram: "Instagram", both: "Both",
    keyword: "Keyword", keywordHint: "e.g. PRICE",
    matchType: "Match", contains: "Contains keyword", exact: "Exact comment only",
    containsHint: "Fires when the comment contains the keyword anywhere.",
    exactHint: "Fires only when the whole comment is the keyword (case/punctuation ignored).",
    postScope: "Applies to", allPosts: "All posts", specificPost: "One specific post",
    pickPost: "Post", pickPostHint: "Pick a synced post…",
    noPostsForChannel: "No synced posts with an ID for this channel yet — Refresh posts & comments in the Comments tab first, or use All posts.",
    publicReply: "Public reply template (optional)",
    publicReplyHint: "e.g. Hi {name}, check your inbox! 📩 — leave empty for DM only.",
    dmMessage: "DM message", dmHint: "e.g. Hi {name}, here is our price list:",
    dmLink: "DM link (optional)", variables: "Variables: {name} = commenter first name, {keyword}, {link}. The link is appended if you don't place {link}.",
    captureLead: "Capture commenter as CRM lead", crmTag: "CRM tag (optional)",
    rateLimit: "Max DMs per hour (whole company)", startEnabled: "Rule on after saving",
    preview: "Preview", publicPreview: "Public reply", dmPreview: "Private DM",
    pendingTitle: "Pending comments that match", pendingEmpty: "No pending comments match an enabled rule right now.",
    runNow: "Run now", running: "Running…",
    runSummary: "Matched {matched} · sent {sent} · partial {partial} · failed {failed} · rate-limited {rateLimited} · duplicates skipped {skippedDuplicate} · leads {leadsCaptured}",
    windowClosed: "DM window closed (>7 days)",
    simulator: "Test simulator", simulatorIntro: "Dry-run a comment against your rules. Nothing is sent and stats don't change.",
    simComment: "Comment text", simAuthor: "Commenter name", simOwn: "From my own Page/IG account",
    simTest: "Test", simWouldFire: "Would fire", simNoFire: "Nothing would be sent",
    matched: "matched", notMatched: "no match", ruleOff: "rule off",
    history: "Recent runs", historyEmpty: "No runs yet. Matched comments will appear here with delivery status.",
    statusSent: "sent", statusPartial: "partial", statusFailed: "failed",
    statusSkippedOwn: "own account skipped", statusRateLimited: "rate-limited",
    dm: "DM", publicCol: "Public reply", lead: "Lead", attempts: "attempts",
    deliverySent: "sent", deliveryFailed: "failed", deliverySkipped: "skipped", deliveryNone: "—",
    loading: "Loading automation…", loadFailed: "Automation failed to load",
    allPostsLabel: "All posts", keywordCol: "keyword",
    tabComment: "Comment-to-DM", tabFlows: "Chat flows", tabTest: "Test & runs"
  },
  ms: {
    title: "Automasi Komen-ke-DM",
    intro: "Apabila komen Facebook atau Instagram sepadan dengan kata kunci anda, Antcore menyiar balasan awam anda dan menghantar DM peribadi kepada pengomen dengan mesej dan pautan anda — kemudian menangkapnya sebagai prospek CRM.",
    triggered: "Tercetus", dmSent: "DM dihantar", leads: "Prospek ditangkap", bookings: "Tempahan",
    failed: "gagal", rateLimited: "had kadar", dmLastHour: "DM dalam sejam lepas",
    safeguards: "Perlindungan: satu DM setiap komen (dedupe), akaun Page/IG anda sendiri sentiasa dilangkau, had DM sejam melindungi Page, dan Meta hanya membenarkan balasan peribadi dalam 7 hari selepas komen.",
    mockNote: "Mock Meta aktif — DM disimulasi, tiada apa yang benar-benar dihantar.",
    fbNotConnected: "Facebook belum disambung — peraturan Facebook akan gagal sehingga anda menyambung Page dalam tab Siaran.",
    igNotConnected: "Instagram belum disambung — peraturan Instagram akan gagal sehingga anda menyambungnya dalam tab Siaran.",
    newRule: "Peraturan baharu", editRule: "Edit peraturan", noRules: "Belum ada peraturan automasi. Cipta satu — cth. kata kunci PRICE → DM pautan senarai harga anda.",
    rules: "Peraturan", enabled: "Aktif", disabled: "Mati", edit: "Edit", del: "Padam",
    deleteAsk: "Padam peraturan ini? Larian dan statistik lepas kekal dalam sejarah.",
    confirmDelete: "Ya, padam", cancel: "Batal", save: "Simpan peraturan", saving: "Sedang proses…",
    name: "Nama peraturan", nameHint: "cth. DM senarai harga",
    channel: "Saluran", facebook: "Facebook", instagram: "Instagram", both: "Kedua-dua",
    keyword: "Kata kunci", keywordHint: "cth. PRICE",
    matchType: "Padanan", contains: "Mengandungi kata kunci", exact: "Komen tepat sahaja",
    containsHint: "Tercetus apabila komen mengandungi kata kunci di mana-mana.",
    exactHint: "Tercetus hanya apabila seluruh komen ialah kata kunci (huruf besar/tanda baca diabaikan).",
    postScope: "Terpakai pada", allPosts: "Semua siaran", specificPost: "Satu siaran tertentu",
    pickPost: "Siaran", pickPostHint: "Pilih siaran yang disegerak…",
    noPostsForChannel: "Belum ada siaran disegerak dengan ID untuk saluran ini — Segar semula siaran & komen dalam tab Komen dahulu, atau guna Semua siaran.",
    publicReply: "Templat balasan awam (pilihan)",
    publicReplyHint: "cth. Hai {name}, semak peti masuk anda! 📩 — kosongkan untuk DM sahaja.",
    dmMessage: "Mesej DM", dmHint: "cth. Hai {name}, ini senarai harga kami:",
    dmLink: "Pautan DM (pilihan)", variables: "Pemboleh ubah: {name} = nama pertama pengomen, {keyword}, {link}. Pautan ditambah di hujung jika anda tidak meletak {link}.",
    captureLead: "Tangkap pengomen sebagai prospek CRM", crmTag: "Tag CRM (pilihan)",
    rateLimit: "DM maksimum sejam (seluruh syarikat)", startEnabled: "Peraturan aktif selepas simpan",
    preview: "Pratonton", publicPreview: "Balasan awam", dmPreview: "DM peribadi",
    pendingTitle: "Komen menunggu yang sepadan", pendingEmpty: "Tiada komen menunggu sepadan dengan peraturan aktif sekarang.",
    runNow: "Jalankan sekarang", running: "Sedang jalan…",
    runSummary: "Sepadan {matched} · dihantar {sent} · separa {partial} · gagal {failed} · had kadar {rateLimited} · pendua dilangkau {skippedDuplicate} · prospek {leadsCaptured}",
    windowClosed: "Tetingkap DM tutup (>7 hari)",
    simulator: "Simulator ujian", simulatorIntro: "Uji komen terhadap peraturan anda. Tiada apa dihantar dan statistik tidak berubah.",
    simComment: "Teks komen", simAuthor: "Nama pengomen", simOwn: "Daripada akaun Page/IG saya sendiri",
    simTest: "Uji", simWouldFire: "Akan tercetus", simNoFire: "Tiada apa akan dihantar",
    matched: "sepadan", notMatched: "tidak sepadan", ruleOff: "peraturan mati",
    history: "Larian terkini", historyEmpty: "Belum ada larian. Komen sepadan akan muncul di sini dengan status penghantaran.",
    statusSent: "dihantar", statusPartial: "separa", statusFailed: "gagal",
    statusSkippedOwn: "akaun sendiri dilangkau", statusRateLimited: "had kadar",
    dm: "DM", publicCol: "Balasan awam", lead: "Prospek", attempts: "percubaan",
    deliverySent: "dihantar", deliveryFailed: "gagal", deliverySkipped: "dilangkau", deliveryNone: "—",
    loading: "Memuatkan automasi…", loadFailed: "Automasi gagal dimuatkan",
    allPostsLabel: "Semua siaran", keywordCol: "kata kunci",
    tabComment: "Komen-ke-DM", tabFlows: "Aliran sembang", tabTest: "Ujian & larian"
  },
  zh: {
    title: "评论转私信自动化",
    intro: "当 Facebook 或 Instagram 评论匹配你的关键词时，Antcore 会发布你的公开回复，并向评论者发送包含你的消息和链接的私信——然后把他捕获为 CRM 线索。",
    triggered: "已触发", dmSent: "私信已发送", leads: "已捕获线索", bookings: "预约",
    failed: "失败", rateLimited: "限流", dmLastHour: "过去一小时私信",
    safeguards: "安全保护：每条评论只发一条私信（去重）、自己的主页/IG 账号永远跳过、每小时私信限流保护主页，Meta 只允许在评论后 7 天内私信回复。",
    mockNote: "Mock Meta 已开启——私信为模拟发送，不会真正发出。",
    fbNotConnected: "Facebook 未连接——连接帖子标签页中的主页之前，Facebook 规则会失败。",
    igNotConnected: "Instagram 未连接——在帖子标签页连接之前，Instagram 规则会失败。",
    newRule: "新建规则", editRule: "编辑规则", noRules: "还没有自动化规则。创建一个吧——例如关键词 PRICE → 私信发送价目表链接。",
    rules: "规则", enabled: "开启", disabled: "关闭", edit: "编辑", del: "删除",
    deleteAsk: "删除这条规则？过去的运行记录和统计会保留在历史中。",
    confirmDelete: "是，删除", cancel: "取消", save: "保存规则", saving: "处理中…",
    name: "规则名称", nameHint: "例如 价目表私信",
    channel: "渠道", facebook: "Facebook", instagram: "Instagram", both: "两者",
    keyword: "关键词", keywordHint: "例如 PRICE",
    matchType: "匹配方式", contains: "包含关键词", exact: "仅完全一致的评论",
    containsHint: "评论中任意位置包含关键词时触发。",
    exactHint: "仅当整条评论就是关键词时触发（忽略大小写/标点）。",
    postScope: "适用于", allPosts: "所有帖子", specificPost: "指定一篇帖子",
    pickPost: "帖子", pickPostHint: "选择一篇已同步的帖子…",
    noPostsForChannel: "此渠道还没有带 ID 的已同步帖子——先在评论标签页刷新帖子和评论，或使用所有帖子。",
    publicReply: "公开回复模板（可选）",
    publicReplyHint: "例如 你好 {name}，请查看你的收件箱！📩——留空则只发私信。",
    dmMessage: "私信内容", dmHint: "例如 你好 {name}，这是我们的价目表：",
    dmLink: "私信链接（可选）", variables: "变量：{name} = 评论者名字，{keyword}，{link}。如果不放置 {link}，链接会追加在末尾。",
    captureLead: "将评论者捕获为 CRM 线索", crmTag: "CRM 标签（可选）",
    rateLimit: "每小时最多私信数（全公司）", startEnabled: "保存后启用规则",
    preview: "预览", publicPreview: "公开回复", dmPreview: "私信",
    pendingTitle: "匹配的待处理评论", pendingEmpty: "目前没有待处理评论匹配已启用的规则。",
    runNow: "立即运行", running: "运行中…",
    runSummary: "匹配 {matched} · 已发送 {sent} · 部分 {partial} · 失败 {failed} · 限流 {rateLimited} · 跳过重复 {skippedDuplicate} · 线索 {leadsCaptured}",
    windowClosed: "私信窗口已关闭（>7 天）",
    simulator: "测试模拟器", simulatorIntro: "用一条评论干跑你的规则。不会发送任何内容，统计也不会变化。",
    simComment: "评论内容", simAuthor: "评论者名字", simOwn: "来自我自己的主页/IG 账号",
    simTest: "测试", simWouldFire: "将触发", simNoFire: "不会发送任何内容",
    matched: "匹配", notMatched: "不匹配", ruleOff: "规则关闭",
    history: "最近运行", historyEmpty: "还没有运行记录。匹配的评论会连同发送状态显示在这里。",
    statusSent: "已发送", statusPartial: "部分", statusFailed: "失败",
    statusSkippedOwn: "已跳过自己账号", statusRateLimited: "限流",
    dm: "私信", publicCol: "公开回复", lead: "线索", attempts: "次尝试",
    deliverySent: "已发送", deliveryFailed: "失败", deliverySkipped: "已跳过", deliveryNone: "—",
    loading: "正在加载自动化…", loadFailed: "自动化加载失败",
    allPostsLabel: "所有帖子", keywordCol: "关键词",
    tabComment: "评论转私信", tabFlows: "聊天流程", tabTest: "测试与运行"
  }
};

type RuleForm = {
  id: number | null; name: string; channel: string; keyword: string; matchType: string;
  postScope: string; externalPostId: string; postLabel: string; publicReplyTemplate: string;
  dmMessage: string; dmLink: string; captureLead: boolean; crmTag: string;
  rateLimitPerHour: number; enabled: boolean;
};

const emptyForm: RuleForm = {
  id: null, name: "", channel: "BOTH", keyword: "", matchType: "CONTAINS",
  postScope: "ALL", externalPostId: "", postLabel: "", publicReplyTemplate: "",
  dmMessage: "", dmLink: "", captureLead: true, crmTag: "", rateLimitPerHour: 30, enabled: true
};

function renderPreview(template: string, keyword: string, link: string, appendLink: boolean) {
  if (!template.trim()) return "";
  let out = template.replace(/\{name\}/g, "Aisha")
    .replace(/\{keyword\}/g, keyword || "PRICE")
    .replace(/\{link\}/g, link || "");
  if (appendLink && link.trim() && template.indexOf("{link}") < 0 && out.indexOf(link.trim()) < 0) {
    out = out.trim() + "\n" + link.trim();
  }
  return out.trim();
}

export function SocialAutomation({ company, lang, posts, facebookConnected, instagramConnected, onChanged }: {
  company: string; lang: Lang; posts: any[]; facebookConnected: boolean;
  instagramConnected: boolean; onChanged?: () => void;
}) {
  const s = STR[lang] || STR.en;
  const [data, setData] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const [form, setForm] = useState<RuleForm | null>(null);
  const [formSaved, setFormSaved] = useState<RuleForm | null>(null);
  const [formError, setFormError] = useState("");
  const [deleteId, setDeleteId] = useState<number | null>(null);
  const [simChannel, setSimChannel] = useState("FACEBOOK");
  const [simText, setSimText] = useState("");
  const [simAuthor, setSimAuthor] = useState("");
  const [simPostId, setSimPostId] = useState("");
  const [simOwn, setSimOwn] = useState(false);
  const [simResult, setSimResult] = useState<any>(null);
  const [subTab, setSubTab] = useRememberedTab("automationSubTab", "comment", ["comment", "flows"] as const);
  useEffect(() => {
    if (!form) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setForm(null); };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [form]);

  async function load() {
    try {
      const body = await api("/api/social/" + company + "/automation");
      setData(body);
      setError("");
    } catch (err) {
      setError(err instanceof Error ? err.message : s.loadFailed);
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => { load(); }, [company]);

  const rules: any[] = data?.rules || [];
  const runs: any[] = data?.runs || [];
  const pending: any[] = data?.pendingMatched || [];
  const stats = data?.stats || {};

  function channelPosts(channel: string) {
    return (posts || []).filter((post) => post.externalPostId
      && (channel === "BOTH" || String(post.platform || "").toUpperCase() === channel));
  }

  function openCreate() {
    setForm({ ...emptyForm });
    setFormSaved({ ...emptyForm });
    setFormError("");
  }

  function openEdit(rule: any) {
    setForm({
      id: Number(rule.id), name: rule.name || "", channel: rule.channel || "BOTH",
      keyword: rule.keyword || "", matchType: rule.matchType || "CONTAINS",
      postScope: rule.postScope || "ALL", externalPostId: rule.externalPostId || "",
      postLabel: rule.postLabel || "", publicReplyTemplate: rule.publicReplyTemplate || "",
      dmMessage: rule.dmMessage || "", dmLink: rule.dmLink || "",
      captureLead: rule.captureLead !== false, crmTag: rule.crmTag || "",
      rateLimitPerHour: Number(rule.rateLimitPerHour || 30), enabled: rule.enabled !== false
    });
    setFormSaved({
      id: Number(rule.id), name: rule.name || "", channel: rule.channel || "BOTH",
      keyword: rule.keyword || "", matchType: rule.matchType || "CONTAINS",
      postScope: rule.postScope || "ALL", externalPostId: rule.externalPostId || "",
      postLabel: rule.postLabel || "", publicReplyTemplate: rule.publicReplyTemplate || "",
      dmMessage: rule.dmMessage || "", dmLink: rule.dmLink || "",
      captureLead: rule.captureLead !== false, crmTag: rule.crmTag || "",
      rateLimitPerHour: Number(rule.rateLimitPerHour || 30), enabled: rule.enabled !== false
    });
    setFormError("");
  }

  async function saveRule(event: React.FormEvent) {
    event.preventDefault();
    if (!form || busy) return;
    setBusy("save");
    setFormError("");
    try {
      const payload = { ...form };
      delete (payload as any).id;
      if (form.id == null) {
        await api("/api/social/" + company + "/automation/rules", {
          method: "POST", headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload)
        });
      } else {
        await api("/api/social/" + company + "/automation/rules/" + form.id, {
          method: "PUT", headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload)
        });
      }
      setForm(null);
      await load();
      if (onChanged) onChanged();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : "Save failed");
    } finally {
      setBusy("");
    }
  }

  async function toggleRule(rule: any) {
    if (busy) return;
    setBusy("toggle-" + rule.id);
    try {
      await api("/api/social/" + company + "/automation/rules/" + rule.id + "/enabled", {
        method: "PUT", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ enabled: !rule.enabled })
      });
      await load();
      if (onChanged) onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Update failed");
    } finally {
      setBusy("");
    }
  }

  async function deleteRule(ruleId: number) {
    if (busy) return;
    setBusy("delete-" + ruleId);
    try {
      await api("/api/social/" + company + "/automation/rules/" + ruleId, { method: "DELETE" });
      setDeleteId(null);
      await load();
      if (onChanged) onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Delete failed");
    } finally {
      setBusy("");
    }
  }

  async function runNow() {
    if (busy) return;
    setBusy("run");
    setNote("");
    setError("");
    try {
      const body = await api("/api/social/" + company + "/automation/run", { method: "POST" });
      setData(body);
      const sum = body.summary || {};
      setNote(s.runSummary
        .replace("{matched}", String(sum.matched ?? 0))
        .replace("{sent}", String(sum.sent ?? 0))
        .replace("{partial}", String(sum.partial ?? 0))
        .replace("{failed}", String(sum.failed ?? 0))
        .replace("{rateLimited}", String(sum.rateLimited ?? 0))
        .replace("{skippedDuplicate}", String(sum.skippedDuplicate ?? 0))
        .replace("{leadsCaptured}", String(sum.leadsCaptured ?? 0)));
      if (onChanged) onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Run failed");
    } finally {
      setBusy("");
    }
  }

  async function simulate() {
    if (busy || !simText.trim()) return;
    setBusy("simulate");
    try {
      const body = await api("/api/social/" + company + "/automation/simulate", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          channel: simChannel, commentText: simText, authorName: simAuthor,
          externalPostId: simPostId || null, fromPage: simOwn
        })
      });
      setSimResult(body);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Simulator failed");
    } finally {
      setBusy("");
    }
  }

  function statusLabel(status: string) {
    if (status === "SENT") return s.statusSent;
    if (status === "PARTIAL") return s.statusPartial;
    if (status === "FAILED") return s.statusFailed;
    if (status === "SKIPPED_OWN") return s.statusSkippedOwn;
    if (status === "RATE_LIMITED") return s.statusRateLimited;
    return String(status || "").toLowerCase();
  }

  function statusTone(status: string) {
    if (status === "SENT") return "bg-emerald-950 text-emerald-200";
    if (status === "PARTIAL" || status === "RATE_LIMITED") return "bg-amber-950/80 text-amber-200";
    if (status === "FAILED") return "bg-red-950/70 text-red-200";
    return "bg-slate-800 text-slate-400";
  }

  function deliveryLabel(value: string) {
    if (value === "SENT") return s.deliverySent;
    if (value === "FAILED") return s.deliveryFailed;
    if (value === "SKIPPED") return s.deliverySkipped;
    return s.deliveryNone;
  }

  function when(value: unknown) {
    if (!value) return "—";
    const date = new Date(String(value));
    if (Number.isNaN(date.getTime())) return String(value);
    return new Intl.DateTimeFormat("en-CA", {
      timeZone: "Asia/Kuala_Lumpur", month: "2-digit", day: "2-digit",
      hour: "2-digit", minute: "2-digit", hour12: false
    }).format(date);
  }

  const statCards = [
    { label: s.triggered, value: stats.triggered ?? 0 },
    { label: s.dmSent, value: stats.dmSent ?? 0 },
    { label: s.leads, value: stats.leads ?? 0 },
    { label: s.bookings, value: stats.bookings ?? 0 }
  ];

  return (
    <div className="space-y-6">
      <section className={card}>
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0">
            <h2 className="text-base font-medium text-slate-100">{s.title}</h2>
            <p className="mt-1 max-w-3xl text-sm leading-6 text-slate-400">{s.intro}</p>
          </div>
          <button type="button" className={goldBtn} onClick={openCreate}>{s.newRule}</button>
        </div>
        {initialLoading && !data ? (
          <SkeletonCards count={4} gridClassName="mt-4 grid grid-cols-2 gap-3 lg:grid-cols-4" />
        ) : (
        <div className="mt-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
          {statCards.map((item) => (
            <div key={item.label} className="rounded-xl border border-[rgba(216,180,106,.25)] bg-[#0b1426] px-4 py-3">
              <div className="text-2xl font-bold text-[#f1dba4]">{item.value}</div>
              <div className="mt-0.5 text-[11px] font-medium uppercase tracking-[0.14em] text-slate-500">{item.label}</div>
            </div>
          ))}
        </div>
        )}
        {initialLoading && !data
          ? <SkeletonBlock className="mt-3 h-3 w-56 max-w-full" />
          : (
            <p className="mt-3 text-xs text-slate-500">
              {stats.failed ?? 0} {s.failed} · {stats.rateLimited ?? 0} {s.rateLimited} · {data?.dmSentLastHour ?? 0} {s.dmLastHour}
            </p>
          )}
        <p className="mt-2 rounded-lg border border-slate-800 bg-[#0b1426] px-3 py-2 text-xs leading-5 text-slate-400">{s.safeguards}</p>
        {data?.mock && <p className="mt-2 text-xs text-amber-200/90">{s.mockNote}</p>}
        {!initialLoading && !facebookConnected && <p className="mt-2 text-xs text-amber-200/90">{s.fbNotConnected}</p>}
        {!initialLoading && !instagramConnected && <p className="mt-2 text-xs text-amber-200/90">{s.igNotConnected}</p>}
        {error && (
          <p className="mt-3 flex flex-wrap items-center gap-2 text-sm text-red-300">
            {error}
            <button type="button" className={ghostBtn} onClick={() => { setInitialLoading(!data); load(); }}>
              {lang === "zh" ? "重试" : lang === "ms" ? "Cuba lagi" : "Retry"}
            </button>
          </p>
        )}
        {note && <p className="mt-3 text-sm text-emerald-200">{note}</p>}
      </section>

      <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Automation">
        {([
          { id: "comment", text: s.tabComment, badge: pending.length },
          { id: "flows", text: s.tabFlows, badge: 0 }
        ] as const).map((item) => (
          <button key={item.id} type="button" role="tab" aria-selected={subTab === item.id}
            className={"rounded-full px-4 py-2 text-sm font-semibold transition "
              + (subTab === item.id ? "bg-gold-grad text-[#1a1206] shadow-gold" : "border border-slate-700 text-slate-300 hover:bg-slate-800")}
            onClick={() => setSubTab(item.id)}>
            {item.text}
            {item.badge > 0 && <span className="ml-1.5 rounded-full bg-red-600 px-1.5 py-px text-[10px] font-bold text-white">{item.badge > 9 ? "9+" : item.badge}</span>}
          </button>
        ))}
      </div>
      {subTab === "comment" && pending.length > 0 && (
      <section className={card}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="text-base font-medium text-slate-100">
            {s.pendingTitle}
            {pending.length > 0 && (
              <span className="ml-2 rounded-full bg-red-600 px-2 py-0.5 text-xs font-bold text-white">{pending.length}</span>
            )}
          </h3>
          <button type="button" className={goldBtn} disabled={busy !== "" || pending.length === 0 || (initialLoading && !data)} onClick={runNow}>
            {busy === "run" && <BusySpinner onDark />}
            {busy === "run" ? s.running : s.runNow}
          </button>
        </div>
        {initialLoading && !data ? (
          <SkeletonRows count={3} className="mt-3" />
        ) : pending.length === 0 ? (
          <p className="mt-3 text-sm text-slate-500">{s.pendingEmpty}</p>
        ) : (
          <ul className="mt-3 divide-y divide-slate-800 overflow-hidden rounded-xl border border-slate-800">
            {pending.map((row) => (
              <li key={row.commentId} className="bg-[#0b1426] px-4 py-3">
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                  <span className={"rounded-full px-2 py-0.5 text-[11px] font-bold "
                    + (row.platform === "INSTAGRAM" ? "bg-pink-950 text-pink-200" : "bg-blue-950 text-blue-200")}>
                    {row.platform === "INSTAGRAM" ? "Instagram" : "Facebook"}
                  </span>
                  <span className="text-sm text-slate-100">{row.authorName || "—"}</span>
                  <span className="rounded-full border border-[rgba(216,180,106,.4)] px-2 py-0.5 text-[11px] text-[#f1dba4]">
                    {row.ruleName} · {s.keywordCol} “{row.keyword}”
                  </span>
                  <span className="text-xs text-slate-500">{when(row.commentedAt)}</span>
                  {row.dmWindowOpen === false && (
                    <span className="rounded-full bg-red-950/70 px-2 py-0.5 text-[11px] text-red-200">{s.windowClosed}</span>
                  )}
                  {row.previousStatus && (
                    <span className={"rounded-full px-2 py-0.5 text-[11px] " + statusTone(row.previousStatus)}>
                      {statusLabel(row.previousStatus)}
                    </span>
                  )}
                </div>
                <p className="mt-1 text-sm leading-6 text-slate-300">{row.message}</p>
              </li>
            ))}
          </ul>
        )}
      </section>
      )}

      {subTab === "comment" && (
      <section className={card}>
        <h3 className="text-base font-medium text-slate-100">{s.rules}</h3>
        {initialLoading && !data ? (
          <SkeletonRows count={3} className="mt-3" />
        ) : rules.length === 0 ? (
          <p className="mt-3 text-sm text-slate-500">{s.noRules}</p>
        ) : (
          <ul className="mt-3 divide-y divide-slate-800 overflow-hidden rounded-xl border border-slate-800">
            {rules.map((rule) => (
              <li key={rule.id} className="bg-[#0b1426] px-4 py-2.5">
                <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
                  <span className="text-sm font-semibold text-slate-100">{rule.name}</span>
                  <span className="rounded-full bg-gold-grad px-2 py-0.5 text-[11px] font-bold text-[#1a1206]">“{rule.keyword}”</span>
                  <span className="rounded-full border border-slate-700 px-2 py-0.5 text-[11px] text-slate-300">
                    {rule.channel === "FACEBOOK" ? s.facebook : rule.channel === "INSTAGRAM" ? s.instagram : s.both}
                    {" · "}{rule.matchType === "EXACT" ? s.exact : s.contains}
                    {" · "}{rule.postScope === "SPECIFIC" ? (rule.postLabel || rule.externalPostId) : s.allPostsLabel}
                  </span>
                  <span className="ml-auto flex items-center gap-2">
                    <button type="button" aria-pressed={rule.enabled} disabled={busy !== ""}
                      className={"rounded-full px-3 py-1 text-xs font-bold disabled:opacity-50 "
                        + (rule.enabled ? "bg-emerald-900 text-emerald-100" : "bg-slate-800 text-slate-400")}
                      onClick={() => toggleRule(rule)}>
                      {busy === "toggle-" + rule.id ? s.saving : rule.enabled ? s.enabled : s.disabled}
                    </button>
                    <button type="button" className={ghostBtn} disabled={busy !== ""} onClick={() => openEdit(rule)}>{s.edit}</button>
                    <button type="button" className={ghostBtn + " text-red-300"} disabled={busy !== ""}
                      onClick={() => setDeleteId(Number(rule.id))}>{s.del}</button>
                  </span>
                </div>
                {rule.publicReplyTemplate && (
                  <p className="mt-2 text-xs leading-5 text-slate-400">{s.publicPreview}: {rule.publicReplyTemplate}</p>
                )}
                <p className="mt-1 line-clamp-2 text-xs leading-5 text-slate-400">
                  {s.dmPreview}: {rule.dmMessage}{rule.dmLink ? " " + rule.dmLink : ""}
                </p>
                <p className="mt-2 text-xs text-[#f1dba4]">
                  {s.triggered} {rule.stats?.triggered ?? 0} · {s.dmSent} {rule.stats?.dmSent ?? 0}
                  {" · "}{s.leads} {rule.stats?.leads ?? 0} · {s.bookings} {rule.stats?.bookings ?? 0}
                  {" · "}{rule.stats?.failed ?? 0} {s.failed}
                </p>
                {deleteId === Number(rule.id) && (
                  <div className="mt-3 flex flex-wrap items-center gap-2 rounded-lg border border-red-900/60 bg-red-950/30 px-3 py-2">
                    <span className="text-xs text-red-200">{s.deleteAsk}</span>
                    <button type="button" className="rounded-full bg-red-700 px-3 py-1 text-xs font-bold text-white disabled:opacity-50"
                      disabled={busy !== ""} onClick={() => deleteRule(Number(rule.id))}>
                      {busy === "delete-" + rule.id ? s.saving : s.confirmDelete}
                    </button>
                    <button type="button" className={ghostBtn} onClick={() => setDeleteId(null)}>{s.cancel}</button>
                  </div>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>
      )}

      {subTab === "comment" && (
      <details className={card}>
        <summary className="cursor-pointer text-base font-medium text-slate-100">{s.tabTest}</summary>
        <div className="mt-4 space-y-6">
      <section>
        <h3 className="text-base font-medium text-slate-100">{s.simulator}</h3>
        <p className="mt-1 text-sm text-slate-400">{s.simulatorIntro}</p>
        <div className="mt-4 grid gap-4 sm:grid-cols-2">
          <label className="block">
            <span className={label}>{s.channel}</span>
            <select className={input} value={simChannel} onChange={(e) => setSimChannel(e.target.value)}>
              <option value="FACEBOOK">{s.facebook}</option>
              <option value="INSTAGRAM">{s.instagram}</option>
            </select>
          </label>
          <label className="block">
            <span className={label}>{s.simAuthor}</span>
            <input className={input} value={simAuthor} placeholder="Aisha Rahman"
              onChange={(e) => setSimAuthor(e.target.value)} />
          </label>
          <label className="block sm:col-span-2">
            <span className={label}>{s.simComment}</span>
            <input className={input} value={simText} placeholder="PRICE please"
              onChange={(e) => setSimText(e.target.value)}
              onKeyDown={(e) => { if (e.key === "Enter") simulate(); }} />
          </label>
          <label className="block">
            <span className={label}>{s.pickPost} ({s.allPostsLabel})</span>
            <select className={input} value={simPostId} onChange={(e) => setSimPostId(e.target.value)}>
              <option value="">{s.allPostsLabel}</option>
              {channelPosts(simChannel).map((post) => (
                <option key={post.id} value={String(post.externalPostId)}>
                  {String(post.caption || post.externalPostId).slice(0, 70)}
                </option>
              ))}
            </select>
          </label>
          <label className="flex items-end gap-2 pb-2 text-sm text-slate-300">
            <input type="checkbox" checked={simOwn} onChange={(e) => setSimOwn(e.target.checked)} />
            {s.simOwn}
          </label>
        </div>
        <div className="mt-4 flex justify-end">
          <button type="button" className={goldBtn} disabled={busy !== "" || !simText.trim()} onClick={simulate}>
            {busy === "simulate" && <BusySpinner onDark />}
            {busy === "simulate" ? s.saving : s.simTest}
          </button>
        </div>
        {simResult && (
          <div className="mt-4 rounded-xl border border-[rgba(216,180,106,.3)] bg-[#0b1426] px-4 py-3">
            <p className="text-sm font-semibold text-[#f1dba4]">
              {simResult.wouldFireRuleName
                ? s.simWouldFire + ": " + simResult.wouldFireRuleName
                : s.simNoFire}
            </p>
            <ul className="mt-2 space-y-2">
              {(simResult.results || []).map((row: any) => (
                <li key={row.ruleId} className="text-sm text-slate-300">
                  <span className={"mr-2 rounded-full px-2 py-0.5 text-[11px] font-bold "
                    + (row.matched ? "bg-emerald-950 text-emerald-200" : "bg-slate-800 text-slate-400")}>
                    {row.matched ? s.matched : s.notMatched}
                  </span>
                  {row.ruleName}{!row.enabled ? " (" + s.ruleOff + ")" : ""}
                  {row.matched && row.publicReply && (
                    <span className="mt-1 block text-xs text-slate-400">{s.publicPreview}: {row.publicReply}</span>
                  )}
                  {row.matched && row.dmMessage && (
                    <span className="mt-1 block whitespace-pre-wrap text-xs text-slate-400">{s.dmPreview}: {row.dmMessage}</span>
                  )}
                </li>
              ))}
            </ul>
            {(simResult.notes || []).map((noteText: string) => (
              <p key={noteText} className="mt-2 text-xs text-amber-200/90">{noteText}</p>
            ))}
          </div>
        )}
      </section>

      <section>
        <h3 className="text-base font-medium text-slate-100">{s.history}</h3>
        {initialLoading && !data ? (
          <SkeletonRows count={3} className="mt-3" />
        ) : runs.length === 0 ? (
          <p className="mt-3 text-sm text-slate-500">{s.historyEmpty}</p>
        ) : (
          <ul className="mt-3 divide-y divide-slate-800 overflow-hidden rounded-xl border border-slate-800">
            {runs.map((run) => (
              <li key={run.id} className="bg-[#0b1426] px-4 py-3">
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                  <span className={"rounded-full px-2 py-0.5 text-[11px] font-bold " + statusTone(run.status)}>
                    {statusLabel(run.status)}
                  </span>
                  <span className="text-sm text-slate-100">{run.authorName || "—"}</span>
                  <span className="text-xs text-slate-400">{run.ruleName || "—"} · “{run.matchedKeyword}”</span>
                  <span className="text-xs text-slate-500">{when(run.createdAt)}</span>
                  <span className="text-xs text-slate-400">
                    {s.dm}: {deliveryLabel(run.dmStatus)} · {s.publicCol}: {deliveryLabel(run.publicReplyStatus)}
                    {run.leadId ? " · " + s.lead + " ✓" : ""} · {run.attempts} {s.attempts}
                    {run.mock ? " · mock" : ""}
                  </span>
                </div>
                {run.commentText && <p className="mt-1 text-sm text-slate-300">{run.commentText}</p>}
                {run.errorMessage && <p className="mt-1 text-xs leading-5 text-red-300">{run.errorMessage}</p>}
              </li>
            ))}
          </ul>
        )}
      </section>
        </div>
      </details>
      )}

      {form && (
        <div className="fixed inset-0 z-[60] flex items-center justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setForm(null)}>
          <form onSubmit={saveRule} role="dialog" aria-modal="true"
            aria-labelledby="social-automation-title"
            className="flex max-h-[min(46rem,90vh)] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-gold-500/30 bg-[#0f1a31] shadow-2xl"
            onClick={(event) => event.stopPropagation()}>
            <div className="flex items-center justify-between gap-3 border-b border-slate-800 px-4 py-3">
              <h2 id="social-automation-title" className="text-base font-medium text-slate-100">
                {form.id == null ? s.newRule : s.editRule}
              </h2>
              <button type="button" aria-label={s.cancel}
                className="rounded bg-slate-800 px-2 py-1 text-slate-100 hover:bg-slate-700"
                onClick={() => setForm(null)}>×</button>
            </div>
            <div className="overflow-y-auto px-4 py-4">
              <div className="grid gap-4 sm:grid-cols-2">
                <label className="block">
                  <span className={label}>{s.name}</span>
                  <input className={input} value={form.name} placeholder={s.nameHint}
                    onChange={(e) => setForm({ ...form, name: e.target.value })} />
                </label>
                <label className="block">
                  <span className={label}>{s.keyword}</span>
                  <input className={input} value={form.keyword} placeholder={s.keywordHint}
                    onChange={(e) => setForm({ ...form, keyword: e.target.value })} />
                </label>
                <div>
                  <span className={label}>{s.channel}</span>
                  <div className="flex flex-wrap gap-1.5">
                    {[
                      { id: "FACEBOOK", text: s.facebook },
                      { id: "INSTAGRAM", text: s.instagram },
                      { id: "BOTH", text: s.both }
                    ].map((item) => (
                      <button key={item.id} type="button" aria-pressed={form.channel === item.id}
                        className={"rounded-full px-3 py-1.5 text-xs font-medium transition "
                          + (form.channel === item.id
                            ? "bg-gold-grad text-[#1a1206] shadow-gold"
                            : "border border-slate-700 text-slate-300 hover:bg-slate-800")}
                        onClick={() => setForm({ ...form, channel: item.id, externalPostId: "", postLabel: "" })}>
                        {item.text}
                      </button>
                    ))}
                  </div>
                </div>
                <div>
                  <span className={label}>{s.matchType}</span>
                  <div className="flex flex-wrap gap-1.5">
                    {[
                      { id: "CONTAINS", text: s.contains },
                      { id: "EXACT", text: s.exact }
                    ].map((item) => (
                      <button key={item.id} type="button" aria-pressed={form.matchType === item.id}
                        className={"rounded-full px-3 py-1.5 text-xs font-medium transition "
                          + (form.matchType === item.id
                            ? "bg-gold-grad text-[#1a1206] shadow-gold"
                            : "border border-slate-700 text-slate-300 hover:bg-slate-800")}
                        onClick={() => setForm({ ...form, matchType: item.id })}>
                        {item.text}
                      </button>
                    ))}
                  </div>
                  <p className="mt-1.5 text-xs text-slate-500">
                    {form.matchType === "EXACT" ? s.exactHint : s.containsHint}
                  </p>
                </div>
                <div>
                  <span className={label}>{s.postScope}</span>
                  <div className="flex flex-wrap gap-1.5">
                    {[
                      { id: "ALL", text: s.allPosts },
                      { id: "SPECIFIC", text: s.specificPost }
                    ].map((item) => (
                      <button key={item.id} type="button" aria-pressed={form.postScope === item.id}
                        className={"rounded-full px-3 py-1.5 text-xs font-medium transition "
                          + (form.postScope === item.id
                            ? "bg-gold-grad text-[#1a1206] shadow-gold"
                            : "border border-slate-700 text-slate-300 hover:bg-slate-800")}
                        onClick={() => setForm({ ...form, postScope: item.id })}>
                        {item.text}
                      </button>
                    ))}
                  </div>
                </div>
                {form.postScope === "SPECIFIC" && (
                  <label className="block">
                    <span className={label}>{s.pickPost}</span>
                    <select className={input} value={form.externalPostId}
                      onChange={(e) => {
                        const post = channelPosts(form.channel)
                          .find((row) => String(row.externalPostId) === e.target.value);
                        setForm({
                          ...form, externalPostId: e.target.value,
                          postLabel: post ? String(post.caption || "").slice(0, 120) : ""
                        });
                      }}>
                      <option value="">{s.pickPostHint}</option>
                      {channelPosts(form.channel).map((post) => (
                        <option key={post.id} value={String(post.externalPostId)}>
                          {(String(post.platform || "").toUpperCase() === "INSTAGRAM" ? "IG · " : "FB · ")
                            + String(post.caption || post.externalPostId).slice(0, 70)}
                        </option>
                      ))}
                    </select>
                    {channelPosts(form.channel).length === 0 && (
                      <span className="mt-1.5 block text-xs text-amber-200/90">{s.noPostsForChannel}</span>
                    )}
                  </label>
                )}
                <label className="block sm:col-span-2">
                  <span className={label}>{s.publicReply}</span>
                  <textarea className={input + " min-h-[4rem] resize-y"} value={form.publicReplyTemplate}
                    placeholder={s.publicReplyHint}
                    onChange={(e) => setForm({ ...form, publicReplyTemplate: e.target.value })} />
                </label>
                <label className="block sm:col-span-2">
                  <span className={label}>{s.dmMessage}</span>
                  <textarea className={input + " min-h-[5.5rem] resize-y"} value={form.dmMessage}
                    placeholder={s.dmHint}
                    onChange={(e) => setForm({ ...form, dmMessage: e.target.value })} />
                </label>
                <label className="block sm:col-span-2">
                  <span className={label}>{s.dmLink}</span>
                  <input className={input} value={form.dmLink} placeholder="https://"
                    onChange={(e) => setForm({ ...form, dmLink: e.target.value })} />
                  <span className="mt-1.5 block text-xs text-slate-500">{s.variables}</span>
                </label>
                <label className="flex items-center gap-2 text-sm text-slate-300">
                  <input type="checkbox" checked={form.captureLead}
                    onChange={(e) => setForm({ ...form, captureLead: e.target.checked })} />
                  {s.captureLead}
                </label>
                <label className="block">
                  <span className={label}>{s.crmTag}</span>
                  <input className={input} value={form.crmTag} placeholder="price-lead"
                    onChange={(e) => setForm({ ...form, crmTag: e.target.value })} />
                </label>
                <label className="block">
                  <span className={label}>{s.rateLimit}</span>
                  <input className={input} type="number" min={1} max={500} value={form.rateLimitPerHour}
                    onChange={(e) => setForm({ ...form, rateLimitPerHour: Number(e.target.value) })} />
                </label>
                <label className="flex items-center gap-2 text-sm text-slate-300">
                  <input type="checkbox" checked={form.enabled}
                    onChange={(e) => setForm({ ...form, enabled: e.target.checked })} />
                  {s.startEnabled}
                </label>
              </div>

              <div className="mt-5 rounded-xl border border-[rgba(216,180,106,.3)] bg-[#0b1426] px-4 py-3">
                <div className="text-[11px] font-medium uppercase tracking-[0.14em] text-slate-500">{s.preview}</div>
                {renderPreview(form.publicReplyTemplate, form.keyword, form.dmLink, false) && (
                  <p className="mt-2 text-sm text-slate-300">
                    <span className="text-xs text-slate-500">{s.publicPreview}: </span>
                    {renderPreview(form.publicReplyTemplate, form.keyword, form.dmLink, false)}
                  </p>
                )}
                <p className="mt-2 whitespace-pre-wrap text-sm text-slate-100">
                  <span className="text-xs text-slate-500">{s.dmPreview}: </span>
                  {renderPreview(form.dmMessage, form.keyword, form.dmLink, true) || "—"}
                </p>
              </div>

              {formError && <p className="mt-3 text-sm text-red-300">{formError}</p>}
              <div className="mt-5 flex flex-wrap justify-end gap-2">
                <button type="button" className={ghostBtn} onClick={() => setForm(null)}>{s.cancel}</button>
                <button type="submit" className={goldBtn}
                  disabled={submitDisabled({ busy, dirty: isDirty(formSaved, form),
                    valid: !!form.name.trim() && !!form.keyword.trim() && !!form.dmMessage.trim()
                      && (!form.dmLink.trim() || /^https:\/\//i.test(form.dmLink.trim())) })}>
                  {busy === "save" && <BusySpinner onDark />}
                  {busy === "save" ? s.saving : s.save}
                </button>
              </div>
            </div>
          </form>
        </div>
      )}
      {subTab === "flows" && <FlowAutomation company={company} lang={lang} />}
    </div>
  );
}
