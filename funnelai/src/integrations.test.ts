import {
  INTEGRATION_CATEGORIES, MARKETPLACE_EXTRAS, PROVIDER_CATEGORY, PROVIDER_IDS,
  integrationsCopy
} from "./lib/integrations";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

for (const id of PROVIDER_IDS) {
  assert(!!PROVIDER_CATEGORY[id], id + " has a marketplace category");
}
for (const extra of MARKETPLACE_EXTRAS) {
  assert(INTEGRATION_CATEGORIES.indexOf(extra.category) >= 0, extra.id + " category valid");
  assert(extra.availability !== ("connected" as string), extra.id + " never fake-connected");
}
assert(MARKETPLACE_EXTRAS.some((e) => e.id === "google_calendar" && e.availability === "external"), "Google Calendar external setup");
assert(MARKETPLACE_EXTRAS.some((e) => e.id === "stripe" && e.availability === "external"), "Stripe external setup");
assert(MARKETPLACE_EXTRAS.some((e) => e.id === "xero" && e.availability === "coming_soon"), "Xero coming soon");
assert(MARKETPLACE_EXTRAS.some((e) => e.id === "quickbooks" && e.availability === "coming_soon"), "QuickBooks coming soon");

for (const lang of ["en", "ms", "zh"] as const) {
  const s = integrationsCopy(lang);
  assert(s.marketplace.length > 0 && s.reconnect.length > 0 && s.disconnect.length > 0, lang + " marketplace copy");
  assert(s.comingSoon.length > 0 && s.setupNeeded.length > 0, lang + " honest status copy");
  for (const c of INTEGRATION_CATEGORIES) assert(!!s.categories[c], lang + " category " + c);
  for (const extra of MARKETPLACE_EXTRAS) assert(!!s.hints[extra.id], lang + " hint " + extra.id);
}

console.log("integrations.test.ts OK");
