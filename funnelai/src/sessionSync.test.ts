import { conversationSessions, mergeLeadSessions } from "./lib/sessionSync";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

// Darryl case: CRM prospect with a chat, missing from activity sessions.
const activity = [
  { id: 1, waUser: "60111", name: "Angeline", channel: "whatsapp", time: "2026-12-23T00:00:00Z", question: "halo", answer: "hi" },
  { id: 2, waUser: "psid-1", name: "Ben", channel: "facebook", time: "2026-12-22T00:00:00Z", question: "price", answer: "rm50" },
  { id: 3, waUser: "fb-comment:9", name: null, channel: "facebook", time: "2026-12-22T00:00:00Z", question: "nice", answer: "" }
];
const leads = [
  { waUser: "60122", chatKey: "60122", hasChat: true, name: "Darryl", channel: "whatsapp", status: "INTERESTED", lastMessageAt: "2026-12-20T00:00:00Z" },
  { waUser: "60111", name: "Angeline Ang", channel: "whatsapp", status: "INTERESTED" },
  { waUser: "60122", name: "Duplicate Darryl", channel: "whatsapp", status: "NEW" },
  { waUser: "fb-comment:9", name: null, channel: "facebook", status: "NEW" },
  { waUser: "fb-lead:7", name: "Form Lead", channel: "facebook", status: "NEW" },
  { waUser: "psid-1", name: "Ben", channel: "facebook", status: "NEW" }
];

const sessions = mergeLeadSessions(conversationSessions(activity), leads);
assert(sessions.length === 3, "expected 3 sessions, got " + sessions.length);
const darryl = sessions.find((row: any) => row.key === "60122");
assert(!!darryl && darryl.name === "Darryl", "Darryl session present once with CRM name");
assert(darryl.facts.channel === "whatsapp", "Darryl counts as WhatsApp");
const angeline = sessions.find((row: any) => row.key === "60111");
assert(angeline.name === "Angeline Ang", "existing session renamed from newest CRM lead");
assert(angeline.messages.length === 1, "existing messages kept");
assert(!sessions.some((row: any) => String(row.key).startsWith("fb-comment:")), "comment leads stay out");
assert(!sessions.some((row: any) => String(row.key).startsWith("fb-lead:")), "form leads stay out");

console.log("sessionSync tests pass");

// Orphan/hasChat: a CRM prospect whose chat rows were orphaned (wa_user
// null) or live under a comment/form key still gets a Chatbot session.
const orphanSessions = mergeLeadSessions([], [
  { id: 9, waUser: "fb-lead:7", chatKey: "fb-lead:7", hasChat: true, name: "Darryl", channel: "whatsapp", status: "INTERESTED" },
  { id: 10, waUser: "", chatKey: "", hasChat: true, name: "No Identity", channel: "whatsapp", status: "NEW" },
  { id: 11, waUser: "fb-comment:3", chatKey: "fb-comment:3", hasChat: false, name: null, channel: "facebook", status: "NEW" }
]);
assert(orphanSessions.some((row: any) => row.name === "Darryl"), "hasChat form-key lead shows in Chatbot");
assert(orphanSessions.some((row: any) => row.key === "lead:10" && row.facts.waUser === "orphan:unknown"), "empty-identity lead shows via orphan bucket");
assert(!orphanSessions.some((row: any) => row.key === "fb-comment:3"), "comment lead without chat stays out");
console.log("sessionSync orphan tests pass");

