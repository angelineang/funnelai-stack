import {
  SUPERUSER_PERMISSION_KEPT,
  SUPERUSER_PERMISSION_NAME,
  SUPERUSER_PERMISSION_WAS_KEPT,
  isSuperuserPermission,
  permissionDeleteNotice,
  permissionRowsToDelete
} from "./lib/permissionDelete";

function assert(cond: boolean, message: string) {
  if (!cond) throw new Error(message);
}

assert(SUPERUSER_PERMISSION_NAME === "Superuser", "protected permission name");
assert(isSuperuserPermission("superuser"), "code");
assert(isSuperuserPermission(" Superuser "), "code ignores case and space");
assert(!isSuperuserPermission("owner"), "owner is not the superuser permission");
assert(!isSuperuserPermission("admin"), "admin is not the superuser permission");
assert(!isSuperuserPermission("staff"), "staff is not the superuser permission");

const mixed = [
  { id: 1, code: "owner" },
  { id: 2, code: "superuser" },
  { id: 3, code: "staff" }
];
const removing = permissionRowsToDelete(mixed);
assert(removing.length === 2, "mix deletes the others");
assert(removing[0].code === "owner" && removing[1].code === "staff", "superuser is left out");
const mixNotice = permissionDeleteNotice(mixed);
assert(mixNotice.error === "", "mix still deletes");
assert(mixNotice.note === SUPERUSER_PERMISSION_WAS_KEPT, "mix says the superuser permission was kept");

const only = permissionDeleteNotice([{ id: 9, code: "superuser" }]);
assert(permissionRowsToDelete([{ code: "superuser" }]).length === 0, "only superuser deletes nothing");
assert(only.error === SUPERUSER_PERMISSION_KEPT, "only superuser shows the refusal");
assert(only.note === "", "only superuser has no success note");

const others = permissionDeleteNotice([{ code: "admin" }, { code: "billing" }]);
assert(others.error === "" && others.note === "", "other permissions delete with no superuser note");

console.log("permission delete tests passed");
