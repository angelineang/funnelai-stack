import type { Page } from "./types";

export const nav: { id: Page; key: string; r1: boolean; soon?: boolean }[] = [
  { id: "dashboard", key: "dashboard", r1: true },
  { id: "engine", key: "engine", r1: true },
  { id: "funnel", key: "funnel", r1: true },
  { id: "social", key: "social", r1: true, soon: true },
  { id: "child", key: "child", r1: true },
  { id: "crm", key: "crm", r1: true },
  { id: "intake", key: "intake", r1: true },
  { id: "knowledge", key: "knowledge", r1: true },
  { id: "promoSchedule", key: "promoSchedule", r1: true },
  { id: "campaigns", key: "campaigns", r1: true },
  { id: "calendar", key: "calendar", r1: true },
  { id: "market", key: "market", r1: true, soon: true },
  { id: "analytics", key: "analytics", r1: true },
  { id: "billing", key: "billing", r1: true, soon: true },
  { id: "users", key: "users", r1: true },
  { id: "routing", key: "routing", r1: true },
  { id: "models", key: "models", r1: true },
  { id: "telemetry", key: "telemetry", r1: true }
];
