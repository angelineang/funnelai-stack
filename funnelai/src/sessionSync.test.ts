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
  { waUser: "60122", name: "Darryl", channel: "whatsapp", status: "INTERESTED", lastMessageAt: "2026-12-20T00:00:00Z" },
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