// Username customer: no phone, @username is the contact everywhere.
const usernameSessions = mergeLeadSessions(
  conversationSessions([
    { id: 5, waUser: "orphan:unknown", name: "Unknown customer", contact: "@darryldrazen", username: "darryldrazen", channel: "whatsapp", time: "2026-12-23T12:00:00Z", question: "Hi", answer: "hello" }
  ]),
  [{ waUser: "orphan:unknown", name: "Darryl", contact: "@darryldrazen", username: "darryldrazen", channel: "whatsapp", channelIdMasked: "@darryldrazen", channelIdLabel: "WhatsApp", status: "INTERESTED" }]
);
assert(usernameSessions.length === 1, "username thread is one session, no duplicate");
assert(usernameSessions[0].name === "Darryl", "session shows real name");
assert(usernameSessions[0].contact === "@darryldrazen", "contact falls back to @username");
assert(usernameSessions[0].facts.username === "darryldrazen", "facts carry username for header/captured");
const unknownOnly = mergeLeadSessions([], [
  { waUser: "MY.123", chatKey: "MY.123", hasChat: true, name: "Unknown customer", username: "darryldrazen", channel: "whatsapp", status: "NEW" }
]);
assert(unknownOnly[0].name === "@darryldrazen", "unknown name shows @username");
assert(unknownOnly[0].contact === "@darryldrazen", "unknown contact shows @username");
console.log("sessionSync username tests pass");

// Empty WhatsApp lead (no chat rows) must not become an empty session;
// Facebook session for same person must not show the WhatsApp @username.
const emptyAndFb = mergeLeadSessions(
  conversationSessions([
    { id: 6, waUser: "psid-darryl", name: "Darryl Lim", contact: "@darryldrazen", username: "darryldrazen", channel: "facebook", time: "2026-12-23T14:03:00Z", question: "hi", answer: "hello" }
  ]),
  [
    { waUser: "MY.999", chatKey: "MY.999", hasChat: false, name: "Darryl", username: "darryldrazen", channel: "whatsapp", status: "INTERESTED" },
    { waUser: "psid-darryl", chatKey: "psid-darryl", hasChat: true, name: "Darryl Lim", username: "darryldrazen", channel: "facebook", status: "ENGAGED" }
  ]
);
assert(emptyAndFb.length === 1, "no empty WhatsApp session, got " + emptyAndFb.length);
assert(emptyAndFb[0].name === "Darryl Lim", "Facebook session remains separate");
assert(emptyAndFb[0].contact !== "@darryldrazen", "Facebook contact is not WhatsApp @username");
assert(!emptyAndFb[0].facts.username, "Facebook facts carry no WhatsApp username");
console.log("sessionSync empty/facebook tests pass");

// Merged customer stamp card: Facebook and WhatsApp tabs resolve to the
// same canonical (WhatsApp) identity, so both open one shared card/pass.
import { stampIdentitySession } from "./lib/sessionSync";
const mergedSiblings = [
  { key: "psid-angeline", facts: { leadId: 10, waUser: "psid-angeline", channel: "facebook", customerId: 7 } },
  { key: "601137249123", facts: { leadId: 20, waUser: "601137249123", channel: "whatsapp", customerId: 7 } }
];
assert(stampIdentitySession(mergedSiblings, mergedSiblings[0]) === mergedSiblings[1],
  "Facebook tab opens the shared stamp card via the WhatsApp sibling");
assert(stampIdentitySession(mergedSiblings, mergedSiblings[1]) === mergedSiblings[1],
  "WhatsApp tab opens the same shared stamp card");
const fbIgSiblings = [
  { key: "ig-1", facts: { leadId: 30, waUser: "ig-1", channel: "instagram", customerId: 8 } },
  { key: "psid-1", facts: { leadId: 25, waUser: "psid-1", channel: "facebook", customerId: 8 } }
];
assert(stampIdentitySession(fbIgSiblings, fbIgSiblings[0]) === fbIgSiblings[1],
  "merged customer without WhatsApp uses the lowest lead id on every tab");
assert(stampIdentitySession([mergedSiblings[0]], mergedSiblings[0]) === mergedSiblings[0],
  "Facebook-only customer still has a stamp-card identity");
assert(stampIdentitySession([], { key: "lead:99", facts: { leadId: 99, waUser: "orphan:unknown", channel: "whatsapp" } }) === null,
  "synthetic orphan session does not open a stamp card");
console.log("sessionSync stamp identity tests pass");
