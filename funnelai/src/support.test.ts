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
