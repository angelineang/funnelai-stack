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
    case "calendar":
    case "teamConfirm":
      return 5;
    default:
      return 6;
  }
}

/** Dashboard setup banner shows until go-live completes. */
export function showSetupBanner(state: { completed?: boolean } | null | undefined): boolean {
  return !!state && state.completed !== true;
}

export function clampStep(step: number): number {
  if (!Number.isFinite(step) || step < 1) return 1;
  return step > 6 ? 6 : Math.floor(step);
}
