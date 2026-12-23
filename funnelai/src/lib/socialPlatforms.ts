export function showEnableInstagramFromFacebook(input: {
  platformId: string;
  instagramConnected: boolean;
  facebookConnected: boolean;
  allowConnect: boolean;
}) {
  return input.platformId === "instagram"
    && !input.instagramConnected
    && input.facebookConnected
    && input.allowConnect;
}
