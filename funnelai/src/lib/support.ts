import type { Lang } from "./types";

const en = {
  "title": "Support & SLA",
  "sub": "Tickets with SLA timers, help guides, system status, data export, audit log and backup status.",
  "tabTickets": "Tickets",
  "tabHelp": "Help centre",
  "tabStatus": "System status",
  "tabExport": "Export & backup",
  "tabAudit": "Audit log",
  "tabSla": "SLA plans",
  "newTicket": "New ticket",
  "subject": "Subject",
  "category": "Category",
  "priority": "Priority",
  "message": "Describe the issue",
  "send": "Send ticket",
  "sending": "Sending…",
  "myTickets": "My tickets",
  "adminQueue": "Admin queue (all companies)",
  "noTickets": "No tickets yet. Create one and the SLA timer starts immediately.",
  "reply": "Reply",
  "replyPlaceholder": "Write a reply…",
  "close": "Close ticket",
  "reopen": "Reopen",
  "status": "Status",
  "assignee": "Assignee",
  "save": "Save",
  "you": "You",
  "supportTeam": "Antcore support",
  "created": "Created",
  "firstResponse": "First response",
  "resolution": "Resolution",
  "dueIn": "due in",
  "overdueBy": "overdue by",
  "met": "Met",
  "breached": "Breached",
  "atRisk": "At risk",
  "onTrack": "On track",
  "currentPlan": "Your plan",
  "supportHours": "Support hours",
  "uptimeTarget": "Uptime target",
  "channel": "Channel",
  "response": "Response",
  "resolve": "Resolve",
  "operational": "All systems operational",
  "degraded": "Some systems degraded",
  "outage": "Service outage",
  "collecting": "Collecting data",
  "uptime30": "30-day uptime",
  "checks": "checks",
  "incidents": "Incidents",
  "noIncidents": "No incidents reported.",
  "publicStatus": "Public status page",
  "newIncident": "Publish incident",
  "incidentTitle": "Incident title",
  "incidentBody": "Update for customers",
  "severity": "Severity",
  "component": "Component",
  "publish": "Publish",
  "resolveIncident": "Mark resolved",
  "exportTitle": "Export your data",
  "exportHint": "Owner/admin only. IC numbers, passwords, API keys, tokens and checkout links are never exported.",
  "dataset": "Dataset",
  "allData": "All data (JSON)",
  "downloadJson": "Download JSON",
  "downloadCsv": "Download CSV",
  "rows": "rows",
  "backupTitle": "Backup status & instructions",
  "backupConfigured": "Automated backup configured",
  "backupNotConfigured": "Automated backup not confirmed in the app — follow the instructions below and set the BACKUP_* env vars on the server after each successful job.",
  "schedule": "Schedule",
  "lastSuccess": "Last successful backup",
  "location": "Location",
  "lastExport": "Your last data export",
  "never": "Never",
  "auditTitle": "Audit log",
  "auditHint": "Platform actions, AI-engine key/mode changes and telemetry for your company. No secrets or IP addresses.",
  "auditSearch": "Search actor, action or detail…",
  "actor": "Actor",
  "action": "Action",
  "target": "Target",
  "detail": "Detail",
  "when": "When",
  "source": "Source",
  "ownerOnly": "Owner/admin only — ask your company owner to open this tab.",
  "loadError": "Could not load support data.",
  "saved": "Saved.",
  "helpSearch": "Search guides…",
  "noGuides": "No guide matches that search. Create a ticket and we will help.",
  "filterAll": "All statuses",
  "refresh": "Refresh",
  "hours": "h",
  "minutes": "m",
  "days": "d",
  "comp_api": "API",
  "comp_database": "Database",
  "comp_redis": "Redis queue",
  "comp_meta": "Meta (WhatsApp/Facebook/Instagram)",
  "comp_stripe": "Stripe payments",
  "comp_all": "All components",
  "prio_urgent": "Urgent — service down",
  "prio_high": "High",
  "prio_normal": "Normal",
  "prio_low": "Low",
  "cat_general": "General",
  "cat_channels": "Channels (WhatsApp/Meta)",
  "cat_bookings": "Bookings",
  "cat_campaigns": "Campaigns",
  "cat_payments": "Payments",
  "cat_billing": "Billing",
  "cat_widget": "Website widget",
  "cat_account": "Account & users",
  "cat_bug": "Bug report",
  "st_OPEN": "Open",
  "st_IN_PROGRESS": "In progress",
  "st_WAITING_CUSTOMER": "Waiting for you",
  "st_RESOLVED": "Resolved",
  "st_CLOSED": "Closed",
  "ds_leads": "Leads / CRM",
  "ds_bookings": "Bookings",
  "ds_chats": "Chat history",
  "ds_knowledge": "Knowledge documents",
  "ds_promotions": "Promotions",
  "ds_payments": "Customer payments"
};
export type SupportCopy = typeof en;
const ms: SupportCopy = {
  "title": "Sokongan & SLA",
  "sub": "Tiket dengan pemasa SLA, panduan bantuan, status sistem, eksport data, log audit dan status sandaran.",
  "tabTickets": "Tiket",
  "tabHelp": "Pusat bantuan",
  "tabStatus": "Status sistem",
  "tabExport": "Eksport & sandaran",
  "tabAudit": "Log audit",
  "tabSla": "Pelan SLA",
  "newTicket": "Tiket baharu",
  "subject": "Subjek",
  "category": "Kategori",
  "priority": "Keutamaan",
  "message": "Terangkan masalah",
  "send": "Hantar tiket",
  "sending": "Menghantar…",
  "myTickets": "Tiket saya",
  "adminQueue": "Barisan admin (semua syarikat)",
  "noTickets": "Belum ada tiket. Cipta satu dan pemasa SLA bermula serta-merta.",
  "reply": "Balas",
  "replyPlaceholder": "Tulis balasan…",
  "close": "Tutup tiket",
  "reopen": "Buka semula",
  "status": "Status",
  "assignee": "Ditugaskan",
  "save": "Simpan",
  "you": "Anda",
  "supportTeam": "Sokongan Antcore",
  "created": "Dicipta",
  "firstResponse": "Respons pertama",
  "resolution": "Penyelesaian",
  "dueIn": "perlu dalam",
  "overdueBy": "lewat",
  "met": "Tercapai",
  "breached": "Terlepas",
  "atRisk": "Berisiko",
  "onTrack": "Ikut jadual",
  "currentPlan": "Pelan anda",
  "supportHours": "Waktu sokongan",
  "uptimeTarget": "Sasaran uptime",
  "channel": "Saluran",
  "response": "Respons",
  "resolve": "Selesai",
  "operational": "Semua sistem beroperasi",
  "degraded": "Sebahagian sistem terganggu",
  "outage": "Gangguan perkhidmatan",
  "collecting": "Mengumpul data",
  "uptime30": "Uptime 30 hari",
  "checks": "semakan",
  "incidents": "Insiden",
  "noIncidents": "Tiada insiden dilaporkan.",
  "publicStatus": "Halaman status awam",
  "newIncident": "Terbit insiden",
  "incidentTitle": "Tajuk insiden",
  "incidentBody": "Kemas kini untuk pelanggan",
  "severity": "Keterukan",
  "component": "Komponen",
  "publish": "Terbit",
  "resolveIncident": "Tanda selesai",
  "exportTitle": "Eksport data anda",
  "exportHint": "Pemilik/admin sahaja. Nombor IC, kata laluan, kunci API, token dan pautan checkout tidak pernah dieksport.",
  "dataset": "Set data",
  "allData": "Semua data (JSON)",
  "downloadJson": "Muat turun JSON",
  "downloadCsv": "Muat turun CSV",
  "rows": "baris",
  "backupTitle": "Status & arahan sandaran",
  "backupConfigured": "Sandaran automatik dikonfigurasi",
  "backupNotConfigured": "Sandaran automatik belum disahkan dalam aplikasi — ikut arahan di bawah dan tetapkan env BACKUP_* di pelayan selepas setiap kerja berjaya.",
  "schedule": "Jadual",
  "lastSuccess": "Sandaran berjaya terakhir",
  "location": "Lokasi",
  "lastExport": "Eksport data terakhir anda",
  "never": "Tidak pernah",
  "auditTitle": "Log audit",
  "auditHint": "Tindakan platform, perubahan kunci/mod AI dan telemetri syarikat anda. Tiada rahsia atau alamat IP.",
  "auditSearch": "Cari aktor, tindakan atau butiran…",
  "actor": "Aktor",
  "action": "Tindakan",
  "target": "Sasaran",
  "detail": "Butiran",
  "when": "Bila",
  "source": "Sumber",
  "ownerOnly": "Pemilik/admin sahaja — minta pemilik syarikat buka tab ini.",
  "loadError": "Tidak dapat memuatkan data sokongan.",
  "saved": "Disimpan.",
  "helpSearch": "Cari panduan…",
  "noGuides": "Tiada panduan sepadan. Cipta tiket dan kami akan bantu.",
  "filterAll": "Semua status",
  "refresh": "Segar semula",
  "hours": "j",
  "minutes": "m",
  "days": "h",
  "comp_api": "API",
  "comp_database": "Pangkalan data",
  "comp_redis": "Barisan Redis",
  "comp_meta": "Meta (WhatsApp/Facebook/Instagram)",
  "comp_stripe": "Pembayaran Stripe",
  "comp_all": "Semua komponen",
  "prio_urgent": "Segera — perkhidmatan terputus",
  "prio_high": "Tinggi",
  "prio_normal": "Normal",
  "prio_low": "Rendah",
  "cat_general": "Umum",
  "cat_channels": "Saluran (WhatsApp/Meta)",
  "cat_bookings": "Tempahan",
  "cat_campaigns": "Kempen",
  "cat_payments": "Pembayaran",
  "cat_billing": "Bil",
  "cat_widget": "Widget laman web",
  "cat_account": "Akaun & pengguna",
  "cat_bug": "Laporan pepijat",
  "st_OPEN": "Terbuka",
  "st_IN_PROGRESS": "Sedang berjalan",
  "st_WAITING_CUSTOMER": "Menunggu anda",
  "st_RESOLVED": "Selesai",
  "st_CLOSED": "Ditutup",
  "ds_leads": "Lead / CRM",
  "ds_bookings": "Tempahan",
  "ds_chats": "Sejarah sembang",
  "ds_knowledge": "Dokumen pengetahuan",
  "ds_promotions": "Promosi",
  "ds_payments": "Pembayaran pelanggan"
};
const zh: SupportCopy = {
  "title": "支持与 SLA",
  "sub": "带 SLA 计时器的工单、帮助指南、系统状态、数据导出、审计日志与备份状态。",
  "tabTickets": "工单",
  "tabHelp": "帮助中心",
  "tabStatus": "系统状态",
  "tabExport": "导出与备份",
  "tabAudit": "审计日志",
  "tabSla": "SLA 计划",
  "newTicket": "新建工单",
  "subject": "主题",
  "category": "类别",
  "priority": "优先级",
  "message": "描述问题",
  "send": "提交工单",
  "sending": "提交中…",
  "myTickets": "我的工单",
  "adminQueue": "管理员队列（所有公司）",
  "noTickets": "暂无工单。创建后 SLA 计时立即开始。",
  "reply": "回复",
  "replyPlaceholder": "写回复…",
  "close": "关闭工单",
  "reopen": "重新打开",
  "status": "状态",
  "assignee": "负责人",
  "save": "保存",
  "you": "您",
  "supportTeam": "Antcore 支持",
  "created": "创建时间",
  "firstResponse": "首次响应",
  "resolution": "解决",
  "dueIn": "还剩",
  "overdueBy": "已逾期",
  "met": "已达标",
  "breached": "已超时",
  "atRisk": "有风险",
  "onTrack": "正常",
  "currentPlan": "您的计划",
  "supportHours": "支持时间",
  "uptimeTarget": "可用率目标",
  "channel": "渠道",
  "response": "响应",
  "resolve": "解决",
  "operational": "所有系统正常",
  "degraded": "部分系统降级",
  "outage": "服务中断",
  "collecting": "数据收集中",
  "uptime30": "30 天可用率",
  "checks": "次检查",
  "incidents": "事件",
  "noIncidents": "暂无事件报告。",
  "publicStatus": "公开状态页",
  "newIncident": "发布事件",
  "incidentTitle": "事件标题",
  "incidentBody": "给客户的更新",
  "severity": "严重程度",
  "component": "组件",
  "publish": "发布",
  "resolveIncident": "标记已解决",
  "exportTitle": "导出您的数据",
  "exportHint": "仅限所有者/管理员。IC 号码、密码、API 密钥、令牌和结账链接永不导出。",
  "dataset": "数据集",
  "allData": "全部数据 (JSON)",
  "downloadJson": "下载 JSON",
  "downloadCsv": "下载 CSV",
  "rows": "行",
  "backupTitle": "备份状态与说明",
  "backupConfigured": "已配置自动备份",
  "backupNotConfigured": "应用内尚未确认自动备份 — 请按以下说明操作，并在每次成功后在服务器设置 BACKUP_* 环境变量。",
  "schedule": "计划",
  "lastSuccess": "上次成功备份",
  "location": "位置",
  "lastExport": "您上次数据导出",
  "never": "从未",
  "auditTitle": "审计日志",
  "auditHint": "您公司的平台操作、AI 引擎密钥/模式变更与遥测。无密钥、无 IP 地址。",
  "auditSearch": "搜索操作人、动作或详情…",
  "actor": "操作人",
  "action": "动作",
  "target": "对象",
  "detail": "详情",
  "when": "时间",
  "source": "来源",
  "ownerOnly": "仅限所有者/管理员 — 请公司所有者打开此标签。",
  "loadError": "无法加载支持数据。",
  "saved": "已保存。",
  "helpSearch": "搜索指南…",
  "noGuides": "没有匹配的指南。创建工单我们来帮您。",
  "filterAll": "所有状态",
  "refresh": "刷新",
  "hours": "小时",
  "minutes": "分钟",
  "days": "天",
  "comp_api": "API",
  "comp_database": "数据库",
  "comp_redis": "Redis 队列",
  "comp_meta": "Meta (WhatsApp/Facebook/Instagram)",
  "comp_stripe": "Stripe 支付",
  "comp_all": "所有组件",
  "prio_urgent": "紧急 — 服务中断",
  "prio_high": "高",
  "prio_normal": "普通",
  "prio_low": "低",
  "cat_general": "一般",
  "cat_channels": "渠道 (WhatsApp/Meta)",
  "cat_bookings": "预约",
  "cat_campaigns": "营销活动",
  "cat_payments": "支付",
  "cat_billing": "账单",
  "cat_widget": "网站 Widget",
  "cat_account": "账户与用户",
  "cat_bug": "缺陷报告",
  "st_OPEN": "待处理",
  "st_IN_PROGRESS": "处理中",
  "st_WAITING_CUSTOMER": "等待您回复",
  "st_RESOLVED": "已解决",
  "st_CLOSED": "已关闭",
  "ds_leads": "线索 / CRM",
  "ds_bookings": "预约",
  "ds_chats": "聊天记录",
  "ds_knowledge": "知识文档",
  "ds_promotions": "促销",
  "ds_payments": "客户支付"
};

