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
  "exportHint": "Superuser only. Data export is available on request — contact support. IC numbers, passwords, API keys, tokens and checkout links are never exported.",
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
  "exportOnRequest": "Data export is available on request — contact support.",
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
  "comp_channels": "Channel sync (WhatsApp/Facebook/Instagram/Google)",
  "firstResponseTarget": "First response target",
  "targetBy": "by",
  "targetWithin": "within",
  "slaSummary": "Your first-response targets",
  "slaSummaryHint": "The timer starts when you send a ticket. Each ticket below shows its own target time and status.",
  "reliabilityTitle": "Reliability proof",
  "reliabilityHint": "Real checks from this system — no customer data shown here.",
  "reliabilityHealth": "System health",
  "reliabilityRetry": "Failed integration syncs (last 7 days)",
  "reliabilityRetryable": "can be retried from Integrations",
  "reliabilityAudit": "Audit events recorded (last 7 days)",
  "reliabilityAuditLast": "Last audit event",
  "reliabilityVersion": "Deploy version",
  "reliabilityVersionUnknown": "Not recorded yet — shown after the next deploy",
  "reliabilityTechnical": "Technical details",
  "reliabilityQueue": "Inbound message queue (all companies)",
  "reliabilityQueueWaiting": "waiting",
  "reliabilityQueueRetry": "waiting to retry",
  "reliabilityQueueDropped": "dropped after retries",
  "reliabilityQueueLast": "Last message processed",
  "reliabilityQueueDown": "Queue check unavailable right now",
  "channelsDetail": "{connected} connected channels · {synced} synced in the last 24 hours · {attention} need attention",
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
  "tabQueue": "Admin queue",
  "queueOpen": "Open",
  "queueEscalated": "Escalated",
  "queueBreached": "Breached",
  "queueAll": "All",
  "escalated": "Escalated",
  "company": "Company",
  "attach": "Attach files",
  "attachHint": "PNG/JPG/GIF/WEBP, PDF, TXT/CSV, Word/Excel or ZIP, up to 5MB each, max 5. Never attach passwords or API keys.",
  "removeFile": "Remove",
  "downloadFile": "Download",
  "fileTooLarge": "File is larger than 5MB: ",
  "fileTypeNotAllowed": "File type not allowed: ",
  "attachments": "Attachments",
  "helpAllCategories": "All categories",
  "backToGuides": "← All guides",
  "readGuide": "Read guide",
  "setupHealth": "Setup health",
  "setupComplete": "Setup complete — all checks pass.",
  "setupNeedsWork": "Setup needs attention",
  "setupLoadError": "Could not load setup health. Open the setup wizard to check.",
  "openSetup": "Open setup wizard",
  "fixNow": "Fix",
  "nextStep": "Next step",
  "failingChecks": "Needs attention",
  "allChecksPass": "All checks pass.",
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
  "exportHint": "Superuser sahaja. Eksport data tersedia atas permintaan — hubungi sokongan. Nombor IC, kata laluan, kunci API, token dan pautan checkout tidak pernah dieksport.",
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
  "exportOnRequest": "Eksport data tersedia atas permintaan — hubungi sokongan.",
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
  "comp_channels": "Penyegerakan saluran (WhatsApp/Facebook/Instagram/Google)",
  "firstResponseTarget": "Sasaran respons pertama",
  "targetBy": "sebelum",
  "targetWithin": "dalam",
  "slaSummary": "Sasaran respons pertama anda",
  "slaSummaryHint": "Pemasa bermula apabila anda hantar tiket. Setiap tiket di bawah menunjukkan masa sasaran dan statusnya.",
  "reliabilityTitle": "Bukti kebolehpercayaan",
  "reliabilityHint": "Semakan sebenar dari sistem ini — tiada data pelanggan ditunjukkan di sini.",
  "reliabilityHealth": "Kesihatan sistem",
  "reliabilityRetry": "Penyegerakan integrasi gagal (7 hari lepas)",
  "reliabilityRetryable": "boleh dicuba semula dari Integrasi",
  "reliabilityAudit": "Peristiwa audit direkodkan (7 hari lepas)",
  "reliabilityAuditLast": "Peristiwa audit terakhir",
  "reliabilityVersion": "Versi deploy",
  "reliabilityVersionUnknown": "Belum direkodkan — ditunjukkan selepas deploy seterusnya",
  "reliabilityTechnical": "Butiran teknikal",
  "reliabilityQueue": "Barisan mesej masuk (semua syarikat)",
  "reliabilityQueueWaiting": "menunggu",
  "reliabilityQueueRetry": "menunggu cuba semula",
  "reliabilityQueueDropped": "digugurkan selepas cuba semula",
  "reliabilityQueueLast": "Mesej terakhir diproses",
  "reliabilityQueueDown": "Semakan barisan tidak tersedia sekarang",
  "channelsDetail": "{connected} saluran disambung · {synced} disegerakkan dalam 24 jam lepas · {attention} perlu perhatian",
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
  "tabQueue": "Barisan admin",
  "queueOpen": "Terbuka",
  "queueEscalated": "Dinaik taraf",
  "queueBreached": "Terlepas SLA",
  "queueAll": "Semua",
  "escalated": "Dinaik taraf",
  "company": "Syarikat",
  "attach": "Lampirkan fail",
  "attachHint": "PNG/JPG/GIF/WEBP, PDF, TXT/CSV, Word/Excel atau ZIP, hingga 5MB setiap satu, maks 5. Jangan lampirkan kata laluan atau kunci API.",
  "removeFile": "Buang",
  "downloadFile": "Muat turun",
  "fileTooLarge": "Fail lebih besar dari 5MB: ",
  "fileTypeNotAllowed": "Jenis fail tidak dibenarkan: ",
  "attachments": "Lampiran",
  "helpAllCategories": "Semua kategori",
  "backToGuides": "← Semua panduan",
  "readGuide": "Baca panduan",
  "setupHealth": "Kesihatan persediaan",
  "setupComplete": "Persediaan selesai — semua semakan lulus.",
  "setupNeedsWork": "Persediaan perlu perhatian",
  "setupLoadError": "Tidak dapat memuatkan kesihatan persediaan. Buka wizard persediaan untuk semak.",
  "openSetup": "Buka wizard persediaan",
  "fixNow": "Betulkan",
  "nextStep": "Langkah seterusnya",
  "failingChecks": "Perlu perhatian",
  "allChecksPass": "Semua semakan lulus.",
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
  "exportHint": "仅限超级管理员。数据导出可应要求提供 — 请联系支持。IC 号码、密码、API 密钥、令牌和结账链接永不导出。",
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
  "exportOnRequest": "数据导出可应要求提供 — 请联系支持。",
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
  "comp_channels": "渠道同步（WhatsApp/Facebook/Instagram/Google）",
  "firstResponseTarget": "首次响应目标",
  "targetBy": "最迟",
  "targetWithin": "目标",
  "slaSummary": "您的首次响应目标",
  "slaSummaryHint": "计时从您提交工单时开始。下方每张工单都显示其目标时间和状态。",
  "reliabilityTitle": "可靠性证明",
  "reliabilityHint": "来自本系统的真实检查——此处不显示客户数据。",
  "reliabilityHealth": "系统健康",
  "reliabilityRetry": "失败的集成同步（过去 7 天）",
  "reliabilityRetryable": "可在集成中重试",
  "reliabilityAudit": "已记录的审计事件（过去 7 天）",
  "reliabilityAuditLast": "最近审计事件",
  "reliabilityVersion": "部署版本",
  "reliabilityVersionUnknown": "尚未记录——下次部署后显示",
  "reliabilityTechnical": "技术详情",
  "reliabilityQueue": "入站消息队列（所有公司）",
  "reliabilityQueueWaiting": "等待中",
  "reliabilityQueueRetry": "等待重试",
  "reliabilityQueueDropped": "重试后放弃",
  "reliabilityQueueLast": "最近处理的消息",
  "reliabilityQueueDown": "队列检查暂时不可用",
  "channelsDetail": "{connected} 个已连接渠道 · 过去 24 小时同步 {synced} 个 · {attention} 个需要处理",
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
  "tabQueue": "管理员队列",
  "queueOpen": "待处理",
  "queueEscalated": "已升级",
  "queueBreached": "已超时",
  "queueAll": "全部",
  "escalated": "已升级",
  "company": "公司",
  "attach": "附加文件",
  "attachHint": "PNG/JPG/GIF/WEBP、PDF、TXT/CSV、Word/Excel 或 ZIP，每个不超过 5MB，最多 5 个。切勿附加密码或 API 密钥。",
  "removeFile": "移除",
  "downloadFile": "下载",
  "fileTooLarge": "文件超过 5MB：",
  "fileTypeNotAllowed": "不允许的文件类型：",
  "attachments": "附件",
  "helpAllCategories": "全部类别",
  "backToGuides": "← 全部指南",
  "readGuide": "阅读指南",
  "setupHealth": "设置健康度",
  "setupComplete": "设置完成——全部检查通过。",
  "setupNeedsWork": "设置需要处理",
  "setupLoadError": "无法加载设置健康度。请打开设置向导检查。",
  "openSetup": "打开设置向导",
  "fixNow": "去修复",
  "nextStep": "下一步",
  "failingChecks": "需要处理",
  "allChecksPass": "全部检查通过。",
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

