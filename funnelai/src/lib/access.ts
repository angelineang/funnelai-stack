/**
 * Matches PortalAccessService.superuserAccess.
 * Superuser is only darryllim and angelineang when they also hold the superuser role.
 * A company owner or admin is not a superuser.
 */
export function isSiteSuperuser(roles: readonly string[] | null | undefined, email: string | null | undefined, username: string | null | undefined) {
  if (!roles) return false;
  let holds = false;
  for (let i = 0; i < roles.length; i++) {
    if (String(roles[i]).trim().toLowerCase() === "superuser") holds = true;
  }
  if (!holds) return false;
  const mail = String(email || "").trim().toLowerCase();
  const user = String(username || "").trim().toLowerCase();
  return mail === "darryllim" || mail === "angelineang" || user === "darryllim" || user === "angelineang";
}

/** Same rule from the signed-in session, until a directory payload says otherwise. */
export function sessionSuperuser() {
  try {
    const raw = sessionStorage.getItem("roles");
    const roles = raw ? JSON.parse(raw) : [];
    if (!Array.isArray(roles)) return false;
    return isSiteSuperuser(roles.filter((item) => typeof item === "string"), sessionStorage.getItem("email"), sessionStorage.getItem("username"));
  } catch {
    return false;
  }
}
