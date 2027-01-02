import type { Lang } from "./types";

export const PROVIDER_IDS = ["google_sheets", "shopify", "woocommerce", "hubspot", "zapier", "make", "webhook", "meta_capi", "tiktok_events"] as const;

export type IntegrationCategory = "productivity" | "commerce" | "crm" | "automation" | "payments" | "accounting" | "ads" | "developer";
export const INTEGRATION_CATEGORIES: IntegrationCategory[] = ["productivity", "commerce", "crm", "automation", "payments", "accounting", "ads", "developer"];
export const PROVIDER_CATEGORY: Record<string, IntegrationCategory> = {
  google_sheets: "productivity", google_calendar: "productivity",
  shopify: "commerce", woocommerce: "commerce", hubspot: "crm",
  zapier: "automation", make: "automation", stripe: "payments",
  xero: "accounting", quickbooks: "accounting",
  meta_capi: "ads", tiktok_events: "ads", webhook: "developer"
};
/** Marketplace entries managed elsewhere in Antcore, or not built yet. Never shown Connected here. */
export const MARKETPLACE_EXTRAS = [
  { id: "google_calendar", name: "Google Calendar", category: "productivity" as IntegrationCategory, availability: "external" as const, href: "?page=dashboard" },
  { id: "stripe", name: "Stripe", category: "payments" as IntegrationCategory, availability: "external" as const, href: "?page=payments" },
  { id: "xero", name: "Xero", category: "accounting" as IntegrationCategory, availability: "coming_soon" as const, href: "" },
  { id: "quickbooks", name: "QuickBooks", category: "accounting" as IntegrationCategory, availability: "coming_soon" as const, href: "" }
];

export function statusTone(status: string): string {
  if (status === "CONNECTED") return "border-emerald-500/40 bg-emerald-950/30 text-emerald-200";
  if (status === "ERROR") return "border-red-500/50 bg-red-950/30 text-red-200";
  if (status === "DISABLED") return "border-slate-600 bg-slate-800/60 text-slate-300";
  return "border-amber-500/50 bg-amber-950/30 text-amber-200";
}

