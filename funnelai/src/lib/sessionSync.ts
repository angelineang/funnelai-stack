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
  // @username is a WhatsApp identity; a Facebook/Instagram session for the
  // same person must never show it as contact (Darryl Lim on Messenger).
  const channel = String((row && row.channel) || "").trim().toLowerCase();
  if (channel && channel !== "whatsapp") return "";
  const username = String((row && (row.username || row.waUsername)) || "").trim();
  return username ? "@" + username.replace(/^@/, "") : "";
}

function cleanContact(row: any) {
  const contact = String((row && row.contact) || "").trim();
  const channel = String((row && row.channel) || "").trim().toLowerCase();
  const username = String((row && (row.username || row.waUsername)) || "").trim().replace(/^@/, "");
  // Backend rows from before the channel guard put the WhatsApp @username
  // on the Facebook lead's contact; drop it there.
  if (channel && channel !== "whatsapp" && username
      && contact.toLowerCase() === ("@" + username).toLowerCase()) {
    return "";
  }
  return contact;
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
        contact: cleanContact(row) || usernameHandle(row),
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
    if (!existing && !hasChat) {
      // No activity session and backend says no chat rows under this
      // lead's key: adding it would show an empty thread (Darryl's
      // WhatsApp session with no messages). Real conversations arrive
      // via activity or hasChat once their rows are under the lead key.
      return;
    }
    if (existing) {
      const name = displayName(lead);
      if (name) existing.name = name;
      // Contact falls back to @username when no phone is shared, so the
      // session list, header and captured data show who this is.
      const contact = cleanContact(lead) || usernameHandle(lead);
      if (contact) existing.contact = contact;
      if (existing.facts) {
        existing.facts = {
          ...existing.facts,
          ...(usernameHandle(lead) ? {} : { username: undefined, waUsername: undefined }),
          ...(name ? { name } : {}),
          ...(contact ? { contact } : {}),
          ...(lead.username && usernameHandle(lead)
            ? { username: lead.username } : {}),
          ...(lead.id ? { id: lead.id, leadId: lead.id } : {}),
          ...(lead.channel ? { channel: lead.channel } : {}),
          ...(lead.channelIdMasked ? { channelIdMasked: lead.channelIdMasked } : {}),
          ...(lead.channelIdLabel ? { channelIdLabel: lead.channelIdLabel } : {}),
          ...("assignedUserId" in lead ? { assignedUserId: lead.assignedUserId } : {}),
          ...(lead.assignedAt ? { assignedAt: lead.assignedAt } : {}),
          ...(lead.handoverAt ? { handoverAt: lead.handoverAt } : {}),
          ...(lead.firstStaffResponseAt ? { firstStaffResponseAt: lead.firstStaffResponseAt } : {})
        };
      }
      return;
    }
    const session = {
      key,
      name: displayName(lead),
      contact: cleanContact(lead) || usernameHandle(lead),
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

/**
 * Canonical session for a merged customer's shared stamp card.
 *
 * The card itself is customer-level, so every linked channel tab must open
 * the same card. Prefer the WhatsApp sibling for the Wallet-pass identity
 * (matching the identity customers already received from WhatsApp), then
 * the lowest lead id. A Facebook/Instagram/Website-only customer still gets
 * a stamp card through their own lead; synthetic orphan sessions do not.
 */
export function stampIdentitySession(siblings: any[], selected: any) {
  const candidates = (Array.isArray(siblings) && siblings.length > 0 ? siblings : [selected])
    .filter(Boolean)
    .map((session: any, index: number) => {
      const facts = session && session.facts ? session.facts : {};
      const rawIdentity = facts.waUser != null && String(facts.waUser).trim() !== ""
        ? String(facts.waUser).trim()
        : String((session && session.key) || "").trim();
      const identity = rawIdentity.startsWith("lead:") ? "orphan:unknown" : rawIdentity;
      const leadId = Number(facts.leadId || facts.id);
      return {
        session,
        index,
        identity,
        valid: identity !== "" && identity !== "orphan:unknown",
        whatsapp: String(facts.channel || "").trim().toLowerCase() === "whatsapp",
        leadId: Number.isFinite(leadId) && leadId > 0 ? leadId : Number.POSITIVE_INFINITY
      };
    })
    .filter((row) => row.valid)
    .sort((a, b) => {
      if (a.whatsapp !== b.whatsapp) return a.whatsapp ? -1 : 1;
      if (a.leadId !== b.leadId) return a.leadId - b.leadId;
      return a.index - b.index;
    });
  return candidates.length > 0 ? candidates[0].session : null;
}
