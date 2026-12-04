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

/** Darryl Lim and Angeline Ang. Whole value only. Case does not matter. */
export function websiteOwnerLogin(login: string | null | undefined) {
  const key = String(login || "").trim().toLowerCase();
  return key === "darryllim" || key === "angelineang";
}

/**
 * Matches PortalAccessService.refusesUserDelete.
 * A superuser may delete every other user, including another company's only owner.
 * The two website owners and the signed-in user stay.
 * A company owner or admin may not delete their company's last owner.
 */
export function refusesUserDelete(superuser: boolean, websiteOwner: boolean, signedInUser: boolean, lastOwner: boolean) {
  if (websiteOwner || signedInUser) return true;
  if (superuser) return false;
  return lastOwner;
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
