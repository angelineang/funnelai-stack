import type { Lang } from "./types";

export const PROVIDER_IDS = ["google_sheets", "shopify", "woocommerce", "hubspot", "zapier", "webhook"] as const;

export function statusTone(status: string): string {
  if (status === "CONNECTED") return "border-emerald-500/40 bg-emerald-950/30 text-emerald-200";
  if (status === "ERROR") return "border-red-500/50 bg-red-950/30 text-red-200";
  if (status === "DISABLED") return "border-slate-600 bg-slate-800/60 text-slate-300";
  return "border-amber-500/50 bg-amber-950/30 text-amber-200";
}

const en = {
  title: "Integrations",
  subtitle: "Connect Google Sheets, Shopify, WooCommerce, HubSpot, Zapier and webhooks. A connection only shows Connected after a real test or sync succeeds — never before.",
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
  envNote: "Platform Google Sheets fallback", configured: "configured", notConfigured: "not configured",
  filterAll: "All", filterConnected: "Connected", filterNotConnected: "Not connected",
  connect: "Connect", manage: "Manage", detail: "Connection detail",
  searchProviders: "Search integrations…", noMatch: "No integrations match this filter.",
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
    consumerSecret: "Consumer secret (cs_…)", webhookUrl: "Webhook / Zapier catch URL (https://…)",
    events: "Events (comma separated, blank = all)"
  } as Record<string, string>,
  hints: {
    google_sheets: "Export leads/bookings to a sheet, or import leads from it. Share the sheet with the service account email as Editor.",
    shopify: "Custom app access token (shpat_…) with read_orders, read_products, read_customers.",
    woocommerce: "WooCommerce → Settings → Advanced → REST API keys (Read).",
    hubspot: "Private app token with crm.objects.contacts.read and crm.objects.deals.read. Contacts also become CRM leads.",
    zapier: "Paste a Zapier Catch Hook URL. Events are POSTed signed; Zapier can also POST leads back to the inbound URL.",
    webhook: "Any https endpoint. Outbound events are HMAC-signed; inbound leads must be signed with the same secret."
  } as Record<string, string>
};

const ms: typeof en = {
  ...en,
  title: "Integrasi",
  subtitle: "Sambungkan Google Sheets, Shopify, WooCommerce, HubSpot, Zapier dan webhook. Status Connected hanya selepas ujian atau sync sebenar berjaya — bukan sebelum itu.",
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
  envNote: "Fallback Google Sheets platform", configured: "dikonfigurasi", notConfigured: "belum dikonfigurasi",
  filterAll: "Semua", filterConnected: "Connected", filterNotConnected: "Belum sambung",
  connect: "Sambung", manage: "Urus", detail: "Butiran sambungan",
  searchProviders: "Cari integrasi…", noMatch: "Tiada integrasi sepadan penapis ini."
};

const zh: typeof en = {
  ...en,
  title: "集成",
  subtitle: "连接 Google Sheets、Shopify、WooCommerce、HubSpot、Zapier 与 Webhook。只有真实测试或同步成功后才会显示 Connected，绝不提前。",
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
  envNote: "平台 Google Sheets 备用配置", configured: "已配置", notConfigured: "未配置",
  filterAll: "全部", filterConnected: "已连接", filterNotConnected: "未连接",
  connect: "连接", manage: "管理", detail: "连接详情",
  searchProviders: "搜索集成…", noMatch: "没有符合此筛选的集成。"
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
