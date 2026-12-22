import { domainsToText, widgetCopy } from "./lib/widget";
import { nav } from "./lib/nav";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(nav.some((item) => item.id === "widget" && item.key === "widget"), "widget in nav");
assert(domainsToText("example.com,*.shop.com") === "example.com\n*.shop.com", "domains to text");
assert(domainsToText(null) === "", "empty domains");
for (const lang of ["en", "ms", "zh"] as const) {
  const copy = widgetCopy(lang);
  assert(copy.title.length > 0 && copy.install.length > 0 && copy.analytics.length > 0, lang + " copy");
  assert(copy.sub.length > 20, lang + " team-confirm sub");
}
console.log("widget.test ok");
