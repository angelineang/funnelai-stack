import { nav } from "./lib/nav";
import { formatMinutes, slaText, supportCopy, supportGuides } from "./lib/support";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(nav.some((item) => item.id === "support" && item.key === "support"), "support in nav");

for (const lang of ["en", "ms", "zh"] as const) {
  const copy = supportCopy(lang);
  assert(copy.title.length > 0 && copy.tabTickets.length > 0, lang + " copy");
  assert(supportGuides(lang, "").length >= 9, lang + " guides");
  // Team-confirm booking guide must never promise a slot.
  const booking = supportGuides(lang, "").filter((g) => g.id === "bookings")[0];
  assert(!!booking && booking.body.length > 20, lang + " booking guide");
}
assert(supportGuides("en", "stripe").length >= 1, "guide search");
assert(supportGuides("en", "zzzz-no-match").length === 0, "guide search empty");

const en = supportCopy("en");
assert(formatMinutes(45, en) === "45m", "minutes format");
assert(formatMinutes(90, en) === "1h 30m", "hours format");
assert(formatMinutes(1500, en) === "1d 1h", "days format");
assert(slaText({ state: "breached", minutesLeft: -90 }, en).indexOf("Breached") === 0, "breached label");
assert(slaText({ state: "on_track", minutesLeft: 120 }, en).indexOf("due in") > 0, "due label");
assert(slaText(null, en) === "", "null sla");

// Help centre: every support category has articles in every language, with steps.
import {
  SUPPORT_CATEGORIES,
  attachmentError,
  filterQueue,
  healthLabel,
  liveSla,
  ticketSla
} from "./lib/support";
for (const lang of ["en", "ms", "zh"] as const) {
  const guides = supportGuides(lang, "");
  assert(guides.length >= 14, lang + " expanded guides");
  for (const category of SUPPORT_CATEGORIES) {
    assert(supportGuides(lang, "", category).length >= 1, lang + " category " + category);
  }
  assert(guides.every((g) => g.steps.length >= 3 && g.category.length > 0), lang + " guide steps");
  assert(supportCopy(lang).tabQueue.length > 0 && supportCopy(lang).setupHealth.length > 0, lang + " new copy");
  assert(healthLabel(lang, "channel").length > 0, lang + " health label");
}
assert(supportGuides("en", "wallet").some((g) => g.id === "wallet"), "wallet guide search");
assert(supportGuides("en", "", "channels").every((g) => g.category === "channels"), "category filter");
assert(supportGuides("en", "waba", "channels").length >= 1, "search within category");

// Live SLA countdown from due instant, boundary at due time.
const due = "2026-12-23T10:00:00Z";
const dueMs = new Date(due).getTime();
assert(liveSla(due, null, dueMs).state === "at_risk", "at due not breached");
assert(liveSla(due, null, dueMs + 1000).state === "breached", "past due breached");
assert(liveSla(due, "2026-12-23T09:00:00Z", dueMs + 3600000).state === "met", "responded in time met");
assert(liveSla(due, null, dueMs - 3 * 3600000).state === "on_track", "on track");
const breachedTicket = {
  status: "OPEN", escalated: true,
  firstResponseDueAt: due, firstRespondedAt: null,
  resolutionDueAt: "2026-12-25T10:00:00Z", resolvedAt: null
};
assert(ticketSla(breachedTicket, "response", dueMs + 60000).state === "breached", "ticket response sla");
assert(filterQueue([breachedTicket], "breached", dueMs + 60000).length === 1, "queue breached");
assert(filterQueue([breachedTicket], "escalated", dueMs + 60000).length === 1, "queue escalated");
assert(filterQueue([{ ...breachedTicket, status: "CLOSED" }], "open", dueMs + 60000).length === 0, "queue open excludes closed");
assert(filterQueue([{ ...breachedTicket, status: "CLOSED" }], "all", dueMs + 60000).length === 1, "queue all");

// Attachment client gate mirrors the server cap/allowlist.
assert(attachmentError({ name: "a.png", type: "image/png", size: 1024 }) === "", "png ok");
assert(attachmentError({ name: "a.png", type: "image/png", size: 5 * 1024 * 1024 + 1 }) === "fileTooLarge", "oversize");
assert(attachmentError({ name: "a.exe", type: "application/x-msdownload", size: 10 }) === "fileTypeNotAllowed", "exe blocked");

// P0b trust/support: first-response target, plan summary, channel sync detail.
import { channelsDetailText, currentPlanTargets, formatTargetHours } from "./lib/support";
for (const lang of ["en", "ms", "zh"] as const) {
  const copy = supportCopy(lang);
  assert(copy.comp_channels.length > 0, lang + " channels label");
  assert(copy.firstResponseTarget.length > 0 && copy.slaSummary.length > 0, lang + " sla copy");
  assert(copy.reliabilityTitle.length > 0 && copy.reliabilityTechnical.length > 0, lang + " reliability copy");
  const detail = channelsDetailText(
    { id: "channels", connectedChannels: 3, syncedLast24h: 2, channelsNeedingAttention: 1 }, copy);
  assert(detail.includes("3") && detail.includes("2") && detail.includes("1"), lang + " channels detail: " + detail);
}
assert(formatTargetHours(0.5, en) === "30m", "half hour target");
assert(formatTargetHours(4, en) === "4h", "hour target");
assert(formatTargetHours(48, en) === "2d", "day target");
assert(formatTargetHours(null, en) === "" && formatTargetHours(0, en) === "", "no invented target");
assert(channelsDetailText({ id: "api" }, en) === "", "non-channel detail empty");
const planTargets = currentPlanTargets({
  currentPlan: "grove",
  plans: [
    { id: "sprout", name: "Sprout", targets: { normal: { responseHours: 24 } } },
    { id: "grove", name: "Grove", targets: { normal: { responseHours: 8 } } }
  ]
});
assert(!!planTargets && planTargets.plan === "Grove"
  && planTargets.targets.normal.responseHours === 8, "current plan targets");
assert(currentPlanTargets(null) === null && currentPlanTargets({ plans: [] }) === null, "empty sla honest");
console.log("support P0b tests passed");
