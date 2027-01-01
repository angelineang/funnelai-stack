import { formatKnowledgeDate, formatKnowledgeHover, formatKnowledgeSize, groupKnowledge, isKnowledgeFile, knowledgeFileName, knowledgeKind, knowledgeSourceLabel, previewKnowledge, sortKnowledgeByDate } from "./groupKnowledge";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

const combined = groupKnowledge([
  { id: 3, title: "Price list (2)", documentKey: "k1", documentTitle: "Price list", source: "prices.txt", content: "second", createdAt: "2026-01-01T00:00:02Z" },
  { id: 2, title: "Price list (1)", documentKey: "k1", documentTitle: "Price list", source: "prices.txt", content: "first", createdAt: "2026-01-01T00:00:01Z" },
  { id: 4, title: "Price list (3)", documentKey: "k1", documentTitle: "Price list", source: "prices.txt", content: "third", createdAt: "2026-01-01T00:00:03Z" },
  { id: 5, title: "Hours", documentKey: "k2", documentTitle: "Hours", source: "manual", content: "Open 10 to 7", createdAt: "2026-01-02T00:00:00Z" }
]);
const price = combined.find((row) => row.id === "k1");
const hours = combined.find((row) => row.id === "k2");
assert(combined.length === 2 && price != null && hours != null, "one row per document key");
assert(price.title === "Price list", "readable document title");
assert(price.content === "first\nsecond\nthird", "chunks joined in part order");
assert(price.pieces.map((piece) => piece.title + "=" + piece.content).join("|") === "Price list (1)=first|Price list (2)=second|Price list (3)=third", "saved chunk title and content stay in part order");
assert(hours.pieces.length === 1 && hours.pieces[0].title === "Hours" && hours.pieces[0].content === "Open 10 to 7", "single save keeps its title and content");
assert(price.parts === 3 && price.chunkIds.join(",") === "2,3,4", "part count and chunk ids");
assert(hours.title === "Hours" && hours.parts === 1 && hours.content === "Open 10 to 7", "single save stays one row");
assert(price.createdAt === "2026-01-01T00:00:01Z" && price.status === "" && price.fileSize === null, "finished file keeps its earliest date and no status");
assert(isKnowledgeFile(price) === true && isKnowledgeFile(hours) === false, "file source is FILE and typed knowledge is TEXT");
assert(combined[0].id === "k2" && combined[1].id === "k1", "newest upload is listed first");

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
assert(legacy[0].title === "Guide" && legacy[0].content === "C\nD" && legacy[0].documentKey === "", "newer legacy batch is listed first and the part suffix is dropped");
assert(legacy[1].title === "Guide" && legacy[1].content === "A\nB", "older legacy batch follows");
assert(legacy[1].id === "chunks-1-2" && legacy[1].chunkIds.join(",") === "1,2", "legacy delete ids");

const namedPart = groupKnowledge([{ id: 1, title: "Note (1)", source: "manual", content: "Only" }]);
assert(namedPart.length === 1 && namedPart[0].title === "Note (1)", "a real title that ends in (1) stays");

const year = groupKnowledge([{ id: 1, title: "Annual report (2024)", source: "manual", content: "Year" }]);
assert(year.length === 1 && year[0].title === "Annual report (2024)", "a year in the title is not a part index");

const twins = groupKnowledge([
  { id: 1, title: "Hours", source: "manual", content: "A", createdAt: "2026-01-01T00:00:00Z" },
  { id: 2, title: "Hours", source: "manual", content: "B", createdAt: "2026-01-01T00:00:01Z" }
]);
assert(twins.length === 2 && twins[0].title === "Hours" && twins[0].content === "B" && twins[1].content === "A", "newer identical title is listed first");

const interleaved = groupKnowledge([
  { id: 1, title: "Guide (1)", source: "manual", content: "A1", createdAt: "2026-01-01T00:00:00Z" },
  { id: 2, title: "Guide (1)", source: "manual", content: "B1", createdAt: "2026-01-01T00:00:01Z" },
  { id: 3, title: "Guide (2)", source: "manual", content: "A2", createdAt: "2026-01-01T00:00:02Z" },
  { id: 4, title: "Guide (2)", source: "manual", content: "B2", createdAt: "2026-01-01T00:00:03Z" }
]);
assert(interleaved.length === 2, "interleaved legacy parts stay with their own save");
assert(interleaved[0].content === "B1\nB2" && interleaved[1].content === "A1\nA2", "newer open part sequence is listed first");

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

