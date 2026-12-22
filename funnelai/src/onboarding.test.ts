import {
  ONBOARDING_STEPS,
  clampStep,
  showSetupBanner,
  stepForHealthCode,
  stepStatus
} from "./lib/onboarding";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(ONBOARDING_STEPS.join(",") === "1,2,3,4,5,6", "six steps");
assert(stepStatus(1, 3, [1, 2], []) === "done", "done wins");
assert(stepStatus(3, 3, [1, 2], [3]) === "current", "current beats skipped on resume");
assert(stepStatus(4, 3, [1], [4]) === "skipped", "skipped shown");
assert(stepStatus(5, 3, [1], []) === "todo", "todo shown");
assert(stepForHealthCode("profile") === 1, "profile blocker -> step 1");
assert(stepForHealthCode("channel") === 2, "channel blocker -> step 2");
assert(stepForHealthCode("knowledge") === 3, "knowledge blocker -> step 3");
assert(stepForHealthCode("contacts") === 4, "contacts warning -> step 4");
assert(stepForHealthCode("calendar") === 5 && stepForHealthCode("teamConfirm") === 5, "calendar -> step 5");
assert(stepForHealthCode("testBot") === 6, "test bot -> step 6");
assert(showSetupBanner({ completed: false }) === true, "banner until complete");
assert(showSetupBanner({ completed: true }) === false, "banner hidden after go-live");
assert(showSetupBanner(null) === false, "no banner before state loads");
assert(clampStep(0) === 1 && clampStep(9) === 6 && clampStep(4) === 4, "step clamped");

console.log("onboarding tests passed");