const en = {
  title: "Integrations",
  subtitle: "Connect Google Sheets, Shopify, WooCommerce, HubSpot, Zapier, Make, webhooks, Meta and TikTok conversions. A connection only shows Connected after a real test or sync succeeds — never before.",
  save: "Save", saved: "Saved. Run Test connection to verify.", noChanges: "No changes to save",
  test: "Test connection", testing: "Testing…", sync: "Sync", remove: "Remove", add: "Add connection",
  connected: "Connected", notConnected: "Not connected", error: "Error", disabled: "Disabled",
  missing: "Still needed", lastTest: "Last test", lastSync: "Last sync", never: "never",
  secretSet: "saved (encrypted) — leave blank to keep", secretBlank: "not saved yet",
  displayName: "Name (optional)", enabled: "Enabled",
  logs: "Sync & webhook logs", retry: "Retry", records: "Synced records",
  noLogs: "No test, sync or webhook activity yet.", noRecords: "Nothing synced yet. Connect a store/CRM and run Sync.",
  apiKeys: "Public API keys", apiKeyName: "Key name", scopes: "Scopes", rate: "Requests / minute",
  createKey: "Create API key", revoke: "Revoke", revoked: "Revoked", lastUsed: "Last used",
  keyOnce: "Copy this key now — it is shown only once. Only its hash is stored.",
  secretOnce: "Copy this signing secret now — shown only once. Use it to verify X-Antcore-Signature and to sign inbound calls.",
  rotate: "Rotate signing secret", inbound: "Inbound URL (POST leads here, signed)",
  docs: "API documentation", loadError: "Could not load integrations. Owner/admin access is required.",
  envNote: "Platform fallback (tenant config wins)", configured: "configured", notConfigured: "not configured",
  filterAll: "All", filterConnected: "Connected", filterNotConnected: "Not connected",
  connect: "Connect", manage: "Manage", detail: "Connection detail",
  marketplace: "Integrations marketplace", reconnect: "Reconnect", disconnect: "Disconnect",
  comingSoon: "Coming soon", setupNeeded: "Setup needed", setupElsewhere: "Set up in Antcore",
  openSetup: "Open setup", close: "Close", allCategories: "All categories",
  categories: { productivity: "Productivity", commerce: "Commerce", crm: "CRM", automation: "Automation", payments: "Payments", accounting: "Accounting", ads: "Ads & analytics", developer: "Developer" } as Record<string, string>,
  disconnectConfirm: "Disconnect this integration? Saved secrets are deleted. Past logs stay.",
  searchProviders: "Search integrations…", noMatch: "No integrations match this filter.",
  testConfirm: "Send a real test event to this destination now? It will appear in the other system (Zapier/Make catch hook, Meta/TikTok test events if a test code is set).",
  removeConfirm: "Remove this connection? Its saved secrets are deleted. Past logs stay.",
  eventsTitle: "Events sent",
  recipes: "Zapier / Make recipes",
  recipesHint: "In Zapier choose Webhooks by Zapier → Catch Hook, or in Make add a Webhooks → Custom webhook module. Paste that URL above, save, then send a test event and map the fields.",
  attribution: "Ad attribution (captured touches only)",
  attrLeads: "Attributed leads", attrBookings: "Their bookings", attrDeposits: "Paid deposits",
  attrNote: "Counts only leads with a captured ad, click or UTM touch (ad → DM → lead → booking → deposit). No touch captured = not counted, never guessed.",
  retryQueue: "Auto-retry queue", attempt: "attempt", nextRetry: "next retry",
  actions: {
    export_leads: "Export leads", export_bookings: "Export bookings", import_leads: "Import leads",
    sync_orders: "Sync orders", sync_products: "Sync products", sync_customers: "Sync customers",
    sync_contacts: "Sync contacts", sync_deals: "Sync deals", sync_all: "Sync all", send_test: "Send test event"
  } as Record<string, string>,
  fields: {
    spreadsheetId: "Spreadsheet ID", leadsSheet: "Leads tab name", bookingsSheet: "Bookings tab name",
    serviceAccountJson: "Service account JSON (share the sheet with its client_email)",
    accessToken: "Access token", shopDomain: "Shop domain (your-store.myshopify.com)",
    siteUrl: "Site URL (https://your-store.com)", consumerKey: "Consumer key (ck_…)",
    consumerSecret: "Consumer secret (cs_…)", webhookUrl: "Webhook / catch URL (https://…)",
    events: "Events (comma separated, blank = all)",
    datasetId: "Meta dataset ID (Events Manager, numeric)", pixelCode: "TikTok pixel code (Events Manager)",
    testEventCode: "Test event code (optional, for Test Events)"
  } as Record<string, string>,
  hints: {
    google_sheets: "Export leads/bookings (with ad attribution columns) to a sheet, import leads from it, or Sync all. Share the sheet with the service account email as Editor.",
    shopify: "Custom app access token (shpat_…) with read_orders, read_products, read_customers.",
    woocommerce: "WooCommerce → Settings → Advanced → REST API keys (Read).",
    hubspot: "Private app token with crm.objects.contacts.read and crm.objects.deals.read. Contacts also become CRM leads.",
    zapier: "Paste a Zapier Catch Hook URL. Lead, booking, payment and handover events are POSTed signed; Zapier can also POST leads back to the inbound URL.",
    make: "Paste a Make Custom webhook URL. Lead, booking, payment and handover events are POSTed signed; Make can also POST leads back to the inbound URL.",
    webhook: "Any https endpoint. Outbound events are HMAC-signed; inbound leads must be signed with the same secret. Failed deliveries auto-retry.",
    meta_capi: "Server events Lead / Schedule / Purchase / Contact to your Meta dataset. Token is encrypted per company. Add a test event code first and check Events Manager → Test Events.",
    tiktok_events: "Server events SubmitForm / Schedule / CompletePayment / Contact to your TikTok pixel. Needs Events API access on the pixel; token is encrypted per company.",
    google_calendar: "Booking calendar sync is connected from Dashboard → Google Calendar (one Google login, separate from Google Business + SEO).",
    stripe: "Deposits and payments are connected from Payments with your own Stripe keys and webhook.",
    xero: "Invoices and receipts from paid deposits. Not available yet — use Zapier/Make or webhooks meanwhile.",
    quickbooks: "Invoices and receipts from paid deposits. Not available yet — use Zapier/Make or webhooks meanwhile."
  } as Record<string, string>,
  recipeNames: {
    lead_to_sheet: "New lead → Google Sheet row",
    booking_to_calendar: "Booking confirmed → calendar / reminder",
    payment_to_invoice: "Deposit paid → invoice / accounting",
    handover_to_slack: "Handover → Slack / team alert",
    lead_to_crm: "New lead → CRM contact"
  } as Record<string, string>,
  recipeSteps: {
    lead_to_sheet: "Catch Hook → Google Sheets: Create Spreadsheet Row (map name, phone, interest, utm_campaign).",
    booking_to_calendar: "Catch Hook → Google Calendar: Create Detailed Event (map name, treatment, slotStart).",
    payment_to_invoice: "Catch Hook → your accounting app: create invoice/receipt (map name, value, currency, paymentId).",
    handover_to_slack: "Catch Hook → Slack: Send Channel Message (map name, phone, reason) so the team replies fast.",
    lead_to_crm: "Catch Hook → HubSpot/your CRM: Create or Update Contact (map name, phone, email, ad_id)."
  } as Record<string, string>
};

