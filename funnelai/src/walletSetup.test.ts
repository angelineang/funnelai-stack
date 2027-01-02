import { isValidGoogleIssuerId, sanitizeGoogleIssuerId, sourceLabel, walletSetupCopy } from "./lib/walletSetup";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

for (const lang of ["en", "ms", "zh"] as const) {
  const copy = walletSetupCopy(lang);
  assert(copy.title.length > 0 && copy.save.length > 0 && copy.test.length > 0, lang + " copy");
  assert(copy.certP12.length > 0 && copy.googleJson.length > 0, lang + " upload labels");
  assert(copy.sub.length > 40, lang + " explains encryption/env/no-echo");
  assert(sourceLabel(copy, "env") !== sourceLabel(copy, "db"), lang + " source labels");
  assert(sourceLabel(copy, "none").length > 0, lang + " missing label");
  assert(copy.googleSetup !== copy.appleSetup, lang + " separate panels");
  assert(copy.advanced.length > 0 && copy.testPassed.length > 0, lang + " plain status + advanced");
  assert(!copy.sub.includes("env") && !copy.encryptionMissing.includes("_KEY"), lang + " no env names up front");
}
assert(isValidGoogleIssuerId(""), "blank issuer keeps saved value");
assert(isValidGoogleIssuerId("3388000000023262444"), "numeric issuer id valid");
assert(!isValidGoogleIssuerId("angelineang"), "username is not an issuer id");
assert(!isValidGoogleIssuerId("123"), "too-short issuer id invalid");
assert(sanitizeGoogleIssuerId("angelineang") === "", "autofilled username stripped");
assert(sanitizeGoogleIssuerId(" 3388-0000 ") === "33880000", "issuer digits kept");
console.log("walletSetup.test.ts OK");
