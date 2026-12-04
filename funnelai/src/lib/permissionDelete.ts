/** Matches AdminDirectoryService. The one Antcore superuser permission. */
export const SUPERUSER_PERMISSION_CODE = "superuser";
export const SUPERUSER_PERMISSION_NAME = "Superuser";
export const SUPERUSER_PERMISSION_KEPT = "The Antcore superuser permission cannot be deleted.";
export const SUPERUSER_PERMISSION_WAS_KEPT = "The Antcore superuser permission was kept.";

export function isSuperuserPermission(code: string | null | undefined) {
  return String(code || "").trim().toLowerCase() === SUPERUSER_PERMISSION_CODE;
}

/** Other permissions are deleted. The Antcore superuser permission is left out. */
export function permissionRowsToDelete<T extends { code?: string }>(rows: readonly T[]) {
  const out: T[] = [];
  for (let i = 0; i < rows.length; i++) {
    if (!isSuperuserPermission(rows[i].code)) out.push(rows[i]);
  }
  return out;
}

/**
 * Only the superuser permission: delete nothing and show the refusal.
 * A mix: delete the others and say the superuser permission was kept.
 */
export function permissionDeleteNotice<T extends { code?: string }>(rows: readonly T[]) {
  const removing = permissionRowsToDelete(rows);
  const kept = removing.length !== rows.length;
  if (!removing.length && kept) {
    return { error: SUPERUSER_PERMISSION_KEPT, note: "" };
  }
  if (kept) {
    return { error: "", note: SUPERUSER_PERMISSION_WAS_KEPT };
  }
  return { error: "", note: "" };
}
