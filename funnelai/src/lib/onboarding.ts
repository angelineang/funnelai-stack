/** Pure helpers for the six-step onboarding wizard (unit-tested). */

export const ONBOARDING_STEPS = [1, 2, 3, 4, 5, 6] as const;

export type StepStatus = "done" | "skipped" | "current" | "todo";

export function stepStatus(
  step: number,
  currentStep: number,
  doneSteps: number[],
  skippedSteps: number[]
): StepStatus {
  if (doneSteps.indexOf(step) >= 0) return "done";
  if (step === currentStep) return "current";
  if (skippedSteps.indexOf(step) >= 0) return "skipped";
  return "todo";
}

/** Which wizard step fixes a health blocker/warning code. */
export function stepForHealthCode(code: string): number {
  switch (code) {
    case "profile":
      return 1;
    case "channel":
      return 2;
    case "knowledge":
      return 3;
    case "contacts":
      return 4;
    case "waba":
    case "facebookPage":
    case "facebookScopes":
    case "instagramScopes":
      return 2;
    case "knowledgeTemplateOnly":
    case "knowledgeFailed":
      return 3;
    case "calendar":
    case "googleCalendar":
    case "googleCalendarError":
    case "teamConfirm":
      return 5;
    default:
      return 6;
  }
}

/** Go-live done, or health/completion at 100%: setup is finished. */
export function isSetupComplete(state: any): boolean {
  if (!state) return false;
  return state.completed === true || completionPercent(state) >= 100;
}

/**
 * Sidebar Setup wizard entry: hidden once setup is complete (route stays
 * accessible and Settings & Billing can reopen it). Unknown state keeps it
 * visible so a failed fetch never strands a new business.
 */
export function showSetupInSidebar(state: any): boolean {
  return !isSetupComplete(state);
}

/** Dashboard setup banner shows until go-live completes, unless dismissed. */
export function showSetupBanner(
  state: { completed?: boolean } | null | undefined,
  dismissed?: boolean
): boolean {
  return !!state && state.completed !== true && !dismissed;
}

/** One-time "setup complete" dashboard banner, until dismissed. */
export function showSetupCompleteBanner(state: any, dismissed?: boolean): boolean {
  return isSetupComplete(state) && !dismissed;
}

/** Per-company dismissal keys (localStorage), separate for each banner. */
export function setupBannerDismissKey(company: string, complete: boolean): string {
  return "antcore:setup-banner-dismissed:" + (complete ? "complete" : "progress") + ":" + company;
}

export function clampStep(step: number): number {
  if (!Number.isFinite(step) || step < 1) return 1;
  return step > 6 ? 6 : Math.floor(step);
}

export type HealthCheck = {
  code: string;
  status: "ok" | "blocker" | "warning";
  step: number;
  fixPage: string;
  detail?: string;
};

/** Exact page that fixes a health code (mirrors the backend checks). */
export function fixPageForHealthCode(code: string): string {
  switch (code) {
    case "knowledge":
    case "knowledgeTemplateOnly":
    case "knowledgeFailed":
      return "knowledge";
    case "contacts":
      return "crm";
    case "calendar":
    case "googleCalendar":
    case "googleCalendarError":
    case "teamConfirm":
      return "calendar";
    case "billing":
    case "stripeNotConfigured":
    case "stripePrices":
      return "billing";
    case "facebookPage":
    case "facebookScopes":
    case "instagramScopes":
      return "dashboard";
    case "dashboard":
      return "dashboard";
    default:
      return "onboarding";
  }
}

/**
 * Single highest-priority next action: first blocker, else first warning,
 * else go-live/dashboard. Backend sends nextAction; this is the fallback
 * for older payloads and is unit-tested to match the backend order.
 */
export function pickNextAction(
  checks: HealthCheck[] | null | undefined,
  completed?: boolean
): HealthCheck {
  const rows = Array.isArray(checks) ? checks : [];
  const blocker = rows.find((row) => row.status === "blocker");
  if (blocker) return blocker;
  const warning = rows.find((row) => row.status === "warning");
  if (warning) return warning;
  return completed
    ? { code: "dashboard", status: "ok", step: 6, fixPage: "dashboard" }
    : { code: "goLive", status: "ok", step: 6, fixPage: "onboarding" };
}

/** Completion % is the health score; skipped steps never inflate it. */
export function completionPercent(state: any): number {
  if (!state) return 0;
  const raw = state.completionPercent != null
    ? Number(state.completionPercent)
    : state.health && state.health.score != null
      ? Number(state.health.score)
      : Number(state.progressPercent || 0);
  if (!Number.isFinite(raw)) return 0;
  return Math.max(0, Math.min(100, Math.round(raw)));
}

export type ChecklistItem = {
  code: "channels" | "knowledge" | "booking" | "testDm" | "goLive";
  done: boolean;
  step: number;
  fixPage: string;
};

/**
 * 15-minute go-live checklist from real setup data. Backend sends
 * `checklist`; older payloads derive the same rows from the facts already
 * in the state, so the UI never shows a second, disagreeing status.
 * Starter-template knowledge alone is not "imported".
 */
export function fifteenMinuteChecklist(state: any): ChecklistItem[] {
  const sent = state && Array.isArray(state.checklist) ? state.checklist : null;
  if (sent && sent.length === 5) {
    return sent.map((row: any) => ({
      code: row.code,
      done: row.done === true,
      step: Number(row.step) || 6,
      fixPage: String(row.fixPage || "onboarding")
    }));
  }
  const channels = (state && state.channels) || {};
  const anyChannel = !!(state && (state.anyChannel
    || channels.whatsapp?.connected || channels.facebook?.connected
    || channels.instagram?.connected));
  return [
    { code: "channels", done: anyChannel, step: 2, fixPage: "dashboard" },
    { code: "knowledge", done: Number(state?.knowledgeCount || 0) > 0, step: 3, fixPage: "knowledge" },
    { code: "booking", done: state?.calendarReady === true, step: 5, fixPage: "calendar" },
    { code: "testDm", done: !!(state && state.testedAt), step: 6, fixPage: "chatbot" },
    { code: "goLive", done: !!(state && state.completed), step: 6, fixPage: "onboarding" }
  ];
}

export function checklistDoneCount(state: any): number {
  return fifteenMinuteChecklist(state).filter((row) => row.done).length;
}

/** Resume at the first step neither done nor skipped (backend resumeStep wins). */
export function resumeStep(state: any): number {
  if (!state) return 1;
  if (state.completed) return 6;
  if (Number(state.resumeStep) >= 1) return clampStep(Number(state.resumeStep));
  const done: number[] = state.doneSteps || [];
  const skipped: number[] = state.skippedSteps || [];
  for (const step of ONBOARDING_STEPS) {
    if (done.indexOf(step) < 0 && skipped.indexOf(step) < 0) return step;
  }
  return 6;
}
