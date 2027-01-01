import type { Lang } from "./types";

/**
 * PWA helpers: install prompt, Web Push subscription, app badge.
 * No native app / store — installable web app only.
 */

export type PushType = "handover" | "newLead" | "booking" | "payment";

export function pwaCopy(lang: Lang) {
  if (lang === "ms") {
    return {
      mobile: "Mudah alih",
      title: "Aplikasi mudah alih (PWA)",
      sub: "Pasang AntcoreAI di skrin utama telefon — inbox balas pantas, tempahan hari ini dan notifikasi push. Tiada aplikasi native, tiada stor aplikasi.",
      install: "Pasang aplikasi",
      installed: "Sudah dipasang pada peranti ini ✓",
      installIosTitle: "Pasang di iPhone / iPad (Safari)",
      installIos: [
        "Buka antcore.ai dalam Safari dan log masuk.",
        "Ketik butang Kongsi (Share) di bar bawah.",
        "Pilih “Add to Home Screen”, kemudian Add.",
        "Buka AntcoreAI dari skrin utama, kemudian hidupkan notifikasi di bawah (iOS 16.4+)."
      ],
      installAndroidTitle: "Pasang di Android (Chrome)",
      installAndroid: [
        "Buka antcore.ai dalam Chrome dan log masuk.",
        "Ketik menu ⋮, kemudian “Install app” / “Add to Home screen”.",
        "Sahkan Install. AntcoreAI muncul seperti aplikasi biasa.",
        "Buka aplikasi dan hidupkan notifikasi di bawah."
      ],
      pushTitle: "Notifikasi push",
      pushSub: "Hidupkan pada peranti ini, kemudian pilih jenis notifikasi untuk akaun anda.",
      enablePush: "Hidupkan pada peranti ini",
      disablePush: "Matikan pada peranti ini",
      pushOn: "Push hidup pada peranti ini ✓",
      pushOff: "Push mati pada peranti ini",
      devices: "peranti dihidupkan untuk akaun anda",
      testPush: "Hantar ujian",
      testSent: "Ujian dihantar — semak notifikasi anda.",
      notConfigured: "Push belum dapat dihidupkan di pelayan:",
      vapidAuto: "Kunci VAPID dijana automatik dan disimpan terenkripsi di pelayan — tiada rahsia perlu ditampal.",
      vapidEnv: "Kunci VAPID dari persekitaran pelayan.",
      rotationWarning: "Amaran: menukar kunci VAPID membatalkan semua langganan push sedia ada — semua peranti mesti hidupkan semula notifikasi.",
      rotateKey: "Tukar kunci VAPID",
      rotateConfirm: "Tukar kunci VAPID sekarang? Semua langganan push sedia ada akan dibatalkan dan semua peranti mesti hidupkan semula notifikasi.",
      keyRotated: "Kunci VAPID ditukar. Hidupkan semula push pada peranti ini.",
      reEnableNeeded: "Kunci push telah berubah — hidupkan semula push pada peranti ini.",
      permissionDenied: "Notifikasi disekat oleh pelayar. Benarkan notifikasi untuk antcore.ai dalam tetapan tapak, kemudian cuba lagi.",
      unsupported: "Pelayar ini tidak menyokong Web Push. Di iPhone, pasang aplikasi ke skrin utama dahulu (iOS 16.4+), kemudian buka dari sana.",
      handover: "Serahan manusia",
      handoverHint: "Pelanggan menunggu balasan pasukan",
      newLead: "Lead baharu",
      newLeadHint: "Lead baharu dari mana-mana saluran",
      booking: "Permintaan tempahan",
      bookingHint: "Tempahan menunggu pengesahan pasukan",
      payment: "Pembayaran diterima",
      paymentHint: "Pembayaran pelanggan telah diterima",
      saved: "Disimpan.",
      inboxTab: "Serahan manusia",
      bookingsTab: "Tempahan hari ini",
      pendingTitle: "Menunggu pengesahan pasukan",
      todayTitle: "Hari ini",
      noInbox: "Tiada serahan menunggu. Semua perbualan telah dijawab.",
      noBookings: "Tiada tempahan hari ini.",
      noPending: "Tiada permintaan menunggu.",
      quickReply: "Balas pantas",
      replyPlaceholder: "Tulis balasan pasukan…",
      send: "Hantar",
      sent: "Balasan dihantar ✓",
      confirm: "Sahkan",
      confirmed: "Disahkan ✓",
      approve: "Luluskan",
      reject: "Tolak",
      rejected: "Ditolak ✓",
      approveTitle: "Luluskan tempahan ini?",
      rejectTitle: "Tolak tempahan ini?",
      approveNote: "Pelanggan akan dimaklumkan tempahan disahkan. CRM dan kalendar dikemas kini.",
      rejectNote: "Pelanggan akan dimaklumkan masa ini tidak tersedia. Permintaan dikeluarkan dari senarai menunggu.",
      cancel: "Batal",
      working: "Memproses…",
      refresh: "Muat semula",
      loading: "Memuatkan…",
      loadError: "Tidak dapat memuatkan data mudah alih.",
      handoverBadge: "perlu manusia",
      quickReplies: [
        "Terima kasih! Pasukan kami akan sahkan sebentar lagi.",
        "Boleh saya tahu nama dan nombor telefon anda?",
        "Slot itu kami semak dahulu — kami maklumkan secepat mungkin.",
        "Ada apa-apa lagi yang boleh kami bantu?"
      ]
    };
  }
  if (lang === "zh") {
    return {
      mobile: "手机版",
      title: "手机应用 (PWA)",
      sub: "把 AntcoreAI 安装到手机主屏幕——快速回复收件箱、今日预约和推送通知。没有原生 App，也不用应用商店。",
      install: "安装应用",
      installed: "此设备已安装 ✓",
      installIosTitle: "在 iPhone / iPad 安装 (Safari)",
      installIos: [
        "在 Safari 打开 antcore.ai 并登录。",
        "点底部工具栏的分享按钮。",
        "选择“添加到主屏幕”，然后点“添加”。",
        "从主屏幕打开 AntcoreAI，再在下方开启通知 (iOS 16.4+)。"
      ],
      installAndroidTitle: "在 Android 安装 (Chrome)",
      installAndroid: [
        "在 Chrome 打开 antcore.ai 并登录。",
        "点 ⋮ 菜单，然后选“安装应用”/“添加到主屏幕”。",
        "确认安装。AntcoreAI 会像普通应用一样出现。",
        "打开应用，在下方开启通知。"
      ],
      pushTitle: "推送通知",
      pushSub: "在此设备开启，然后为您的账号选择通知类型。",
      enablePush: "在此设备开启",
      disablePush: "在此设备关闭",
      pushOn: "此设备推送已开启 ✓",
      pushOff: "此设备推送已关闭",
      devices: "台设备已为您的账号开启",
      testPush: "发送测试",
      testSent: "测试已发送 — 请查看通知。",
      notConfigured: "服务器尚无法启用推送：",
      vapidAuto: "VAPID 密钥已自动生成并加密保存在服务器 — 无需粘贴任何密钥。",
      vapidEnv: "VAPID 密钥来自服务器环境变量。",
      rotationWarning: "警告：轮换 VAPID 密钥会使所有现有推送订阅失效 — 所有设备必须重新开启通知。",
      rotateKey: "轮换 VAPID 密钥",
      rotateConfirm: "现在轮换 VAPID 密钥？所有现有推送订阅将失效，所有设备必须重新开启通知。",
      keyRotated: "VAPID 密钥已轮换。请在此设备重新开启推送。",
      reEnableNeeded: "推送密钥已变更 — 请在此设备重新开启推送。",
      permissionDenied: "浏览器已阻止通知。请在站点设置中允许 antcore.ai 的通知，然后重试。",
      unsupported: "此浏览器不支持 Web Push。iPhone 请先把应用添加到主屏幕 (iOS 16.4+)，再从主屏幕打开。",
      handover: "转人工",
      handoverHint: "客户等待团队回复",
      newLead: "新 Lead",
      newLeadHint: "任何渠道的新 lead",
      booking: "预约请求",
      bookingHint: "预约等待团队确认",
      payment: "已收到付款",
      paymentHint: "客户付款已收到",
      saved: "已保存。",
      inboxTab: "人工跟进",
      bookingsTab: "今日预约",
      pendingTitle: "等待团队确认",
      todayTitle: "今天",
      noInbox: "没有等待人工跟进的对话，全部已回复。",
      noBookings: "今天没有预约。",
      noPending: "没有等待中的请求。",
      quickReply: "快速回复",
      replyPlaceholder: "写团队回复…",
      send: "发送",
      sent: "回复已发送 ✓",
      confirm: "确认",
      confirmed: "已确认 ✓",
      approve: "批准",
      reject: "拒绝",
      rejected: "已拒绝 ✓",
      approveTitle: "批准这个预约？",
      rejectTitle: "拒绝这个预约？",
      approveNote: "客户会收到预约已确认的通知，CRM 和日历会同步更新。",
      rejectNote: "客户会收到此时间无法安排的通知，请求会从等待列表移除。",
      cancel: "取消",
      working: "处理中…",
      refresh: "刷新",
      loading: "加载中…",
      loadError: "无法加载手机版数据。",
      handoverBadge: "需人工",
      quickReplies: [
        "谢谢！我们的团队会尽快确认。",
        "请问您的姓名和电话号码是？",
        "这个时段我们先核对，尽快通知您。",
        "还有什么可以帮您的吗？"
      ]
    };
  }
  return {
    mobile: "Mobile",
    title: "Mobile app (PWA)",
    sub: "Install AntcoreAI on your phone home screen — quick-reply inbox, bookings today and push notifications. No native app, no app store.",
    install: "Install app",
    installed: "Installed on this device ✓",
    installIosTitle: "Install on iPhone / iPad (Safari)",
    installIos: [
      "Open antcore.ai in Safari and sign in.",
      "Tap the Share button in the bottom bar.",
      "Choose “Add to Home Screen”, then Add.",
      "Open AntcoreAI from the home screen, then enable notifications below (iOS 16.4+)."
    ],
    installAndroidTitle: "Install on Android (Chrome)",
    installAndroid: [
      "Open antcore.ai in Chrome and sign in.",
      "Tap the ⋮ menu, then “Install app” / “Add to Home screen”.",
      "Confirm Install. AntcoreAI appears like a normal app.",
      "Open the app and enable notifications below."
    ],
    pushTitle: "Push notifications",
    pushSub: "Enable on this device, then choose which types your account receives.",
    enablePush: "Enable on this device",
    disablePush: "Disable on this device",
    pushOn: "Push is on for this device ✓",
    pushOff: "Push is off for this device",
    devices: "device(s) enabled for your account",
    testPush: "Send test",
    testSent: "Test sent — check your notifications.",
    notConfigured: "Push cannot be enabled on the server yet:",
      vapidAuto: "VAPID keys are auto-generated and stored encrypted on the server — no secret to paste.",
      vapidEnv: "VAPID keys come from the server environment.",
      rotationWarning: "Warning: rotating the VAPID key invalidates every existing push subscription — all devices must re-enable notifications.",
      rotateKey: "Rotate VAPID key",
      rotateConfirm: "Rotate the VAPID key now? Every existing push subscription will be invalidated and all devices must re-enable notifications.",
      keyRotated: "VAPID key rotated. Re-enable push on this device.",
      reEnableNeeded: "The push key changed — re-enable push on this device.",
    permissionDenied: "Notifications are blocked by the browser. Allow notifications for antcore.ai in site settings, then try again.",
    unsupported: "This browser does not support Web Push. On iPhone, add the app to the home screen first (iOS 16.4+), then open it from there.",
    handover: "Human handover",
    handoverHint: "A customer is waiting for your team",
    newLead: "New lead",
    newLeadHint: "New lead from any channel",
    booking: "Booking request",
    bookingHint: "Booking waiting for team confirmation",
    payment: "Payment received",
    paymentHint: "A customer payment was received",
    saved: "Saved.",
    inboxTab: "Human handover",
    bookingsTab: "Bookings today",
    pendingTitle: "Waiting for team confirmation",
    todayTitle: "Today",
    noInbox: "No handovers waiting — every chat has been answered.",
    noBookings: "No bookings today.",
    noPending: "No pending requests.",
    quickReply: "Quick reply",
    replyPlaceholder: "Write a team reply…",
    send: "Send",
    sent: "Reply sent ✓",
    confirm: "Confirm",
    confirmed: "Confirmed ✓",
    approve: "Approve",
    reject: "Reject",
    rejected: "Rejected ✓",
    approveTitle: "Approve this booking?",
    rejectTitle: "Reject this booking?",
    approveNote: "The customer will be notified the booking is confirmed. CRM and calendar update together.",
    rejectNote: "The customer will be notified this time is not available. The request leaves the waiting list.",
    cancel: "Cancel",
    working: "Working…",
    refresh: "Refresh",
    loading: "Loading…",
    loadError: "Could not load mobile data.",
    handoverBadge: "needs human",
    quickReplies: [
      "Thank you! Our team will confirm shortly.",
      "May I have your name and phone number?",
      "Let us check that slot first — we will update you as soon as possible.",
      "Is there anything else we can help with?"
    ]
  };
}