export type Guide = { id: string; category: string; title: string; body: string; steps: string[] };
const GUIDES: Record<Lang, Guide[]> = {
  "en": [
    {
      "id": "getting-started",
      "category": "general",
      "title": "Getting started & setup wizard",
      "body": "Run the 6-step setup wizard: profile, channels, knowledge, contacts, booking calendar, go-live check. It hides from the sidebar at 100% and can be reopened from Settings & Billing.",
      "steps": [
        "Open Setup wizard and complete your business profile.",
        "Connect at least one channel and add your real services, prices and hours to Train the bot.",
        "Finish the go-live health check — blockers must be fixed before customers message you."
      ]
    },
    {
      "id": "whatsapp-setup",
      "category": "channels",
      "title": "WhatsApp setup (WABA + phone number ID)",
      "body": "WhatsApp needs two Meta IDs: the WhatsApp Business Account ID (WABA ID) for templates/campaigns, and the Phone number ID for sending/receiving. They are not your phone number.",
      "steps": [
        "Meta Business Settings → WhatsApp accounts → copy the WABA ID.",
        "WhatsApp Manager / API Setup → copy the Phone number ID.",
        "Paste both on Dashboard / CRM & Integrations, then send a test WhatsApp to your business number and check the reply in Chatbot inbox."
      ]
    },
    {
      "id": "channels",
      "category": "channels",
      "title": "Connect Facebook Page & Instagram",
      "body": "Facebook Page and Instagram must be connected by a Page admin using their personal Facebook profile — not the Page profile. Grant every permission Meta shows, then select the Page.",
      "steps": [
        "Click Connect and log in as the personal profile that admins your Page/business.",
        "Choose your business portfolio, then your Page / Instagram account, and grant all permissions.",
        "Back in Antcore, pick your Page if asked. Connected only shows after a Page is selected with permissions granted. If leads do not sync, check Lead Access in Meta Business Settings."
      ]
    },
    {
      "id": "bookings",
      "category": "bookings",
      "title": "Bookings are team-confirmed",
      "body": "The bot collects the customer's preferred date/time and creates a pending request. It never promises a slot. Your team confirms or rejects in CRM / Calendar, and only then is the customer told it is confirmed.",
      "steps": [
        "Set services and opening hours in Booking calendar so real free slots can be offered.",
        "Keep team-confirm on (recommended): requests wait in CRM/Calendar for your team.",
        "Confirm or reject each request — the customer is only told 'confirmed' after your team confirms. Optionally connect Google Calendar for 2-way sync."
      ]
    },
    {
      "id": "knowledge",
      "category": "general",
      "title": "Train the bot with your knowledge",
      "body": "Upload documents or paste text in Train the bot. The bot answers only from your company's knowledge in English, Bahasa Malaysia and Chinese, and hands over to staff when unsure.",
      "steps": [
        "Add your real services, prices, hours, location and FAQs — starter-template text alone does not count as ready.",
        "Re-upload any file marked failed.",
        "Test the bot like a customer; fix wrong answers by correcting the knowledge, not by hoping."
      ]
    },
    {
      "id": "campaigns",
      "category": "campaigns",
      "title": "WhatsApp campaigns & promo",
      "body": "Broadcast approved templates to opted-in CRM segments only. Customers who opt out are excluded automatically. Campaigns link to a Promo event so you do not set the same promo up twice.",
      "steps": [
        "Create the Promo event first, then link it from WhatsApp Campaigns.",
        "Use a Meta-approved template and an opted-in segment only.",
        "Check template approval status before sending; opt-outs are excluded automatically."
      ]
    },
    {
      "id": "payments",
      "category": "payments",
      "title": "Payments & deposits",
      "body": "Create Stripe Checkout links for deposits or full payment (FPX/GrabPay/card). The bot only sends amounts your team approved. Refunds and receipts are in Payments.",
      "steps": [
        "Connect your Stripe keys in Payments / Settings — never paste secret keys in chat or tickets.",
        "Set deposit rules (amount or %) per service if you take deposits.",
        "Send payment links from Payments/CRM; check paid/refunded status there before confirming."
      ]
    },
    {
      "id": "wallet",
      "category": "payments",
      "title": "Wallet stamp cards (Apple / Google Wallet)",
      "body": "Stamp cards can be added to Apple Wallet / Google Wallet once your Wallet credentials are configured in Settings & Billing → Wallet setup. Until then the add-to-wallet button cannot issue a real pass.",
      "steps": [
        "Apple: create a Pass Type ID and upload the .p12 certificate + WWDR + Team ID in Wallet setup.",
        "Google: create a Wallet issuer and upload the service-account JSON / accept the Admin invite.",
        "Upload credentials only in Wallet setup — never in chat or a support ticket. Then test adding a stamp card to your own phone."
      ]
    },
    {
      "id": "widget",
      "category": "widget",
      "title": "Website widget & booking page",
      "body": "Copy the embed snippet from Website widget, set allowed domains, and share the public booking page link. Website chats land in your inbox/CRM as the Website channel.",
      "steps": [
        "Copy the embed snippet and paste it before </body> on your site.",
        "Add your website domain to the allowed-domains list, or the widget will not load there.",
        "Share the public booking page link anywhere; requests still wait for team confirmation."
      ]
    },
    {
      "id": "billing",
      "category": "billing",
      "title": "Billing & plan changes",
      "body": "Plans are billed in RM. Downgrades and cancellations take effect at the end of the current cycle — no surprise charge. Payment history shows successful payments only.",
      "steps": [
        "Open Settings & Billing to see your current plan and cycle dates.",
        "Upgrade takes effect immediately; downgrade/cancel applies at cycle end and is shown as pending.",
        "If a payment fails, update your card in Billing and retry — check history for the successful payment."
      ]
    },
    {
      "id": "account-users",
      "category": "account",
      "title": "Account, users & roles",
      "body": "Company owner/admin manages users in User Configuration. Staff see only their company's data. Keep at least one owner account active at all times.",
      "steps": [
        "Invite staff with the least role they need; remove access promptly when someone leaves.",
        "Only owner/admin can export data, view the audit log and manage users.",
        "Never share your password — each person signs in with their own account."
      ]
    },
    {
      "id": "marketplace",
      "category": "general",
      "title": "Human Marketplace & experts",
      "body": "Company owner/admin can browse approved experts in the portal and request a quote. Experts sign up separately on the public expert page and only appear after approval — an empty list means no approved expert yet, not a bug.",
      "steps": [
        "Owner/admin: open Human Marketplace in the portal to browse approved experts.",
        "Request a quote, agree scope/price, then pay and review inside the marketplace flow.",
        "Experts: sign up on the public expert page; you appear only after Antcore approval."
      ]
    },
    {
      "id": "troubleshooting",
      "category": "general",
      "title": "Troubleshooting: bot not replying",
      "body": "Check System status here first. Then verify the channel is still connected, the customer is not in human handover, and your subscription is active.",
      "steps": [
        "Open System status tab — if Meta is degraded, replies may be delayed outside Antcore.",
        "Check the channel still shows Connected and the chat is not in human handover.",
        "Still stuck? Create an urgent ticket with the channel, customer time and a screenshot attached."
      ]
    },
    {
      "id": "report-bug",
      "category": "bug",
      "title": "Report a bug (with screenshot)",
      "body": "A screenshot plus exact steps gets bugs fixed fastest. Attach PNG/JPG/PDF up to 5MB to your ticket — never attach passwords, API keys or customer IC copies.",
      "steps": [
        "Note the page, what you clicked, what you expected and what happened, with the time (MYT).",
        "Attach a screenshot of the exact screen (crop out secrets/customer IC).",
        "Pick category Bug report; use Urgent only when the service is down for customers."
      ]
    }
  ],
  "ms": [
    {
      "id": "getting-started",
      "category": "general",
      "title": "Bermula & wizard persediaan",
      "body": "Jalankan wizard 6 langkah: profil, saluran, pengetahuan, kenalan, kalendar tempahan, semakan go-live. Ia hilang dari bar sisi pada 100% dan boleh dibuka semula dari Tetapan & Bil.",
      "steps": [
        "Buka wizard Persediaan dan lengkapkan profil perniagaan.",
        "Sambung sekurang-kurangnya satu saluran dan tambah perkhidmatan, harga dan waktu sebenar di Latih bot.",
        "Selesaikan semakan kesihatan go-live — penghalang mesti dibetulkan sebelum pelanggan mesej anda."
      ]
    },
    {
      "id": "whatsapp-setup",
      "category": "channels",
      "title": "Persediaan WhatsApp (WABA + ID nombor telefon)",
      "body": "WhatsApp perlukan dua ID Meta: WhatsApp Business Account ID (ID WABA) untuk templat/kempen, dan Phone number ID untuk hantar/terima. Kedua-duanya bukan nombor telefon anda.",
      "steps": [
        "Meta Business Settings → WhatsApp accounts → salin ID WABA.",
        "WhatsApp Manager / API Setup → salin Phone number ID.",
        "Tampal kedua-duanya di Papan pemuka / CRM & Integrasi, kemudian hantar WhatsApp ujian dan semak balasan di peti masuk Chatbot."
      ]
    },
    {
      "id": "channels",
      "category": "channels",
      "title": "Sambung Page Facebook & Instagram",
      "body": "Page Facebook dan Instagram mesti disambung oleh admin Page menggunakan profil Facebook peribadi — bukan profil Page. Beri semua kebenaran yang Meta tunjukkan, kemudian pilih Page.",
      "steps": [
        "Klik Sambung dan log masuk sebagai profil peribadi yang menjadi admin Page/perniagaan anda.",
        "Pilih portfolio perniagaan, kemudian Page / akaun Instagram, dan beri semua kebenaran.",
        "Kembali di Antcore, pilih Page jika diminta. Status Disambung hanya selepas Page dipilih dengan kebenaran diberi. Jika lead tidak segerak, semak Lead Access di Meta Business Settings."
      ]
    },
    {
      "id": "bookings",
      "category": "bookings",
      "title": "Tempahan disahkan pasukan",
      "body": "Bot mengumpul tarikh/masa pilihan pelanggan dan mencipta permintaan menunggu. Ia tidak pernah menjanjikan slot. Pasukan anda sahkan atau tolak di CRM / Kalendar, barulah pelanggan diberitahu disahkan.",
      "steps": [
        "Tetapkan perkhidmatan dan waktu operasi di Kalendar tempahan supaya slot kosong sebenar boleh dicadangkan.",
        "Kekalkan pengesahan pasukan hidup (disyorkan): permintaan menunggu di CRM/Kalendar untuk pasukan anda.",
        "Sahkan atau tolak setiap permintaan — pelanggan hanya diberitahu 'disahkan' selepas pasukan anda sahkan. Pilihan: sambung Google Calendar untuk penyegerakan 2 hala."
      ]
    },
    {
      "id": "knowledge",
      "category": "general",
      "title": "Latih bot dengan pengetahuan anda",
      "body": "Muat naik dokumen atau tampal teks di Latih bot. Bot menjawab hanya dari pengetahuan syarikat anda dalam Inggeris, Bahasa Malaysia dan Cina, dan serah kepada staf bila tidak pasti.",
      "steps": [
        "Tambah perkhidmatan, harga, waktu, lokasi dan FAQ sebenar — teks templat permulaan sahaja tidak dikira sedia.",
        "Muat naik semula fail yang ditanda gagal.",
        "Uji bot seperti pelanggan; betulkan jawapan salah dengan membetulkan pengetahuan."
      ]
    },
    {
      "id": "campaigns",
      "category": "campaigns",
      "title": "Kempen WhatsApp & promo",
      "body": "Hantar templat diluluskan kepada segmen CRM yang opt-in sahaja. Pelanggan opt-out dikecualikan automatik. Kempen dipautkan ke acara Promo supaya promo sama tidak disediakan dua kali.",
      "steps": [
        "Cipta acara Promo dahulu, kemudian pautkan dari Kempen WhatsApp.",
        "Guna templat diluluskan Meta dan segmen opt-in sahaja.",
        "Semak status kelulusan templat sebelum hantar; opt-out dikecualikan automatik."
      ]
    },
    {
      "id": "payments",
      "category": "payments",
      "title": "Pembayaran & deposit",
      "body": "Cipta pautan Stripe Checkout untuk deposit atau bayaran penuh (FPX/GrabPay/kad). Bot hanya hantar amaun yang diluluskan pasukan. Bayaran balik dan resit di Pembayaran.",
      "steps": [
        "Sambung kunci Stripe di Pembayaran / Tetapan — jangan tampal kunci rahsia dalam sembang atau tiket.",
        "Tetapkan peraturan deposit (amaun atau %) setiap perkhidmatan jika anda ambil deposit.",
        "Hantar pautan pembayaran dari Pembayaran/CRM; semak status dibayar/dibayar balik sebelum sahkan."
      ]
    },
    {
      "id": "wallet",
      "category": "payments",
      "title": "Kad cop Wallet (Apple / Google Wallet)",
      "body": "Kad cop boleh ditambah ke Apple Wallet / Google Wallet selepas kelayakan Wallet dikonfigurasi di Tetapan & Bil → Persediaan Wallet. Sebelum itu butang tambah ke wallet tidak boleh keluarkan pas sebenar.",
      "steps": [
        "Apple: cipta Pass Type ID dan muat naik sijil .p12 + WWDR + Team ID di Persediaan Wallet.",
        "Google: cipta issuer Wallet dan muat naik JSON akaun perkhidmatan / terima jemputan Admin.",
        "Muat naik kelayakan hanya di Persediaan Wallet — jangan dalam sembang atau tiket sokongan. Kemudian uji tambah kad cop ke telefon anda."
      ]
    },
    {
      "id": "widget",
      "category": "widget",
      "title": "Widget laman web & halaman tempahan",
      "body": "Salin kod benam dari Widget laman web, tetapkan domain dibenarkan, dan kongsi pautan halaman tempahan awam. Sembang laman web masuk ke peti masuk/CRM sebagai saluran Website.",
      "steps": [
        "Salin kod benam dan tampal sebelum </body> di laman anda.",
        "Tambah domain laman web ke senarai domain dibenarkan, atau widget tidak akan dimuatkan di sana.",
        "Kongsi pautan halaman tempahan awam di mana-mana; permintaan tetap menunggu pengesahan pasukan."
      ]
    },
    {
      "id": "billing",
      "category": "billing",
      "title": "Bil & tukar pelan",
      "body": "Pelan dibil dalam RM. Turun taraf dan pembatalan berkuat kuasa akhir kitaran semasa — tiada caj mengejut. Sejarah pembayaran menunjukkan pembayaran berjaya sahaja.",
      "steps": [
        "Buka Tetapan & Bil untuk lihat pelan semasa dan tarikh kitaran.",
        "Naik taraf berkuat kuasa serta-merta; turun taraf/batal berkuat kuasa akhir kitaran dan ditunjuk sebagai menunggu.",
        "Jika pembayaran gagal, kemas kini kad di Bil dan cuba lagi — semak sejarah untuk pembayaran berjaya."
      ]
    },
    {
      "id": "account-users",
      "category": "account",
      "title": "Akaun, pengguna & peranan",
      "body": "Pemilik/admin syarikat urus pengguna di Konfigurasi Pengguna. Staf hanya lihat data syarikat mereka. Kekalkan sekurang-kurangnya satu akaun pemilik aktif setiap masa.",
      "steps": [
        "Jemput staf dengan peranan paling rendah yang diperlukan; buang akses segera bila seseorang berhenti.",
        "Hanya pemilik/admin boleh eksport data, lihat log audit dan urus pengguna.",
        "Jangan kongsi kata laluan — setiap orang log masuk dengan akaun sendiri."
      ]
    },
    {
      "id": "marketplace",
      "category": "general",
      "title": "Human Marketplace & pakar",
      "body": "Pemilik/admin syarikat boleh layari pakar diluluskan di portal dan minta sebut harga. Pakar daftar berasingan di halaman pakar awam dan hanya muncul selepas diluluskan — senarai kosong bermakna belum ada pakar diluluskan, bukan pepijat.",
      "steps": [
        "Pemilik/admin: buka Human Marketplace di portal untuk layari pakar diluluskan.",
        "Minta sebut harga, persetujui skop/harga, kemudian bayar dan ulas dalam aliran marketplace.",
        "Pakar: daftar di halaman pakar awam; anda hanya muncul selepas kelulusan Antcore."
      ]
    },
    {
      "id": "troubleshooting",
      "category": "general",
      "title": "Penyelesaian masalah: bot tidak membalas",
      "body": "Semak Status sistem di sini dahulu. Kemudian pastikan saluran masih bersambung, pelanggan bukan dalam serahan manusia, dan langganan aktif.",
      "steps": [
        "Buka tab Status sistem — jika Meta terganggu, balasan mungkin lewat di luar Antcore.",
        "Semak saluran masih Disambung dan sembang bukan dalam serahan manusia.",
        "Masih sangkut? Cipta tiket segera dengan saluran, masa pelanggan dan tangkapan skrin dilampirkan."
      ]
    },
    {
      "id": "report-bug",
      "category": "bug",
      "title": "Lapor pepijat (dengan tangkapan skrin)",
      "body": "Tangkapan skrin dan langkah tepat membantu pepijat dibetulkan paling cepat. Lampirkan PNG/JPG/PDF hingga 5MB pada tiket — jangan lampirkan kata laluan, kunci API atau salinan IC pelanggan.",
      "steps": [
        "Catat halaman, apa yang anda klik, jangkaan dan apa yang berlaku, dengan masa (MYT).",
        "Lampirkan tangkapan skrin skrin tepat (potong keluar rahsia/IC pelanggan).",
        "Pilih kategori Laporan pepijat; guna Segera hanya bila perkhidmatan terputus untuk pelanggan."
      ]
    }
  ],
  "zh": [
    {
      "id": "getting-started",
      "category": "general",
      "title": "入门与设置向导",
      "body": "运行 6 步设置向导：资料、渠道、知识、联系人、预约日历、上线检查。100% 后从侧边栏隐藏，可从设置与账单重新打开。",
      "steps": [
        "打开设置向导，完善业务资料。",
        "至少连接一个渠道，并在训练机器人中添加真实的服务、价格和营业时间。",
        "完成上线健康检查——客户发消息前必须修复所有阻碍项。"
      ]
    },
    {
      "id": "whatsapp-setup",
      "category": "channels",
      "title": "WhatsApp 设置（WABA + 电话号码 ID）",
      "body": "WhatsApp 需要两个 Meta ID：用于模板/活动的 WhatsApp Business Account ID（WABA ID），以及用于收发的 Phone number ID。它们都不是您的电话号码。",
      "steps": [
        "Meta Business Settings → WhatsApp accounts → 复制 WABA ID。",
        "WhatsApp Manager / API Setup → 复制 Phone number ID。",
        "在仪表盘 / CRM 与集成中粘贴两者，然后向业务号码发送测试 WhatsApp，在聊天收件箱检查回复。"
      ]
    },
    {
      "id": "channels",
      "category": "channels",
      "title": "连接 Facebook 主页与 Instagram",
      "body": "Facebook 主页和 Instagram 必须由主页管理员用个人 Facebook 账户连接——不是主页账户。授予 Meta 显示的全部权限，然后选择主页。",
      "steps": [
        "点击连接，用管理主页/业务的个人账户登录。",
        "选择业务组合，再选择主页 / Instagram 账户，授予全部权限。",
        "回到 Antcore，如有提示选择主页。只有选好主页并授予权限后才显示已连接。线索不同步时检查 Meta 商务设置的 Lead Access。"
      ]
    },
    {
      "id": "bookings",
      "category": "bookings",
      "title": "预约由团队确认",
      "body": "机器人收集客户偏好的日期/时间并创建待处理请求，永不承诺时段。您的团队在 CRM / 日历中确认或拒绝后，才会通知客户已确认。",
      "steps": [
        "在预约日历设置服务和营业时间，才能提供真实空闲时段。",
        "保持团队确认开启（推荐）：请求在 CRM/日历等待团队处理。",
        "确认或拒绝每个请求——团队确认后才通知客户“已确认”。可选连接 Google 日历双向同步。"
      ]
    },
    {
      "id": "knowledge",
      "category": "general",
      "title": "用您的知识训练机器人",
      "body": "在训练机器人中上传文档或粘贴文本。机器人只根据您公司的知识以英文、马来文和中文回答，不确定时转人工。",
      "steps": [
        "添加真实的服务、价格、营业时间、地点和常见问题——只有入门模板不算就绪。",
        "重新上传标记失败的文件。",
        "像客户一样测试机器人；答错时修正知识内容。"
      ]
    },
    {
      "id": "campaigns",
      "category": "campaigns",
      "title": "WhatsApp 活动与促销",
      "body": "只向已同意的 CRM 分组发送已批准模板。退订客户自动排除。活动关联促销事件，无需重复设置同一促销。",
      "steps": [
        "先创建促销事件，再从 WhatsApp 活动关联。",
        "只使用 Meta 已批准模板和已同意的分组。",
        "发送前检查模板批准状态；退订者自动排除。"
      ]
    },
    {
      "id": "payments",
      "category": "payments",
      "title": "支付与订金",
      "body": "创建 Stripe Checkout 链接收取订金或全款（FPX/GrabPay/银行卡）。机器人只发送团队批准的金额。退款和收据在支付页面。",
      "steps": [
        "在支付 / 设置中连接 Stripe 密钥——切勿在聊天或工单中粘贴密钥。",
        "如收取订金，按服务设置订金规则（金额或百分比）。",
        "从支付/CRM 发送付款链接；确认前在那里检查已付/已退款状态。"
      ]
    },
    {
      "id": "wallet",
      "category": "payments",
      "title": "Wallet 集章卡（Apple / Google Wallet）",
      "body": "在设置与账单 → Wallet 设置中配置凭证后，集章卡可加入 Apple Wallet / Google Wallet。在此之前，添加到钱包按钮无法签发真实通行证。",
      "steps": [
        "Apple：创建 Pass Type ID，在 Wallet 设置上传 .p12 证书 + WWDR + Team ID。",
        "Google：创建 Wallet 发行者，上传服务账户 JSON / 接受管理员邀请。",
        "凭证只能上传到 Wallet 设置——切勿发在聊天或工单中。然后用自己的手机测试添加集章卡。"
      ]
    },
    {
      "id": "widget",
      "category": "widget",
      "title": "网站 Widget 与预约页",
      "body": "从网站 Widget 复制嵌入代码，设置允许域名，分享公开预约页链接。网站聊天以 Website 渠道进入收件箱/CRM。",
      "steps": [
        "复制嵌入代码，粘贴到网站 </body> 之前。",
        "将网站域名加入允许域名列表，否则 Widget 无法加载。",
        "在任何地方分享公开预约页链接；请求仍需团队确认。"
      ]
    },
    {
      "id": "billing",
      "category": "billing",
      "title": "账单与计划变更",
      "body": "计划以 RM 计费。降级和取消在当前周期结束时生效——无意外收费。付款历史只显示成功付款。",
      "steps": [
        "打开设置与账单查看当前计划和周期日期。",
        "升级立即生效；降级/取消在周期结束时生效并显示为待处理。",
        "付款失败时在账单更新银行卡并重试——在历史中确认成功付款。"
      ]
    },
    {
      "id": "account-users",
      "category": "account",
      "title": "账户、用户与角色",
      "body": "公司所有者/管理员在用户配置中管理用户。员工只能看到自己公司的数据。始终保留至少一个活跃的所有者账户。",
      "steps": [
        "以最低所需角色邀请员工；有人离职时及时移除访问。",
        "只有所有者/管理员可导出数据、查看审计日志和管理用户。",
        "切勿共享密码——每人用自己的账户登录。"
      ]
    },
    {
      "id": "marketplace",
      "category": "general",
      "title": "Human Marketplace 与专家",
      "body": "公司所有者/管理员可在门户浏览已批准专家并请求报价。专家在公开专家页单独注册，批准后才显示——列表为空表示尚无已批准专家，不是故障。",
      "steps": [
        "所有者/管理员：在门户打开 Human Marketplace 浏览已批准专家。",
        "请求报价，确认范围/价格，然后在市场流程内付款和评价。",
        "专家：在公开专家页注册；Antcore 批准后才会显示。"
      ]
    },
    {
      "id": "troubleshooting",
      "category": "general",
      "title": "故障排除：机器人不回复",
      "body": "先在此查看系统状态。然后确认渠道仍连接、客户不在人工接管中、订阅有效。",
      "steps": [
        "打开系统状态标签——如 Meta 降级，回复可能在 Antcore 之外延迟。",
        "检查渠道仍显示已连接，且聊天不在人工接管中。",
        "仍有问题？创建紧急工单，注明渠道、客户时间和截图附件。"
      ]
    },
    {
      "id": "report-bug",
      "category": "bug",
      "title": "报告缺陷（附截图）",
      "body": "截图加确切步骤能最快修复缺陷。在工单中附加不超过 5MB 的 PNG/JPG/PDF——切勿附加密码、API 密钥或客户 IC 复印件。",
      "steps": [
        "记录页面、点击了什么、期望结果和实际结果，并注明时间（MYT）。",
        "附加确切屏幕的截图（裁掉密钥/客户 IC）。",
        "选择缺陷报告类别；仅当服务对客户中断时才用紧急。"
      ]
    }
  ]
};

