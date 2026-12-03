export function fieldKey(parts: Array<string | number | boolean | null | undefined>) {
  return parts.map((part) => (part == null ? "" : String(part))).join("\n");
}