export function supportCopy(lang: Lang): SupportCopy {
  return lang === "ms" ? ms : lang === "zh" ? zh : en;
}

export type Guide = { id: string; title: string; body: string };
const GUIDES: Record<Lang, Guide[]> = {
  en: [
  {
    "id": "getting-started",
    "title": "Getting started & setup wizard",
    "body": "Run the 6-step setup wizard: profile, channels, knowledge, contacts, booking calendar, go-live check. It hides from the sidebar at 100% and can be reopened from Settings & Billing."
  },
  {
    "id": "channels",
    "title": "Connect WhatsApp / Facebook / Instagram",
    "body": "Connect channels in CRM & Integrations. Facebook Page and Instagram must be connected by a Page admin. If leads do not sync, check Page permissions and Lead Access in Meta Business Settings."
  },
  {
    "id": "bookings",
    "title": "Bookings are team-confirmed",
    "body": "The bot collects the customer's preferred date/time and creates a pending request. It never promises a slot. Your team confirms or rejects in CRM / Calendar, and only then is the customer told it is confirmed."
  },
  {
    "id": "knowledge",
    "title": "Train the bot with your knowledge",
    "body": "Upload documents or paste text in Train the bot. The bot answers only from your company's knowledge in English, Bahasa Malaysia and Chinese, and hands over to staff when unsure."
  },
  {
    "id": "campaigns",
    "title": "WhatsApp campaigns & promo",
    "body": "Broadcast approved templates to opted-in CRM segments only. Customers who opt out are excluded automatically. Check template approval in WhatsApp Campaigns before sending."
  },
  {
    "id": "payments",
    "title": "Payments & deposits",
    "body": "Create Stripe Checkout links for deposits or full payment (FPX/GrabPay/card). The bot only sends amounts your team approved. Refunds and receipts are in Payments."
  },
  {
    "id": "widget",
    "title": "Website widget & booking page",
    "body": "Copy the embed snippet from Website widget, set allowed domains, and share the public booking page link. Website chats land in your inbox/CRM as the Website channel."
  },
  {
    "id": "billing",
    "title": "Billing & plan changes",
    "body": "Plans are in RM (Sprout RM199, Grove RM499, Agency custom). Downgrades and cancellations take effect at the end of the current cycle — no surprise charge."
  },
  {
    "id": "troubleshooting",
    "title": "Troubleshooting: bot not replying",
    "body": "Check System status here first. Then verify the channel is still connected, the customer is not in human handover, and your subscription is active. Still stuck? Create an urgent ticket with the customer's channel and time."
  }
],
  ms: [
  {
    "id": "getting-started",
    "title": "Bermula & wizard persediaan",
    "body": "Jalankan wizard 6 langkah: profil, saluran, pengetahuan, kenalan, kalendar tempahan, semakan go-live. Ia hilang dari bar sisi pada 100% dan boleh dibuka semula dari Tetapan & Bil."
  },
  {
    "id": "channels",
    "title": "Sambung WhatsApp / Facebook / Instagram",
    "body": "Sambung saluran di CRM & Integrasi. Page Facebook dan Instagram mesti disambung oleh admin Page. Jika lead tidak segerak, semak kebenaran Page dan Lead Access di Meta Business Settings."
  },
  {
    "id": "bookings",
    "title": "Tempahan disahkan pasukan",
    "body": "Bot mengumpul tarikh/masa pilihan pelanggan dan mencipta permintaan menunggu. Ia tidak pernah menjanjikan slot. Pasukan anda sahkan atau tolak di CRM / Kalendar, barulah pelanggan diberitahu disahkan."
  },
  {
    "id": "knowledge",
    "title": "Latih bot dengan pengetahuan anda",
    "body": "Muat naik dokumen atau tampal teks di Latih bot. Bot menjawab hanya dari pengetahuan syarikat anda dalam Inggeris, Bahasa Malaysia dan Cina, dan serah kepada staf bila tidak pasti."
  },
  {
    "id": "campaigns",
    "title": "Kempen WhatsApp & promo",
    "body": "Hantar templat diluluskan kepada segmen CRM yang opt-in sahaja. Pelanggan opt-out dikecualikan automatik. Semak kelulusan templat di Kempen WhatsApp sebelum hantar."
  },
  {
    "id": "payments",
    "title": "Pembayaran & deposit",
    "body": "Cipta pautan Stripe Checkout untuk deposit atau bayaran penuh (FPX/GrabPay/kad). Bot hanya hantar amaun yang diluluskan pasukan. Bayaran balik dan resit di Pembayaran."
  },
  {
    "id": "widget",
    "title": "Widget laman web & halaman tempahan",
    "body": "Salin kod benam dari Widget laman web, tetapkan domain dibenarkan, dan kongsi pautan halaman tempahan awam. Sembang laman web masuk ke peti masuk/CRM sebagai saluran Website."
  },
  {
    "id": "billing",
    "title": "Bil & tukar pelan",
    "body": "Pelan dalam RM (Sprout RM199, Grove RM499, Agency tersuai). Turun taraf dan pembatalan berkuat kuasa akhir kitaran semasa — tiada caj mengejut."
  },
  {
    "id": "troubleshooting",
    "title": "Penyelesaian masalah: bot tidak membalas",
    "body": "Semak Status sistem di sini dahulu. Kemudian pastikan saluran masih bersambung, pelanggan bukan dalam serahan manusia, dan langganan aktif. Masih sangkut? Cipta tiket segera dengan saluran dan masa pelanggan."
  }
],
  zh: [
  {
    "id": "getting-started",
    "title": "入门与设置向导",
    "body": "运行 6 步设置向导：资料、渠道、知识、联系人、预约日历、上线检查。100% 后从侧边栏隐藏，可从设置与账单重新打开。"
  },
  {
    "id": "channels",
    "title": "连接 WhatsApp / Facebook / Instagram",
    "body": "在 CRM 与集成中连接渠道。Facebook 主页和 Instagram 必须由主页管理员连接。线索不同步时，检查主页权限和 Meta 商务设置的 Lead Access。"
  },
  {
    "id": "bookings",
    "title": "预约由团队确认",
    "body": "机器人收集客户偏好的日期/时间并创建待处理请求，永不承诺时段。您的团队在 CRM / 日历中确认或拒绝后，才会通知客户已确认。"
  },
  {
    "id": "knowledge",
    "title": "用您的知识训练机器人",
    "body": "在训练机器人中上传文档或粘贴文本。机器人只根据您公司的知识以英文、马来文和中文回答，不确定时转人工。"
  },
  {
    "id": "campaigns",
    "title": "WhatsApp 活动与促销",
    "body": "只向已同意的 CRM 分组发送已批准模板。退订客户自动排除。发送前在 WhatsApp 活动中检查模板批准状态。"
  },
  {
    "id": "payments",
    "title": "支付与订金",
    "body": "创建 Stripe Checkout 链接收取订金或全款（FPX/GrabPay/银行卡）。机器人只发送团队批准的金额。退款和收据在支付页面。"
  },
  {
    "id": "widget",
    "title": "网站 Widget 与预约页",
    "body": "从网站 Widget 复制嵌入代码，设置允许域名，分享公开预约页链接。网站聊天以 Website 渠道进入收件箱/CRM。"
  },
  {
    "id": "billing",
    "title": "账单与计划变更",
    "body": "计划以 RM 计价（Sprout RM199、Grove RM499、Agency 定制）。降级和取消在当前周期结束时生效 — 无意外收费。"
  },
  {
    "id": "troubleshooting",
    "title": "故障排除：机器人不回复",
    "body": "先在此查看系统状态。然后确认渠道仍连接、客户不在人工接管中、订阅有效。仍有问题？创建紧急工单并注明客户渠道和时间。"
  }
]
};

