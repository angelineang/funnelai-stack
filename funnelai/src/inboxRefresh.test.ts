import { firstSessionKey, inboxMessages, mergeNewestFirst } from "./lib/inboxRefresh";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

function row(rows: any[], id: number) {
  const found = rows.find((item) => item.id === id);
  if (!found) throw new Error("missing row " + id);
  return found;
}

const olderWa = {
  id: 1,
  waUser: "60111",
  question: "hi",
  answer: "hello",
  channel: "whatsapp",
  name: "Aina",
  handover: false,
  createdAt: "2026-12-01T00:00:00.000Z",
  time: "2026-12-01T00:00:00.000Z"
};
const olderFb = {
  id: 2,
  waUser: "psid-9",
  question: "price",
  answer: "rm50",
  channel: "facebook",
  name: "Ben",
  handover: true,
  createdAt: "2026-12-02T00:00:00.000Z",
  time: "2026-12-02T00:00:00.000Z"
};
const recentWa = {
  id: 3,
  waUser: "60111",
  question: "book",
  answer: "ok",
  channel: "whatsapp",
  name: "Aina",
  handover: false,
  createdAt: "2026-12-03T00:00:00.000Z",
  time: "2026-12-03T00:00:00.000Z"
};

const onScreen = [recentWa, olderFb, olderWa];
const shortPoll = mergeNewestFirst(onScreen, [recentWa], true);
assert(shortPoll.length === 3, "a short refresh keeps messages already on screen");
assert(shortPoll[0].id === 3, "newest message stays first");
assert(row(shortPoll, 2).channel === "facebook" && row(shortPoll, 2).name === "Ben", "facebook thread stays");
assert(row(shortPoll, 1).channel === "whatsapp", "older whatsapp message stays");
assert(shortPoll.filter((item) => item.id === 3).length === 1, "refresh does not duplicate a message");

const thinFb = {
  id: 4,
  waUser: "psid-9",
  question: "today?",
  answer: "",
  createdAt: "2026-12-04T00:00:00.000Z",
  time: "2026-12-04T00:00:00.000Z"
};
const withFb = mergeNewestFirst(shortPoll, [thinFb], false);
assert(row(withFb, 4).question === "today?", "new facebook question is kept");
assert(row(withFb, 4).name === "Ben" && row(withFb, 4).channel === "facebook", "new facebook message keeps the thread facts");
assert(row(withFb, 4).handover === true, "new facebook message keeps handover");
assert(withFb[0].id === 4, "new facebook message leads the list");

const thinWa = {
  id: 5,
  waUser: "60111",
  question: "confirm",
  answer: "yes",
  createdAt: "2026-12-05T00:00:00.000Z"
};
const withWa = mergeNewestFirst(withFb, [thinWa], false);
assert(row(withWa, 5).channel === "whatsapp" && row(withWa, 5).name === "Aina", "new whatsapp message keeps the thread facts");
assert(row(withWa, 5).question === "confirm", "new whatsapp question is kept");

const renamed = { ...recentWa, name: "Aina Tan", handover: true };
const painted = mergeNewestFirst(withWa, [renamed], true);
assert(row(painted, 3).name === "Aina Tan", "dashboard refresh updates the name");
assert(row(painted, 5).name === "Aina Tan" && row(painted, 5).question === "confirm", "lead facts refresh without wiping the message");
assert(row(painted, 5).handover === true, "handover refresh reaches the open whatsapp thread");
assert(row(painted, 4).name === "Ben" && row(painted, 4).channel === "facebook", "facebook facts stay on a whatsapp refresh");

const inbox = inboxMessages({
  messages: [thinWa, { id: 9, waUser: "psid-9", question: "other" }]
}, "60111");
assert(inbox.length === 1 && inbox[0].id === 5, "inbox load keeps only that customer");
assert(firstSessionKey(painted) === "60111", "the newest thread becomes the open key");
assert(firstSessionKey([]) === "", "an empty refresh has no thread");

console.log("inboxRefresh tests passed");