const sized = groupKnowledge([
  { id: 1, title: "Menu (1)", documentKey: "f", documentTitle: "Treatment menu Q4 2026", source: "Aftercare_booklet_2026.pdf", fileName: "Aftercare_booklet_2026.pdf", fileSize: Math.round(2.3 * 1024 * 1024), content: "A", createdAt: "2026-11-30T04:00:00Z" },
  { id: 2, title: "Menu (2)", documentKey: "f", documentTitle: "Treatment menu Q4 2026", source: "Aftercare_booklet_2026.pdf", fileName: "Aftercare_booklet_2026.pdf", fileSize: Math.round(2.3 * 1024 * 1024), content: "B", createdAt: "2026-11-30T04:00:01Z" }
]);
assert(sized.length === 1 && sized[0].title === "Treatment menu Q4 2026" && sized[0].parts === 2, "uploaded file stays one document");
assert(sized[0].fileName === "Aftercare_booklet_2026.pdf" && sized[0].status === "" && formatKnowledgeSize(sized[0].fileSize) === "2.3MB", "file name and size come from the upload");
assert(sized[0].storedFile === false, "an older upload without a stored file stays unmarked");
const kept = groupKnowledge([
  { id: 3, title: "Menu (1)", documentKey: "kept", documentTitle: "Treatment menu Q4 2026", source: "Aftercare_booklet_2026.pdf", fileName: "Aftercare_booklet_2026.pdf", storedFile: true, content: "A" }
]);
assert(kept[0].storedFile === true, "a stored original file is marked for download");

const addedOn = new Date(2026, 10, 30, 15, 0, 0);
const failedOn = new Date(2026, 10, 29, 9, 0, 0);
const open = groupKnowledge([
  {
    id: "extracting-1",
    documentKey: "extracting-1",
    documentTitle: "Aftercare booklet.pdf",
    source: "Aftercare_booklet_2026.pdf",
    fileName: "Aftercare_booklet_2026.pdf",
    fileSize: Math.round(2.3 * 1024 * 1024),
    status: "EXTRACTING",
    content: "",
    parts: 0,
    createdAt: addedOn.toISOString()
  },
  {
    id: "failed-1",
    documentKey: "failed-1",
    documentTitle: "Blurry scan.pdf",
    source: "scan.pdf",
    fileName: "scan.pdf",
    fileSize: Math.round(869.1 * 1024),
    status: "FAILED",
    error: "That file could not be read. Use a text PDF, Word file, or a clear photo.",
    content: "",
    parts: 0,
    createdAt: failedOn.toISOString()
  }
]);
assert(open.length === 2 && open[0].status === "EXTRACTING" && open[1].status === "FAILED", "open uploads list the newer date first");
assert(open[1].parts === 0 && open[1].chunkIds.length === 0 && open[1].content === "", "a failed upload has no chunk body");
assert(open[1].error === "That file could not be read. Use a text PDF, Word file, or a clear photo.", "the server error is kept");
assert(formatKnowledgeSize(open[1].fileSize) === "869.1KB" && formatKnowledgeDate(open[1].createdAt) === "29 Nov 2026, 9:00 AM", "failed file size and date");
assert(formatKnowledgeDate(open[0].createdAt) === "30 Nov 2026, 3:00 PM" && open[0].error === "", "extracting has no error line");
assert(formatKnowledgeDate("") === "" && formatKnowledgeSize(null) === "" && formatKnowledgeSize(-1) === "", "missing date and size stay blank");
assert(formatKnowledgeDate("2026-12-04") === "4 Dec 2026" && formatKnowledgeHover("2026-12-04") === "", "a date with no stored clock does not invent a time");
const trained = new Date(2026, 11, 4, 15, 32, 0);
assert(formatKnowledgeDate(trained.toISOString()) === "4 Dec 2026, 3:32 PM", "stored clock is shown beside the date");
assert(formatKnowledgeHover(trained.toISOString()) === "Friday, December 4, 2026 at 3:32 PM", "hover uses the full date and time");

