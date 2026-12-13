const LEAD_KEYS = [
  "name",
  "contact",
  "status",
  "handover",
  "handoverReason",
  "channel",
  "chatbotAgentId",
  "chatbotAgentUntil",
  "interest",
  "preferredTime",
  "preferredDate",
  "ic",
  "mainConcern",
  "occupation",
  "budget",
  "referralSource",
  "visitType",
  "previousTreatments",
  "who",
  "type",
  "bookingStatus",
  "bookedSlot"
];

export function messageId(row: any): number | null {
  const id = Number(row && row.id);
  return Number.isFinite(id) ? id : null;
}

function stamp(row: any) {
  const raw = row && (row.createdAt || row.time);
  const parsed = Date.parse(String(raw || ""));
  return Number.isFinite(parsed) ? parsed : 0;
}

function newestFirst(a: any, b: any) {
  const left = stamp(a);
  const right = stamp(b);
  if (left !== right) return right - left;
  return (messageId(b) || 0) - (messageId(a) || 0);
}

function overlayMessage(base: any, incoming: any, incomingHasFacts: boolean) {
  if (!base) return incoming;
  if (!incoming) return base;
  const next = { ...base, ...incoming };
  if (incomingHasFacts) return next;
  for (let i = 0; i < LEAD_KEYS.length; i++) {
    const key = LEAD_KEYS[i];
    const value = incoming[key];
    if (value == null || value === "") next[key] = base[key];
  }
  return next;
}

function siblingOf(rows: any[], row: any) {
  const wa = String((row && row.waUser) || "");
  if (!wa) return row;
  for (let i = 0; i < rows.length; i++) {
    if (String((rows[i] && rows[i].waUser) || "") === wa) return rows[i];
  }
  return row;
}

function paintLead(row: any, facts: any) {
  const next = { ...row };
  for (let i = 0; i < LEAD_KEYS.length; i++) {
    const key = LEAD_KEYS[i];
    if (Object.prototype.hasOwnProperty.call(facts, key)) next[key] = facts[key];
  }
  return next;
}

/**
 * Fold a refresh into the rows already loaded.
 * Incoming dashboard rows carry lead facts (name, channel, handover).
 * Inbox rows are message fields only, so they keep the thread's existing facts.
 * Rows the refresh does not mention stay, which keeps older history on screen.
 */
export function mergeNewestFirst(previous: any[] | null | undefined, incoming: any[] | null | undefined, incomingHasFacts: boolean) {
  const prev = Array.isArray(previous) ? previous : [];
  const arrived = Array.isArray(incoming) ? incoming : [];
  const byId = new Map<number, any>();
  const orphans: any[] = [];
  for (let i = 0; i < prev.length; i++) {
    const id = messageId(prev[i]);
    if (id == null) orphans.push(prev[i]);
    else byId.set(id, prev[i]);
  }
  for (let i = 0; i < arrived.length; i++) {
    const row = arrived[i];
    const id = messageId(row);
    if (id == null) continue;
    const existing = byId.get(id);
    if (existing) {
      byId.set(id, overlayMessage(existing, row, incomingHasFacts));
    } else {
      byId.set(id, incomingHasFacts ? row : overlayMessage(siblingOf(prev, row), row, false));
    }
  }
  if (incomingHasFacts) {
    const facts = new Map<string, any>();
    for (let i = 0; i < arrived.length; i++) {
      const wa = String((arrived[i] && arrived[i].waUser) || "");
      if (wa) facts.set(wa, arrived[i]);
    }
    byId.forEach((row, id) => {
      const wa = String((row && row.waUser) || "");
      const lead = facts.get(wa);
      if (lead) byId.set(id, paintLead(row, lead));
    });
  }
  const rows = Array.from(byId.values());
  rows.sort(newestFirst);
  return rows.concat(orphans);
}

export function inboxMessages(body: any, waUser: string) {
  const rows = body && Array.isArray(body.messages) ? body.messages : [];
  const owner = String(waUser || "");
  return rows.filter((row: any) => {
    const who = String((row && row.waUser) || "");
    return who === "" || who === owner;
  });
}

export function firstSessionKey(rows: any[] | null | undefined) {
  if (!Array.isArray(rows)) return "";
  for (let i = 0; i < rows.length; i++) {
    const key = String((rows[i] && (rows[i].waUser || rows[i].contact || rows[i].name)) || "");
    if (key) return key;
  }
  return "";
}
