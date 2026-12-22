import type { Colony } from "./types";
import { PLAN_PRICING } from "./pricing";

export function colonyCode(value: unknown, companyCode?: string | null): Colony {
  const raw = typeof value === "string" ? value.trim().toLowerCase() : "";
  if (raw === "sprout" || raw === "grove" || raw === "canopy") return raw;
  if ((companyCode || "").trim().toLowerCase() === "antcore") return "grove";
  return "sprout";
}

export function colonyTitleKey(code: Colony) {
  if (code === "grove") return "colonyGrove";
  if (code === "canopy") return "colonyCanopy";
  return "colonySprout";
}

/** Token allowance shown on the billing cards, keyed by colony (canopy = Agency). */
export const colonyTokenQuota: Record<Colony | "free", number> = {
  free: PLAN_PRICING.free.limits.tokensPerMonth,
  sprout: PLAN_PRICING.sprout.limits.tokensPerMonth,
  grove: PLAN_PRICING.grove.limits.tokensPerMonth,
  canopy: PLAN_PRICING.canopy.limits.tokensPerMonth
};

/** Colony written by checkout. A paid Stripe plan maps onto sprout, grove, or canopy. */
export function colonyFromCheckout(body: { colony?: unknown; plan?: unknown } | null | undefined): Colony | "" {
  const colony = typeof body?.colony === "string" ? body.colony.trim().toLowerCase() : "";
  if (colony === "sprout" || colony === "grove" || colony === "canopy") return colony;
  const plan = typeof body?.plan === "string" ? body.plan.trim().toUpperCase() : "";
  if (plan === "GROWTH") return "grove";
  if (plan === "AGENCY" || plan === "PRO") return "canopy";
  if (plan === "STARTER") return "sprout";
  return "";
}

export function colonyPlan(t: Record<string, string>, value: string) {
  const code = colonyCode(value);
  const key = colonyTitleKey(code);
  return {
    code,
    title: t[key],
    audience: t[key + "For"],
    tag: code === "grove" ? t.colonyGroveTag : "",
    points: [1, 2, 3, 4].map((n) => t[key + n])
  };
}