const ms: typeof en = {
  ...en,
  title: "Integrasi",
  subtitle: "Sambungkan Google Sheets, Shopify, WooCommerce, HubSpot, Zapier, Make, webhook, dan conversion Meta/TikTok. Status Connected hanya selepas ujian atau sync sebenar berjaya — bukan sebelum itu.",
  save: "Simpan", saved: "Disimpan. Jalankan Ujian sambungan untuk sahkan.", noChanges: "Tiada perubahan",
  test: "Ujian sambungan", testing: "Menguji…", sync: "Sync", remove: "Buang", add: "Tambah sambungan",
  connected: "Connected", notConnected: "Belum sambung", error: "Ralat", disabled: "Dimatikan",
  missing: "Masih diperlukan", lastTest: "Ujian terakhir", lastSync: "Sync terakhir", never: "belum pernah",
  secretSet: "disimpan (disulitkan) — kosongkan untuk kekalkan", secretBlank: "belum disimpan",
  displayName: "Nama (pilihan)", enabled: "Diaktifkan",
  logs: "Log sync & webhook", retry: "Cuba lagi", records: "Rekod yang disync",
  noLogs: "Belum ada aktiviti ujian, sync atau webhook.", noRecords: "Belum ada rekod. Sambungkan kedai/CRM dan jalankan Sync.",
  apiKeys: "Kunci API awam", apiKeyName: "Nama kunci", scopes: "Skop", rate: "Permintaan / minit",
  createKey: "Cipta kunci API", revoke: "Batalkan", revoked: "Dibatalkan", lastUsed: "Terakhir digunakan",
  keyOnce: "Salin kunci ini sekarang — ditunjukkan sekali sahaja. Hanya hash disimpan.",
  secretOnce: "Salin rahsia tandatangan ini sekarang — sekali sahaja. Guna untuk sahkan X-Antcore-Signature dan tandatangan panggilan masuk.",
  rotate: "Tukar rahsia tandatangan", inbound: "URL masuk (POST lead ke sini, bertandatangan)",
  docs: "Dokumentasi API", loadError: "Tidak dapat muat integrasi. Akses pemilik/admin diperlukan.",
  envNote: "Fallback platform (konfigurasi syarikat diutamakan)", configured: "dikonfigurasi", notConfigured: "belum dikonfigurasi",
  filterAll: "Semua", filterConnected: "Connected", filterNotConnected: "Belum sambung",
  connect: "Sambung", manage: "Urus", detail: "Butiran sambungan",
  marketplace: "Pasaran integrasi", reconnect: "Sambung semula", disconnect: "Putuskan",
  comingSoon: "Akan datang", setupNeeded: "Perlu setup", setupElsewhere: "Setup dalam Antcore",
  openSetup: "Buka setup", close: "Tutup", allCategories: "Semua kategori",
  categories: { productivity: "Produktiviti", commerce: "Perdagangan", crm: "CRM", automation: "Automasi", payments: "Pembayaran", accounting: "Perakaunan", ads: "Iklan & analitik", developer: "Pembangun" },
  disconnectConfirm: "Putuskan integrasi ini? Rahsia yang disimpan akan dipadam. Log lama kekal.",
  searchProviders: "Cari integrasi…", noMatch: "Tiada integrasi sepadan penapis ini.",
  testConfirm: "Hantar event ujian sebenar ke destinasi ini sekarang? Ia akan muncul dalam sistem lain (catch hook Zapier/Make, Test Events Meta/TikTok jika kod ujian ditetapkan).",
  removeConfirm: "Buang sambungan ini? Rahsia yang disimpan akan dipadam. Log lama kekal.",
  eventsTitle: "Event yang dihantar",
  recipes: "Resipi Zapier / Make",
  recipesHint: "Dalam Zapier pilih Webhooks by Zapier → Catch Hook, atau dalam Make tambah modul Webhooks → Custom webhook. Tampal URL itu di atas, simpan, kemudian hantar event ujian dan petakan medan.",
  attribution: "Atribusi iklan (sentuhan yang ditangkap sahaja)",
  attrLeads: "Lead dengan atribusi", attrBookings: "Booking mereka", attrDeposits: "Deposit dibayar",
  attrNote: "Kira hanya lead dengan sentuhan iklan, klik atau UTM yang ditangkap (iklan → DM → lead → booking → deposit). Tiada sentuhan = tidak dikira, tidak diteka.",
  retryQueue: "Baris cuba-lagi automatik", attempt: "percubaan", nextRetry: "cuba lagi seterusnya",
  actions: {
    export_leads: "Eksport lead", export_bookings: "Eksport booking", import_leads: "Import lead",
    sync_orders: "Sync pesanan", sync_products: "Sync produk", sync_customers: "Sync pelanggan",
    sync_contacts: "Sync kenalan", sync_deals: "Sync deal", sync_all: "Sync semua", send_test: "Hantar event ujian"
  },
  fields: {
    spreadsheetId: "ID Spreadsheet", leadsSheet: "Nama tab Lead", bookingsSheet: "Nama tab Booking",
    serviceAccountJson: "JSON akaun servis (kongsi sheet dengan client_email-nya)",
    accessToken: "Token akses", shopDomain: "Domain kedai (your-store.myshopify.com)",
    siteUrl: "URL tapak (https://your-store.com)", consumerKey: "Consumer key (ck_…)",
    consumerSecret: "Consumer secret (cs_…)", webhookUrl: "URL webhook / catch (https://…)",
    events: "Event (dipisah koma, kosong = semua)",
    datasetId: "ID dataset Meta (Events Manager, nombor)", pixelCode: "Kod pixel TikTok (Events Manager)",
    testEventCode: "Kod event ujian (pilihan, untuk Test Events)"
  },
  hints: {
    google_sheets: "Eksport lead/booking (dengan lajur atribusi iklan) ke sheet, import lead daripadanya, atau Sync semua. Kongsi sheet dengan e-mel akaun servis sebagai Editor.",
    shopify: "Token akses custom app (shpat_…) dengan read_orders, read_products, read_customers.",
    woocommerce: "WooCommerce → Settings → Advanced → REST API keys (Read).",
    hubspot: "Token private app dengan crm.objects.contacts.read dan crm.objects.deals.read. Kenalan juga jadi lead CRM.",
    zapier: "Tampal URL Zapier Catch Hook. Event lead, booking, bayaran dan handover di-POST bertandatangan; Zapier juga boleh POST lead ke URL masuk.",
    make: "Tampal URL Make Custom webhook. Event lead, booking, bayaran dan handover di-POST bertandatangan; Make juga boleh POST lead ke URL masuk.",
    webhook: "Mana-mana endpoint https. Event keluar ditandatangan HMAC; lead masuk mesti ditandatangan dengan rahsia sama. Penghantaran gagal cuba lagi automatik.",
    meta_capi: "Event server Lead / Schedule / Purchase / Contact ke dataset Meta anda. Token disulitkan ikut syarikat. Tambah kod event ujian dahulu dan semak Events Manager → Test Events.",
    tiktok_events: "Event server SubmitForm / Schedule / CompletePayment / Contact ke pixel TikTok anda. Perlu akses Events API pada pixel; token disulitkan ikut syarikat.",
    google_calendar: "Sync kalendar booking disambung dari Dashboard → Google Calendar.",
    stripe: "Deposit dan pembayaran disambung dari Payments dengan kunci Stripe anda sendiri.",
    xero: "Invois dan resit dari deposit dibayar. Belum tersedia — guna Zapier/Make atau webhook buat masa ini.",
    quickbooks: "Invois dan resit dari deposit dibayar. Belum tersedia — guna Zapier/Make atau webhook buat masa ini."
  },
  recipeNames: {
    lead_to_sheet: "Lead baharu → baris Google Sheet",
    booking_to_calendar: "Booking disahkan → kalendar / peringatan",
    payment_to_invoice: "Deposit dibayar → invois / perakaunan",
    handover_to_slack: "Handover → Slack / amaran pasukan",
    lead_to_crm: "Lead baharu → kenalan CRM"
  },
  recipeSteps: {
    lead_to_sheet: "Catch Hook → Google Sheets: Create Spreadsheet Row (petakan name, phone, interest, utm_campaign).",
    booking_to_calendar: "Catch Hook → Google Calendar: Create Detailed Event (petakan name, treatment, slotStart).",
    payment_to_invoice: "Catch Hook → app perakaunan: cipta invois/resit (petakan name, value, currency, paymentId).",
    handover_to_slack: "Catch Hook → Slack: Send Channel Message (petakan name, phone, reason) supaya pasukan balas cepat.",
    lead_to_crm: "Catch Hook → HubSpot/CRM anda: Create or Update Contact (petakan name, phone, email, ad_id)."
  }
};

