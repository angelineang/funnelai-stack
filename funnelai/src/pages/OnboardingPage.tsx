import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { industries, industryLabel } from "../lib/industries";
import { clampStep, stepForHealthCode, stepStatus } from "../lib/onboarding";
import type { Lang } from "../lib/types";
import { MetaConnectGuide } from "../components/MetaConnect";

const card = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-card";
const input = "w-full rounded-lg border border-slate-700 bg-[#0d1424] px-3 py-2 text-sm text-slate-100";
const goldBtn = "rounded-full bg-gold-grad px-5 py-2.5 text-sm font-bold text-[#1a1206] shadow-gold disabled:opacity-50";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-amber-100 disabled:opacity-50";
const linkBtn = "text-sm font-semibold text-amber-200 underline-offset-2 hover:underline";

const copy: Record<Lang, Record<string, string>> = {
  en: {
    title: "Set up your business", subtitle: "Six steps to go live. Progress is saved — leave and resume any time.",
    s1: "Business profile", s2: "Connect channels", s3: "Import knowledge", s4: "Import contacts", s5: "Booking calendar", s6: "Go live",
    back: "Back", skip: "Skip for now", continue: "Continue", working: "Working…", saved: "Saved.", done: "Done", skipped: "Skipped",
    name: "Business name", industry: "Industry template", description: "What does your business do?", address: "Address",
    phone: "Business phone", website: "Website", language: "Bot language",
    templateNote: "Saving seeds starter knowledge, an inactive promo draft and a persona suggestion for your industry. Nothing you already wrote is overwritten.",
    seeded: "Template seeded", seededKnowledge: "starter knowledge", seededPromo: "promo draft (inactive)", seededPersona: "persona suggestion",
    channelsNote: "Connect at least one channel so customers can reach your bot.",
    connected: "Connected", notConnected: "Not connected", connect: "Connect",
    waHint: "Meta WhatsApp phone number ID", waConnect: "Connect WhatsApp", manageDashboard: "Manage channels on Dashboard",
    knowledgeNote: "Upload a price list, menu or FAQ, or paste text. The bot answers from this.",
    knowledgeCount: "knowledge items stored", kTitle: "Title", kText: "Paste your services, prices, hours, location…",
    addText: "Add text", upload: "Upload file", openKnowledge: "Open Train the bot",
    contactsNote: "CSV with columns name,phone (optional email,opt_in,tag). One contact per row.",
    contactsCount: "contacts in CRM", optedIn: "opted in", pasteCsv: "…or paste CSV here", chooseCsv: "Choose CSV file",
    optIn: "Mark these contacts as WhatsApp opted in", attest: "I confirm these contacts agreed to receive WhatsApp messages from my business.",
    importBtn: "Import contacts", imported: "imported", updated: "updated", skippedRows: "skipped",
    calendarNote: "Set services and hours so the bot can offer times. Your team confirms every booking — the bot never promises a slot.",
    calEnabled: "Booking calendar on", teamConfirm: "Team confirms bookings (recommended)",
    teamConfirmHint: "On: requests wait for your team. Off: free slots auto-confirm.",
    services: "Services", serviceName: "Service name", minutes: "Minutes", addService: "Add service",
    hours: "Opening hours", open: "Open", close: "Close", saveHours: "Save hours", openCalendar: "Open Booking calendar",
    mon: "Mon", tue: "Tue", wed: "Wed", thu: "Thu", fri: "Fri", sat: "Sat", sun: "Sun",
    health: "Go-live health check", score: "Setup score", blockers: "Blockers — fix before going live",
    warnings: "Warnings — can fix later", fix: "Fix", ready: "Ready to go live.",
    testBot: "Test your bot", testPlaceholder: "Ask like a customer, e.g. What are your opening hours?",
    ask: "Ask", botReply: "Bot reply", tested: "Tested",
    finish: "Finish — go live", completed: "You are live. Setup complete.", revisit: "You can revisit any step to update your setup.",
    profile: "Business profile is incomplete", channel: "No channel connected", knowledge: "No knowledge imported",
    contacts: "No contacts imported yet", calendar: "Booking calendar is not ready",
    testBotWarn: "Bot not tested yet", teamConfirmWarn: "Auto-confirm is on — bookings confirm without your team",
    loadFailed: "Could not load setup."
  },
  ms: {
    title: "Sediakan perniagaan anda", subtitle: "Enam langkah untuk mula beroperasi. Kemajuan disimpan — sambung bila-bila masa.",
    s1: "Profil perniagaan", s2: "Sambung saluran", s3: "Import pengetahuan", s4: "Import kenalan", s5: "Kalendar tempahan", s6: "Mula beroperasi",
    back: "Kembali", skip: "Langkau dahulu", continue: "Teruskan", working: "Sedang proses…", saved: "Disimpan.", done: "Selesai", skipped: "Dilangkau",
    name: "Nama perniagaan", industry: "Templat industri", description: "Apakah perniagaan anda?", address: "Alamat",
    phone: "Telefon perniagaan", website: "Laman web", language: "Bahasa bot",
    templateNote: "Menyimpan akan menambah pengetahuan permulaan, draf promosi tidak aktif dan cadangan persona mengikut industri. Kandungan sedia ada tidak ditimpa.",
    seeded: "Templat ditambah", seededKnowledge: "pengetahuan permulaan", seededPromo: "draf promosi (tidak aktif)", seededPersona: "cadangan persona",
    channelsNote: "Sambung sekurang-kurangnya satu saluran supaya pelanggan boleh hubungi bot anda.",
    connected: "Disambung", notConnected: "Belum disambung", connect: "Sambung",
    waHint: "ID nombor telefon WhatsApp Meta", waConnect: "Sambung WhatsApp", manageDashboard: "Urus saluran di Papan pemuka",
    knowledgeNote: "Muat naik senarai harga, menu atau FAQ, atau tampal teks. Bot menjawab daripada ini.",
    knowledgeCount: "item pengetahuan disimpan", kTitle: "Tajuk", kText: "Tampal perkhidmatan, harga, waktu operasi, lokasi…",
    addText: "Tambah teks", upload: "Muat naik fail", openKnowledge: "Buka Latih bot",
    contactsNote: "CSV dengan lajur name,phone (pilihan email,opt_in,tag). Satu kenalan setiap baris.",
    contactsCount: "kenalan dalam CRM", optedIn: "telah opt-in", pasteCsv: "…atau tampal CSV di sini", chooseCsv: "Pilih fail CSV",
    optIn: "Tanda kenalan ini sebagai opt-in WhatsApp", attest: "Saya sahkan kenalan ini bersetuju menerima mesej WhatsApp daripada perniagaan saya.",
    importBtn: "Import kenalan", imported: "diimport", updated: "dikemas kini", skippedRows: "dilangkau",
    calendarNote: "Tetapkan perkhidmatan dan waktu supaya bot boleh cadangkan masa. Pasukan anda sahkan setiap tempahan — bot tidak pernah janjikan slot.",
    calEnabled: "Kalendar tempahan hidup", teamConfirm: "Pasukan sahkan tempahan (disyorkan)",
    teamConfirmHint: "Hidup: permintaan menunggu pasukan anda. Mati: slot kosong disahkan automatik.",
    services: "Perkhidmatan", serviceName: "Nama perkhidmatan", minutes: "Minit", addService: "Tambah perkhidmatan",
    hours: "Waktu operasi", open: "Buka", close: "Tutup", saveHours: "Simpan waktu", openCalendar: "Buka Kalendar tempahan",
    mon: "Isn", tue: "Sel", wed: "Rab", thu: "Kha", fri: "Jum", sat: "Sab", sun: "Aha",
    health: "Semakan kesihatan sebelum beroperasi", score: "Skor persediaan", blockers: "Penghalang — betulkan sebelum beroperasi",
    warnings: "Amaran — boleh betulkan kemudian", fix: "Betulkan", ready: "Sedia untuk beroperasi.",
    testBot: "Uji bot anda", testPlaceholder: "Tanya seperti pelanggan, cth. Pukul berapa anda buka?",
    ask: "Tanya", botReply: "Balasan bot", tested: "Telah diuji",
    finish: "Selesai — mula beroperasi", completed: "Anda sudah beroperasi. Persediaan selesai.", revisit: "Anda boleh semak semula mana-mana langkah untuk kemas kini persediaan.",
    profile: "Profil perniagaan belum lengkap", channel: "Tiada saluran disambung", knowledge: "Tiada pengetahuan diimport",
    contacts: "Tiada kenalan diimport lagi", calendar: "Kalendar tempahan belum sedia",
    testBotWarn: "Bot belum diuji", teamConfirmWarn: "Pengesahan automatik hidup — tempahan disahkan tanpa pasukan anda",
    loadFailed: "Tidak dapat memuatkan persediaan."
  },
  zh: {
    title: "设置您的业务", subtitle: "六个步骤即可上线。进度会自动保存，随时回来继续。",
    s1: "业务资料", s2: "连接渠道", s3: "导入知识", s4: "导入联系人", s5: "预约日历", s6: "上线",
    back: "返回", skip: "暂时跳过", continue: "继续", working: "处理中…", saved: "已保存。", done: "已完成", skipped: "已跳过",
    name: "业务名称", industry: "行业模板", description: "您的业务是做什么的？", address: "地址",
    phone: "业务电话", website: "网站", language: "机器人语言",
    templateNote: "保存后会按行业添加入门知识、未启用的促销草稿和人设建议。不会覆盖您已有的内容。",
    seeded: "已添加模板", seededKnowledge: "入门知识", seededPromo: "促销草稿（未启用）", seededPersona: "人设建议",
    channelsNote: "至少连接一个渠道，客户才能联系您的机器人。",
    connected: "已连接", notConnected: "未连接", connect: "连接",
    waHint: "Meta WhatsApp 电话号码 ID", waConnect: "连接 WhatsApp", manageDashboard: "在仪表盘管理渠道",
    knowledgeNote: "上传价目表、菜单或常见问题，或粘贴文本。机器人会根据这些内容回答。",
    knowledgeCount: "条知识已存储", kTitle: "标题", kText: "粘贴您的服务、价格、营业时间、地点…",
    addText: "添加文本", upload: "上传文件", openKnowledge: "打开训练机器人",
    contactsNote: "CSV 列：name,phone（可选 email,opt_in,tag），每行一个联系人。",
    contactsCount: "位联系人在 CRM", optedIn: "已订阅", pasteCsv: "…或在此粘贴 CSV", chooseCsv: "选择 CSV 文件",
    optIn: "将这些联系人标记为 WhatsApp 已订阅", attest: "我确认这些联系人已同意接收我业务的 WhatsApp 消息。",
    importBtn: "导入联系人", imported: "已导入", updated: "已更新", skippedRows: "已跳过",
    calendarNote: "设置服务和营业时间，机器人才能提供时间。每个预约都由您的团队确认——机器人不会承诺时段。",
    calEnabled: "开启预约日历", teamConfirm: "团队确认预约（推荐）",
    teamConfirmHint: "开：请求等待团队确认。关：空闲时段自动确认。",
    services: "服务", serviceName: "服务名称", minutes: "分钟", addService: "添加服务",
    hours: "营业时间", open: "开", close: "关", saveHours: "保存时间", openCalendar: "打开预约日历",
    mon: "一", tue: "二", wed: "三", thu: "四", fri: "五", sat: "六", sun: "日",
    health: "上线健康检查", score: "设置分数", blockers: "阻碍项——上线前请修复",
    warnings: "提醒——可稍后处理", fix: "去修复", ready: "可以上线了。",
    testBot: "测试您的机器人", testPlaceholder: "像客户一样提问，例如：你们几点营业？",
    ask: "提问", botReply: "机器人回复", tested: "已测试",
    finish: "完成——上线", completed: "已上线，设置完成。", revisit: "您可以随时回到任何步骤更新设置。",
    profile: "业务资料不完整", channel: "未连接任何渠道", knowledge: "未导入知识",
    contacts: "尚未导入联系人", calendar: "预约日历未就绪",
    testBotWarn: "机器人尚未测试", teamConfirmWarn: "自动确认已开启——预约无需团队确认",
    loadFailed: "无法加载设置。"
  }
};

