// Chatbot sessions and CRM prospects must show the same conversations.
// Sessions were built only from dashboard activity (chat rows), so a CRM
// prospect whose chat rows were grouped under a duplicate lead / another
// name never appeared in Chatbot (Darryl: CRM WhatsApp 6, Chatbot 5).
// Merging the CRM lead list in guarantees every prospect conversation is
// reachable in Chatbot; comment-only and Lead Ads form leads stay out
// (comments belong in Social Publisher, form leads have no chat).

export function isChatLeadKey(key: string) {
  return !!key
    && !key.startsWith("fb-comment:")
    && !key.startsWith("ig-comment:")
    && !key.startsWith("fb-lead:");
}

/** @username handle for a WhatsApp username customer with no number. */
export function usernameHandle(row: any) {
  const username = String((row && (row.username || row.waUsername)) || "").trim();
  return username ? "@" + username.replace(/^@/, "") : "";
}

function displayName(row: any) {
  const name = String((row && row.name) || "").trim();
  if (name && name.toLowerCase() !== "unknown customer") return name;
  return usernameHandle(row) || name;
}

export function conversationSessions(rows: any[]) {
  const order: string[] = [];
  const grouped = new Map<string, any>();
  (rows || []).forEach((row) => {
    const key = String(row.waUser || row.contact || row.name || "");
    if (!isChatLeadKey(key)) return;
    if (!grouped.has(key)) {
      order.push(key);
      grouped.set(key, {
        key,
        name: displayName(row),
        contact: row.contact || usernameHandle(row),
        status: row.status,
        handover: row.handover,
        time: row.time,
        facts: row,
        messages: []
      });
    }
    grouped.get(key).messages.push(row);
  });
  return order.map((key) => {
    const session = grouped.get(key);
    session.messages = session.messages.slice().reverse();
    return session;
  });
}

/**
 * Add a session for every CRM lead not already in the session list, and
 * prefer the CRM lead's name on an existing session (duplicate leads for
 * one waUser group into one session; the newest lead names it).
 * Leads arrive newest-first from /api/leads; first row per waUser wins.
 */
export function mergeLeadSessions(sessions: any[], leads: any[]) {
  const byKey = new Map<string, any>();
  (sessions || []).forEach((session) => byKey.set(String(session.key), session));
  const out = (sessions || []).slice();
  const seen = new Set<string>();
  (leads || []).forEach((lead) => {
    // chatKey is the identity the lead's chat rows live under (backend);
    // a prospect with a real conversation (hasChat) shows even when its
    // key is a comment/form key or was recovered from orphan rows.
    const rawKey = String((lead && (lead.chatKey || lead.waUser)) || "").trim();
    const hasChat = !!(lead && lead.hasChat);
    if ((!isChatLeadKey(rawKey) && !hasChat) || seen.has(rawKey)) return;
    seen.add(rawKey);
    const key = rawKey || ("lead:" + String((lead && lead.id) || lead.name || "unknown"));
    const existing = byKey.get(key);
    if (existing) {
      const name = displayName(lead);
      if (name) existing.name = name;
      // Contact falls back to @username when no phone is shared, so the
      // session list, header and captured data show who this is.
      const contact = lead.contact || usernameHandle(lead);
      if (contact) existing.contact = contact;
      if (existing.facts) {
        existing.facts = {
          ...existing.facts,
          ...(name ? { name } : {}),
          ...(contact ? { contact } : {}),
          ...(lead.username ? { username: lead.username } : {}),
          ...(lead.id ? { id: lead.id, leadId: lead.id } : {}),
          ...(lead.channel ? { channel: lead.channel } : {}),
          ...(lead.channelIdMasked ? { channelIdMasked: lead.channelIdMasked } : {}),
          ...(lead.channelIdLabel ? { channelIdLabel: lead.channelIdLabel } : {})
        };
      }
      return;
    }
    const session = {
      key,
      name: displayName(lead),
      contact: lead.contact || usernameHandle(lead),
      status: lead.status,
      handover: lead.handover,
      time: lead.lastMessageAt || "",
      facts: { ...lead, waUser: rawKey || "orphan:unknown" },
      messages: []
    };
    byKey.set(key, session);
    out.push(session);
  });
  return out;
}
