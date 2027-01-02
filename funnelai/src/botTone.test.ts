import { TONE_MODE_IDS, tonePreview } from "./lib/botTone";
import { PERSONALITIES } from "./components/CreateChatbotDialog";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

const ids = PERSONALITIES.map((p) => p.id);
for (const id of TONE_MODE_IDS) assert(ids.indexOf(id) >= 0, id + " is selectable");

const friendlySales = tonePreview(["salesfriendly", "malaysia"], "How much is it lah?");
assert(friendlySales.includes("Boleh"), "Malaysia style natural mix");
assert(friendlySales.includes("benefit"), "sales benefit");
assert(friendlySales.includes("team kami akan confirm"), "team-confirm CTA");
assert(!/discount|limited|last slot/i.test(friendlySales.replace("no made-up discount", "")), "no fake offer");

const consultant = tonePreview(["salesconsultant"], "It feels expensive, I need think first");
assert(consultant.includes("budget"), "consultant qualifies objection");
assert(consultant.includes("no pressure"), "consultant honest objection");

const closer = tonePreview(["salescloser"], "I want to book");
assert(closer.includes("request your preferred date"), "closer specific CTA");
assert(closer.includes("team to confirm"), "closer does not promise slot");

const plainFriendly = tonePreview(["friendly"], "Hello");
assert(plainFriendly.includes("happy to help"), "friendly tone");

console.log("botTone.test.ts OK");