/** Mobile page is phone/PWA-only: narrow viewport or installed app. */
export function isMobileViewport(width: number, standalone: boolean): boolean {
  return standalone || width < 768;
}

export function currentMobileViewport(): boolean {
  if (typeof window === "undefined") return false;
  return isMobileViewport(window.innerWidth, isStandalone());
}

export function isStandalone(): boolean {
  try {
    return window.matchMedia("(display-mode: standalone)").matches
      || (window.navigator as any).standalone === true;
  } catch {
    return false;
  }
}

export function isIosDevice(userAgent?: string): boolean {
  const ua = userAgent || (typeof navigator !== "undefined" ? navigator.userAgent : "");
  return /iphone|ipad|ipod/i.test(ua)
    || (/macintosh/i.test(ua) && typeof document !== "undefined" && "ontouchend" in document);
}

export function isAndroidDevice(userAgent?: string): boolean {
  const ua = userAgent || (typeof navigator !== "undefined" ? navigator.userAgent : "");
  return /android/i.test(ua);
}

export function pushSupported(): boolean {
  return typeof window !== "undefined"
    && "serviceWorker" in navigator
    && "PushManager" in window
    && "Notification" in window;
}

/** VAPID public key (base64url) -> Uint8Array for pushManager.subscribe. */
export function urlBase64ToUint8Array(base64Url: string): Uint8Array {
  const padding = "=".repeat((4 - (base64Url.length % 4)) % 4);
  const base64 = (base64Url + padding).replace(/-/g, "+").replace(/_/g, "/");
  const raw = atob(base64);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
}

