export type KnowledgeChunkInput = {
  id?: number | string | null;
  title?: string | null;
  documentKey?: string | null;
  documentTitle?: string | null;
  source?: string | null;
  content?: string | null;
  snippet?: string | null;
  createdAt?: string | null;
  chunkIds?: Array<number | string> | null;
  parts?: number | null;
};

export type KnowledgeRecord = {
  id: string;
  documentKey: string;
  title: string;
  source: string;
  content: string;
  parts: number;
  chunkIds: number[];
};

const MAX_PART = 40;
const BATCH_MS = 6 * 60 * 60 * 1000;
export const KNOWLEDGE_PREVIEW_CHARS = 480;

function textOf(value: string | null | undefined) {
  return (value || "").trim();
}

function chunkId(chunk: KnowledgeChunkInput) {
  const id = Number(chunk.id);
  return Number.isFinite(id) && id > 0 ? id : 0;
}

function partOf(title: string) {
  const match = /^(.*) \((\d+)\)$/.exec(title);
  if (!match) return { base: title, part: null as number | null };
  const part = Number(match[2]);
  if (!Number.isFinite(part) || part < 1 || part > MAX_PART) {
    return { base: title, part: null as number | null };
  }
  return { base: match[1], part };
}

function chunkText(chunk: KnowledgeChunkInput) {
  const content = textOf(chunk.content);
  if (content) return content;
  return textOf(chunk.snippet);
}

function readableTitle(chunks: KnowledgeChunkInput[]) {
  for (let i = 0; i < chunks.length; i++) {
    const titled = textOf(chunks[i].documentTitle);
    if (titled) return titled;
  }
  if (chunks.length === 1) return textOf(chunks[0].title) || "Knowledge";
  const parsed = chunks.map((chunk) => partOf(textOf(chunk.title)));
  const base = parsed[0].base;
  const sequential = parsed.every((item, index) => item.part === index + 1 && item.base === base);
  if (sequential && textOf(base)) return textOf(base);
  return textOf(chunks[0].title) || "Knowledge";
}

function toRecord(chunks: KnowledgeChunkInput[], documentKey: string): KnowledgeRecord {
  const ordered = chunks.slice().sort((a, b) => {
    const left = partOf(textOf(a.title)).part || 0;
    const right = partOf(textOf(b.title)).part || 0;
    if (left !== right) return left - right;
    return chunkId(a) - chunkId(b);
  });
  const chunkIds = ordered.map(chunkId).filter((id) => id > 0);
  const key = textOf(documentKey);
  return {
    id: key || (chunkIds.length ? "chunks-" + chunkIds.join("-") : "knowledge"),
    documentKey: key,
    title: readableTitle(ordered),
    source: textOf(ordered[0].source),
    content: ordered.map(chunkText).filter((text) => text.length > 0).join("\n"),
    parts: ordered.length,
    chunkIds
  };
}

function closeEnough(stamp: number, lastAt: number) {
  if (!stamp || !lastAt) return true;
  return stamp >= lastAt - 1000 && stamp - lastAt <= BATCH_MS;
}

function groupLoose(chunks: KnowledgeChunkInput[]) {
  type Open = { base: string; source: string; next: number; lastAt: number; chunks: KnowledgeChunkInput[] };
  const open: Open[] = [];
  const groups: KnowledgeChunkInput[][] = [];
  for (let n = 0; n < chunks.length; n++) {
    const chunk = chunks[n];
    const parsed = partOf(textOf(chunk.title));
    const source = textOf(chunk.source);
    const at = Date.parse(chunk.createdAt || "");
    const stamp = Number.isNaN(at) ? 0 : at;
    if (parsed.part != null && parsed.part > 1) {
      let match = -1;
      for (let i = 0; i < open.length; i++) {
        const group = open[i];
        if (group.base === parsed.base && group.source === source && group.next === parsed.part && closeEnough(stamp, group.lastAt)) {
          match = i;
          break;
        }
      }
      if (match >= 0) {
        open[match].chunks.push(chunk);
        open[match].next = parsed.part + 1;
        if (stamp) open[match].lastAt = stamp;
        continue;
      }
    }
    const started: Open = {
      base: parsed.base,
      source,
      next: parsed.part == null ? 0 : parsed.part + 1,
      lastAt: stamp,
      chunks: [chunk]
    };
    if (parsed.part == null) groups.push(started.chunks);
    else open.push(started);
  }
  for (let i = 0; i < open.length; i++) groups.push(open[i].chunks);
  return groups;
}

function fromGrouped(row: KnowledgeChunkInput): KnowledgeRecord {
  const chunkIds = (row.chunkIds || []).map((id) => Number(id)).filter((id) => Number.isFinite(id) && id > 0);
  const key = textOf(row.documentKey);
  const parts = typeof row.parts === "number" && row.parts > 0 ? row.parts : Math.max(chunkIds.length, 1);
  return {
    id: key || String(row.id || (chunkIds.length ? "chunks-" + chunkIds.join("-") : "knowledge")),
    documentKey: key,
    title: textOf(row.documentTitle) || textOf(row.title) || "Knowledge",
    source: textOf(row.source),
    content: chunkText(row),
    parts,
    chunkIds
  };
}

function byFirstChunk(a: KnowledgeRecord, b: KnowledgeRecord) {
  const left = a.chunkIds[0] || 0;
  const right = b.chunkIds[0] || 0;
  if (left !== right) return left - right;
  if (a.id < b.id) return -1;
  if (a.id > b.id) return 1;
  return 0;
}

export function groupKnowledge(raw: KnowledgeChunkInput[] | null | undefined): KnowledgeRecord[] {
  const rows = Array.isArray(raw) ? raw : [];
  if (rows.length > 0 && rows.every((row) => Array.isArray(row.chunkIds))) {
    return rows.map(fromGrouped).sort(byFirstChunk);
  }
  const sorted = rows.slice().sort((a, b) => chunkId(a) - chunkId(b));
  const keyed: KnowledgeChunkInput[][] = [];
  const keyIndex = new Map<string, number>();
  const loose: KnowledgeChunkInput[] = [];
  for (let i = 0; i < sorted.length; i++) {
    const chunk = sorted[i];
    const key = textOf(chunk.documentKey);
    if (!key) {
      loose.push(chunk);
      continue;
    }
    const existing = keyIndex.get(key);
    if (existing == null) {
      keyIndex.set(key, keyed.length);
      keyed.push([chunk]);
    } else {
      keyed[existing].push(chunk);
    }
  }
  const records = keyed.map((chunks) => toRecord(chunks, textOf(chunks[0].documentKey)));
  const looseGroups = groupLoose(loose);
  for (let i = 0; i < looseGroups.length; i++) records.push(toRecord(looseGroups[i], ""));
  records.sort(byFirstChunk);
  return records;
}

export function previewKnowledge(content: string) {
  const text = content || "";
  if (text.length <= KNOWLEDGE_PREVIEW_CHARS) return { text, truncated: false };
  let cut = text.lastIndexOf("\n", KNOWLEDGE_PREVIEW_CHARS);
  if (cut < KNOWLEDGE_PREVIEW_CHARS * 0.6) cut = text.lastIndexOf(" ", KNOWLEDGE_PREVIEW_CHARS);
  if (cut < KNOWLEDGE_PREVIEW_CHARS * 0.6) cut = KNOWLEDGE_PREVIEW_CHARS;
  return { text: text.slice(0, cut).trimEnd() + "…", truncated: true };
}
