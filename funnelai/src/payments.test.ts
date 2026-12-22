import { depositAmount, methodLabel, paymentsCopy, rm, statusLabel } from "./lib/payments";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(rm(60) === "RM60.00", "rm format");
assert(rm("bad") === "RM0.00", "rm fallback");
assert(depositAmount(200, 30) === 60, "30% deposit");
assert(depositAmount(99.9, 50) === 49.95, "deposit sen rounding");
assert(depositAmount(0, 30) === 0, "no total no deposit");
assert(methodLabel("fpx") === "FPX" && methodLabel("grabpay") === "GrabPay" && methodLabel("card") === "Card", "method labels");
assert(statusLabel("PAID", "en") === "Paid", "status en");
assert(statusLabel("PAID", "ms") === "Dibayar", "status ms");
assert(statusLabel("PENDING", "zh") === "待付款", "status zh");
for (const lang of ["en", "ms", "zh"] as const) {
  const s = paymentsCopy(lang);
  assert(s.title.length > 0 && s.create.length > 0 && s.setupTitle.length > 0, "copy " + lang);
  assert(s.approveNote.length > 10, "approve note " + lang);
}
console.log("payments tests passed");
