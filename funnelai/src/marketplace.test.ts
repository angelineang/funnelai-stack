import { nav } from "./lib/nav";
import {
  MARKET_CATEGORIES, categoryLabel, marketCopy, quoteSplit, rateText, rm,
  statusLabel
} from "./lib/marketplace";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(nav.some((item) => item.id === "market" && !item.soon), "market live in nav, not soon");

for (const lang of ["en", "ms", "zh"] as const) {
  const copy = marketCopy(lang);
  assert(copy.title.length > 0 && copy.tabBrowse.length > 0, lang + " copy");
  assert(copy.noExperts.length > 20, lang + " honest empty state");
  assert(copy.contactMasked.length > 0, lang + " contact masking copy");
  assert(copy.portalTitle === "Career" && copy.signup.length > 0, lang + " Career portal copy");
  for (const cat of MARKET_CATEGORIES) {
    assert(categoryLabel(copy, cat).length > 0, lang + " category " + cat);
  }
  for (const status of ["REQUESTED", "QUOTED", "ACCEPTED", "IN_PROGRESS",
    "DELIVERED", "CONFIRMED", "DECLINED", "CANCELLED", "DISPUTED"]) {
    assert(statusLabel(copy, status) !== status, lang + " status " + status);
  }
}

const split = quoteSplit(100000, 15, 50);
assert(split.commissionSen === 15000, "15% commission");
assert(split.expertNetSen === 85000, "expert net");
assert(split.depositSen === 50000 && split.balanceSen === 50000, "50% deposit");
assert(quoteSplit(10001, 15, 50).depositSen === 5001, "deposit rounds up");
assert(rm(12345) === "RM123.45", "rm format");
assert(rm(null) === "—", "rm null");

const en = marketCopy("en");
assert(rateText(en, { hourlyRateSen: 15000 }).indexOf("RM150.00") === 0, "hourly rate text");
assert(rateText(en, { fixedRateSen: 50000 }).indexOf("package") > 0, "fixed rate text");
assert(rateText(en, {}) === "", "no rate text");

console.log("marketplace.test.ts OK");
