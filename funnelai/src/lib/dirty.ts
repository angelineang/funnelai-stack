/**
 * Dirty-save rule (Angeline): Save/Add/Confirm stays disabled until the form
 * is BOTH valid and changed from its saved/initial snapshot. Reverting every
 * field back to the snapshot re-disables it. While a submit is in flight
 * (busy/loading) it is always disabled, so double submits cannot happen.
 */

export function stableStringify(value: any): string {
  if (value === null || value === undefined) return "";
  if (Array.isArray(value)) return "[" + value.map(stableStringify).join(",") + "]";
  if (typeof value === "object") {
    return "{" + Object.keys(value).sort()
      .map((k) => JSON.stringify(k) + ":" + stableStringify(value[k])).join(",") + "}";
  }
  if (typeof value === "string") return JSON.stringify(value.trim());
  return JSON.stringify(value);
}

/** True when current differs from the saved snapshot (strings compared trimmed). */
export function isDirty(initial: any, current: any): boolean {
  return stableStringify(initial) !== stableStringify(current);
}

/**
 * For create/add forms there is no saved snapshot: "changed" means the user
 * has entered something beyond the blank initial form.
 */
export function canSubmit(opts: {
  busy?: boolean | string;
  dirty: boolean;
  valid: boolean;
}): boolean {
  if (opts.busy) return false;
  return !!opts.dirty && !!opts.valid;
}

/** Convenience: disabled prop for a save/add/confirm button. */
export function submitDisabled(opts: {
  busy?: boolean | string;
  dirty: boolean;
  valid: boolean;
}): boolean {
  return !canSubmit(opts);
}