export function OnboardingPage({ company, lang, t, onNavigate }: {
  company: string;
  lang: Lang;
  t: Record<string, string>;
  onNavigate: (page: string) => void;
}) {
  const c = copy[lang] || copy.en;
  const [state, setState] = useState<any>(null);
  const [step, setStep] = useState(1);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [profile, setProfile] = useState<any>({});
  const [waId, setWaId] = useState("");
  const [metaGuide, setMetaGuide] = useState("");
  const [kTitle, setKTitle] = useState("");
  const [kText, setKText] = useState("");
  const [kFile, setKFile] = useState<File | null>(null);
  const [csv, setCsv] = useState("");
  const [optIn, setOptIn] = useState(false);
  const [attested, setAttested] = useState(false);
  const [calendar, setCalendar] = useState<any>(null);
  const [svc, setSvc] = useState({ name: "", durationMinutes: 60 });
  const [hours, setHours] = useState<any[]>([]);
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");

  function applyState(next: any, resume?: boolean) {
    setState(next);
    if (next && next.profile) setProfile(next.profile);
    if (resume && next) setStep(clampStep(Number(next.currentStep || 1)));
  }

  async function load(resume?: boolean) {
    const next = await api("/api/onboarding/" + company);
    applyState(next, resume);
    return next;
  }

  useEffect(() => {
    setError("");
    load(true).catch((err) => setError(String(err.message || c.loadFailed)));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  useEffect(() => {
    if (step !== 5) return;
    api("/api/calendar/" + company).then((data: any) => {
      setCalendar(data);
      const rows = (data.hours || []).filter((h: any) => h.resourceId == null);
      setHours([1, 2, 3, 4, 5, 6, 7].map((dow) => {
        const found = rows.find((h: any) => h.dayOfWeek === dow);
        return found || { dayOfWeek: dow, openTime: "10:00", closeTime: "18:00", closed: dow === 7 };
      }));
    }).catch((err) => setError(String(err.message || err)));
  }, [step, company]);

  async function run(action: () => Promise<any>, after?: (result: any) => void) {
    if (busy) return;
    setBusy(true);
    setError("");
    setNote("");
    try {
      const result = await action();
      if (after) after(result);
      return result;
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setBusy(false);
    }
  }

  function goto(next: number) {
    const target = clampStep(next);
    setStep(target);
    api("/api/onboarding/" + company + "/progress", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ step: target, action: "goto" })
    }).then((nextState) => applyState(nextState)).catch(() => { /* resume point is best-effort */ });
  }

  function progress(action: string, forStep: number) {
    return run(async () => {
      const next = await api("/api/onboarding/" + company + "/progress", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ step: forStep, action })
      });
      applyState(next);
      setStep(clampStep(forStep + 1));
      return next;
    });
  }

  if (!state) {
    return <section><h1 className="text-4xl leading-none text-[#f4eee2]">{c.title}</h1>
      {error ? <p className="mt-4 text-red-300">{error}</p> : <p className="mt-4 text-slate-400">{c.working}</p>}</section>;
  }

  const doneSteps: number[] = state.doneSteps || [];
  const skippedSteps: number[] = state.skippedSteps || [];
  const health = state.health || { score: 0, blockers: [], warnings: [] };
  const stepNames = [c.s1, c.s2, c.s3, c.s4, c.s5, c.s6];
  const dayNames = [c.mon, c.tue, c.wed, c.thu, c.fri, c.sat, c.sun];
  const healthLabel = (code: string) =>
    code === "testBot" ? c.testBotWarn : code === "teamConfirm" ? c.teamConfirmWarn : c[code] || code;

  return (
    <section className="mx-auto max-w-4xl">
      <h1 className="text-4xl leading-none text-[#f4eee2]">{c.title}</h1>
      <p className="mt-2 text-sm text-slate-400">{c.subtitle}</p>

      <div className="mt-5 flex flex-wrap gap-2" role="list" aria-label={c.title}>
        {stepNames.map((name, index) => {
          const n = index + 1;
          const status = stepStatus(n, step, doneSteps, skippedSteps);
          return (
            <button key={n} type="button" onClick={() => goto(n)} aria-current={step === n ? "step" : undefined}
              className={`rounded-full border px-3 py-1.5 text-sm ${step === n
                ? "border-[rgba(216,180,106,.7)] bg-[linear-gradient(90deg,rgba(216,180,106,.25),rgba(216,180,106,.08))] font-semibold text-[#f1dba4]"
                : "border-slate-700 text-slate-300"}`}>
              {status === "done" ? "✓ " : ""}{n}. {name}
              {status === "skipped" ? <span className="ml-1 text-xs text-slate-500">({c.skipped})</span> : null}
            </button>
          );
        })}
      </div>
      <div className="mt-3 h-2 overflow-hidden rounded-full bg-slate-800" aria-label={state.progressPercent + "%"}>
        <div className="h-full bg-gold-grad transition-all" style={{ width: (state.progressPercent || 0) + "%" }} />
      </div>

      {state.completed && (
        <div className="mt-4 rounded-[16px] border border-emerald-500/40 bg-emerald-950/40 p-4 text-emerald-100">
          <p className="font-semibold">✓ {c.completed}</p>
          <p className="mt-1 text-sm text-emerald-200/80">{c.revisit}</p>
        </div>
      )}
      {error && <p className="mt-4 rounded-lg border border-red-500/40 bg-red-950/40 p-3 text-sm text-red-200">{error}</p>}
      {note && <p className="mt-4 rounded-lg border border-[rgba(216,180,106,.4)] bg-[#141b2e] p-3 text-sm text-amber-100">{note}</p>}

      <div className={card + " mt-5"}>
        <h2 className="font-display text-2xl text-ivory">{step}. {stepNames[step - 1]}</h2>

        {step === 1 && (
          <div className="mt-4 grid gap-3 sm:grid-cols-2">
            <label className="text-sm text-slate-300">{c.name}
              <input className={input + " mt-1"} value={profile.name || ""}
                onChange={(e) => setProfile({ ...profile, name: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{c.industry}
              <select className={input + " mt-1"} value={profile.industry || "beauty"}
                onChange={(e) => setProfile({ ...profile, industry: e.target.value })}>
                {industries.map((row) => <option key={row.id} value={row.id}>{industryLabel(row.id, lang)}</option>)}
              </select></label>
            <label className="text-sm text-slate-300 sm:col-span-2">{c.description}
              <textarea className={input + " mt-1"} rows={2} value={profile.description || ""}
                onChange={(e) => setProfile({ ...profile, description: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{c.address}
              <input className={input + " mt-1"} value={profile.address || ""}
                onChange={(e) => setProfile({ ...profile, address: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{c.phone}
              <input className={input + " mt-1"} value={profile.phone || ""}
                onChange={(e) => setProfile({ ...profile, phone: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{c.website}
              <input className={input + " mt-1"} value={profile.website || ""}
                onChange={(e) => setProfile({ ...profile, website: e.target.value })} /></label>
            <label className="text-sm text-slate-300">{c.language}
              <select className={input + " mt-1"} value={profile.locale || "en"}
                onChange={(e) => setProfile({ ...profile, locale: e.target.value })}>
                <option value="en">English</option><option value="ms">Bahasa Malaysia</option><option value="zh">中文</option>
              </select></label>
            <p className="text-xs text-slate-500 sm:col-span-2">{c.templateNote}</p>
          </div>
        )}

        {step === 2 && (
          <div className="mt-4">
            <p className="text-sm text-slate-400">{c.channelsNote}</p>
            <div className="mt-3 grid gap-3 sm:grid-cols-3">
              {(["whatsapp", "facebook", "instagram"] as const).map((platform) => {
                const channel = (state.channels || {})[platform] || {};
                const label = platform === "whatsapp" ? "WhatsApp" : platform === "facebook" ? "Facebook" : "Instagram";
                return (
                  <div key={platform} className="rounded-[16px] border border-slate-700 bg-[#0d1424] p-4">
                    <p className="font-semibold text-slate-100">{label}</p>
                    <p className={`mt-1 text-sm ${channel.connected ? "text-emerald-300" : "text-slate-400"}`}>
                      {channel.connected ? "✓ " + c.connected : c.notConnected}
                      {channel.accountName ? " · " + channel.accountName : ""}
                    </p>
                    {platform !== "whatsapp" && !channel.connected && (
                      <button type="button" className={goldBtn + " mt-3"} disabled={busy}
                        onClick={() => setMetaGuide(platform)}>{c.connect} {label}</button>
                    )}
                  </div>
                );
              })}
            </div>
            {!state.channels?.whatsapp?.connected && (
              <div className="mt-4 flex flex-wrap items-end gap-2">
                <label className="min-w-64 flex-1 text-sm text-slate-300">{c.waHint}
                  <input className={input + " mt-1"} value={waId} onChange={(e) => setWaId(e.target.value)} /></label>
                <button type="button" className={goldBtn} disabled={busy || !waId.trim()}
                  onClick={() => run(async () => {
                    await api("/api/channels/" + company + "/whatsapp", {
                      method: "POST", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ phoneNumberId: waId.trim() })
                    });
                    await load();
                    setNote(c.saved);
                  })}>{c.waConnect}</button>
              </div>
            )}
            <button type="button" className={linkBtn + " mt-4"} onClick={() => onNavigate("dashboard")}>
              {c.manageDashboard} →
            </button>
          </div>
        )}

        {step === 3 && (
          <div className="mt-4">
            <p className="text-sm text-slate-400">{c.knowledgeNote}</p>
            <p className="mt-2 text-sm text-amber-100">{state.knowledgeCount || 0} {c.knowledgeCount}</p>
            <label className="mt-3 block text-sm text-slate-300">{c.kTitle}
              <input className={input + " mt-1"} value={kTitle} onChange={(e) => setKTitle(e.target.value)} /></label>
            <label className="mt-3 block text-sm text-slate-300">{c.kText}
              <textarea className={input + " mt-1"} rows={5} value={kText}
                onChange={(e) => setKText(e.target.value)} /></label>
            <div className="mt-3 flex flex-wrap items-center gap-2">
              <button type="button" className={goldBtn} disabled={busy || !kText.trim()}
                onClick={() => run(async () => {
                  await api("/api/ingest", {
                    method: "POST", headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({ tenantCode: company, title: kTitle.trim() || "Business info", content: kText, source: "onboarding" })
                  });
                  setKText("");
                  await load();
                  setNote(c.saved);
                })}>{c.addText}</button>
              <input type="file" aria-label={c.upload} className="text-sm text-slate-300"
                onChange={(e) => setKFile(e.target.files && e.target.files[0] ? e.target.files[0] : null)} />
              <button type="button" className={ghostBtn} disabled={busy || !kFile}
                onClick={() => run(async () => {
                  const form = new FormData();
                  form.set("tenantCode", company);
                  form.set("title", kTitle.trim() || (kFile ? kFile.name : ""));
                  if (kFile) form.set("file", kFile);
                  await api("/api/ingest/file", { method: "POST", body: form });
                  setKFile(null);
                  await load();
                  setNote(c.saved);
                })}>{c.upload}</button>
            </div>
            <button type="button" className={linkBtn + " mt-4"} onClick={() => onNavigate("knowledge")}>
              {c.openKnowledge} →
            </button>
          </div>
        )}

        {step === 4 && (
          <div className="mt-4">
            <p className="text-sm text-slate-400">{c.contactsNote}</p>
            <p className="mt-2 text-sm text-amber-100">
              {state.contactCount || 0} {c.contactsCount} · {state.optedInCount || 0} {c.optedIn}
            </p>
            <label className="mt-3 block text-sm text-slate-300">{c.chooseCsv}
              <input type="file" accept=".csv,text/csv" className="mt-1 block text-sm text-slate-300"
                onChange={(e) => {
                  const file = e.target.files && e.target.files[0];
                  if (file) file.text().then(setCsv).catch(() => setError(c.loadFailed));
                }} /></label>
            <textarea className={input + " mt-3"} rows={5} placeholder={"name,phone\nAisha,012-345 6789"}
              aria-label={c.pasteCsv} value={csv} onChange={(e) => setCsv(e.target.value)} />
            <label className="mt-3 flex items-start gap-2 text-sm text-slate-200">
              <input type="checkbox" className="mt-1" checked={optIn}
                onChange={(e) => { setOptIn(e.target.checked); if (!e.target.checked) setAttested(false); }} />
              {c.optIn}
            </label>
            {optIn && (
              <label className="mt-2 flex items-start gap-2 rounded-lg border border-[rgba(216,180,106,.4)] bg-[#141b2e] p-3 text-sm text-amber-100">
                <input type="checkbox" className="mt-1" checked={attested}
                  onChange={(e) => setAttested(e.target.checked)} />
                {c.attest}
              </label>
            )}
            <button type="button" className={goldBtn + " mt-4"} disabled={busy || !csv.trim() || (optIn && !attested)}
              onClick={() => run(async () => {
                const next = await api("/api/onboarding/" + company + "/contacts", {
                  method: "POST", headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({ csv, optIn, consentAttested: attested })
                });
                applyState(next);
                const r = next.importResult || {};
                setNote(`${r.imported || 0} ${c.imported} · ${r.updated || 0} ${c.updated} · ${r.skipped || 0} ${c.skippedRows}`);
              })}>{c.importBtn}</button>
          </div>
        )}

        {step === 5 && (
          <div className="mt-4">
            <p className="text-sm text-slate-400">{c.calendarNote}</p>
            {!calendar ? <p className="mt-3 text-slate-400">{c.working}</p> : (
              <>
                <label className="mt-3 flex items-center gap-2 text-sm text-slate-200">
                  <input type="checkbox" checked={!!calendar.enabled}
                    onChange={(e) => run(async () => {
                      const next = await api("/api/calendar/" + company + "/settings", {
                        method: "PUT", headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ enabled: e.target.checked })
                      });
                      setCalendar(next);
                      await load();
                    })} />
                  {c.calEnabled}
                </label>
                <label className="mt-2 flex items-center gap-2 text-sm text-slate-200">
                  <input type="checkbox" checked={!calendar.autoConfirm}
                    onChange={(e) => run(async () => {
                      const next = await api("/api/calendar/" + company + "/settings", {
                        method: "PUT", headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ autoConfirm: !e.target.checked })
                      });
                      setCalendar(next);
                      await load();
                    })} />
                  {c.teamConfirm}
                </label>
                <p className="ml-6 text-xs text-slate-500">{c.teamConfirmHint}</p>

                <h3 className="mt-5 font-semibold text-amber-100">{c.services} ({(calendar.services || []).length})</h3>
                <ul className="mt-1 text-sm text-slate-300">
                  {(calendar.services || []).map((s: any) => (
                    <li key={s.id}>{s.name} · {s.durationMinutes} {c.minutes}</li>
                  ))}
                </ul>
                <div className="mt-2 flex flex-wrap items-end gap-2">
                  <label className="min-w-52 flex-1 text-sm text-slate-300">{c.serviceName}
                    <input className={input + " mt-1"} value={svc.name}
                      onChange={(e) => setSvc({ ...svc, name: e.target.value })} /></label>
                  <label className="text-sm text-slate-300">{c.minutes}
                    <input type="number" className={input + " mt-1 w-24"} value={svc.durationMinutes}
                      onChange={(e) => setSvc({ ...svc, durationMinutes: Number(e.target.value) || 60 })} /></label>
                  <button type="button" className={goldBtn} disabled={busy || !svc.name.trim()}
                    onClick={() => run(async () => {
                      await api("/api/calendar/" + company + "/services", {
                        method: "POST", headers: { "Content-Type": "application/json" },
                        body: JSON.stringify(svc)
                      });
                      setSvc({ name: "", durationMinutes: 60 });
                      setCalendar(await api("/api/calendar/" + company));
                      await load();
                      setNote(c.saved);
                    })}>{c.addService}</button>
                </div>

                <h3 className="mt-5 font-semibold text-amber-100">{c.hours}</h3>
                <div className="mt-2 space-y-2">
                  {hours.map((h, index) => (
                    <div key={h.dayOfWeek} className="flex flex-wrap items-center gap-2 text-sm text-slate-200">
                      <span className="w-10">{dayNames[h.dayOfWeek - 1]}</span>
                      <input type="time" aria-label={c.open} className="rounded-lg border border-slate-700 bg-[#0d1424] px-2 py-1.5"
                        value={h.openTime} disabled={h.closed}
                        onChange={(e) => setHours(hours.map((row, i) => i === index ? { ...row, openTime: e.target.value } : row))} />
                      <span>–</span>
                      <input type="time" aria-label={c.close} className="rounded-lg border border-slate-700 bg-[#0d1424] px-2 py-1.5"
                        value={h.closeTime} disabled={h.closed}
                        onChange={(e) => setHours(hours.map((row, i) => i === index ? { ...row, closeTime: e.target.value } : row))} />
                      <label className="flex items-center gap-1">
                        <input type="checkbox" checked={!h.closed}
                          onChange={(e) => setHours(hours.map((row, i) => i === index ? { ...row, closed: !e.target.checked } : row))} />
                        {c.open}
                      </label>
                    </div>
                  ))}
                </div>
                <button type="button" className={goldBtn + " mt-3"} disabled={busy}
                  onClick={() => run(async () => {
                    const next = await api("/api/calendar/" + company + "/hours", {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ hours })
                    });
                    setCalendar(next);
                    await load();
                    setNote(c.saved);
                  })}>{c.saveHours}</button>
              </>
            )}
            <div>
              <button type="button" className={linkBtn + " mt-4"} onClick={() => onNavigate("calendar")}>
                {c.openCalendar} →
              </button>
            </div>
          </div>
        )}

        {step === 6 && (
          <div className="mt-4">
            <div className="flex flex-wrap items-center gap-4">
              <div className="flex h-24 w-24 items-center justify-center rounded-full border-4 border-[rgba(216,180,106,.6)] bg-[#0d1424]">
                <span className="text-2xl font-bold text-[#f1dba4]">{health.score}</span>
              </div>
              <div>
                <p className="font-semibold text-slate-100">{c.score}: {health.score}/100</p>
                <p className="text-sm text-slate-400">{health.ready ? c.ready : c.blockers}</p>
              </div>
            </div>
            {(health.blockers || []).length > 0 && (
              <ul className="mt-4 space-y-2">
                {health.blockers.map((code: string) => (
                  <li key={code} className="flex items-center justify-between gap-3 rounded-lg border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-100">
                    <span>✕ {healthLabel(code)}</span>
                    <button type="button" className={ghostBtn} onClick={() => goto(stepForHealthCode(code))}>{c.fix}</button>
                  </li>
                ))}
              </ul>
            )}
            {(health.warnings || []).length > 0 && (
              <>
                <p className="mt-4 text-sm font-semibold text-amber-100">{c.warnings}</p>
                <ul className="mt-2 space-y-2">
                  {health.warnings.map((code: string) => (
                    <li key={code} className="flex items-center justify-between gap-3 rounded-lg border border-[rgba(216,180,106,.35)] bg-[#141b2e] p-3 text-sm text-amber-100">
                      <span>! {healthLabel(code)}</span>
                      {code !== "testBot" && (
                        <button type="button" className={ghostBtn} onClick={() => goto(stepForHealthCode(code))}>{c.fix}</button>
                      )}
                    </li>
                  ))}
                </ul>
              </>
            )}

            <h3 className="mt-6 font-semibold text-amber-100">{c.testBot}{state.testedAt ? " · ✓ " + c.tested : ""}</h3>
            <div className="mt-2 flex flex-wrap items-end gap-2">
              <input className={input + " min-w-64 flex-1"} placeholder={c.testPlaceholder} value={question}
                onChange={(e) => setQuestion(e.target.value)}
                onKeyDown={(e) => { if (e.key === "Enter") (e.target as HTMLInputElement).blur(); }} />
              <button type="button" className={goldBtn} disabled={busy || !question.trim()}
                onClick={() => run(async () => {
                  const result = await api("/api/ask", {
                    method: "POST", headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({ tenantCode: company, question: question.trim(), waUser: "onboarding-test" })
                  });
                  setAnswer(String(result.answer || ""));
                  const next = await api("/api/onboarding/" + company + "/tested", { method: "POST" });
                  applyState(next);
                })}>{c.ask}</button>
            </div>
            {answer && (
              <div className="mt-3 rounded-[16px] border border-slate-700 bg-[#0d1424] p-4">
                <p className="text-xs font-semibold uppercase tracking-wide text-amber-200">{c.botReply}</p>
                <p className="mt-1 whitespace-pre-wrap text-sm text-slate-100">{answer}</p>
              </div>
            )}
          </div>
        )}

        <div className="mt-6 flex flex-wrap items-center gap-2 border-t border-slate-800 pt-4">
          {step > 1 && (
            <button type="button" className={ghostBtn} disabled={busy} onClick={() => goto(step - 1)}>{c.back}</button>
          )}
          {step < 6 && (
            <button type="button" className={ghostBtn} disabled={busy} onClick={() => progress("skip", step)}>{c.skip}</button>
          )}
          <span className="flex-1" />
          {step === 1 && (
            <button type="button" className={goldBtn} disabled={busy || !(profile.name || "").trim()}
              onClick={() => run(async () => {
                const next = await api("/api/onboarding/" + company + "/profile", {
                  method: "POST", headers: { "Content-Type": "application/json" },
                  body: JSON.stringify(profile)
                });
                applyState(next);
                const seeded = next.seeded || {};
                const parts = [
                  seeded.knowledge ? c.seededKnowledge : "",
                  seeded.promo ? c.seededPromo : "",
                  seeded.persona ? c.seededPersona : ""
                ].filter(Boolean);
                setNote(parts.length ? c.seeded + ": " + parts.join(" · ") : c.saved);
                setStep(2);
              })}>{busy ? c.working : c.continue}</button>
          )}
          {step > 1 && step < 6 && (
            <button type="button" className={goldBtn} disabled={busy}
              onClick={() => progress("done", step)}>{busy ? c.working : c.continue}</button>
          )}
          {step === 6 && !state.completed && (
            <button type="button" className={goldBtn} disabled={busy || !health.ready}
              onClick={() => run(async () => {
                const next = await api("/api/onboarding/" + company + "/complete", { method: "POST" });
                applyState(next);
                setNote(c.completed);
              })}>{busy ? c.working : c.finish}</button>
          )}
          {step === 6 && state.completed && (
            <button type="button" className={goldBtn} onClick={() => onNavigate("dashboard")}>{c.continue} →</button>
          )}
        </div>
      </div>

      {metaGuide && (
        <MetaConnectGuide company={company} platform={metaGuide} t={t}
          onClose={() => setMetaGuide("")}
          onError={(message) => { setMetaGuide(""); setError(message); }} />
      )}
    </section>
  );
}
