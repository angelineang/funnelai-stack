import { showEnableInstagramFromFacebook } from "./lib/socialPlatforms";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(showEnableInstagramFromFacebook({
  platformId: "instagram", instagramConnected: false, facebookConnected: true, allowConnect: true
}), "FB connected + IG not connected shows Enable Instagram from Facebook Page");
assert(!showEnableInstagramFromFacebook({
  platformId: "instagram", instagramConnected: true, facebookConnected: true, allowConnect: true
}), "IG already connected hides button");
assert(!showEnableInstagramFromFacebook({
  platformId: "instagram", instagramConnected: false, facebookConnected: false, allowConnect: true
}), "FB not connected hides button");
assert(!showEnableInstagramFromFacebook({
  platformId: "facebook", instagramConnected: false, facebookConnected: true, allowConnect: true
}), "only Instagram row shows button");
assert(!showEnableInstagramFromFacebook({
  platformId: "instagram", instagramConnected: false, facebookConnected: true, allowConnect: false
}), "staff without connect permission hides button");
console.log("socialPlatforms.test.ts OK");
