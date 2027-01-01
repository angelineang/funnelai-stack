import {
  ONBOARDING_STEPS,
  clampStep,
  completionPercent,
  fixPageForHealthCode,
  pickNextAction,
  resumeStep,
  isSetupComplete,
  setupBannerDismissKey,
  showSetupBanner,
  showSetupCompleteBanner,
  showSetupInSidebar,
  checklistDoneCount,
  fifteenMinuteChecklist,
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

assert(stepForHealthCode("waba") === 2 && stepForHealthCode("facebookScopes") === 2, "channel accuracy -> step 2");
assert(stepForHealthCode("knowledgeTemplateOnly") === 3, "template-only -> step 3");
assert(stepForHealthCode("googleCalendarError") === 5, "google sync -> step 5");
assert(fixPageForHealthCode("billing") === "billing", "billing fix page");
assert(fixPageForHealthCode("stripePrices") === "billing", "stripe fix page");
assert(fixPageForHealthCode("knowledgeFailed") === "knowledge", "knowledge fix page");
assert(fixPageForHealthCode("googleCalendar") === "calendar", "calendar fix page");
const checks = [
  { code: "profile", status: "ok" as const, step: 1, fixPage: "onboarding" },
  { code: "waba", status: "warning" as const, step: 2, fixPage: "onboarding" },
  { code: "billing", status: "blocker" as const, step: 6, fixPage: "billing" }
];
assert(pickNextAction(checks).code === "billing", "blocker beats earlier warning");
assert(pickNextAction(checks.slice(0, 2)).code === "waba", "warning when no blocker");
assert(pickNextAction([]).code === "goLive", "go live when all ok");
assert(pickNextAction([], true).code === "dashboard", "dashboard when completed");
assert(completionPercent({ completionPercent: 65, progressPercent: 83 }) === 65, "health % wins over step %");
assert(completionPercent({ health: { score: 120 } }) === 100, "clamped");
assert(completionPercent(null) === 0, "no state no %");
assert(resumeStep({ doneSteps: [1], skippedSteps: [2] }) === 3, "resume first unfinished");
assert(resumeStep({ resumeStep: 5, doneSteps: [1] }) === 5, "backend resume wins");
assert(resumeStep({ completed: true }) === 6, "completed resumes at go-live");

assert(isSetupComplete({ completed: true, completionPercent: 40 }) === true, "go-live done is complete");
assert(isSetupComplete({ completed: false, completionPercent: 100 }) === true, "100% is complete");
assert(isSetupComplete({ completed: false, completionPercent: 99 }) === false, "99% not complete");
assert(isSetupComplete(null) === false, "unknown state not complete");
assert(showSetupInSidebar({ completed: true }) === false, "sidebar hidden after go-live");
assert(showSetupInSidebar({ completionPercent: 100 }) === false, "sidebar hidden at 100%");
assert(showSetupInSidebar({ completionPercent: 65 }) === true, "sidebar shown while setting up");
assert(showSetupInSidebar(null) === true, "sidebar shown when state unknown");
assert(showSetupBanner({ completed: false }, true) === false, "progress banner dismissed");
assert(showSetupCompleteBanner({ completed: true }, false) === true, "complete banner shows");
assert(showSetupCompleteBanner({ completed: true }, true) === false, "complete banner dismissed");
assert(showSetupCompleteBanner({ completionPercent: 50 }, false) === false, "no complete banner mid-setup");
assert(setupBannerDismissKey("kopi", true) !== setupBannerDismissKey("kopi", false), "separate dismiss keys");
assert(setupBannerDismissKey("kopi", true) !== setupBannerDismissKey("tea", true), "per-company dismiss key");

const emptyChecklist = fifteenMinuteChecklist(null);
assert(emptyChecklist.length === 5 && emptyChecklist.every((r) => !r.done), "empty state: nothing done, nothing faked");
assert(emptyChecklist.map((r) => r.fixPage).join(",") === "dashboard,knowledge,calendar,chatbot,onboarding",
  "each checklist row links to the one home controlling it");
const templateOnly = fifteenMinuteChecklist({ knowledgeCount: 0, templateKnowledgeCount: 3 });
assert(templateOnly[1].done === false, "starter template is not imported knowledge");
const realState = {
  anyChannel: true, knowledgeCount: 2, calendarReady: true,
  testedAt: "2027-01-02T00:00:00Z", completed: false
};
assert(checklistDoneCount(realState) === 4, "real data counts done rows");
assert(fifteenMinuteChecklist(realState)[4].done === false, "not live until go-live completes");
const backendRows = fifteenMinuteChecklist({ checklist: [
  { code: "channels", done: true, step: 2, fixPage: "dashboard" },
  { code: "knowledge", done: false, step: 3, fixPage: "knowledge" },
  { code: "booking", done: false, step: 5, fixPage: "calendar" },
  { code: "testDm", done: false, step: 6, fixPage: "chatbot" },
  { code: "goLive", done: false, step: 6, fixPage: "onboarding" }
]});
assert(backendRows[0].done && !backendRows[1].done, "backend checklist wins when sent");

console.log("onboarding tests passed");
