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
  fileName?: string | null;
  fileSize?: number | string | null;
  storedFile?: boolean | null;
  status?: string | null;
  error?: string | null;
  contentHash?: string | null;
  documentHash?: string | null;
  version?: number | null;
  effectiveAt?: string | null;
  sectionPath?: string | null;
  chunkIndex?: number | null;
  pipelineVersion?: string | null;
  uploadedBy?: string | null;
  supersededAt?: string | null;
  supersededBy?: string | null;
};

export type KnowledgeStatus = "" | "EXTRACTING" | "FAILED";

export type KnowledgePiece = {
  title: string;
  content: string;
};

export type KnowledgeRecord = {
  id: string;
  documentKey: string;
  title: string;
  source: string;
  content: string;
  parts: number;
  chunkIds: number[];
  pieces: KnowledgePiece[];
  createdAt: string;
  fileName: string;
  fileSize: number | null;
  storedFile: boolean;
  status: KnowledgeStatus;
  error: string;
  version: number | null;
  effectiveAt: string;
  sectionPaths: string[];
  uploadedBy: string;
  documentHash: string;
  superseded: boolean;
};

const MAX_PART = 40;
const BATCH_MS = 6 * 60 * 60 * 1000;
export const KNOWLEDGE_PREVIEW_CHARS = 480;

function textOf(value: string | null | undefined) {
  return (value || "").trim();
}

/** A stored title can already be percent-encoded. Show the characters, and leave the string when it is not valid encoding. */
function decodeDisplay(value: string) {
  if (value.indexOf("%") < 0) return value;
  try {
    return decodeURIComponent(value).trim();
  } catch {
    return value;
  }
}

function statusOf(value: string | null | undefined): KnowledgeStatus {
  const status = textOf(value).toUpperCase();
  if (status === "EXTRACTING" || status === "FAILED") return status;
  return "";
}

function earliestAt(chunks: KnowledgeChunkInput[]) {
  let best = "";
  let bestStamp = 0;
  for (let i = 0; i < chunks.length; i++) {
    const raw = textOf(chunks[i].createdAt);
    const stamp = Date.parse(raw);
    if (!raw || Number.isNaN(stamp)) continue;
    if (!best || stamp < bestStamp) {
      best = raw;
      bestStamp = stamp;
    }
  }
  return best;
}

function fileNameOf(chunks: KnowledgeChunkInput[]) {
  for (let i = 0; i < chunks.length; i++) {
    const name = textOf(chunks[i].fileName);
    if (name) return name;
  }
  return "";
}

function storedFileOf(chunks: KnowledgeChunkInput[]) {
  for (let i = 0; i < chunks.length; i++) {
    if (chunks[i].storedFile === true) return true;
  }
  return false;
}

function fileSizeOf(chunks: KnowledgeChunkInput[]) {
  for (let i = 0; i < chunks.length; i++) {
    const raw = chunks[i].fileSize;
    if (raw == null || raw === "") continue;
    const size = typeof raw === "number" ? raw : Number(raw);
    if (Number.isFinite(size) && size >= 0) return size;
  }
  return null;
}