export function arrayBufferToBase64Url(buffer: ArrayBuffer | null): string {
  if (!buffer) return "";
  const bytes = new Uint8Array(buffer);
  let binary = "";
  bytes.forEach((byte) => { binary += String.fromCharCode(byte); });
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** Sidebar / app-icon badge label; empty when zero, capped at 99+. */
export function badgeLabel(count: number): string {
  if (!count || count <= 0) return "";
  return count > 99 ? "99+" : String(Math.floor(count));
}

export function setAppBadge(count: number): void {
  try {
    const nav = navigator as any;
    if (count > 0 && typeof nav.setAppBadge === "function") void nav.setAppBadge(count);
    else if (typeof nav.clearAppBadge === "function") void nav.clearAppBadge();
  } catch {
    /* badge API is best-effort */
  }
}

let deferredInstallPrompt: any = null;
const installListeners = new Set<() => void>();

export function captureInstallPrompt(): void {
  if (typeof window === "undefined") return;
  window.addEventListener("beforeinstallprompt", (event: any) => {
    event.preventDefault();
    deferredInstallPrompt = event;
    installListeners.forEach((listener) => listener());
  });
  window.addEventListener("appinstalled", () => {
    deferredInstallPrompt = null;
    installListeners.forEach((listener) => listener());
  });
}

export function canPromptInstall(): boolean {
  return deferredInstallPrompt !== null;
}

export function onInstallPromptChange(listener: () => void): () => void {
  installListeners.add(listener);
  return () => { installListeners.delete(listener); };
}

export async function promptInstall(): Promise<boolean> {
  if (!deferredInstallPrompt) return false;
  const prompt = deferredInstallPrompt;
  deferredInstallPrompt = null;
  await prompt.prompt();
  const choice = await prompt.userChoice.catch(() => null);
  installListeners.forEach((listener) => listener());
  return !!choice && choice.outcome === "accepted";
}

export function registerServiceWorker(): void {
  if (typeof window === "undefined" || !("serviceWorker" in navigator)) return;
  // Only the portal shell; never hijack the public landing/booking pages.
  const path = window.location.pathname;
  if (path === "/" || path === "/landing.html" || path.indexOf("/book") === 0
      || path.indexOf("/wallet") === 0) return;
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("/sw.js", { scope: "/" }).catch(() => {
      /* offline shell is best-effort; the portal still works online */
    });
  });
}

