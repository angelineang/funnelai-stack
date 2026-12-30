import { countryLabel } from "./lib/countryName";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

// Search Console ISO alpha-3 codes from the live Nuvo SEO card.
assert(countryLabel("mys") === "Malaysia (mys)", "mys");
assert(countryLabel("sgp") === "Singapore (sgp)", "sgp");
assert(countryLabel("are") === "United Arab Emirates (are)", "are");
assert(countryLabel("arg") === "Argentina (arg)", "arg");
assert(countryLabel("aus") === "Australia (aus)", "aus");
assert(countryLabel("aut") === "Austria (aut)", "aut");
assert(countryLabel("bel") === "Belgium (bel)", "bel");
assert(countryLabel("ben") === "Benin (ben)", "ben");
assert(countryLabel("bgd") === "Bangladesh (bgd)", "bgd");
assert(countryLabel("bra") === "Brazil (bra)", "bra");
// Meta demographics alpha-2 and already-a-name labels.
assert(countryLabel("MY") === "Malaysia (my)", "MY alpha-2");
assert(countryLabel("Malaysia") === "Malaysia", "full name unchanged");
assert(countryLabel("Kuala Lumpur") === "Kuala Lumpur", "city unchanged");
// Unknown / empty fall back to the raw value.
assert(countryLabel("zzz") === "zzz", "unknown alpha-3 fallback");
assert(countryLabel("") === "", "empty");
assert(countryLabel(null) === "", "null");

console.log("countryName tests passed");