export function supportGuides(lang: Lang, query: string, category?: string): Guide[] {
  const q = (query || "").trim().toLowerCase();
  const all = GUIDES[lang] || GUIDES.en;
  return all.filter((g) => {
    if (category && g.category !== category) return false;
    if (!q) return true;
    return (g.title + " " + g.body + " " + g.steps.join(" ")).toLowerCase().indexOf(q) >= 0;
  });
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

/** Live SLA state from the due instant (server minutesLeft goes stale while the page sits open). */
export function liveSla(dueAt: any, doneAt: any, nowMs: number): { state: string; minutesLeft: number | null } {
  if (!dueAt) return { state: "on_track", minutesLeft: null };
  const due = new Date(dueAt).getTime();
  if (isNaN(due)) return { state: "on_track", minutesLeft: null };
  const done = doneAt ? new Date(doneAt).getTime() : NaN;
  const compare = isNaN(done) ? nowMs : done;
  const minutesLeft = Math.floor((due - compare) / 60000);
  if (compare > due) return { state: "breached", minutesLeft };
  if (!isNaN(done)) return { state: "met", minutesLeft };
  if (minutesLeft <= 120) return { state: "at_risk", minutesLeft };
  return { state: "on_track", minutesLeft };
}

export function ticketSla(ticket: any, kind: "response" | "resolution", nowMs: number) {
  if (!ticket) return { state: "on_track", minutesLeft: null };
  if (kind === "response") return liveSla(ticket.firstResponseDueAt, ticket.firstRespondedAt, nowMs);
  const done = ticket.status === "RESOLVED" || ticket.status === "CLOSED";
  return liveSla(ticket.resolutionDueAt, done ? ticket.resolvedAt : null, nowMs);
}

export function isTicketBreached(ticket: any, nowMs: number): boolean {
  if (!ticket || ticket.status === "RESOLVED" || ticket.status === "CLOSED") return false;
  return ticketSla(ticket, "response", nowMs).state === "breached"
    || ticketSla(ticket, "resolution", nowMs).state === "breached";
}

/** "30m" / "4h" / "2d" target label from target hours (0.5 = 30m). */
export function formatTargetHours(hours: any, s: SupportCopy): string {
  const h = Number(hours);
  if (!isFinite(h) || h <= 0) return "";
  if (h < 1) return Math.round(h * 60) + s.minutes;
  if (h % 24 === 0) return (h / 24) + s.days;
  return (Number.isInteger(h) ? h : h.toFixed(1)) + s.hours;
}

/** Current plan's first-response targets by priority, or null when unknown. */
export function currentPlanTargets(sla: any): { plan: string; targets: Record<string, any> } | null {
  if (!sla || !Array.isArray(sla.plans)) return null;
  const current = String(sla.currentPlan || "");
  const plan = sla.plans.filter((p: any) => p && p.id === current)[0]
    || sla.plans.filter((p: any) => p && p.id === "sprout")[0];
  if (!plan || !plan.targets) return null;
  return { plan: String(plan.name || plan.id || ""), targets: plan.targets };
}

/** Localized channel-sync detail from aggregate counts; "" when absent. */
export function channelsDetailText(component: any, s: SupportCopy): string {
  if (!component || component.id !== "channels") return "";
  return s.channelsDetail
    .replace("{connected}", String(component.connectedChannels ?? 0))
    .replace("{synced}", String(component.syncedLast24h ?? 0))
    .replace("{attention}", String(component.channelsNeedingAttention ?? 0));
}

/** Superuser queue filter: open | escalated | breached | all. */
export function filterQueue(tickets: any[], filter: string, nowMs: number): any[] {
  const rows = Array.isArray(tickets) ? tickets : [];
  if (filter === "all") return rows;
  if (filter === "escalated") {
    return rows.filter((t) => t.escalated && t.status !== "RESOLVED" && t.status !== "CLOSED");
  }
  if (filter === "breached") return rows.filter((t) => isTicketBreached(t, nowMs));
  return rows.filter((t) => t.status !== "RESOLVED" && t.status !== "CLOSED");
}

export const MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;
export const ATTACHMENT_ACCEPT =
  "image/png,image/jpeg,image/gif,image/webp,application/pdf,text/plain,text/csv," +
  "application/msword,application/vnd.openxmlformats-officedocument.wordprocessingml.document," +
  "application/vnd.ms-excel,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,application/zip";

/** Client-side pre-check; the server re-validates mime, size and content. Returns an error key or "". */
export function attachmentError(file: { name: string; type: string; size: number }): string {
  if (!file || !file.size) return "fileTypeNotAllowed";
  if (file.size > MAX_ATTACHMENT_BYTES) return "fileTooLarge";
  const allowed = ATTACHMENT_ACCEPT.split(",");
  if (allowed.indexOf((file.type || "").toLowerCase()) < 0) return "fileTypeNotAllowed";
  return "";
}

const HEALTH_LABELS: Record<Lang, Record<string, string>> = {
  en: { profile: "Business profile is incomplete", channel: "No channel connected", knowledge: "No knowledge imported", contacts: "No contacts imported yet", calendar: "Booking calendar is not ready", testBot: "Bot not tested yet", teamConfirm: "Auto-confirm is on — bookings confirm without your team", waba: "WhatsApp connected but WABA ID missing", facebookPage: "Facebook login done but no Page selected", facebookScopes: "Facebook permissions missing — reconnect and grant them", instagramScopes: "Instagram permissions missing — reconnect and grant them", knowledgeTemplateOnly: "Only starter-template knowledge — add your real services/prices/hours", knowledgeFailed: "Knowledge upload(s) failed — re-upload in Train the bot", googleCalendar: "Google Calendar not connected (optional)", googleCalendarError: "Google Calendar sync error — reconnect Google on Dashboard", billing: "Billing not active — fix plan/payment in Billing", stripeNotConfigured: "Stripe not configured on server", stripePrices: "Stripe MYR prices not synced — open Billing and sync prices", goLive: "All checks pass — finish go-live", dashboard: "Live — open Dashboard" },
  ms: { profile: "Profil perniagaan belum lengkap", channel: "Tiada saluran disambung", knowledge: "Tiada pengetahuan diimport", contacts: "Tiada kenalan diimport lagi", calendar: "Kalendar tempahan belum sedia", testBot: "Bot belum diuji", teamConfirm: "Pengesahan automatik hidup — tempahan disahkan tanpa pasukan anda", waba: "WhatsApp disambung tetapi ID WABA tiada", facebookPage: "Log masuk Facebook selesai tetapi tiada Page dipilih", facebookScopes: "Kebenaran Facebook kurang — sambung semula dan beri kebenaran", instagramScopes: "Kebenaran Instagram kurang — sambung semula dan beri kebenaran", knowledgeTemplateOnly: "Hanya pengetahuan templat permulaan — tambah perkhidmatan/harga/waktu sebenar", knowledgeFailed: "Muat naik pengetahuan gagal — muat naik semula di Latih bot", googleCalendar: "Google Calendar belum disambung (pilihan)", googleCalendarError: "Ralat penyegerakan Google Calendar — sambung semula Google di Dashboard", billing: "Pengebilan tidak aktif — betulkan pelan/bayaran di Pengebilan", stripeNotConfigured: "Stripe belum dikonfigurasi di pelayan", stripePrices: "Harga MYR Stripe belum disegerakkan — buka Pengebilan dan segerakkan harga", goLive: "Semua semakan lulus — selesaikan go-live", dashboard: "Sudah beroperasi — buka Papan pemuka" },
  zh: { profile: "业务资料不完整", channel: "未连接任何渠道", knowledge: "未导入知识", contacts: "尚未导入联系人", calendar: "预约日历未就绪", testBot: "机器人尚未测试", teamConfirm: "自动确认已开启——预约无需团队确认", waba: "WhatsApp 已连接但缺少 WABA ID", facebookPage: "Facebook 已登录但未选择主页", facebookScopes: "Facebook 权限不足——重新连接并授予权限", instagramScopes: "Instagram 权限不足——重新连接并授予权限", knowledgeTemplateOnly: "只有入门模板知识——请添加真实的服务/价格/营业时间", knowledgeFailed: "知识上传失败——请在训练机器人中重新上传", googleCalendar: "Google 日历未连接（可选）", googleCalendarError: "Google 日历同步出错——请在 Dashboard 重新连接 Google", billing: "账单未激活——请在账单中修复套餐/付款", stripeNotConfigured: "服务器未配置 Stripe", stripePrices: "Stripe MYR 价格未同步——打开账单并同步价格", goLive: "全部检查通过——完成上线", dashboard: "已上线——打开仪表盘" }
};

export function healthLabel(lang: Lang, code: string): string {
  const table = HEALTH_LABELS[lang] || HEALTH_LABELS.en;
  return table[code] || HEALTH_LABELS.en[code] || code;
}