const zh: typeof en = {
  ...en,
  title: "集成",
  subtitle: "连接 Google Sheets、Shopify、WooCommerce、HubSpot、Zapier、Make、Webhook 与 Meta/TikTok 转化。只有真实测试或同步成功后才会显示 Connected，绝不提前。",
  save: "保存", saved: "已保存。请运行测试连接验证。", noChanges: "没有变更",
  test: "测试连接", testing: "测试中…", sync: "同步", remove: "移除", add: "添加连接",
  connected: "Connected", notConnected: "未连接", error: "错误", disabled: "已停用",
  missing: "还缺少", lastTest: "上次测试", lastSync: "上次同步", never: "从未",
  secretSet: "已保存（加密）— 留空保留", secretBlank: "尚未保存",
  displayName: "名称（可选）", enabled: "启用",
  logs: "同步与 Webhook 日志", retry: "重试", records: "已同步记录",
  noLogs: "暂无测试、同步或 Webhook 活动。", noRecords: "尚未同步。连接商店/CRM 后运行同步。",
  apiKeys: "公开 API 密钥", apiKeyName: "密钥名称", scopes: "权限范围", rate: "请求 / 分钟",
  createKey: "创建 API 密钥", revoke: "撤销", revoked: "已撤销", lastUsed: "上次使用",
  keyOnce: "立即复制此密钥 — 只显示一次。系统只保存哈希。",
  secretOnce: "立即复制此签名密钥 — 只显示一次。用于验证 X-Antcore-Signature 及签名入站请求。",
  rotate: "轮换签名密钥", inbound: "入站 URL（POST 线索到这里，需签名）",
  docs: "API 文档", loadError: "无法加载集成。需要所有者/管理员权限。",
  envNote: "平台备用配置（公司配置优先）", configured: "已配置", notConfigured: "未配置",
  filterAll: "全部", filterConnected: "已连接", filterNotConnected: "未连接",
  connect: "连接", manage: "管理", detail: "连接详情",
  marketplace: "集成市场", reconnect: "重新连接", disconnect: "断开",
  comingSoon: "即将推出", setupNeeded: "需要设置", setupElsewhere: "在 Antcore 内设置",
  openSetup: "打开设置", close: "关闭", allCategories: "全部类别",
  categories: { productivity: "效率", commerce: "电商", crm: "CRM", automation: "自动化", payments: "付款", accounting: "会计", ads: "广告与分析", developer: "开发者" },
  disconnectConfirm: "断开此集成？已保存的密钥会被删除，旧日志保留。",
  searchProviders: "搜索集成…", noMatch: "没有符合此筛选的集成。",
  testConfirm: "现在向此目的地发送一个真实测试事件？它会出现在对方系统里（Zapier/Make catch hook；若设置了测试代码，则进 Meta/TikTok Test Events）。",
  removeConfirm: "移除此连接？已保存的密钥会被删除，旧日志保留。",
  eventsTitle: "发送的事件",
  recipes: "Zapier / Make 配方",
  recipesHint: "Zapier 里选 Webhooks by Zapier → Catch Hook；Make 里添加 Webhooks → Custom webhook 模块。把该 URL 粘贴到上方，保存后发送测试事件并映射字段。",
  attribution: "广告归因（仅已捕获的触点）",
  attrLeads: "已归因线索", attrBookings: "其预约", attrDeposits: "已付定金",
  attrNote: "只统计捕获到广告、点击或 UTM 触点的线索（广告 → 私信 → 线索 → 预约 → 定金）。没有捕获到触点 = 不统计，绝不猜测。",
  retryQueue: "自动重试队列", attempt: "第几次尝试", nextRetry: "下次重试",
  actions: {
    export_leads: "导出线索", export_bookings: "导出预约", import_leads: "导入线索",
    sync_orders: "同步订单", sync_products: "同步产品", sync_customers: "同步客户",
    sync_contacts: "同步联系人", sync_deals: "同步商机", sync_all: "全部同步", send_test: "发送测试事件"
  },
  fields: {
    spreadsheetId: "电子表格 ID", leadsSheet: "线索标签页名", bookingsSheet: "预约标签页名",
    serviceAccountJson: "服务账号 JSON（把表格共享给其 client_email）",
    accessToken: "访问令牌", shopDomain: "商店域名 (your-store.myshopify.com)",
    siteUrl: "网站 URL (https://your-store.com)", consumerKey: "Consumer key (ck_…)",
    consumerSecret: "Consumer secret (cs_…)", webhookUrl: "Webhook / catch URL (https://…)",
    events: "事件（逗号分隔，留空 = 全部）",
    datasetId: "Meta 数据集 ID（Events Manager，数字）", pixelCode: "TikTok 像素代码（Events Manager）",
    testEventCode: "测试事件代码（可选，用于 Test Events）"
  },
  hints: {
    google_sheets: "把线索/预约（含广告归因列）导出到表格、从表格导入线索，或全部同步。把表格以 Editor 共享给服务账号邮箱。",
    shopify: "自定义应用访问令牌 (shpat_…)，需 read_orders、read_products、read_customers。",
    woocommerce: "WooCommerce → Settings → Advanced → REST API keys (Read)。",
    hubspot: "Private app 令牌，需 crm.objects.contacts.read 与 crm.objects.deals.read。联系人也会成为 CRM 线索。",
    zapier: "粘贴 Zapier Catch Hook URL。线索、预约、付款与转人工事件会签名 POST；Zapier 也可把线索 POST 回入站 URL。",
    make: "粘贴 Make Custom webhook URL。线索、预约、付款与转人工事件会签名 POST；Make 也可把线索 POST 回入站 URL。",
    webhook: "任意 https 端点。出站事件 HMAC 签名；入站线索必须用同一密钥签名。失败自动重试。",
    meta_capi: "把 Lead / Schedule / Purchase / Contact 服务器事件发到你的 Meta 数据集。令牌按公司加密。先填测试事件代码，在 Events Manager → Test Events 检查。",
    tiktok_events: "把 SubmitForm / Schedule / CompletePayment / Contact 服务器事件发到你的 TikTok 像素。像素需开通 Events API；令牌按公司加密。",
    google_calendar: "预约日历同步在 Dashboard → Google Calendar 连接。",
    stripe: "定金与付款在 Payments 用你自己的 Stripe 密钥连接。",
    xero: "已付定金的发票与收据。尚未推出 — 可先用 Zapier/Make 或 Webhook。",
    quickbooks: "已付定金的发票与收据。尚未推出 — 可先用 Zapier/Make 或 Webhook。"
  },
  recipeNames: {
    lead_to_sheet: "新线索 → Google Sheet 行",
    booking_to_calendar: "预约确认 → 日历 / 提醒",
    payment_to_invoice: "定金已付 → 发票 / 记账",
    handover_to_slack: "转人工 → Slack / 团队提醒",
    lead_to_crm: "新线索 → CRM 联系人"
  },
  recipeSteps: {
    lead_to_sheet: "Catch Hook → Google Sheets: Create Spreadsheet Row（映射 name、phone、interest、utm_campaign）。",
    booking_to_calendar: "Catch Hook → Google Calendar: Create Detailed Event（映射 name、treatment、slotStart）。",
    payment_to_invoice: "Catch Hook → 记账应用：创建发票/收据（映射 name、value、currency、paymentId）。",
    handover_to_slack: "Catch Hook → Slack: Send Channel Message（映射 name、phone、reason），团队快速回复。",
    lead_to_crm: "Catch Hook → HubSpot/你的 CRM：Create or Update Contact（映射 name、phone、email、ad_id）。"
  }
};

export function integrationsCopy(lang: Lang) {
  return lang === "ms" ? ms : lang === "zh" ? zh : en;
}

export function statusLabel(status: string, lang: Lang): string {
  const s = integrationsCopy(lang);
  if (status === "CONNECTED") return s.connected;
  if (status === "ERROR") return s.error;
  if (status === "DISABLED") return s.disabled;
  return s.notConnected;
}
