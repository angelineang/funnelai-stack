/** Messenger PSID / Instagram IGSID is a channel ID, not a contact. Show masked, labelled. */
export function maskChannelId(id: unknown): string {
  const text = String(id || "").trim();
  if (!text) return "";
  return "••••" + text.slice(-4);
}

export function channelIdLabel(channel: unknown): string {
  const ch = String(channel || "").toLowerCase();
  if (ch === "facebook" || ch === "messenger") return "Messenger ID";
  if (ch === "instagram") return "Instagram ID";
  return "WhatsApp";
}

/** Labelled masked channel ID for a row, preferring backend-masked fields. Empty for WhatsApp phone. */
export function channelIdText(row: any): string {
  if (!row) return "";
  const masked = String(row.channelIdMasked || "").trim();
  if (masked) return (row.channelIdLabel || channelIdLabel(row.channel)) + " " + masked;
  const ch = String(row.channel || "").toLowerCase();
  if ((ch === "facebook" || ch === "messenger" || ch === "instagram") && row.waUser) {
    return channelIdLabel(ch) + " " + maskChannelId(row.waUser);
  }
  return "";
}

/** Real contact only: hide a contact value that is just the channel ID repeated. */
export function realContact(row: any): string {
  if (!row) return "";
  const contact = String(row.contact || row.phone || "").trim();
  if (!contact) return "";
  if (row.waUser && contact === String(row.waUser).trim()) {
    const ch = String(row.channel || "").toLowerCase();
    if (ch === "facebook" || ch === "messenger" || ch === "instagram") return "";
    if (/^\d{16,}$/.test(contact.replace(/\D/g, ""))) return "";
  }
  return contact;
}
