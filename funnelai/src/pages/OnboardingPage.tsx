import { useEffect, useRef, useState } from "react";
import { hasRememberedTab, useRememberedTab } from "../lib/tabMemory";
import { isDirty, submitDisabled } from "../lib/dirty";
import { api } from "../lib/api";
import { industries, industryLabel } from "../lib/industries";
import { clampStep, completionPercent, fifteenMinuteChecklist, pickNextAction, resumeStep, stepForHealthCode, stepStatus } from "../lib/onboarding";
import type { Lang } from "../lib/types";
import { MetaConnectGuide } from "../components/MetaConnect";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";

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
    name: "Business name", industry: "Industry template", businessType: "Business type", btService: "Service (bookings only)", btRetail: "Retail (products & cart)", btHybrid: "Hybrid (booking + product add-on)", btUnset: "Not chosen yet", btNote: "Controls the WhatsApp menu: Book treatment / Shop products / Talk to team. Owner/admin only; change later in Catalog.", description: "What does your business do?", address: "Address",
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
    calEnabled: "Booking calendar on", teamConfirm: "Team confirm first (instead of auto-book)",
    teamConfirmHint: "Off (default): auto-book when capacity is available; full/clash goes to your team. On: every request waits for your team.",
    services: "Services", serviceName: "Service name", minutes: "Minutes", addService: "Add service",
    hours: "Opening hours", open: "Open", close: "Close", saveHours: "Save hours", openCalendar: "Open Booking calendar", rest: "Rest", restNote: "Rest hour is optional per day — leave both empty for no break. The bot will not offer slots during rest; team manual bookings can still be added then.", clearRest: "Clear rest hour",
    mon: "Mon", tue: "Tue", wed: "Wed", thu: "Thu", fri: "Fri", sat: "Sat", sun: "Sun",
    health: "Go-live health check", score: "Setup score", blockers: "Blockers — fix before going live",
    warnings: "Warnings — can fix later", fix: "Fix", ready: "Ready to go live.",
    testBot: "Test your bot", testPlaceholder: "Ask like a customer, e.g. What are your opening hours?",
    ask: "Ask", botReply: "Bot reply", tested: "Tested",
    finish: "Finish — go live", completed: "You are live. Setup complete.", revisit: "You can revisit any step to update your setup.",
    profile: "Business profile is incomplete", channel: "No channel connected", knowledge: "No knowledge imported",
    contacts: "No contacts imported yet", calendar: "Booking calendar is not ready",
    testBotWarn: "Bot not tested yet", teamConfirmWarn: "Auto-book is on — available-capacity bookings confirm without your team; full slots go to your team",
    completion: "Completion", nextAction: "Next action", doNext: "Do this next",
    resumeNote: "Progress saved — you resumed where you left off.",
    demoOn: "Preview sample data", demoOff: "Hide sample data", demoTitle: "Sample data preview",
    demoNote: "Sample only — nothing here is saved. It does not change your CRM, knowledge, bookings or health score.",
    sample: "SAMPLE", demoConversation: "Sample conversation", demoContacts: "Sample contacts",
    demoKnowledge: "Sample knowledge", demoBooking: "Sample booking", demoPromo: "Sample promo draft",
    checksTitle: "All checks (real status)", okLabel: "OK",
    waba: "WhatsApp connected but WABA ID missing — templates/campaigns need it",
    facebookPage: "Facebook login done but no Page selected",
    facebookScopes: "Facebook permissions missing — reconnect and grant them",
    instagramScopes: "Instagram permissions missing — reconnect and grant them",
    knowledgeTemplateOnly: "Only starter-template knowledge — add your real services/prices/hours",
    knowledgeFailed: "Knowledge upload(s) failed — re-upload in Train the bot",
    googleCalendar: "Google Calendar not connected (optional 2-way sync)",
    googleCalendarError: "Google Calendar sync error — reconnect Google on Dashboard",
    billing: "Billing not active — fix plan/payment in Billing",
    stripeNotConfigured: "Stripe not configured on server — paid checkout unavailable",
    stripePrices: "Stripe MYR prices not synced — open Billing and sync prices",
    goLive: "All checks pass — finish go-live below", dashboardNext: "Live — open Dashboard",
    waMissingWaba: "Missing WABA ID", fbNoPage: "No Page selected yet",
    missingScopes: "Missing permissions", synced: "Last synced",
    billingStatus: "Billing", stripeReady: "Stripe ready", stripeMock: "Mock payment (test mode)",
    googleConnectedLabel: "Google Calendar connected", googleNotConnected: "Google Calendar not connected",
    googleExpiredLabel: "Google Calendar connection expired — reconnect Google on Dashboard to resume sync. While Google verification is pending (Testing mode), Google expires connections after about 7 days.",
    templateOnlyNote: "Starter template does not count as your real knowledge.",
    metaStepsTitle: "Connect step by step",
    metaStep1: "1. Click Connect and log in with the personal Facebook profile that admins your Page/business — not the Page profile.",
    metaStep2: "2. If Meta asks to switch accounts, switch to that personal admin profile.",
    metaStep3: "3. In Meta, choose your business portfolio, then your Page / Instagram account, and grant every permission shown.",
    metaStep4: "4. Back here, pick your Page if asked. Status above turns Connected only after a Page is selected with permissions granted.",
    waStep1: "1. Meta Business Settings → WhatsApp accounts → your account → copy the WhatsApp Business Account ID (WABA ID).",
    waStep2: "2. WhatsApp Manager / API Setup → copy the Phone number ID (not the phone number itself).",
    waStep3: "3. Paste the Phone number ID below and connect. Add the WABA ID on Dashboard so templates/campaigns work.",
    waStep4: "4. Send a test WhatsApp to your business number and check the bot replies in Chatbot inbox.",
    openMetaSettings: "Open Meta Business Settings", openMetaApps: "Open Meta for Developers",
    loadFailed: "Could not load setup.",
    checklistTitle: "15-minute go-live checklist",
    checklistNote: "Real status from your data — done means done. Each item opens the one place that controls it; nothing is set up twice.",
    checklistChannels: "Connect a channel (WhatsApp / Facebook / Instagram)",
    checklistKnowledge: "Import your knowledge / price list",
    checklistBooking: "Booking hours + rest time",
    checklistTestDm: "Send a test DM and see the reply",
    checklistGoLive: "Go live",
    checklistBookingHint: "Your team confirms every booking first — the bot never promises a slot.",
    checklistTestHint: "Message your own business number/page, then check Chatbot inbox.",
    checklistGoLiveHint: "Nothing sends or charges until you confirm it.",
    notDoneYet: "Not done yet", openItem: "Open"
  },
  ms: {
    title: "Sediakan perniagaan anda", subtitle: "Enam langkah untuk mula beroperasi. Kemajuan disimpan — sambung bila-bila masa.",
    s1: "Profil perniagaan", s2: "Sambung saluran", s3: "Import pengetahuan", s4: "Import kenalan", s5: "Kalendar tempahan", s6: "Mula beroperasi",
    back: "Kembali", skip: "Langkau dahulu", continue: "Teruskan", working: "Sedang proses…", saved: "Disimpan.", done: "Selesai", skipped: "Dilangkau",
    name: "Nama perniagaan", industry: "Templat industri", businessType: "Jenis perniagaan", btService: "Servis (tempahan sahaja)", btRetail: "Runcit (produk & troli)", btHybrid: "Hibrid (tempahan + tambahan produk)", btUnset: "Belum dipilih", btNote: "Kawal menu WhatsApp: Tempah rawatan / Beli produk / Cakap dengan pasukan. Pemilik/admin sahaja; tukar kemudian dalam Katalog.", description: "Apakah perniagaan anda?", address: "Alamat",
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
    calEnabled: "Kalendar tempahan hidup", teamConfirm: "Pasukan sahkan dahulu (bukan auto-book)",
    teamConfirmHint: "Mati (lalai): auto-book jika kapasiti ada; penuh/bertindih pergi kepada pasukan. Hidup: semua permintaan menunggu pasukan.",
    services: "Perkhidmatan", serviceName: "Nama perkhidmatan", minutes: "Minit", addService: "Tambah perkhidmatan",
    hours: "Waktu operasi", open: "Buka", close: "Tutup", saveHours: "Simpan waktu", openCalendar: "Buka Kalendar tempahan", rest: "Rehat", restNote: "Waktu rehat pilihan setiap hari — kosongkan kedua-duanya jika tiada rehat. Bot tidak akan cadangkan slot semasa rehat; tempahan manual pasukan masih boleh ditambah.", clearRest: "Kosongkan waktu rehat",
    mon: "Isn", tue: "Sel", wed: "Rab", thu: "Kha", fri: "Jum", sat: "Sab", sun: "Aha",
    health: "Semakan kesihatan sebelum beroperasi", score: "Skor persediaan", blockers: "Penghalang — betulkan sebelum beroperasi",
    warnings: "Amaran — boleh betulkan kemudian", fix: "Betulkan", ready: "Sedia untuk beroperasi.",
    testBot: "Uji bot anda", testPlaceholder: "Tanya seperti pelanggan, cth. Pukul berapa anda buka?",
    ask: "Tanya", botReply: "Balasan bot", tested: "Telah diuji",
    finish: "Selesai — mula beroperasi", completed: "Anda sudah beroperasi. Persediaan selesai.", revisit: "Anda boleh semak semula mana-mana langkah untuk kemas kini persediaan.",
    profile: "Profil perniagaan belum lengkap", channel: "Tiada saluran disambung", knowledge: "Tiada pengetahuan diimport",
    contacts: "Tiada kenalan diimport lagi", calendar: "Kalendar tempahan belum sedia",
    testBotWarn: "Bot belum diuji", teamConfirmWarn: "Pengesahan automatik hidup — tempahan disahkan tanpa pasukan anda",
    completion: "Peratusan siap", nextAction: "Tindakan seterusnya", doNext: "Buat ini dahulu",
    resumeNote: "Kemajuan disimpan — anda sambung dari tempat terakhir.",
    demoOn: "Pratonton data contoh", demoOff: "Sembunyi data contoh", demoTitle: "Pratonton data contoh",
    demoNote: "Contoh sahaja — tiada apa-apa disimpan. Ia tidak mengubah CRM, pengetahuan, tempahan atau skor kesihatan anda.",
    sample: "CONTOH", demoConversation: "Perbualan contoh", demoContacts: "Kenalan contoh",
    demoKnowledge: "Pengetahuan contoh", demoBooking: "Tempahan contoh", demoPromo: "Draf promosi contoh",
    checksTitle: "Semua semakan (status sebenar)", okLabel: "OK",
    waba: "WhatsApp disambung tetapi ID WABA tiada — templat/kempen memerlukannya",
    facebookPage: "Log masuk Facebook selesai tetapi tiada Page dipilih",
    facebookScopes: "Kebenaran Facebook kurang — sambung semula dan beri kebenaran",
    instagramScopes: "Kebenaran Instagram kurang — sambung semula dan beri kebenaran",
    knowledgeTemplateOnly: "Hanya pengetahuan templat permulaan — tambah perkhidmatan/harga/waktu sebenar anda",
    knowledgeFailed: "Muat naik pengetahuan gagal — muat naik semula di Latih bot",
    googleCalendar: "Google Calendar belum disambung (penyegerakan 2 hala pilihan)",
    googleCalendarError: "Ralat penyegerakan Google Calendar — sambung semula Google di Dashboard",
    billing: "Pengebilan tidak aktif — betulkan pelan/bayaran di Pengebilan",
    stripeNotConfigured: "Stripe belum dikonfigurasi di pelayan — pembayaran berbayar tidak tersedia",
    stripePrices: "Harga MYR Stripe belum disegerakkan — buka Pengebilan dan segerakkan harga",
    goLive: "Semua semakan lulus — selesaikan mula beroperasi di bawah", dashboardNext: "Sudah beroperasi — buka Papan pemuka",
    waMissingWaba: "ID WABA tiada", fbNoPage: "Tiada Page dipilih lagi",
    missingScopes: "Kebenaran kurang", synced: "Terakhir disegerakkan",
    billingStatus: "Pengebilan", stripeReady: "Stripe sedia", stripeMock: "Bayaran mock (mod ujian)",
    googleConnectedLabel: "Google Calendar disambung", googleNotConnected: "Google Calendar belum disambung",
    googleExpiredLabel: "Sambungan Google Calendar telah tamat — sambung semula Google di Dashboard (Sambung semula Google Calendar) untuk menyambung penyegerakan. Semasa pengesahan Google belum selesai (mod Testing), Google menamatkan sambungan selepas kira-kira 7 hari.",
    templateOnlyNote: "Templat permulaan tidak dikira sebagai pengetahuan sebenar anda.",
    metaStepsTitle: "Sambung langkah demi langkah",
    metaStep1: "1. Klik Sambung dan log masuk dengan profil Facebook peribadi yang menjadi admin Page/perniagaan anda — bukan profil Page.",
    metaStep2: "2. Jika Meta meminta tukar akaun, tukar kepada profil admin peribadi itu.",
    metaStep3: "3. Dalam Meta, pilih portfolio perniagaan anda, kemudian Page / akaun Instagram anda, dan beri semua kebenaran yang ditunjukkan.",
    metaStep4: "4. Kembali di sini, pilih Page anda jika diminta. Status di atas menjadi Disambung hanya selepas Page dipilih dengan kebenaran diberi.",
    waStep1: "1. Meta Business Settings → WhatsApp accounts → akaun anda → salin WhatsApp Business Account ID (ID WABA).",
    waStep2: "2. WhatsApp Manager / API Setup → salin Phone number ID (bukan nombor telefon itu sendiri).",
    waStep3: "3. Tampal Phone number ID di bawah dan sambung. Tambah ID WABA di Papan pemuka supaya templat/kempen berfungsi.",
    waStep4: "4. Hantar WhatsApp ujian ke nombor perniagaan anda dan semak bot membalas dalam peti masuk Chatbot.",
    openMetaSettings: "Buka Meta Business Settings", openMetaApps: "Buka Meta for Developers",
    loadFailed: "Tidak dapat memuatkan persediaan.",
    checklistTitle: "Senarai semak mula beroperasi 15 minit",
    checklistNote: "Status sebenar daripada data anda — selesai bermakna selesai. Setiap item membuka satu tempat yang mengawalnya; tiada tetapan dibuat dua kali.",
    checklistChannels: "Sambung saluran (WhatsApp / Facebook / Instagram)",
    checklistKnowledge: "Import pengetahuan / senarai harga anda",
    checklistBooking: "Waktu tempahan + waktu rehat",
    checklistTestDm: "Hantar DM ujian dan lihat balasannya",
    checklistGoLive: "Mula beroperasi",
    checklistBookingHint: "Pasukan anda sahkan setiap tempahan dahulu — bot tidak pernah janjikan slot.",
    checklistTestHint: "Mesej nombor/page perniagaan anda sendiri, kemudian semak peti masuk Chatbot.",
    checklistGoLiveHint: "Tiada apa-apa dihantar atau dicaj sehingga anda mengesahkannya.",
    notDoneYet: "Belum selesai", openItem: "Buka"
  },
  zh: {
    title: "设置您的业务", subtitle: "六个步骤即可上线。进度会自动保存，随时回来继续。",
    s1: "业务资料", s2: "连接渠道", s3: "导入知识", s4: "导入联系人", s5: "预约日历", s6: "上线",
    back: "返回", skip: "暂时跳过", continue: "继续", working: "处理中…", saved: "已保存。", done: "已完成", skipped: "已跳过",
    name: "业务名称", industry: "行业模板", businessType: "业务类型", btService: "服务（只接受预约）", btRetail: "零售（产品与购物车）", btHybrid: "混合（预约 + 产品加购）", btUnset: "尚未选择", btNote: "控制 WhatsApp 菜单：预约护理 / 购买产品 / 联系团队。仅限店主/管理员；之后可在目录中更改。", description: "您的业务是做什么的？", address: "地址",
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
    calEnabled: "开启预约日历", teamConfirm: "团队先确认（不自动预约）",
    teamConfirmHint: "关（默认）：有容量时自动预约；已满/冲突则交团队。开：所有请求等待团队确认。",
    services: "服务", serviceName: "服务名称", minutes: "分钟", addService: "添加服务",
    hours: "营业时间", open: "开", close: "关", saveHours: "保存时间", openCalendar: "打开预约日历", rest: "休息", restNote: "每天休息时间可选——两个都留空表示不休息。机器人不会在休息时间提供时段；团队仍可手动添加预约。", clearRest: "清除休息时间",
    mon: "一", tue: "二", wed: "三", thu: "四", fri: "五", sat: "六", sun: "日",
    health: "上线健康检查", score: "设置分数", blockers: "阻碍项——上线前请修复",
    warnings: "提醒——可稍后处理", fix: "去修复", ready: "可以上线了。",
    testBot: "测试您的机器人", testPlaceholder: "像客户一样提问，例如：你们几点营业？",
    ask: "提问", botReply: "机器人回复", tested: "已测试",
    finish: "完成——上线", completed: "已上线，设置完成。", revisit: "您可以随时回到任何步骤更新设置。",
    profile: "业务资料不完整", channel: "未连接任何渠道", knowledge: "未导入知识",
    contacts: "尚未导入联系人", calendar: "预约日历未就绪",
    testBotWarn: "机器人尚未测试", teamConfirmWarn: "自动确认已开启——预约无需团队确认",
    completion: "完成度", nextAction: "下一步行动", doNext: "先做这个",
    resumeNote: "进度已保存——已从上次离开的地方继续。",
    demoOn: "预览示例数据", demoOff: "隐藏示例数据", demoTitle: "示例数据预览",
    demoNote: "仅为示例——不会保存任何内容，不会改变您的 CRM、知识、预约或健康分数。",
    sample: "示例", demoConversation: "示例对话", demoContacts: "示例联系人",
    demoKnowledge: "示例知识", demoBooking: "示例预约", demoPromo: "示例促销草稿",
    checksTitle: "全部检查（真实状态）", okLabel: "正常",
    waba: "WhatsApp 已连接但缺少 WABA ID——模板/活动需要它",
    facebookPage: "Facebook 已登录但未选择主页",
    facebookScopes: "Facebook 权限不足——重新连接并授予权限",
    instagramScopes: "Instagram 权限不足——重新连接并授予权限",
    knowledgeTemplateOnly: "只有入门模板知识——请添加您真实的服务/价格/营业时间",
    knowledgeFailed: "知识上传失败——请在训练机器人中重新上传",
    googleCalendar: "Google 日历未连接（可选的双向同步）",
    googleCalendarError: "Google 日历同步出错——请在 Dashboard 重新连接 Google",
    billing: "账单未激活——请在账单中修复套餐/付款",
    stripeNotConfigured: "服务器未配置 Stripe——付费结账不可用",
    stripePrices: "Stripe MYR 价格未同步——打开账单并同步价格",
    goLive: "全部检查通过——在下方完成上线", dashboardNext: "已上线——打开仪表盘",
    waMissingWaba: "缺少 WABA ID", fbNoPage: "尚未选择主页",
    missingScopes: "缺少权限", synced: "上次同步",
    billingStatus: "账单", stripeReady: "Stripe 已就绪", stripeMock: "模拟付款（测试模式）",
    googleConnectedLabel: "Google 日历已连接", googleNotConnected: "Google 日历未连接",
    googleExpiredLabel: "Google 日历连接已过期——请在 Dashboard 点 Google 的“重新连接”恢复同步。Google 验证完成前（Testing 模式），Google 约 7 天后会让连接过期。",
    templateOnlyNote: "入门模板不算您的真实知识。",
    metaStepsTitle: "逐步连接",
    metaStep1: "1. 点击连接，用管理您的主页/业务的个人 Facebook 账户登录——不是主页账户。",
    metaStep2: "2. 如果 Meta 要求切换账户，切换到该个人管理员账户。",
    metaStep3: "3. 在 Meta 中选择您的业务组合，再选择主页 / Instagram 账户，并授予显示的全部权限。",
    metaStep4: "4. 回到这里，如有提示选择您的主页。只有选好主页并授予权限后，上方状态才会变为已连接。",
    waStep1: "1. Meta Business Settings → WhatsApp accounts → 您的账户 → 复制 WhatsApp Business Account ID（WABA ID）。",
    waStep2: "2. WhatsApp Manager / API Setup → 复制 Phone number ID（不是电话号码本身）。",
    waStep3: "3. 在下方粘贴 Phone number ID 并连接。在仪表盘添加 WABA ID，模板/活动才能使用。",
    waStep4: "4. 向您的业务号码发送一条测试 WhatsApp，检查机器人在聊天收件箱中回复。",
    openMetaSettings: "打开 Meta Business Settings", openMetaApps: "打开 Meta for Developers",
    loadFailed: "无法加载设置。",
    checklistTitle: "15 分钟上线清单",
    checklistNote: "这是您数据的真实状态——完成就是完成。每一项打开唯一控制它的地方，不会重复设置。",
    checklistChannels: "连接渠道（WhatsApp / Facebook / Instagram）",
    checklistKnowledge: "导入您的知识 / 价目表",
    checklistBooking: "预约时间 + 休息时间",
    checklistTestDm: "发送一条测试私信并查看回复",
    checklistGoLive: "上线",
    checklistBookingHint: "每个预约先由您的团队确认——机器人不会承诺时段。",
    checklistTestHint: "给您自己的业务号码/主页发消息，然后查看聊天收件箱。",
    checklistGoLiveHint: "未经您确认，不会发送或收费。",
    notDoneYet: "尚未完成", openItem: "打开"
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
  const [initialLoading, setInitialLoading] = useState(true);
  const [calendarLoading, setCalendarLoading] = useState(false);
  const [stepText, setStepText] = useRememberedTab("setupStep", "1", ["1", "2", "3", "4", "5", "6"] as const);
  const step = Number(stepText) || 1;
  const setStep = (next: number) => setStepText(String(Math.min(6, Math.max(1, next))) as typeof stepText);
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
  const [demo, setDemo] = useState<any>(null);
  const [demoOn, setDemoOn] = useState(false);
  const [profileSaved, setProfileSaved] = useState<any>({});
  const [hoursSaved, setHoursSaved] = useState<any[]>([]);
  const busyRef = useRef(false);

  function applyState(next: any, resume?: boolean) {
    setState(next);
    if (next && next.profile) { setProfile(next.profile); setProfileSaved(JSON.parse(JSON.stringify(next.profile))); }
    // Resume at the first unfinished step, not a step already done/skipped.
    if (resume && next && !hasRememberedTab("setupStep")) setStep(resumeStep(next));
  }

  function toggleDemo() {
    if (demoOn) { setDemoOn(false); return; }
    if (demo) { setDemoOn(true); return; }
    run(async () => {
      const next = await api("/api/onboarding/" + company + "/demo");
      setDemo(next);
      setDemoOn(true);
    });
  }

  async function load(resume?: boolean) {
    try {
      const next = await api("/api/onboarding/" + company);
      applyState(next, resume);
      return next;
    } finally {
      setInitialLoading(false);
    }
  }

  async function loadCalendar() {
    setCalendarLoading(true);
    try {
      const data: any = await api("/api/calendar/" + company);
      setCalendar(data);
      const rows = (data.hours || []).filter((h: any) => h.resourceId == null);
      const mapped = [1, 2, 3, 4, 5, 6, 7].map((dow) => {
        const found = rows.find((h: any) => h.dayOfWeek === dow);
        const base = found || { dayOfWeek: dow, openTime: "10:00", closeTime: "18:00", closed: dow === 7 };
        return { ...base, breakStartTime: base.breakStartTime || "", breakEndTime: base.breakEndTime || "" };
      });
      setHours(mapped);
      setHoursSaved(JSON.parse(JSON.stringify(mapped)));
    } catch (err: any) {
      setError(String(err.message || err));
    } finally {
      setCalendarLoading(false);
    }
  }

  useEffect(() => {
    setError("");
    setState(null);
    setCalendar(null);
    setInitialLoading(true);
    load(true).catch((err) => setError(String(err.message || c.loadFailed)));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  useEffect(() => {
    if (step !== 5) return;
    void loadCalendar();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [step, company]);

  async function run(action: () => Promise<any>, after?: (result: any) => void) {
    if (busyRef.current) return;
    busyRef.current = true;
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
      busyRef.current = false;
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
    return (
      <section className="mx-auto max-w-4xl">
        <h1 className="text-4xl leading-none text-[#f4eee2]">{c.title}</h1>
        <p className="mt-2 text-sm text-slate-400">{c.subtitle}</p>
        {error && !initialLoading ? (
          <p className="mt-4 flex flex-wrap items-center gap-3 rounded-lg border border-red-500/40 bg-red-950/40 p-3 text-sm text-red-200">
            <span>{error}</span>
            <button type="button" className={ghostBtn}
              onClick={() => { setError(""); setInitialLoading(true); load(true).catch((err) => setError(String(err.message || c.loadFailed))); }}>
              {(c as any).retry || (t as any).retry || "Retry"}
            </button>
          </p>
        ) : (
          <>
            <SkeletonCards count={1} gridClassName="mt-4 grid" />
            <SkeletonRows count={2} className="mt-5" />
            <div className={card + " mt-5"}><SkeletonRows count={5} /></div>
          </>
        )}
      </section>
    );
  }

  const doneSteps: number[] = state.doneSteps || [];
  const skippedSteps: number[] = state.skippedSteps || [];
  const health = state.health || { score: 0, blockers: [], warnings: [] };
  const stepNames = [c.s1, c.s2, c.s3, c.s4, c.s5, c.s6];
  const dayNames = [c.mon, c.tue, c.wed, c.thu, c.fri, c.sat, c.sun];
  const healthLabel = (code: string) =>
    code === "testBot" ? c.testBotWarn : code === "teamConfirm" ? c.teamConfirmWarn
      : code === "contacts" ? c.contacts : code === "calendar" ? c.calendar
      : code === "channel" ? c.channel : code === "knowledge" ? c.knowledge
      : code === "profile" ? c.profile : c[code] || code;
  const checks: any[] = health.checks || [];
  const nextAction = state.nextAction || health.nextAction || pickNextAction(checks, !!state.completed);
  const percent = completionPercent(state);
  function doNextAction() {
    if (!nextAction) return;
    if (nextAction.code === "goLive") { goto(6); return; }
    if (nextAction.fixPage && nextAction.fixPage !== "onboarding") {
      onNavigate(nextAction.fixPage);
      return;
    }
    goto(clampStep(Number(nextAction.step || stepForHealthCode(nextAction.code))));
  }
  function fixCheck(check: any) {
    if (check.fixPage && check.fixPage !== "onboarding") { onNavigate(check.fixPage); return; }
    goto(clampStep(Number(check.step || stepForHealthCode(check.code))));
  }

  return (
    <section className="mx-auto max-w-4xl">
      <h1 className="text-4xl leading-none text-[#f4eee2]">{c.title}</h1>
      <p className="mt-2 text-sm text-slate-400">{c.subtitle}</p>
      <div className="mt-4 flex flex-wrap items-center gap-3 rounded-[20px] border border-[rgba(216,180,106,.45)] bg-[linear-gradient(90deg,rgba(216,180,106,.18),rgba(216,180,106,.05))] p-4 shadow-card">
        <div className="flex h-16 w-16 shrink-0 items-center justify-center rounded-full border-4 border-[rgba(216,180,106,.6)] bg-[#0d1424]">
          <span className="text-lg font-bold text-[#f1dba4]">{percent}%</span>
        </div>
        <div className="min-w-56 flex-1">
          <p className="text-xs font-semibold uppercase tracking-wide text-amber-200">{c.completion} · {percent}%</p>
          <p className="mt-0.5 font-semibold text-[#f4eee2]">{c.nextAction}: {healthLabel(nextAction.code)}</p>
          <p className="mt-0.5 text-xs text-slate-400">{c.resumeNote}</p>
        </div>
        <button type="button" className={goldBtn} onClick={doNextAction}>{c.doNext} →</button>
        <button type="button" className={ghostBtn} disabled={busy} onClick={toggleDemo}
          aria-pressed={demoOn}>{demoOn ? c.demoOff : c.demoOn}</button>
      </div>
      <div className={card + " mt-4"}>
        <h2 className="font-display text-xl text-ivory">{c.checklistTitle}</h2>
        <p className="mt-1 text-sm text-slate-400">{c.checklistNote}</p>
        <ul className="mt-3 space-y-2">
          {fifteenMinuteChecklist(state).map((item) => {
            const label = item.code === "channels" ? c.checklistChannels
              : item.code === "knowledge" ? c.checklistKnowledge
              : item.code === "booking" ? c.checklistBooking
              : item.code === "testDm" ? c.checklistTestDm : c.checklistGoLive;
            const hint = item.code === "booking" ? c.checklistBookingHint
              : item.code === "testDm" ? c.checklistTestHint
              : item.code === "goLive" ? c.checklistGoLiveHint : "";
            return (
              <li key={item.code} className="flex flex-wrap items-center gap-3 rounded-lg border border-slate-700 bg-[#0d1424] p-3">
                <span aria-hidden="true" className={item.done ? "text-emerald-300" : "text-slate-500"}>
                  {item.done ? "✓" : "○"}
                </span>
                <span className="min-w-48 flex-1">
                  <span className="block text-sm font-semibold text-slate-100">{label}</span>
                  {hint && <span className="block text-xs text-slate-400">{hint}</span>}
                </span>
                <span className={`rounded-full px-2.5 py-1 text-xs font-bold ${item.done
                  ? "bg-emerald-500/15 text-emerald-300" : "bg-amber-500/15 text-amber-200"}`}>
                  {item.done ? c.done : c.notDoneYet}
                </span>
                <button type="button" className={ghostBtn}
                  onClick={() => item.code === "goLive" ? goto(6) : onNavigate(item.fixPage)}>
                  {c.openItem} →
                </button>
              </li>
            );
          })}
        </ul>
      </div>
      {demoOn && demo && (
        <div className="mt-4 rounded-[20px] border border-dashed border-[rgba(216,180,106,.55)] bg-[#0d1424] p-5">
          <p className="font-semibold text-[#f1dba4]">{c.demoTitle} <span className="ml-1 rounded-full bg-gold-grad px-2 py-0.5 text-xs font-bold text-[#1a1206]">{c.sample}</span></p>
          <p className="mt-1 text-sm text-slate-400">{c.demoNote}</p>
          <div className="mt-4 grid gap-4 sm:grid-cols-2">
            <div>
              <h3 className="text-sm font-semibold text-amber-100">{c.demoConversation}</h3>
              {(demo.conversation || []).map((row: any, i: number) => (
                <p key={i} className="mt-2 rounded-lg border border-slate-700 bg-[#141b2e] p-3 text-sm text-slate-200">
                  <span className="font-semibold text-amber-200">{row.from}: </span>{row.text}</p>
              ))}
              <h3 className="mt-4 text-sm font-semibold text-amber-100">{c.demoBooking}</h3>
              <p className="mt-2 text-sm text-slate-300">{demo.booking?.status} — {demo.booking?.detail}</p>
            </div>
            <div>
              <h3 className="text-sm font-semibold text-amber-100">{c.demoContacts}</h3>
              {(demo.contacts || []).map((row: any, i: number) => (
                <p key={i} className="mt-1 text-sm text-slate-300">{row.name} · {row.detail}</p>
              ))}
              <h3 className="mt-4 text-sm font-semibold text-amber-100">{c.demoKnowledge}</h3>
              {(demo.knowledge || []).map((row: any, i: number) => (
                <p key={i} className="mt-1 text-sm text-slate-300">{row.title}</p>
              ))}
              <h3 className="mt-4 text-sm font-semibold text-amber-100">{c.demoPromo}</h3>
              <p className="mt-1 text-sm text-slate-300">{demo.promo?.title} — {demo.promo?.detail}</p>
            </div>
          </div>
        </div>
      )}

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
      <div className="mt-3 h-2 overflow-hidden rounded-full bg-slate-800" role="progressbar"
        aria-valuenow={percent} aria-valuemin={0} aria-valuemax={100} aria-label={c.completion + " " + percent + "%"}>
        <div className="h-full bg-gold-grad transition-all" style={{ width: percent + "%" }} />
      </div>
      <p className="mt-1 text-xs text-slate-400">{c.completion} {percent}% · {doneSteps.length}/6 {c.done}</p>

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
            <label className="text-sm text-slate-300">{c.businessType}
              <select className={input + " mt-1"} value={profile.businessType || ""}
                onChange={(e) => setProfile({ ...profile, businessType: e.target.value })}>
                <option value="">{c.btUnset}</option>
                <option value="SERVICE">{c.btService}</option>
                <option value="RETAIL">{c.btRetail}</option>
                <option value="HYBRID">{c.btHybrid}</option>
              </select>
              <span className="mt-1 block text-xs text-slate-500">{c.btNote}</span></label>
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
                    {platform === "whatsapp" && channel.connected && !channel.wabaSet && (
                      <p className="mt-1 text-sm text-amber-200">! {c.waMissingWaba}</p>
                    )}
                    {platform === "whatsapp" && channel.wabaSet && (
                      <p className="mt-1 text-xs text-slate-400">WABA ····{channel.wabaIdLast4}</p>
                    )}
                    {platform === "facebook" && channel.loginOnly && (
                      <p className="mt-1 text-sm text-amber-200">! {c.fbNoPage}</p>
                    )}
                    {channel.missingScopes && (
                      <p className="mt-1 text-xs text-amber-200">{c.missingScopes}: {channel.missingScopes}</p>
                    )}
                    {channel.syncedAt && (
                      <p className="mt-1 text-xs text-slate-500">{c.synced}: {String(channel.syncedAt).slice(0, 16).replace("T", " ")}</p>
                    )}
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
                <button type="button" className={goldBtn} disabled={submitDisabled({ busy, dirty: !!waId, valid: !!waId.trim() })}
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
            <div className="mt-5 grid gap-4 rounded-[16px] border border-[rgba(216,180,106,.3)] bg-[#0d1424] p-4 sm:grid-cols-2">
              <div>
                <h3 className="font-semibold text-amber-100">Facebook / Instagram — {c.metaStepsTitle}</h3>
                <ol className="mt-2 space-y-1.5 text-sm text-slate-300">
                  <li>{c.metaStep1}</li><li>{c.metaStep2}</li><li>{c.metaStep3}</li><li>{c.metaStep4}</li>
                </ol>
              </div>
              <div>
                <h3 className="font-semibold text-amber-100">WhatsApp — {c.metaStepsTitle}</h3>
                <ol className="mt-2 space-y-1.5 text-sm text-slate-300">
                  <li>{c.waStep1}</li><li>{c.waStep2}</li><li>{c.waStep3}</li><li>{c.waStep4}</li>
                </ol>
              </div>
              <div className="flex flex-wrap gap-4 sm:col-span-2">
                <a className={linkBtn} href="https://business.facebook.com/settings" target="_blank" rel="noreferrer">{c.openMetaSettings} ↗</a>
                <a className={linkBtn} href="https://developers.facebook.com/apps/" target="_blank" rel="noreferrer">{c.openMetaApps} ↗</a>
              </div>
            </div>
            <button type="button" className={linkBtn + " mt-4"} onClick={() => onNavigate("dashboard")}>
              {c.manageDashboard} →
            </button>
          </div>
        )}

        {step === 3 && (
          <div className="mt-4">
            <p className="text-sm text-slate-400">{c.knowledgeNote}</p>
            <p className="mt-2 text-sm text-amber-100">{state.knowledgeCount || 0} {c.knowledgeCount}</p>
            {(state.templateKnowledgeCount || 0) > 0 && !(state.knowledgeCount > 0) && (
              <p className="mt-1 text-sm text-amber-200">! {c.templateOnlyNote}</p>
            )}
            {(state.failedKnowledgeCount || 0) > 0 && (
              <p className="mt-1 text-sm text-red-200">✕ {c.knowledgeFailed} ({state.failedKnowledgeCount})</p>
            )}
            <label className="mt-3 block text-sm text-slate-300">{c.kTitle}
              <input className={input + " mt-1"} value={kTitle} onChange={(e) => setKTitle(e.target.value)} /></label>
            <label className="mt-3 block text-sm text-slate-300">{c.kText}
              <textarea className={input + " mt-1"} rows={5} value={kText}
                onChange={(e) => setKText(e.target.value)} /></label>
            <div className="mt-3 flex flex-wrap items-center gap-2">
              <button type="button" className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ kTitle: "", kText: "" }, { kTitle, kText }), valid: !!kText.trim() })}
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
              <button type="button" className={ghostBtn} disabled={submitDisabled({ busy, dirty: !!kFile, valid: !!kFile })}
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
            <button type="button" className={goldBtn + " mt-4"} disabled={submitDisabled({ busy, dirty: isDirty({ csv: "", optIn: false, attested: false }, { csv, optIn, attested }), valid: !!csv.trim() && (!optIn || attested) })}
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
            {state.googleNeedsReconnect ? (
              <div role="alert" className="mt-2 rounded-xl border border-amber-500/40 bg-amber-950/40 px-4 py-3 text-sm text-amber-100">
                <p>{"\u26a0 "}{c.googleExpiredLabel}</p>
                {state.googleLastSyncAt ? (
                  <p className="mt-1 text-amber-200/80">{c.synced} {String(state.googleLastSyncAt).slice(0, 16).replace("T", " ")}</p>
                ) : null}
              </div>
            ) : (
              <>
                <p className={`mt-2 text-sm ${state.googleConnected ? "text-emerald-300" : "text-slate-400"}`}>
                  {state.googleConnected ? "\u2713 " + c.googleConnectedLabel + (state.googleEmail ? " \u00b7 " + state.googleEmail : "") : c.googleNotConnected}
                  {state.googleLastSyncAt ? " \u00b7 " + c.synced + " " + String(state.googleLastSyncAt).slice(0, 16).replace("T", " ") : ""}
                </p>
                {state.googleSyncError && (
                  <p className="mt-1 text-sm text-red-200">✕ {c.googleCalendarError}</p>
                )}
              </>
            )}
            {!calendar ? (
              calendarLoading ? <SkeletonRows count={5} className="mt-3" /> : (
                <p className="mt-3 flex flex-wrap items-center gap-3 text-sm text-red-300">
                  <span>{error || c.loadFailed}</span>
                  <button type="button" className={ghostBtn} onClick={() => { setError(""); void loadCalendar(); }}>
                    {(c as any).retry || (t as any).retry || "Retry"}
                  </button>
                </p>
              )
            ) : (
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
                  <button type="button" className={goldBtn} disabled={submitDisabled({ busy, dirty: isDirty({ name: "", durationMinutes: 60 }, svc), valid: !!svc.name.trim() && svc.durationMinutes > 0 })}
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
                <p className="mt-1 text-xs text-slate-400">{c.restNote}</p>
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
                      <span className="pl-1 text-slate-400">{c.rest}</span>
                      <input type="time" aria-label={c.rest} title={c.rest} className="rounded-lg border border-slate-700 bg-[#0d1424] px-2 py-1.5"
                        value={h.breakStartTime || ""} disabled={h.closed}
                        onChange={(e) => setHours(hours.map((row, i) => i === index ? { ...row, breakStartTime: e.target.value } : row))} />
                      <span>–</span>
                      <input type="time" aria-label={c.rest} title={c.rest} className="rounded-lg border border-slate-700 bg-[#0d1424] px-2 py-1.5"
                        value={h.breakEndTime || ""} disabled={h.closed}
                        onChange={(e) => setHours(hours.map((row, i) => i === index ? { ...row, breakEndTime: e.target.value } : row))} />
                      {(h.breakStartTime || h.breakEndTime) && !h.closed ? (
                        <button type="button" className="text-slate-400 hover:text-amber-100" title={c.clearRest} aria-label={c.clearRest}
                          onClick={() => setHours(hours.map((row, i) => i === index ? { ...row, breakStartTime: "", breakEndTime: "" } : row))}>×</button>
                      ) : null}
                      <label className="flex items-center gap-1">
                        <input type="checkbox" checked={!h.closed}
                          onChange={(e) => setHours(hours.map((row, i) => i === index ? { ...row, closed: !e.target.checked } : row))} />
                        {c.open}
                      </label>
                    </div>
                  ))}
                </div>
                <button type="button" className={goldBtn + " mt-3"}
                  disabled={submitDisabled({ busy, dirty: isDirty(hoursSaved, hours),
                    valid: hours.length > 0 && hours.every((h: any) => h.closed || (h.openTime && h.closeTime && h.openTime < h.closeTime
                      && ((!h.breakStartTime && !h.breakEndTime)
                        || (h.breakStartTime && h.breakEndTime && h.openTime <= h.breakStartTime
                          && h.breakStartTime < h.breakEndTime && h.breakEndTime <= h.closeTime)))) })}
                  onClick={() => run(async () => {
                    const next = await api("/api/calendar/" + company + "/hours", {
                      method: "PUT", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ hours })
                    });
                    setCalendar(next);
                    setHoursSaved(JSON.parse(JSON.stringify(hours)));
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
            {state.billing && (
              <p className="mt-4 text-sm text-slate-300">
                {c.billingStatus}: {state.billing.colony} · {state.billing.status}
                {state.billing.endsAt ? " · " + String(state.billing.endsAt).slice(0, 10) : ""}
                {" · "}{state.billing.mockPayment ? c.stripeMock
                  : state.billing.stripeConfigured && state.billing.stripeMyrConfigured ? c.stripeReady
                  : c.stripeNotConfigured}
                {" "}
                <button type="button" className={linkBtn} onClick={() => onNavigate("billing")}>{c.fix} →</button>
              </p>
            )}
            {checks.length > 0 && (
              <>
                <p className="mt-5 text-sm font-semibold text-amber-100">{c.checksTitle}</p>
                <ul className="mt-2 space-y-2">
                  {checks.map((check: any) => (
                    <li key={check.code} className={`flex items-center justify-between gap-3 rounded-lg border p-3 text-sm ${
                      check.status === "ok" ? "border-emerald-500/30 bg-emerald-950/20 text-emerald-100"
                      : check.status === "blocker" ? "border-red-500/40 bg-red-950/30 text-red-100"
                      : "border-[rgba(216,180,106,.35)] bg-[#141b2e] text-amber-100"}`}>
                      <span>{check.status === "ok" ? "✓" : check.status === "blocker" ? "✕" : "!"} {healthLabel(check.code)}
                        {check.detail ? <span className="text-xs opacity-75"> · {check.detail}</span> : null}</span>
                      {check.status !== "ok" && (
                        <button type="button" className={ghostBtn} onClick={() => fixCheck(check)}>{c.fix}</button>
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
              <button type="button" className={goldBtn} disabled={submitDisabled({ busy, dirty: !!question, valid: !!question.trim() })}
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
            <button type="button" className={goldBtn}
              disabled={submitDisabled({ busy, dirty: isDirty(profileSaved, profile) || doneSteps.indexOf(1) < 0,
                valid: !!(profile.name || "").trim() })}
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