function mergedState(chunks: KnowledgeChunkInput[]) {
  let failed = false;
  let error = "";
  for (let i = 0; i < chunks.length; i++) {
    const status = statusOf(chunks[i].status);
    if (status === "EXTRACTING") return { status: "EXTRACTING" as KnowledgeStatus, error: "" };
    if (status === "FAILED") {
      failed = true;
      if (!error) error = textOf(chunks[i].error);
    }
  }
  if (failed) return { status: "FAILED" as KnowledgeStatus, error };
  return { status: "" as KnowledgeStatus, error: "" };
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

function savedPieces(chunks: KnowledgeChunkInput[]): KnowledgePiece[] {
  const pieces: KnowledgePiece[] = [];
  for (let i = 0; i < chunks.length; i++) {
    const piece = { title: textOf(chunks[i].title), content: chunkText(chunks[i]) };
    if (piece.title || piece.content) pieces.push(piece);
  }
  return pieces;
}

function displayPieces(pieces: KnowledgePiece[]) {
  const shown: KnowledgePiece[] = [];
  for (let i = 0; i < pieces.length; i++) {
    shown.push({ title: decodeDisplay(pieces[i].title), content: pieces[i].content });
  }
  return shown;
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

function versionOf(chunks: KnowledgeChunkInput[]) {
  let best: number | null = null;
  for (let i = 0; i < chunks.length; i++) {
    const version = chunks[i].version;
    if (typeof version === "number" && version > 0 && (best == null || version > best)) best = version;
  }
  return best;
}

function effectiveOf(chunks: KnowledgeChunkInput[]) {
  for (let i = 0; i < chunks.length; i++) {
    const at = textOf(chunks[i].effectiveAt);
    if (at) return at;
  }
  return "";
}

function sectionPathsOf(chunks: KnowledgeChunkInput[]) {
  const paths: string[] = [];
  for (let i = 0; i < chunks.length; i++) {
    const path = textOf(chunks[i].sectionPath);
    if (path && paths.indexOf(path) < 0) paths.push(path);
  }
  return paths;
}

function firstText(chunks: KnowledgeChunkInput[], pick: (chunk: KnowledgeChunkInput) => string | null | undefined) {
  for (let i = 0; i < chunks.length; i++) {
    const value = textOf(pick(chunks[i]));
    if (value) return value;
  }
  return "";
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
  const state = mergedState(ordered);
  const pendingOnly = ordered.length === 1 && ordered[0].parts === 0 && state.status !== "";
  return {
    id: key || (chunkIds.length ? "chunks-" + chunkIds.join("-") : "knowledge"),
    documentKey: key,
    title: decodeDisplay(readableTitle(ordered)),
    source: decodeDisplay(textOf(ordered[0].source)),
    content: ordered.map(chunkText).filter((text) => text.length > 0).join("\n"),
    parts: pendingOnly ? 0 : ordered.length,
    chunkIds,
    pieces: displayPieces(savedPieces(ordered)),
    createdAt: earliestAt(ordered),
    fileName: decodeDisplay(fileNameOf(ordered)),
    fileSize: fileSizeOf(ordered),
    storedFile: storedFileOf(ordered),
    status: state.status,
    error: state.error,
    version: versionOf(ordered),
    effectiveAt: effectiveOf(ordered),
    sectionPaths: sectionPathsOf(ordered),
    uploadedBy: firstText(ordered, (chunk) => chunk.uploadedBy),
    documentHash: firstText(ordered, (chunk) => chunk.documentHash),
    superseded: ordered.length > 0 && ordered.every((chunk) => !!textOf(chunk.supersededAt))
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
  const state = mergedState([row]);
  const parts = typeof row.parts === "number" && row.parts >= 0 ? row.parts : Math.max(chunkIds.length, 1);
  return {
    id: key || String(row.id || (chunkIds.length ? "chunks-" + chunkIds.join("-") : "knowledge")),
    documentKey: key,
    title: decodeDisplay(textOf(row.documentTitle) || textOf(row.title) || "Knowledge"),
    source: decodeDisplay(textOf(row.source)),
    content: chunkText(row),
    parts,
    chunkIds,
    pieces: displayPieces(savedPieces([row])),
    createdAt: earliestAt([row]),
    fileName: decodeDisplay(fileNameOf([row])),
    fileSize: fileSizeOf([row]),
    storedFile: storedFileOf([row]),
    status: state.status,
    error: state.error,
    version: versionOf([row]),
    effectiveAt: effectiveOf([row]),
    sectionPaths: sectionPathsOf([row]),
    uploadedBy: firstText([row], (chunk) => chunk.uploadedBy),
    documentHash: firstText([row], (chunk) => chunk.documentHash),
    superseded: !!textOf(row.supersededAt)
  };
}

function byDocument(a: KnowledgeRecord, b: KnowledgeRecord) {
  const leftAt = Date.parse(a.createdAt || "");
  const rightAt = Date.parse(b.createdAt || "");
  const leftStamp = Number.isNaN(leftAt) ? 0 : leftAt;
  const rightStamp = Number.isNaN(rightAt) ? 0 : rightAt;
  if (leftStamp && rightStamp && leftStamp !== rightStamp) return rightStamp - leftStamp;
  const left = a.chunkIds[0] || 0;
  const right = b.chunkIds[0] || 0;
  if (left !== right) return left - right;
  if (a.id < b.id) return -1;
  if (a.id > b.id) return 1;
  return 0;
}

/** Actual uploaded filename, or "" for typed notes / starter content with no file. */
export function knowledgeFileName(row: KnowledgeRecord) {
  return row.fileName.trim();
}

/** Table Source column: actual filename first, else the stored source; never blank when either exists. */
export function knowledgeSourceLabel(row: KnowledgeRecord) {
  return row.fileName.trim() || row.source.trim();
}

export function isKnowledgeFile(row: KnowledgeRecord) {
  const source = row.source.trim().toLowerCase();
  if (source !== "" && source !== "manual") return true;
  return row.fileName.trim() !== "";
}

export type KnowledgeKind = "file" | "note" | "starter";

/** Plain category for the table Type column and filter: uploaded file, typed text note, or starter content. */
export function knowledgeKind(row: KnowledgeRecord): KnowledgeKind {
  const source = row.source.trim().toLowerCase();
  const key = row.documentKey.trim().toLowerCase();
  if (source === "onboarding-template" || source.indexOf("starter") >= 0 || key.indexOf("onboarding-template") === 0) return "starter";
  if (row.fileName.trim() !== "" || row.storedFile) return "file";
  if (source === "" || source === "manual") return "note";
  return "file";
}

const SHORT_MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
const LONG_MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const WEEKDAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];

function knowledgeInstant(iso: string): { date: Date; hasTime: boolean } | null {
  const text = (iso || "").trim();
  if (!text) return null;
  const dateOnly = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text);
  if (dateOnly) {
    const year = Number(dateOnly[1]);
    const month = Number(dateOnly[2]);
    const day = Number(dateOnly[3]);
    const date = new Date(year, month - 1, day);
    if (date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day) return null;
    return { date, hasTime: false };
  }
  const slash = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(text);
  if (slash) {
    const month = Number(slash[1]);
    const day = Number(slash[2]);
    const year = Number(slash[3]);
    const date = new Date(year, month - 1, day);
    if (date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day) return null;
    return { date, hasTime: false };
  }
  if (!/\d{1,2}:\d{2}/.test(text)) return null;
  const date = new Date(text);
  if (Number.isNaN(date.getTime())) return null;
  return { date, hasTime: true };
}

function clockLabel(date: Date) {
  let hours = date.getHours();
  const minutes = date.getMinutes();
  const suffix = hours >= 12 ? "PM" : "AM";
  hours = hours % 12;
  if (hours === 0) hours = 12;
  const minuteText = minutes < 10 ? "0" + minutes : String(minutes);
  return hours + ":" + minuteText + " " + suffix;
}

export function formatKnowledgeDate(iso: string) {
  const parsed = knowledgeInstant(iso);
  if (!parsed) return "";
  const date = parsed.date;
  const datePart = date.getDate() + " " + SHORT_MONTHS[date.getMonth()] + " " + date.getFullYear();
  if (!parsed.hasTime) return datePart;
  return datePart + ", " + clockLabel(date);
}

export function formatKnowledgeHover(iso: string) {
  const parsed = knowledgeInstant(iso);
  if (!parsed || !parsed.hasTime) return "";
  const date = parsed.date;
  return WEEKDAYS[date.getDay()] + ", " + LONG_MONTHS[date.getMonth()] + " " + date.getDate() + ", " + date.getFullYear() + " at " + clockLabel(date);
}

export function formatKnowledgeSize(bytes: number | null) {
  if (bytes == null || !Number.isFinite(bytes) || bytes < 0) return "";
  if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)).toFixed(1) + "MB";
  if (bytes >= 1024) return (bytes / 1024).toFixed(1) + "KB";
  return Math.round(bytes) + "B";
}

