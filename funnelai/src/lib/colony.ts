import type { Colony } from "./types";

export function colonyCode(value: unknown, companyCode?: string | null): Colony {
  const raw = typeof value === "string" ? value.trim().toLowerCase() : "";
  if (raw === "sprout" || raw === "grove" || raw === "canopy") return raw;
  if ((companyCode || "").trim().toLowerCase() === "antcore") return "grove";
  return "sprout";
}

export function colonyTitleKey(code: Colony) {
  if (code === "grove") return "colonyGrove";
  if (code === "canopy") return "colonyCanopy";
  return "colonySprout";
}

export function colonyPlan(t: Record<string, string>, value: string) {
  const code = colonyCode(value);
  const key = colonyTitleKey(code);
  return {
    code,
    title: t[key],
    audience: t[key + "For"],
    tag: code === "grove" ? t.colonyGroveTag : "",
    points: [1, 2, 3, 4].map((n) => t[key + n])
  };
}
