import { canSubmit, isDirty, submitDisabled } from "./lib/dirty";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

// No change -> not dirty, save disabled.
assert(!isDirty({ open: "09:00", closed: false }, { open: "09:00", closed: false }), "unchanged not dirty");
assert(submitDisabled({ dirty: false, valid: true }), "no dirty = disabled");
// Change -> dirty, save enabled when valid.
assert(isDirty({ open: "09:00" }, { open: "10:00" }), "changed dirty");
assert(canSubmit({ dirty: true, valid: true }), "dirty+valid enabled");
// Revert -> re-disabled.
const saved = { name: "Facial", mins: 60 };
assert(isDirty(saved, { name: "Facial X", mins: 60 }), "edit dirty");
assert(!isDirty(saved, { name: "Facial", mins: 60 }), "revert re-disables");
// Invalid blocks even when dirty.
assert(submitDisabled({ dirty: true, valid: false }), "invalid disabled");
// Busy/loading blocks double submit even when dirty+valid.
assert(submitDisabled({ busy: true, dirty: true, valid: true }), "busy disabled");
assert(submitDisabled({ busy: "save", dirty: true, valid: true }), "busy key disabled");
// Trim + key order do not count as changes; nested/array changes do.
assert(!isDirty({ a: " x ", b: 1 }, { b: 1, a: "x" }), "trim/order not dirty");
assert(isDirty({ days: [{ open: "09:00" }] }, { days: [{ open: "08:00" }] }), "nested dirty");
assert(!isDirty({ days: [{ open: "09:00" }] }, { days: [{ open: "09:00" }] }), "nested same");
// Create form: blank initial, typing = dirty.
assert(!isDirty({ name: "" }, { name: "" }), "blank create not dirty");
assert(isDirty({ name: "" }, { name: "New" }), "typed create dirty");

console.log("dirty tests passed");