const encoded = groupKnowledge([
  { id: 2, title: "Facial%20price%20list.pdf (2)", documentKey: "enc", documentTitle: "Facial%20price%20list.pdf", source: "Facial%20price%20list.pdf", fileName: "Facial%20price%20list.pdf", content: "B", createdAt: "2026-02-01T00:00:02Z" },
  { id: 1, title: "Facial%20price%20list.pdf (1)", documentKey: "enc", documentTitle: "Facial%20price%20list.pdf", source: "Facial%20price%20list.pdf", fileName: "Facial%20price%20list.pdf", content: "A", createdAt: "2026-02-01T00:00:01Z" }
]);
assert(encoded.length === 1 && encoded[0].documentKey === "enc" && encoded[0].parts === 2 && encoded[0].chunkIds.join(",") === "1,2", "decoding a title does not change grouping");
assert(encoded[0].title === "Facial price list.pdf", "percent-encoded spaces in a title show as spaces");
assert(encoded[0].fileName === "Facial price list.pdf" && encoded[0].source === "Facial price list.pdf", "percent-encoded file name shows as spaces");
assert(encoded[0].pieces.map((piece) => piece.title).join("|") === "Facial price list.pdf (1)|Facial price list.pdf (2)", "chunk titles decode spaces and keep the part mark");
assert(encoded[0].content === "A\nB", "decoding a title leaves the stored text alone");

const literalPercent = groupKnowledge([{ id: 1, title: "50% off", documentKey: "pct", documentTitle: "50% off", source: "manual", content: "Sale" }]);
assert(literalPercent.length === 1 && literalPercent[0].title === "50% off", "a title that is not URL-encoded keeps its percent sign");

const otherEncoded = groupKnowledge([{ id: 1, title: "caf%C3%A9%20menu.pdf", documentKey: "cafe", documentTitle: "caf%C3%A9%20menu.pdf", source: "manual", content: "Coffee" }]);
assert(otherEncoded[0].title === "café menu.pdf", "other percent-encoded characters decode with the spaces");

const newest = sortKnowledgeByDate(combined, "desc");
assert(newest[0].id === "k2" && newest[1].id === "k1", "newest first puts the later save above the earlier one");
const oldest = sortKnowledgeByDate(newest, "asc");
assert(oldest[0].id === "k1" && oldest[1].id === "k2", "oldest first restores date order");
assert(combined[0].id === "k2", "date sort does not reorder the grouped list");

const starter = groupKnowledge([{ id: 1, title: "Getting started", documentKey: "tpl", documentTitle: "Getting started", source: "onboarding-template", content: "Starter" }]);
assert(knowledgeKind(starter[0]) === "starter", "starter content filters as starter, not file");
assert(knowledgeFileName(starter[0]) === "" && knowledgeSourceLabel(starter[0]) === "onboarding-template", "starter content shows its source, no invented filename");
const uploaded = groupKnowledge([{ id: 1, title: "Prices", documentKey: "up", documentTitle: "Prices", source: "upload", fileName: "price list.pdf", content: "RM100" }]);
assert(knowledgeFileName(uploaded[0]) === "price list.pdf" && knowledgeSourceLabel(uploaded[0]) === "price list.pdf", "uploaded file shows actual filename in source column");
const typed = groupKnowledge([{ id: 1, title: "Note", documentKey: "nt", documentTitle: "Note", source: "manual", content: "Typed" }]);
assert(knowledgeSourceLabel(typed[0]) === "manual", "typed note source is not blank");


const kindRows = groupKnowledge([
  { id: 1, title: "Prices", documentKey: "kf", source: "ant core.pdf", fileName: "ant core.pdf", fileSize: 278300, version: 1, content: "x" },
  { id: 2, title: "Hours", documentKey: "kn", source: "manual", content: "y" }
]);
const kf = kindRows.find((r) => r.id === "kf");
const kn = kindRows.find((r) => r.id === "kn");
assert(kf != null && knowledgeKind(kf) === "file", "uploaded pdf filters as file");
assert(kn != null && knowledgeKind(kn) === "note", "typed note filters as text note");

console.log("groupKnowledge tests passed");
