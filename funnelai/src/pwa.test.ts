import { nav } from "./lib/nav";
import {
  arrayBufferToBase64Url,
  badgeLabel,
  isAndroidDevice,
  isIosDevice,
  isMobileViewport,
  pwaCopy,
  subscriptionKeyMatches,
  urlBase64ToUint8Array
} from "./lib/pwa";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(nav.some((item) => item.id === "mobile" && item.key === "mobile"), "mobile in nav");
assert(badgeLabel(0) === "", "zero badge hidden");
assert(badgeLabel(7) === "7", "badge count");
assert(badgeLabel(150) === "99+", "badge capped");
assert(isIosDevice("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X)"), "ios detect");
assert(!isIosDevice("Mozilla/5.0 (Linux; Android 14)"), "android not ios");
assert(isAndroidDevice("Mozilla/5.0 (Linux; Android 14; Pixel 8)"), "android detect");
assert(isMobileViewport(390, false), "phone viewport shows Mobile");
assert(isMobileViewport(767, false), "767 shows Mobile");
assert(!isMobileViewport(768, false), "768 desktop hides Mobile");
assert(!isMobileViewport(1440, false), "desktop hides Mobile");
assert(isMobileViewport(1024, true), "installed PWA shows Mobile any width");

const keyBytes = new Uint8Array(65);
for (let i = 0; i < keyBytes.length; i++) keyBytes[i] = i;
const encoded = arrayBufferToBase64Url(keyBytes.buffer as ArrayBuffer);
const decoded = urlBase64ToUint8Array(encoded);
assert(decoded.length === 65 && decoded[64] === 64, "vapid key round trip");

for (const lang of ["en", "ms", "zh"] as const) {
  const copy = pwaCopy(lang);
  assert(copy.title.length > 0 && copy.install.length > 0, lang + " install copy");
  assert(copy.installIos.length === 4 && copy.installAndroid.length === 4, lang + " install steps");
  assert(copy.handover.length > 0 && copy.newLead.length > 0 && copy.booking.length > 0,
    lang + " push types");
  assert(copy.quickReplies.length === 4, lang + " quick replies");
  assert(copy.approve.length > 0 && copy.reject.length > 0, lang + " approve/reject buttons");
  assert(copy.approveTitle.length > 0 && copy.rejectTitle.length > 0, lang + " action popout titles");
  assert(copy.approveNote.length > 10 && copy.rejectNote.length > 10, lang + " notify notes");
  assert(copy.cancel.length > 0 && copy.rejected.length > 0, lang + " cancel/rejected");
  assert(copy.sub.length > 20, lang + " no-native sub");
}
console.log("pwa.test ok");

// VAPID rotation: a subscription bound to the old key must not match the new one.
const fakeSub = (keyBytes: Uint8Array) => ({ options: { applicationServerKey: keyBytes.buffer } }) as any;
const keyA = new Uint8Array(65); keyA[0] = 4; keyA[1] = 1;
const keyB = new Uint8Array(65); keyB[0] = 4; keyB[1] = 2;
assert(subscriptionKeyMatches(fakeSub(keyA), arrayBufferToBase64Url(keyA.buffer)), "same vapid key matches");
assert(!subscriptionKeyMatches(fakeSub(keyA), arrayBufferToBase64Url(keyB.buffer)), "rotated vapid key mismatches");
assert(!subscriptionKeyMatches(null, arrayBufferToBase64Url(keyA.buffer)), "no subscription no match");
for (const lang of ["en", "ms", "zh"] as const) {
  const copy = pwaCopy(lang) as any;
  assert(copy.vapidAuto && copy.rotationWarning && copy.rotateKey && copy.reEnableNeeded, lang + " vapid copy");
}
