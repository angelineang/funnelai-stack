import { walletCopy } from "./lib/wallet";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

for (const lang of ["en", "ms", "zh"] as const) {
  const copy = walletCopy(lang);
  const values = Object.values(copy);
  assert(values.every((value) => typeof value === "string" && value.length > 0), lang + " wallet copy complete");
  assert(copy.title.includes("Wallet"), lang + " wallet title");
  assert(copy.setupApple.length > 40 && copy.setupGoogle.length > 40, lang + " setup steps");
  assert(copy.scanTitle.length > 0 && copy.redeem.length > 0, lang + " scan copy");
  assert(copy.addApple.includes("Apple Wallet") && copy.addGoogle.includes("Google Wallet"),
    lang + " add-to-wallet buttons");
  assert(copy.walletSetupNote.length > 40 && copy.copyLink.length > 0,
    lang + " wallet setup note + copy link");
}
assert(walletCopy("ms").redeem !== walletCopy("en").redeem, "ms redeem translated");
assert(walletCopy("zh").redeem !== walletCopy("en").redeem, "zh redeem translated");
console.log("wallet.test ok");
