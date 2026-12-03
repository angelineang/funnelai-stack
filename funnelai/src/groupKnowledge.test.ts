import { groupKnowledge, previewKnowledge } from "./groupKnowledge";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

const combined = groupKnowledge([
  { id: 3, title: "Price list (2)", documentKey: "k1", documentTitle: "Price list", source: "prices.txt", content: "second", createdAt: "2026-01-01T00:00:02Z" },
  { id: 2, title: "Price list (1)", documentKey: "k1", documentTitle: "Price list", source: "prices.txt", content: "first", createdAt: "2026-01-01T00:00:01Z" },
  { id: 4, title: "Price list (3)", documentKey: "k1", documentTitle: "Price list", source: "prices.txt", content: "third", createdAt: "2026-01-01T00:00:03Z" },
  { id: 5, title: "Hours", documentKey: "k2", documentTitle: "Hours", source: "manual", content: "Open 10 to 7", createdAt: "2026-01-02T00:00:00Z" }
]);
assert(combined.length === 2, "one row per document key");
assert(combined[0].id === "k1" && combined[0].title === "Price list", "readable document title");
assert(combined[0].content === "first\nsecond\nthird", "chunks joined in part order");
assert(combined[0].parts === 3 && combined[0].chunkIds.join(",") === "2,3,4", "part count and chunk ids");
assert(combined[1].title === "Hours" && combined[1].parts === 1 && combined[1].content === "Open 10 to 7", "single save stays one row");

const sameTitle = groupKnowledge([
  { id: 1, title: "Hours", documentKey: "a", documentTitle: "Hours", source: "manual", content: "Open 10" },
  { id: 2, title: "Hours", documentKey: "b", documentTitle: "Hours", source: "manual", content: "Open 11" }
]);
assert(sameTitle.length === 2 && sameTitle[0].content === "Open 10" && sameTitle[1].content === "Open 11", "same title with different keys stays separate");

const legacy = groupKnowledge([
  { id: 1, title: "Guide (1)", source: "manual", content: "A", createdAt: "2026-01-01T00:00:00Z" },
  { id: 2, title: "Guide (2)", source: "manual", content: "B", createdAt: "2026-01-01T00:00:02Z" },
  { id: 3, title: "Guide (1)", source: "manual", content: "C", createdAt: "2026-01-01T00:10:00Z" },
  { id: 4, title: "Guide (2)", source: "manual", content: "D", createdAt: "2026-01-01T00:10:02Z" }
]);
assert(legacy.length === 2, "legacy batches stay separate");
assert(legacy[0].title === "Guide" && legacy[0].content === "A\nB" && legacy[0].documentKey === "", "legacy title drops the part suffix");
assert(legacy[1].title === "Guide" && legacy[1].content === "C\nD", "second legacy batch");
assert(legacy[0].id === "chunks-1-2" && legacy[0].chunkIds.join(",") === "1,2", "legacy delete ids");

const namedPart = groupKnowledge([{ id: 1, title: "Note (1)", source: "manual", content: "Only" }]);
assert(namedPart.length === 1 && namedPart[0].title === "Note (1)", "a real title that ends in (1) stays");

const year = groupKnowledge([{ id: 1, title: "Annual report (2024)", source: "manual", content: "Year" }]);
assert(year.length === 1 && year[0].title === "Annual report (2024)", "a year in the title is not a part index");

const twins = groupKnowledge([
  { id: 1, title: "Hours", source: "manual", content: "A", createdAt: "2026-01-01T00:00:00Z" },
  { id: 2, title: "Hours", source: "manual", content: "B", createdAt: "2026-01-01T00:00:01Z" }
]);
assert(twins.length === 2 && twins[0].title === "Hours" && twins[1].content === "B", "identical titles without a part suffix stay separate");

const interleaved = groupKnowledge([
  { id: 1, title: "Guide (1)", source: "manual", content: "A1", createdAt: "2026-01-01T00:00:00Z" },
  { id: 2, title: "Guide (1)", source: "manual", content: "B1", createdAt: "2026-01-01T00:00:01Z" },
  { id: 3, title: "Guide (2)", source: "manual", content: "A2", createdAt: "2026-01-01T00:00:02Z" },
  { id: 4, title: "Guide (2)", source: "manual", content: "B2", createdAt: "2026-01-01T00:00:03Z" }
]);
assert(interleaved.length === 2, "interleaved legacy parts stay with their own save");
assert(interleaved[0].content === "A1\nA2" && interleaved[1].content === "B1\nB2", "oldest open part sequence wins");

const custom = groupKnowledge([
  { id: 1, title: "menu.pdf (1)", documentKey: "f", documentTitle: "Lunch menu", source: "menu.pdf", content: "Pasta" },
  { id: 2, title: "menu.pdf (2)", documentKey: "f", documentTitle: "Lunch menu", source: "menu.pdf", content: "Rice" }
]);
assert(custom.length === 1 && custom[0].title === "Lunch menu" && custom[0].content === "Pasta\nRice" && custom[0].source === "menu.pdf", "typed title wins over the file part title");

const snippets = groupKnowledge([
  { id: 1, title: "Guide (1)", documentKey: "k", documentTitle: "Guide", source: "manual", snippet: "Hello" },
  { id: 2, title: "Guide (2)", documentKey: "k", documentTitle: "Guide", source: "manual", snippet: "World" }
]);
assert(snippets[0].content === "Hello\nWorld", "snippet is used only when full content is missing");

const passed = groupKnowledge([{ id: "k", documentKey: "k", title: "Lunch menu", content: "Pasta\nRice", parts: 2, chunkIds: [1, 2], source: "menu.pdf" }]);
assert(passed.length === 1 && passed[0].content === "Pasta\nRice" && passed[0].chunkIds.join(",") === "1,2", "already grouped rows stay one record");

assert(groupKnowledge([]).length === 0 && groupKnowledge(null).length === 0, "empty list");

const preview = previewKnowledge("word ".repeat(200));
assert(preview.truncated && preview.text.endsWith("…") && preview.text.length < 200 * 5, "long text previews without dropping the source string");
assert(previewKnowledge("Short note").text === "Short note" && previewKnowledge("Short note").truncated === false, "short text stays whole");

console.log("groupKnowledge tests passed");
