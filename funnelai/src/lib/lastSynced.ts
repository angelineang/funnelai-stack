// Plain last-sync label in Malaysia time: "Last synced 9:42 PM" today,
// with the date when it is not today. Never invents a time: empty or
// invalid input returns "" so callers can show an honest fallback.
export function lastSyncedLabel(
  value: unknown,
  t: Record<string, string>,
  key = "lastSyncedAtPlain",
  fallback = "Last synced {time}"
) {
  if (value == null || String(value).trim() === "") return "";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) return "";
  const zone = "Asia/Kuala_Lumpur";
  const dayKey = (d: Date) => new Intl.DateTimeFormat("en-CA", {
    timeZone: zone, year: "numeric", month: "2-digit", day: "2-digit"
  }).format(d);
  const time = new Intl.DateTimeFormat("en-MY", {
    timeZone: zone, hour: "numeric", minute: "2-digit", hour12: true
  }).format(date);
  const when = dayKey(date) === dayKey(new Date())
    ? time
    : new Intl.DateTimeFormat("en-MY", {
        timeZone: zone, day: "numeric", month: "short"
      }).format(date) + ", " + time;
  return (t[key] || fallback).replace("{time}", when);
}
