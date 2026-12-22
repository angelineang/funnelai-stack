/**
 * Canonical RM pricing + plan limits. Mirrors SubscriptionBillingService
 * (priceRmMonthly / priceRmYearlyMonthly / planLimits) and the landing page.
 * Internal colony id for Agency stays "canopy" so existing subscribers map
 * across with no migration; only the display name changed.
 */
export const PLAN_IDS = ["free", "sprout", "grove", "canopy"] as const;
export type PlanId = (typeof PLAN_IDS)[number];
export type BillingInterval = "month" | "year";

export interface PlanPricing {
  /** RM per month on monthly billing; null = custom (Agency). */
  monthlyRm: number | null;
  /** RM per month equivalent on yearly billing (~20% off); null = custom. */
  yearlyMonthlyRm: number | null;
  limits: { chatbots: number; knowledgeItems: number; channels: number; tokensPerMonth: number };
}

export const PLAN_PRICING: Record<PlanId, PlanPricing> = {
  free: {
    monthlyRm: 0,
    yearlyMonthlyRm: 0,
    limits: { chatbots: 1, knowledgeItems: 20, channels: 1, tokensPerMonth: 50000 }
  },
  sprout: {
    monthlyRm: 199,
    yearlyMonthlyRm: 159,
    limits: { chatbots: 1, knowledgeItems: 200, channels: 3, tokensPerMonth: 500000 }
  },
  grove: {
    monthlyRm: 499,
    yearlyMonthlyRm: 399,
    limits: { chatbots: 5, knowledgeItems: 2000, channels: 10, tokensPerMonth: 5000000 }
  },
  canopy: {
    monthlyRm: null,
    yearlyMonthlyRm: null,
    limits: { chatbots: 999, knowledgeItems: 50000, channels: 50, tokensPerMonth: 50000000 }
  }
};

/** Legacy USD monthly prices: grandfathered subscribers + old history only. */
export const LEGACY_USD_MONTHLY: Record<PlanId, number> = {
  free: 0,
  sprout: 49,
  grove: 199,
  canopy: 999
};

/** Per-month figure shown on the card for the chosen interval; null = custom. */
export function monthlyEquivalentRm(id: PlanId, interval: BillingInterval): number | null {
  const plan = PLAN_PRICING[id];
  return interval === "year" ? plan.yearlyMonthlyRm : plan.monthlyRm;
}

/** Amount actually charged per cycle; null = custom/contact sales. */
export function chargeRm(id: PlanId, interval: BillingInterval): number | null {
  const perMonth = monthlyEquivalentRm(id, interval);
  if (perMonth == null) return null;
  return interval === "year" ? perMonth * 12 : perMonth;
}

export function yearlySavingPercent(id: PlanId): number {
  const plan = PLAN_PRICING[id];
  if (!plan.monthlyRm || plan.yearlyMonthlyRm == null) return 0;
  return Math.round((1 - plan.yearlyMonthlyRm / plan.monthlyRm) * 100);
}

export function formatRm(amount: number): string {
  return "RM" + amount.toLocaleString("en-MY");
}

/** History amount label: new rows RM, legacy rows explicitly USD. */
export function historyAmountLabel(row: {
  amount?: unknown;
  currency?: unknown;
  amountRm?: unknown;
  amountUsd?: unknown;
}): string {
  const currency = typeof row.currency === "string" ? row.currency.trim().toUpperCase() : "";
  if (currency === "MYR" && row.amount != null) return formatRm(Number(row.amount));
  if (currency === "USD" && row.amount != null) return "US$" + Number(row.amount).toLocaleString("en-US") + " (USD)";
  if (row.amountRm != null) return formatRm(Number(row.amountRm));
  if (row.amountUsd != null) return "US$" + Number(row.amountUsd).toLocaleString("en-US") + " (USD)";
  return "";
}

export const AGENCY_CONTACT_EMAIL = "admin@antcore.ai";