export async function currentPushSubscription(): Promise<PushSubscription | null> {
  if (!pushSupported()) return null;
  const registration = await navigator.serviceWorker.ready;
  return registration.pushManager.getSubscription();
}

/** True when this subscription was created with the server's current VAPID key. */
export function subscriptionKeyMatches(sub: PushSubscription | null, vapidPublicKey: string): boolean {
  if (!sub || !vapidPublicKey) return false;
  try {
    const key = (sub.options && sub.options.applicationServerKey) as ArrayBuffer | null;
    if (!key) return true; // browser does not expose it; assume current
    return arrayBufferToBase64Url(key) === vapidPublicKey.replace(/=+$/, "");
  } catch {
    return true;
  }
}

export async function subscribePush(vapidPublicKey: string): Promise<PushSubscription> {
  const registration = await navigator.serviceWorker.ready;
  const existing = await registration.pushManager.getSubscription();
  if (existing && subscriptionKeyMatches(existing, vapidPublicKey)) return existing;
  if (existing) {
    // Key rotated since this device subscribed: the old subscription can
    // never receive again, so drop it and subscribe with the current key.
    await existing.unsubscribe().catch(() => false);
  }
  return registration.pushManager.subscribe({
    userVisibleOnly: true,
    applicationServerKey: urlBase64ToUint8Array(vapidPublicKey) as BufferSource
  });
}
