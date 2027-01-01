import {
  MARKETING_PAGE_IDS,
  groupNavItems,
  initialMarketingOpen,
  isMarketingPage,
  canOpenOutsideServerPages,
  isCompanyAdminPage,
  isTabVisibleOnFormFactor,
  isSuperuserPage,
  SUPERUSER_PAGE_IDS,
  nav
} from "./lib/nav";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

// Group contains exactly Promo event, WhatsApp Campaigns, Social Publisher.
assert(
  MARKETING_PAGE_IDS.join(",") === "promoSchedule,campaigns,social",
  "marketing group members and order"
);
assert(isMarketingPage("ads") && isMarketingPage("social") && isMarketingPage("campaigns") && isMarketingPage("promoSchedule"), "group pages");
assert(!isMarketingPage("dashboard") && !isMarketingPage("crm"), "non-group pages");

// Full nav folds to one group entry; every route still present exactly once.
const entries = groupNavItems(nav);
const groups = entries.filter((entry) => entry.type === "group");
assert(groups.length === 1, "one marketing group");
assert(entries.length === nav.length - 2, "sidebar is two rows shorter when collapsed");
const flatIds = entries.flatMap((entry) =>
  entry.type === "group" ? entry.items.map((item) => item.id) : [entry.item.id]
);
assert(flatIds.slice().sort().join(",") === nav.map((item) => item.id).slice().sort().join(","),
  "all routes preserved");
const group = groups[0];
assert(group.type === "group" && group.items.map((item) => item.id).join(",") === "promoSchedule,campaigns,social",
  "group children order");
assert(group.type === "group" && group.items[2].soon === true, "social soon badge kept on child");
// Group sits where Promo event was: after Knowledge, before Calendar.
const groupIndex = entries.findIndex((entry) => entry.type === "group");
const before = entries[groupIndex - 1];
const after = entries[groupIndex + 1];
assert(before.type === "item" && before.item.id === "knowledge", "group after knowledge");
assert(after.type === "item" && after.item.id === "calendar", "group before calendar");

// Permission-filtered subset: only Social visible still groups, nothing breaks.
const subset = groupNavItems(nav.filter((item) => ["dashboard", "social", "billing"].indexOf(item.id) >= 0));
assert(subset.length === 3 && subset[1].type === "group", "subset grouping");
assert(subset[1].type === "group" && subset[1].items.length === 1, "subset group children");

// No marketing pages visible (superuser nav): no group entry.
const none = groupNavItems(nav.filter((item) => item.id === "users" || item.id === "routing"));
assert(none.every((entry) => entry.type === "item"), "no group without marketing pages");

// Remembered state + active auto-expand; default collapsed.
assert(initialMarketingOpen(null, "dashboard") === false, "default collapsed");
assert(initialMarketingOpen("1", "dashboard") === true, "remembered open");
assert(initialMarketingOpen("0", "dashboard") === false, "remembered closed");
assert(initialMarketingOpen("0", "campaigns") === true, "active item auto-expands");
assert(initialMarketingOpen(null, "social") === true, "active social auto-expands");

// Tabs synced PWA/browser (2026-12-26): phone/PWA shows every tab incl.
// Mobile; desktop browser shows every tab except Mobile.
for (const item of nav) {
  assert(isTabVisibleOnFormFactor(item.id, true), item.id + " visible on phone/PWA");
  assert(isTabVisibleOnFormFactor(item.id, false) === (item.id !== "mobile"),
    item.id + " desktop visibility");
}

console.log("nav tests passed");

// Superuser: Settings & Billing reachable (Wallet setup), Marketplace hidden,
// Expert approvals is the separate superuser-only approval queue.
assert(isSuperuserPage("billing"), "superuser can open Settings & Billing");
assert(isSuperuserPage("expertApprovals"), "superuser can open Expert approvals");
assert(!isSuperuserPage("market"), "superuser sidebar hides Human Marketplace");
assert(!isSuperuserPage("dashboard") && !isSuperuserPage("crm"), "superuser tenant pages hidden");
assert(SUPERUSER_PAGE_IDS.join(",") === "users,routing,models,telemetry,support,billing,expertApprovals", "superuser pages");
assert(nav.some((item) => item.id === "expertApprovals" && item.key === "expertApprovals"),
  "expert approvals nav item with i18n key");

// Wallet / WhatsApp setup click must open for company admin even when the
// server role-pages list does not contain them yet; staff still bounce.
assert(isCompanyAdminPage("wallet") && isCompanyAdminPage("waba") && isCompanyAdminPage("market"),
  "company-admin pages");
assert(canOpenOutsideServerPages("wallet", true), "company admin opens Wallet tab");
assert(canOpenOutsideServerPages("waba", true), "company admin opens WhatsApp setup");
assert(!canOpenOutsideServerPages("wallet", false), "staff cannot open Wallet tab");
assert(!canOpenOutsideServerPages("waba", false), "staff cannot open WhatsApp setup");
assert(canOpenOutsideServerPages("support", false), "support exempt for everyone");
assert(canOpenOutsideServerPages("ads", true), "company admin opens Manage ads outside server pages");
assert(!canOpenOutsideServerPages("ads", false), "staff cannot open Manage ads");
assert(!canOpenOutsideServerPages("billing", true), "ordinary pages still need server list");
