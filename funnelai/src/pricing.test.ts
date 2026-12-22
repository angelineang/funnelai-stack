import {
  PLAN_PRICING,
  chargeRm,
  formatRm,
  historyAmountLabel,
  monthlyEquivalentRm,
  yearlySavingPercent
} from "./lib/pricing";
import { colonyTokenQuota } from "./lib/colony";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(PLAN_PRICING.free.monthlyRm === 0, "free RM0");
assert(PLAN_PRICING.sprout.monthlyRm === 199 && PLAN_PRICING.grove.monthlyRm === 499, "monthly RM199/RM499");
assert(monthlyEquivalentRm("sprout", "year") === 159, "sprout yearly RM159/mo");
assert(monthlyEquivalentRm("grove", "year") === 399, "grove yearly RM399/mo");
assert(chargeRm("sprout", "year") === 1908 && chargeRm("grove", "year") === 4788, "yearly totals billed yearly");
assert(chargeRm("sprout", "month") === 199 && chargeRm("free", "year") === 0, "monthly/free charges");
assert(PLAN_PRICING.canopy.monthlyRm === null && chargeRm("canopy", "month") === null, "agency custom");
assert(yearlySavingPercent("sprout") === 20 && yearlySavingPercent("grove") === 20, "~20% yearly saving");
assert(formatRm(1908) === "RM1,908", "RM formatting");
assert(historyAmountLabel({ amount: 199, currency: "MYR" }) === "RM199", "new history RM");
assert(historyAmountLabel({ amount: 49, currency: "USD" }) === "US$49 (USD)", "old history labelled USD");
assert(historyAmountLabel({ amountUsd: 999 }) === "US$999 (USD)", "legacy amountUsd labelled USD");
assert(historyAmountLabel({ amountRm: 4788 }) === "RM4,788", "amountRm history");
// Limits align across pricing, token quota, billing cards and landing.
assert(PLAN_PRICING.sprout.limits.channels === 3 && PLAN_PRICING.grove.limits.channels === 10, "channel limits");
assert(PLAN_PRICING.canopy.limits.channels === 50 && PLAN_PRICING.free.limits.channels === 1, "agency/free channels");
assert(colonyTokenQuota.sprout === PLAN_PRICING.sprout.limits.tokensPerMonth, "sprout tokens align");
assert(colonyTokenQuota.grove === PLAN_PRICING.grove.limits.tokensPerMonth, "grove tokens align");
assert(colonyTokenQuota.canopy === PLAN_PRICING.canopy.limits.tokensPerMonth, "agency tokens align");
assert(colonyTokenQuota.free === PLAN_PRICING.free.limits.tokensPerMonth, "free tokens align");

console.log("pricing tests passed");
