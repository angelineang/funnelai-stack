import { recordCountText } from "./lib/recordCount";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(recordCountText(12, 12) === "12 records", "unfiltered total");
assert(recordCountText(3, 12) === "3 of 12 records", "filtered subset");
assert(recordCountText(0, 12) === "0 of 12 records", "filter that matches nothing");
assert(recordCountText(1, 1) === "1 records", "a full single row stays the total form");
assert(recordCountText(0, 0) === "0 records", "empty directory");

console.log("recordCount tests passed");
