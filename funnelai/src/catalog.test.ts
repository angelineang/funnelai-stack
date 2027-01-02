import { canShop, cartTotalRm, showServiceMenu, showShopSections, catalogCopy, menuOptions, rm, typeLabel } from "./lib/catalog";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(menuOptions("SERVICE").join(",") === "book,team", "service menu has no shop");
assert(menuOptions("RETAIL").join(",") === "shop,team", "retail menu");
assert(menuOptions("HYBRID").join(",") === "book,shop,team", "hybrid booking first");
assert(menuOptions(null).join(",") === "book,team", "unset keeps old menu");
assert(!canShop("SERVICE") && canShop("RETAIL") && canShop("HYBRID") && !canShop(null), "canShop");
assert(cartTotalRm([{ quantity: 2, priceRm: 49.9 }], 8, "DELIVERY") === 107.8, "delivery total");
assert(cartTotalRm([{ quantity: 2, priceRm: 49.9 }], 8, "PICKUP") === 99.8, "pickup no fee");
assert(rm(60) === "RM60.00" && rm("bad") === "RM0.00", "rm format");
for (const lang of ["en", "ms", "zh"] as const) {
  const s = catalogCopy(lang);
  assert(s.title.length > 0 && s.saveType.length > 0 && s.confirmOrder.length > 0, "copy " + lang);
  assert(s.duitNowNote.length > 20 && s.fpxNote.length > 20, "honest payment notes " + lang);
  assert(typeLabel("SERVICE", lang) !== typeLabel("RETAIL", lang), "type labels " + lang);
  assert(!!s.status.PENDING_OWNER_CONFIRM && !!s.warnings.openCartsKept, "status/warnings " + lang);
}
console.log("catalog tests passed");

assert(showServiceMenu("SERVICE") && showServiceMenu("HYBRID") && showServiceMenu(null) && !showServiceMenu("RETAIL"), "service menu visibility");
assert(!showShopSections("SERVICE") && showShopSections("RETAIL") && showShopSections("HYBRID") && !showShopSections(null), "shop sections visibility");