export function supportGuides(lang: Lang, query: string): Guide[] {
  const q = (query || "").trim().toLowerCase();
  const all = GUIDES[lang] || GUIDES.en;
  if (!q) return all;
  return all.filter((g) => (g.title + " " + g.body).toLowerCase().indexOf(q) >= 0);
}

/** "2d 3h" / "5h 20m" / "45m" from a minute count (absolute value). */
export function formatMinutes(minutes: number, s: SupportCopy): string {
  const abs = Math.abs(Math.round(minutes));
  const d = Math.floor(abs / 1440);
  const h = Math.floor((abs % 1440) / 60);
  const m = abs % 60;
  if (d > 0) return d + s.days + " " + h + s.hours;
  if (h > 0) return h + s.hours + " " + m + s.minutes;
  return m + s.minutes;
}

export function slaText(sla: any, s: SupportCopy): string {
  if (!sla) return "";
  const label = sla.state === "met" ? s.met : sla.state === "breached" ? s.breached
    : sla.state === "at_risk" ? s.atRisk : s.onTrack;
  if (sla.minutesLeft == null) return label;
  const left = Number(sla.minutesLeft);
  return label + " · " + (left >= 0 ? s.dueIn + " " + formatMinutes(left, s)
    : s.overdueBy + " " + formatMinutes(left, s));
}

export const SUPPORT_PRIORITIES = ["urgent", "high", "normal", "low"];
export const SUPPORT_CATEGORIES = ["general", "channels", "bookings", "campaigns", "payments", "billing", "widget", "account", "bug"];
export const SUPPORT_DATASETS = ["leads", "bookings", "chats", "knowledge", "promotions", "payments"];
export const SUPPORT_STATUSES = ["OPEN", "IN_PROGRESS", "WAITING_CUSTOMER", "RESOLVED", "CLOSED"];
