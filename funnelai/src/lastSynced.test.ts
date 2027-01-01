import { lastSyncedLabel } from "./lib/lastSynced";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

const t = { lastSyncedAtPlain: "Last synced {time}", lastMessageAtPlain: "Last message {time}" };
// Never invent a time.
assert(lastSyncedLabel(null, t) === "", "null -> empty");
assert(lastSyncedLabel("", t) === "", "blank -> empty");
assert(lastSyncedLabel("not-a-date", t) === "", "invalid -> empty");
// Real timestamp renders with the label; activity uses its own wording.
assert(lastSyncedLabel(new Date().toISOString(), t).startsWith("Last synced "), "sync label");
assert(
  lastSyncedLabel(new Date().toISOString(), t, "lastMessageAtPlain", "Last message {time}").startsWith("Last message "),
  "message label"
);
// Old timestamp carries a date, not just a time.
const old = lastSyncedLabel("2020-01-02T00:00:00Z", t);
assert(old.includes("Jan"), "old date shown: " + old);

console.log("lastSynced tests passed");
