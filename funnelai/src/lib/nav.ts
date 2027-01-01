import type { Page } from "./types";

export type NavItem = { id: Page; key: string; r1: boolean; soon?: boolean; group?: "marketing" };

export const nav: NavItem[] = [
  { id: "dashboard", key: "dashboard", r1: true },
  { id: "mobile", key: "mobile", r1: true },
  { id: "onboarding", key: "onboarding", r1: true },
  { id: "engine", key: "engine", r1: true },
  { id: "funnel", key: "funnel", r1: true },
  { id: "child", key: "child", r1: true },
  { id: "crm", key: "crm", r1: true },
  { id: "intake", key: "intake", r1: true },
  { id: "knowledge", key: "knowledge", r1: true },
  { id: "promoSchedule", key: "promoSchedule", r1: true, group: "marketing" },
  { id: "campaigns", key: "campaigns", r1: true, group: "marketing" },
  { id: "ads", key: "ads", r1: true, group: "marketing" },
  { id: "social", key: "social", r1: true, soon: true, group: "marketing" },
  { id: "calendar", key: "calendar", r1: true },
  { id: "catalog", key: "catalog", r1: true },
  { id: "branches", key: "branches", r1: true },
  { id: "market", key: "market", r1: true },
  { id: "analytics", key: "analytics", r1: true },
  { id: "payments", key: "payments", r1: true },
  { id: "wallet", key: "wallet", r1: true },
  { id: "waba", key: "waba", r1: true },
  { id: "widget", key: "widget", r1: true },
  { id: "integrations", key: "integrations", r1: true },
  { id: "support", key: "support", r1: true },
  { id: "billing", key: "billing", r1: true, soon: true },
  { id: "users", key: "users", r1: true },
  { id: "routing", key: "routing", r1: true },
  { id: "models", key: "models", r1: true },
  { id: "telemetry", key: "telemetry", r1: true },
  { id: "expertApprovals", key: "expertApprovals", r1: true }
];

/**
 * Pages a platform superuser (angelineang/darryllim) may open. Billing is
 * included so the superuser can reach Settings & Billing > Wallet setup.
 * Human Marketplace is company-admin only and deliberately absent here:
 * superuser sidebar/page hide it. Expert approvals is the separate
 * superuser-only approval queue (approve/reject/request info, commission,
 * payouts, disputes) — not the tenant Marketplace.
 * (platform-global, superuser-only); tenant billing data shown there is the
 * superuser's own home company, enforced server-side by requireTenant.
 */
export const SUPERUSER_PAGE_IDS: Page[] = ["users", "routing", "models", "telemetry", "support", "billing", "expertApprovals"];

/**
 * Tabs are synced between phone/PWA and desktop browser (Angeline,
 * 2026-12-26, reversing the 2026-12-23 Mobile+Chatbot+Dashboard-only
 * rule): phone / installed PWA shows every tab, same as browser. The only
 * difference is the Mobile tab itself, which desktop browser hides.
 * Role-based visibility (superuser, company-admin) is unchanged.
 */
export function isTabVisibleOnFormFactor(id: Page, mobileViewport: boolean): boolean {
  return mobileViewport || id !== "mobile";
}

export function isSuperuserPage(id: Page): boolean {
  return SUPERUSER_PAGE_IDS.indexOf(id) >= 0;
}

/** Pages inside the collapsible Marketing sidebar group, in display order. */
export const MARKETING_PAGE_IDS: Page[] = ["promoSchedule", "campaigns", "ads", "social"];

export const MARKETING_OPEN_STORAGE_KEY = "antcore:sidebar:marketing-open";

export function isMarketingPage(id: Page): boolean {
  return MARKETING_PAGE_IDS.indexOf(id) >= 0;
}

/**
 * Initial expanded state: the remembered choice, auto-expanded when the
 * current page lives inside the group. Defaults collapsed (shorter sidebar).
 */
export function initialMarketingOpen(stored: string | null, page: Page): boolean {
  return stored === "1" || isMarketingPage(page);
}

export type NavEntry =
  | { type: "item"; item: NavItem }
  | { type: "group"; id: "marketing"; items: NavItem[] };

/**
 * Fold visible Marketing items into one group entry at the position of the
 * first visible Marketing item. Routes, order and badges of the children
 * are untouched; a permission-filtered subset still groups correctly.
 */
export function groupNavItems(visible: NavItem[]): NavEntry[] {
  const marketing = visible.filter((item) => item.group === "marketing");
  const entries: NavEntry[] = [];
  let groupPlaced = false;
  for (const item of visible) {
    if (item.group === "marketing") {
      if (!groupPlaced) {
        entries.push({ type: "group", id: "marketing", items: marketing });
        groupPlaced = true;
      }
      continue;
    }
    entries.push({ type: "item", item });
  }
  return entries;
}

/** Company owner/admin-only pages (staff and superuser do not see them). */
export const COMPANY_ADMIN_PAGE_IDS: Page[] = ["market", "wallet", "waba", "ads"];

export function isCompanyAdminPage(id: Page): boolean {
  return COMPANY_ADMIN_PAGE_IDS.indexOf(id) >= 0;
}

/**
 * Pages the server role-pages list may not contain yet (newer pages), which
 * the page guard must not bounce back to the first page on click. Wallet /
 * WhatsApp setup / Marketplace additionally require company admin, matching
 * the sidebar filter and screen guard.
 */
export function canOpenOutsideServerPages(id: Page, companyAdmin: boolean): boolean {
  if (id === "onboarding" || id === "mobile" || id === "support" || id === "branches" || id === "catalog") return true;
  return companyAdmin && isCompanyAdminPage(id);
}
