export function recordCountText(shown: number, total: number) {
  if (shown === total) return total + " records";
  return shown + " of " + total + " records";
}
