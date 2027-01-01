import { rememberedTabValue, tabStorageKey } from "./lib/tabMemory";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

const allowed = ["campaigns", "adsets", "ads"] as const;

// Deep link (URL) wins over the remembered tab.
assert(rememberedTabValue("campaigns", allowed, "ads", "adsets") === "ads", "url wins");
// Refresh with no URL param restores the last picked tab.
assert(rememberedTabValue("campaigns", allowed, null, "adsets") === "adsets", "stored restored");
// First visit falls back to the page default.
assert(rememberedTabValue("campaigns", allowed, null, null) === "campaigns", "fallback");
// Garbage in URL/storage never breaks the page.
assert(rememberedTabValue("campaigns", allowed, "nope", "also-nope") === "campaigns", "garbage ignored");
assert(rememberedTabValue("campaigns", allowed, "nope", "ads") === "ads", "garbage url, stored used");
// Empty-string section (account settings list) is a valid remembered value.
assert(rememberedTabValue("", ["", "profile", "security"] as const, null, "security") === "security", "section restored");
assert(tabStorageKey("adsTab") === "antcore:tab:adsTab", "storage key");

console.log("tabMemory tests passed");