export function groupKnowledge(raw: KnowledgeChunkInput[] | null | undefined): KnowledgeRecord[] {
  const rows = Array.isArray(raw) ? raw : [];
  if (rows.length > 0 && rows.every((row) => Array.isArray(row.chunkIds))) {
    return rows.map(fromGrouped).sort(byDocument);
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
  records.sort(byDocument);
  return records;
}

function addedMillis(iso: string) {
  const ms = Date.parse(iso || "");
  return Number.isNaN(ms) ? 0 : ms;
}

export function sortKnowledgeByDate(rows: KnowledgeRecord[], order: "asc" | "desc") {
  const dir = order === "asc" ? 1 : -1;
  return rows.slice().sort((a, b) => {
    const delta = addedMillis(a.createdAt) - addedMillis(b.createdAt);
    if (delta !== 0) return delta * dir;
    if (a.id < b.id) return -1;
    if (a.id > b.id) return 1;
    return 0;
  });
}

export function previewKnowledge(content: string) {
  const text = content || "";
  if (text.length <= KNOWLEDGE_PREVIEW_CHARS) return { text, truncated: false };
  let cut = text.lastIndexOf("\n", KNOWLEDGE_PREVIEW_CHARS);
  if (cut < KNOWLEDGE_PREVIEW_CHARS * 0.6) cut = text.lastIndexOf(" ", KNOWLEDGE_PREVIEW_CHARS);
  if (cut < KNOWLEDGE_PREVIEW_CHARS * 0.6) cut = KNOWLEDGE_PREVIEW_CHARS;
  return { text: text.slice(0, cut).trimEnd() + "…", truncated: true };
}
