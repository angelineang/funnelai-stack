import { api } from "./api";

export const MAX_LOGO_BYTES = 3 * 1024 * 1024;

export const LOGO_ACCEPT = "image/png,image/jpeg,image/webp,image/gif,.png,.jpg,.jpeg,.webp,.gif";

export function logoProblem(file: File | null) {
  if (!file) return "";
  const name = file.name.toLowerCase();
  const extOk = /\.(png|jpe?g|webp|gif)$/.test(name);
  const typeOk = file.type === "" || file.type === "image/png" || file.type === "image/jpeg" || file.type === "image/webp" || file.type === "image/gif";
  if (!extOk && !typeOk) return "Use a PNG, JPG, WEBP, or GIF logo.";
  if (file.size > MAX_LOGO_BYTES) return "Logo must be 3MB or smaller.";
  return "";
}

/** Stores a logo on the company and returns a cache-busted sidebar URL. */
export async function uploadCompanyLogo(file: File, company: string) {
  const problem = logoProblem(file);
  if (problem) throw new Error(problem);
  if (file.size > MAX_LOGO_BYTES) throw new Error("Logo must be 3MB or smaller.");
  const data = new FormData();
  data.append("file", file);
  if (company) data.append("company", company);
  const body = await api("/api/auth/logo", { method: "POST", body: data });
  const path = typeof body.logo === "string" && body.logo
    ? body.logo
    : "/api/auth/logo/" + encodeURIComponent(company);
  return path + (path.indexOf("?") >= 0 ? "&" : "?") + "v=" + Date.now();
}
