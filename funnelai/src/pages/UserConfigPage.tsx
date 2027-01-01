import { useEffect, useRef, useState } from "react";
import { hasRememberedTab, useRememberedTab } from "../lib/tabMemory";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { SkeletonRows } from "../components/Skeleton";
import { companyDeactivateMessage, confirmCopy, useConfirm } from "../components/ConfirmDialog";
import { DisabledHint } from "../components/DisabledHint";
import { useActionLock } from "../lib/actionLock";
import { refusesUserDelete, sessionSuperuser, websiteOwnerLogin } from "../lib/access";
import { api } from "../lib/api";
import { colonyCode, colonyPlan } from "../lib/colony";
import { industries, industryLabel } from "../lib/industries";
import {
  SUPERUSER_PERMISSION_KEPT,
  isSuperuserPermission,
  permissionDeleteNotice,
  permissionRowsToDelete
} from "../lib/permissionDelete";
import { recordCountText } from "../lib/recordCount";
import type { Lang } from "../lib/types";

function DetailFields({ rows }: { rows: Array<{ label: string; value: string }> }) {
  return (
    <dl className="space-y-3 text-sm">
      {rows.map((row) => (
        <div key={row.label}>
          <dt className="text-slate-400">{row.label}</dt>
          <dd className="mt-1 text-slate-100">{row.value || "—"}</dd>
        </div>
      ))}
    </dl>
  );
}

function FloatPanel({ title, onClose, children }: { title: string; onClose: () => void; children: any }) {
  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4" onClick={onClose}>
      <div className="mt-12 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl" onClick={(event) => event.stopPropagation()}>
        <div className="mb-3 flex items-center justify-between gap-3">
          <h2 className="text-lg text-[#f4eee2]">{title}</h2>
          <button type="button" className="flex h-8 w-8 items-center justify-center rounded-full border border-[rgba(216,180,106,.4)] text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]" aria-label="Close" onClick={onClose}>×</button>
        </div>
        {children}
      </div>
    </div>
  );
}

function permKey(codes: string[]) {
  return codes.map((code) => String(code)).sort().join("\n");
}

type DirTable = {
  filters: Record<string, string>;
  setFilter: (key: string, value: string) => void;
  sortKey: string;
  sortDir: "asc" | "desc";
  toggle: (key: string) => void;
};

function useDirectoryTable(firstColumn: string): DirTable {
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [sortKey, setSortKey] = useState(firstColumn);
  const [sortDir, setSortDir] = useState<"asc" | "desc">("asc");
  const pickedSort = useRef(false);
  useEffect(() => {
    if (!pickedSort.current) setSortKey(firstColumn);
  }, [firstColumn]);
  function toggle(key: string) {
    pickedSort.current = true;
    setSortKey((current) => {
      if (current === key) {
        setSortDir((dir) => (dir === "asc" ? "desc" : "asc"));
        return current;
      }
      setSortDir("asc");
      return key;
    });
  }
  function setFilter(key: string, value: string) {
    setFilters((current) => ({ ...current, [key]: value }));
  }
  return { filters, setFilter, sortKey, sortDir, toggle };
}

function sortFilter(rows: any[], table: DirTable, valueOf: (row: any, key: string) => string) {
  const keys = Object.keys(table.filters);
  const matched = rows.filter((row) => {
    for (let i = 0; i < keys.length; i++) {
      const needle = String(table.filters[keys[i]] || "").trim().toLowerCase();
      if (!needle) continue;
      if (valueOf(row, keys[i]).toLowerCase().indexOf(needle) < 0) return false;
    }
    return true;
  });
  if (!table.sortKey) return matched;
  const dir = table.sortDir === "asc" ? 1 : -1;
  return matched.slice().sort((a, b) => {
    const av = valueOf(a, table.sortKey).toLowerCase();
    const bv = valueOf(b, table.sortKey).toLowerCase();
    if (av < bv) return -1 * dir;
    if (av > bv) return 1 * dir;
    return 0;
  });
}

function ColumnHead({ label, column, table, placeholder }: { label: string; column: string; table: DirTable; placeholder: string }) {
  const mark = table.sortKey === column ? (table.sortDir === "asc" ? " ↑" : " ↓") : "";
  return (
    <th className="px-3 py-3 text-left align-top font-medium">
      <button type="button" className="text-xs font-semibold uppercase tracking-wide text-[#f1dba4] transition-colors hover:text-[#f4eee2]" onClick={() => table.toggle(column)}>
        {label}{mark}
      </button>
      <input
        className="mt-2 w-full min-w-[6rem] rounded-full border border-[rgba(216,180,106,.25)] bg-[#0b1426] px-3 py-1.5 text-xs font-normal normal-case tracking-normal text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none"
        placeholder={placeholder}
        autoComplete="off"
        value={table.filters[column] || ""}
        onChange={(e) => table.setFilter(column, e.target.value)}
      />
    </th>
  );
}

function isOn(row: any, field = "active") {
  const value = row ? row[field] : undefined;
  return value !== false && value !== "false";
}

function statusLabel(row: any, t: Record<string, string>, field = "active") {
  if (row && String(row.subscriptionStatus || "") === "EXPIRED") return "Expired";
  return isOn(row, field) ? (t.active || "Active") : (t.inactive || "Inactive");
}

const ACCOUNT_ROLES = ["owner", "staff", "admin"];

function accountRoleLabel(code: string, t: Record<string, string>) {
  if (code === "owner") return t.roleOwner || "Owner";
  if (code === "staff") return t.roleStaff || "Staff";
  if (code === "admin") return t.roleAdmin || "Admin";
  if (code === "superuser") return t.roleSuperuser || "Superuser";
  return code;
}

function accountRoleOptionLabel(row: { code: string; name?: string }, t: Record<string, string>) {
  if (ACCOUNT_ROLES.indexOf(row.code) >= 0) return accountRoleLabel(row.code, t);
  return row.name || row.code;
}

function accountRoles(rows: any[], companyCode: string, current?: string) {
  return rows
    .filter((row) => row.code !== "superuser" && row.company === companyCode && (isOn(row) || (!!current && row.code === current)) && (ACCOUNT_ROLES.indexOf(row.code) >= 0 || (!!current && row.code === current)))
    .slice()
    .sort((a, b) => {
      const ai = ACCOUNT_ROLES.indexOf(a.code);
      const bi = ACCOUNT_ROLES.indexOf(b.code);
      return (ai < 0 ? 99 : ai) - (bi < 0 ? 99 : bi);
    });
}

function shownRoles(row: any, t: Record<string, string>) {
  const codes = Array.isArray(row.roles) && row.roles.length ? row.roles : (row.role ? [row.role] : []);
  return codes.map((code: string) => accountRoleLabel(code, t)).join(", ");
}

function lineClass(on: boolean) {
  return "border-t border-[rgba(216,180,106,.12)] transition-colors hover:bg-[rgba(216,180,106,.06)] " + (on ? "text-slate-100" : "bg-slate-950/70 text-slate-500");
}

const ROLE_HAS_USERS = "This role has users assigned, so it cannot be edited.";

function roleHasAssignedUsers(row: { userCount?: number } | null | undefined) {
  return !!row && Number(row.userCount) > 0;
}

function signedInEmail() {
  try {
    return (sessionStorage.getItem("email") || "").trim().toLowerCase();
  } catch {
    return "";
  }
}

function userDeleteRefused(row: any, superuser: boolean) {
  const login = String(row.login || "").trim().toLowerCase();
  const self = signedInEmail();
  return refusesUserDelete(
    superuser,
    websiteOwnerLogin(row.login) || websiteOwnerLogin(row.username),
    login !== "" && login === self,
    !!row.lastOwner
  );
}

function signedInCompany() {
  try {
    return (sessionStorage.getItem("company") || "").trim();
  } catch {
    return "";
  }
}


export function UserConfig({ t, lang, onColony }: { t: Record<string, string>; lang: Lang; onColony: (code: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [tab, setTab] = useRememberedTab("usersTab", sessionSuperuser() ? "company" : "user", ["company", "role", "permission", "user"] as const);
  const tabPicked = useRef(hasRememberedTab("usersTab"));
  const [companyOpen, setCompanyOpen] = useState(false);
  const [roleOpen, setRoleOpen] = useState(false);
  const [userOpen, setUserOpen] = useState(false);
  const [permMode, setPermMode] = useState<"" | "create" | "edit">("");
  const [companyCode, setCompanyCode] = useState("");
  const [companyName, setCompanyName] = useState("");
  const [companyIndustry, setCompanyIndustry] = useState("");
  const [roleCompany, setRoleCompany] = useState("");
  const [roleCode, setRoleCode] = useState("");
  const [roleName, setRoleName] = useState("");
  const [selectedRole, setSelectedRole] = useState<number | "">("");
  const [checks, setChecks] = useState<string[]>([]);
  const [login, setLogin] = useState("");
  const [email, setEmail] = useState("");
  const [person, setPerson] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [showEditPassword, setShowEditPassword] = useState(false);
  const [permDetailId, setPermDetailId] = useState<number | "">("");
  const [userDetailLogin, setUserDetailLogin] = useState("");
  const [roleDetailId, setRoleDetailId] = useState<number | "">("");
  const [userCompany, setUserCompany] = useState("");
  const [userRole, setUserRole] = useState("");
  const [permSnap, setPermSnap] = useState("");
  const [picked, setPicked] = useState<Record<string, string[]>>({ company: [], role: [], permission: [], user: [] });
  const [editCompany, setEditCompany] = useState<{ code: string; name: string; base: string; industry: string; baseIndustry: string; chat: string; baseChat: string; idle: string; baseIdle: string } | null>(null);
  const [companyUsers, setCompanyUsers] = useState<any[]>([]);
  const [companyUsersCode, setCompanyUsersCode] = useState("");
  const [editRole, setEditRole] = useState<{ id: number; name: string; base: string } | null>(null);
  const [editUser, setEditUser] = useState<{ login: string; email: string; baseEmail: string; name: string; baseName: string; password: string; company: string; baseCompany: string; role: string; baseRole: string; lastOwner: boolean } | null>(null);
  const superuser = data ? data.superuser === true : sessionSuperuser();
  const companyTable = useDirectoryTable("name");
  const roleTable = useDirectoryTable("name");
  const permTable = useDirectoryTable(superuser ? "companyName" : "name");
  const userTable = useDirectoryTable("name");
  const action = useActionLock();
  const confirmGate = useConfirm(t.usersCancel || "Cancel");
  const companies = data?.companies || [];
  const roles = data?.roles || [];
  const permissions = data?.permissions || [];
  const users = data?.users || [];
  const liveCompanies = companies.filter((row: any) => isOn(row));
  const ownCompany = signedInCompany() || (liveCompanies.length === 1 ? String(liveCompanies[0].code || "").trim() : "");
  const createCompanyCode = superuser ? userCompany.trim() : ownCompany;
  const createRoleCompany = superuser ? roleCompany.trim() : ownCompany;
  const editCompanyCode = editUser ? (superuser ? editUser.company : (ownCompany || editUser.company)) : "";
  const companyDirty = companyCode.trim() !== "" && companyName.trim() !== "" && companyIndustry !== "";
  const roleDirty = createRoleCompany !== "" && roleCode.trim() !== "" && roleName.trim() !== "";
  const userDirty = login.trim() !== "" && person.trim() !== "" && password.trim() !== "" && createCompanyCode !== "" && userRole.trim() !== "";
  const permDirty = permKey(checks) !== permSnap;
  const companyChat = editCompany ? Number(editCompany.chat) : NaN;
  const companyIdle = editCompany ? Number(editCompany.idle) : NaN;
  const companyChatOk = Number.isInteger(companyChat) && companyChat >= 1 && companyChat <= 10080;
  const companyIdleOk = Number.isInteger(companyIdle) && companyIdle >= 5 && companyIdle <= 10080;
  const companyProfileDirty = !!editCompany && superuser && editCompany.name.trim() !== "" && editCompany.industry !== "" && (
    editCompany.name.trim() !== editCompany.base || editCompany.industry !== editCompany.baseIndustry
  );
  const companyTimesDirty = !!editCompany && companyChatOk && companyIdleOk && (
    editCompany.chat !== editCompany.baseChat || editCompany.idle !== editCompany.baseIdle
  );
  const companyEditDirty = !!editCompany && companyChatOk && companyIdleOk && (companyProfileDirty || companyTimesDirty);
  const editingRoleRow = editRole ? roles.find((row: any) => row.id === editRole.id) : null;
  const roleEditLocked = roleHasAssignedUsers(editingRoleRow);
  const roleEditDirty = !!editRole && !roleEditLocked && editRole.name.trim() !== "" && editRole.name.trim() !== editRole.base;
  const userEditDirty = !!editUser && editUser.name.trim() !== "" && editCompanyCode.trim() !== "" && editUser.role.trim() !== "" && (
    editUser.name.trim() !== editUser.baseName || editUser.email !== editUser.baseEmail || editUser.password !== "" || (superuser && editUser.company !== editUser.baseCompany) || editUser.role !== editUser.baseRole
  );

  async function load() {
    try {
      setData(await api("/api/admin/directory"));
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, []);
  function selectTab(next: "company" | "role" | "permission" | "user") {
    tabPicked.current = true;
    setTab(next);
  }
  useEffect(() => {
    if (!data) return;
    if (data.superuser !== true) {
      if (tab === "company") setTab("user");
      const code = signedInCompany() || ((data.companies || []).filter((row: any) => isOn(row))[0]?.code || "");
      if (code) {
        setUserCompany(code);
        setRoleCompany((current) => current || code);
      }
      return;
    }
    if (!tabPicked.current) setTab("company");
    const list = (data.companies || []).filter((row: any) => isOn(row));
    if (list.length === 1) {
      setUserCompany((current) => current || list[0].code);
    }
  }, [data]);
  useEffect(() => {
    const code = editCompany ? editCompany.code : "";
    if (!code) {
      setCompanyUsers([]);
      setCompanyUsersCode("");
      return;
    }
    let stopped = false;
    api("/api/admin/companies/" + encodeURIComponent(code))
      .then((body) => {
        if (stopped) return;
        const list = Array.isArray(body && body.users) ? body.users : [];
        setCompanyUsers(list.filter((row: any) => String(row.company || "") === code));
        setCompanyUsersCode(code);
      })
      .catch((err) => {
        if (stopped) return;
        setCompanyUsers([]);
        setCompanyUsersCode(code);
        setError(String(err.message || err));
      });
    return () => { stopped = true; };
  }, [editCompany ? editCompany.code : ""]);

  function openCompany(row: any) {
    const chat = String(row.chatSessionMinutes == null ? 5 : row.chatSessionMinutes);
    const idle = String(row.idleMinutes == null ? 10 : row.idleMinutes);
    setEditCompany({
      code: String(row.code || ""),
      name: row.name || "",
      base: row.name || "",
      industry: String(row.industry || ""),
      baseIndustry: String(row.industry || ""),
      chat,
      baseChat: chat,
      idle,
      baseIdle: idle
    });
  }

  const role = roles.find((row: any) => row.id === selectedRole);
  const companyRoles = accountRoles(roles, createCompanyCode);
  const editRoles = accountRoles(roles, editCompanyCode, editUser ? editUser.role : "")
    .filter((row: any) => !editUser || !editUser.lastOwner || row.code === "owner");
  const permChoices = roles.filter((row: any) => !row.locked);

  function companyChoices(current: string) {
    return companies.filter((row: any) => isOn(row) || row.code === current);
  }

  function pickedIds(name: string) {
    return picked[name] || [];
  }

  function setPickedIds(name: string, ids: string[]) {
    setPicked((current) => ({ ...current, [name]: ids }));
  }

  function togglePick(name: string, id: string) {
    const ids = pickedIds(name);
    setPickedIds(name, ids.indexOf(id) >= 0 ? ids.filter((item) => item !== id) : ids.concat(id));
  }

  function toggleAll(name: string, ids: string[], onAdded?: (id: string) => void) {
    const current = pickedIds(name);
    const allOn = ids.length > 0 && ids.every((id) => current.indexOf(id) >= 0);
    if (allOn) {
      setPickedIds(name, current.filter((id) => ids.indexOf(id) < 0));
      return;
    }
    const next = current.slice();
    let added = "";
    ids.forEach((id) => {
      if (next.indexOf(id) < 0) {
        next.push(id);
        added = id;
      }
    });
    setPickedIds(name, next);
    if (added && onAdded) onAdded(added);
  }

  function chosen(name: string, rows: any[], idOf: (row: any) => string) {
    const ids = pickedIds(name);
    return rows.filter((row) => ids.indexOf(idOf(row)) >= 0);
  }

  async function save(key: string, path: string, method: string, body: unknown, clear: () => void, confirmPassword?: string) {
    if (!action.start(key)) return;
    setError("");
    setNote("");
    try {
      const headers: Record<string, string> = {};
      if (confirmPassword) headers["X-Confirm-Password"] = confirmPassword;
      if (body != null) headers["Content-Type"] = "application/json";
      await api(path, body == null
        ? { method, headers }
        : { method, headers, body: JSON.stringify(body) });
      clear();
      setNote(t.usersSaved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Save failed");
    } finally {
      action.finish();
    }
  }

  function deletePasswordGate() {
    return {
      requirePassword: true as const,
      passwordLabel: t.confirmDeletePassword || "Your password",
      passwordPlaceholder: t.confirmDeletePasswordHint || "Type your password to delete"
    };
  }

  function remove(key: string, path: string) {
    confirmGate.ask({
      ...confirmCopy(t, "delete", 1),
      ...deletePasswordGate(),
      run: (password) => save(key, path, "DELETE", null, () => {
        setEditCompany(null);
        setEditRole(null);
        setEditUser(null);
      }, password)
    });
  }

  function removeMany(key: string, name: string, jobs: Array<(password?: string) => Promise<unknown>>, doneNote?: string) {
    if (!jobs.length) return;
    confirmGate.ask({
      ...confirmCopy(t, "delete", jobs.length),
      ...deletePasswordGate(),
      run: (password) => deleteMany(key, name, jobs.map((job) => () => job(password)), doneNote)
    });
  }

  async function deleteMany(key: string, name: string, jobs: Array<() => Promise<unknown>>, doneNote?: string) {
    if (!action.start(key)) return;
    setError("");
    setNote("");
    let failed = "";
    try {
      for (let i = 0; i < jobs.length; i++) {
        try {
          await jobs[i]();
        } catch (err) {
          failed = err instanceof Error ? err.message : "Save failed";
        }
      }
      setPickedIds(name, []);
      setEditCompany(null);
      setEditRole(null);
      setEditUser(null);
      if (failed) setError(failed);
      else setNote(doneNote || t.usersSaved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Save failed");
    } finally {
      action.finish();
    }
  }

  function turnOn(key: string, path: string, body: unknown) {
    save(key, path, "PUT", body, () => {});
  }

  function clearPermissions(row: any) {
    if (!superuser) return;
    if (isSuperuserPermission(row.code)) {
      setNote("");
      setError(t.superuserPermissionKept || SUPERUSER_PERMISSION_KEPT);
      return;
    }
    remove("perm-delete", "/api/admin/roles/" + row.id + "/permissions");
  }

  function openPerm(row: any, mode: "create" | "edit") {
    const id = Number(row.id);
    const nextChecks = Array.isArray(row.permissions) ? row.permissions.slice() : [];
    setSelectedRole(id);
    setChecks(nextChecks);
    setPermSnap(permKey(nextChecks));
    setPermMode(mode);
  }

  function closePerm() {
    setPermMode("");
    setSelectedRole("");
    setChecks([]);
    setPermSnap("");
  }

  const companyRows = sortFilter(companies, companyTable, (row, key) => {
    if (key === "status") return statusLabel(row, t);
    if (key === "colony") return colonyPlan(t, colonyCode(row.colony, row.code)).title || "";
    if (key === "industry") return industryLabel(String(row.industry || ""), lang);
    return String(row[key] || "");
  });
  const roleRows = sortFilter(roles, roleTable, (row, key) => key === "status" ? statusLabel(row, t) : String(row[key] || ""));
  const permissionRecords = roles.filter((row: any) => isSuperuserPermission(row.code) || (row.permissions || []).length > 0);
  const permRows = sortFilter(permissionRecords, permTable, (row, key) => {
    if (key === "status") return statusLabel(row, t, "permissionsActive");
    if (key === "permissions") return (row.permissions || []).join(", ");
    return String(row[key] || "");
  });
  const userRows = sortFilter(users, userTable, (row, key) => {
    if (key === "status") return statusLabel(row, t);
    if (key === "roles") return shownRoles(row, t);
    return String(row[key] || "");
  });
  const recordShown = tab === "company" ? companyRows.length : tab === "role" ? roleRows.length : tab === "permission" ? permRows.length : userRows.length;
  const recordTotal = tab === "company" ? companies.length : tab === "role" ? roles.length : tab === "permission" ? permissionRecords.length : users.length;

  const companyPick = companyRows.map((row: any) => String(row.code));
  const rolePick = roleRows.filter((row: any) => !row.locked && !row.builtin).map((row: any) => String(row.id));
  const permPick = permRows.map((row: any) => String(row.id));
  const userPick = userRows.map((row: any) => String(row.login));

  const tabClass = (id: string) => "rounded-full px-4 py-1.5 text-sm font-semibold transition " + (tab === id ? "bg-gold-grad text-[#1a1206] shadow-gold hover:brightness-105" : "border border-[rgba(216,180,106,.35)] text-amber-100 hover:bg-[rgba(216,180,106,.1)]");
  const newClass = "inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-60";


  const createLabel = t.usersCreateAction || "Create";

  function pickBox(name: string, id: string, disabled: boolean) {
    return (
      <td className="px-3 py-2.5" onClick={(event) => event.stopPropagation()}>
        <input
          type="checkbox"
          checked={pickedIds(name).indexOf(id) >= 0}
          disabled={disabled || action.busy !== ""}
          aria-label={t.usersDeleteSelected}
          onClick={(event) => event.stopPropagation()}
          onChange={() => {
            if (disabled) return;
            togglePick(name, id);
          }}
        />
      </td>
    );
  }

  function pickHead(name: string, ids: string[]) {
    const checked = ids.length > 0 && ids.every((id) => pickedIds(name).indexOf(id) >= 0);
    return (
      <th className="w-10 px-3 py-3 align-top">
        <input type="checkbox" checked={checked} disabled={!ids.length || action.busy !== ""} aria-label={t.usersDeleteSelected} onClick={(event) => event.stopPropagation()} onChange={() => toggleAll(name, ids)} />
      </th>
    );
  }

  function statusCell(row: any, field = "active") {
    const expired = !!row && String(row.subscriptionStatus || "") === "EXPIRED";
    const on = isOn(row, field);
    const chip = expired ? "bg-amber-900 text-amber-100" : on ? "bg-emerald-900/70 text-emerald-100" : "bg-slate-800 text-slate-400";
    return (
      <td className="px-3 py-2.5">
        <span className={"rounded-full px-2 py-0.5 text-[10px] font-semibold " + chip}>
          {statusLabel(row, t, field)}
        </span>
      </td>
    );
  }

  function activateControl(on: boolean, onClick: () => void) {
    if (on) return null;
    return (
      <button
        type="button"
        className="mr-2 rounded-full border border-[rgba(216,180,106,.4)] px-2.5 py-1 text-xs font-semibold text-[#f1dba4] transition-colors hover:bg-[rgba(216,180,106,.12)] disabled:opacity-40"
        disabled={action.busy !== ""}
        onClick={onClick}
      >
        {t.usersActivate || "Activate"}
      </button>
    );
  }

  function deleteJobs(rows: any[], pathOf: (row: any) => string) {
    return rows.map((row) => (password?: string) => api(pathOf(row), {
      method: "DELETE",
      headers: password ? { "X-Confirm-Password": password } : undefined
    }));
  }

  function openCurrentNew() {
    if (action.busy !== "") return;
    if (tab === "company") {
      if (!superuser) return;
      setCompanyOpen(true);
    } else if (tab === "role") setRoleOpen(true);
    else if (tab === "permission") {
      setPermMode("create");
      setSelectedRole("");
      setChecks([]);
      setPermSnap("");
    } else {
      setShowPassword(false);
      setUserOpen(true);
    }
  }

  function deleteCurrentSelected() {
    if (!superuser) return;
    if (tab === "company") {
      if (!superuser) return;
      const rows = chosen("company", companies, (row) => String(row.code));
      removeMany("company-delete", "company", deleteJobs(rows, (row) => "/api/admin/companies/" + encodeURIComponent(row.code)));
      return;
    }
    if (tab === "role") {
      const rows = chosen("role", roles, (row) => String(row.id)).filter((row) => !row.locked && !row.builtin);
      removeMany("role-delete", "role", deleteJobs(rows, (row) => "/api/admin/roles/" + row.id));
      return;
    }
    if (tab === "permission") {
      const picked = chosen("permission", permissionRecords, (row) => String(row.id));
      const rows = permissionRowsToDelete(picked);
      const notice = permissionDeleteNotice(picked);
      if (!rows.length) {
        if (notice.error) {
          setNote("");
          setError(t.superuserPermissionKept || notice.error);
        }
        return;
      }
      const keptNote = notice.note ? (t.superuserPermissionKeptNote || notice.note) : undefined;
      removeMany("perm-delete", "permission", rows.map((row) => (password?: string) => api("/api/admin/roles/" + row.id + "/permissions", {
        method: "DELETE",
        headers: password ? { "X-Confirm-Password": password } : undefined
      })), keptNote);
      return;
    }
    const rows = chosen("user", users, (row) => String(row.login)).filter((row) => !userDeleteRefused(row, superuser)).slice().sort((a, b) => (a.role === "owner" ? 1 : 0) - (b.role === "owner" ? 1 : 0));
    removeMany("user-delete", "user", deleteJobs(rows, (row) => "/api/admin/users?login=" + encodeURIComponent(row.login)));
  }

  function putOff(path: string, body: unknown) {
    return () => api(path, { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
  }

  function deactivateCurrentSelected() {
    let name = currentPickName;
    let jobs: Array<() => Promise<unknown>> = [];
    let blocked = false;
    if (tab === "company") {
      if (!superuser) return;
      const rows = chosen("company", companies, (row) => String(row.code));
      jobs = rows.map((row) => putOff("/api/admin/companies/" + encodeURIComponent(row.code) + "/active", { active: false }));
    } else if (tab === "role") {
      const rows = chosen("role", roles, (row) => String(row.id));
      jobs = rows.map((row) => putOff("/api/admin/roles/" + row.id + "/active", { active: false }));
    } else if (tab === "permission") {
      const rows = chosen("permission", permissionRecords, (row) => String(row.id));
      jobs = rows.map((row) => putOff("/api/admin/roles/" + row.id + "/permissions/active", { active: false }));
    } else {
      name = "user";
      const rows = chosen("user", users, (row) => String(row.login));
      blocked = rows.some((row) => row.lastOwner && isOn(row));
      jobs = rows.filter((row) => !(row.lastOwner && isOn(row))).map((row) => putOff("/api/admin/users/active", { login: row.login, active: false }));
    }
    if (!jobs.length && !blocked) return;
    const text = confirmCopy(t, "deactivate", Math.max(jobs.length, 1));
    const keep = t.usersKeepOwner || "A company must keep at least one owner.";
    let actionMessage = jobs.length ? confirmCopy(t, "deactivate", jobs.length).message : "";
    if (tab === "company" && jobs.length) {
      actionMessage = companyDeactivateMessage(t, jobs.length);
    }
    confirmGate.ask({
      ...text,
      message: blocked ? (actionMessage ? actionMessage + " " + keep : keep) : actionMessage,
      run: () => (jobs.length ? deleteMany("deactivate-selected", name, jobs) : undefined)
    });
  }

  function deactivateSelectedLabel() {
    const phrase = t.usersDeleteSelected || "Delete selected";
    const word = t.usersDelete || "Delete";
    const next = t.deactivate || "Deactivate";
    if (phrase.indexOf(word) === 0) return next + phrase.slice(word.length);
    return next + " selected";
  }

  const currentPickName = tab === "company" ? "company" : tab === "role" ? "role" : tab === "permission" ? "permission" : "user";
  const nonePicked = pickedIds(currentPickName).length === 0;
  const blockCompanyBulk = tab === "company" && !superuser;
  function permissionLabel(code: string) {
    return t[code] || code;
  }

  const permDetail = roles.find((row: any) => row.id === permDetailId) || null;
  const openedCompany = editCompany ? editCompany.code : "";
  const companyReady = openedCompany !== "" && companyUsersCode === openedCompany;
  const companyPeople = companyReady
    ? companyUsers.filter((row: any) => String(row.company || "") === openedCompany)
    : [];
  const userDetail = users.find((row: any) => row.login === userDetailLogin)
    || companyPeople.find((row: any) => row.login === userDetailLogin)
    || null;
  const roleDetail = roles.find((row: any) => row.id === roleDetailId) || null;
  const fieldLabel = "block text-sm font-medium text-[#f1dba4]";
  const fieldInput = "mt-1 w-full rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none";

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-4xl leading-none text-[#f4eee2]">{t.usersTitle}</h1>
          {data && <p className="mt-1 text-sm tabular-nums text-slate-300">{recordCountText(recordShown, recordTotal)}</p>}
        </div>
        {tab !== "permission" && (
          <div className="ml-auto flex flex-wrap items-center justify-end gap-2">
            <button type="button" className={newClass} disabled={blockCompanyBulk || (initialLoading && !data) || action.busy !== ""} onClick={openCurrentNew}>{t.usersNew || "+ New"}</button>
            <DisabledHint hint={!blockCompanyBulk && nonePicked ? (t.selectRecordToDeactivate || "Please select a record to deactivate") : undefined}>
              <button type="button" className={newClass} disabled={blockCompanyBulk || nonePicked || action.busy !== ""} onClick={deactivateCurrentSelected}>{deactivateSelectedLabel()}</button>
            </DisabledHint>
            {superuser && (
            <DisabledHint hint={!blockCompanyBulk && nonePicked ? (t.selectRecordToDelete || "Please select a record to delete") : undefined}>
              <button type="button" className={newClass} disabled={blockCompanyBulk || nonePicked || action.busy !== ""} onClick={deleteCurrentSelected}>{t.usersDeleteSelected || "Delete selected"}</button>
            </DisabledHint>
            )}
          </div>
        )}
      </div>
      <div className="flex flex-wrap gap-2 border-b border-[rgba(216,180,106,.2)] pb-3">
        {superuser && <button type="button" className={tabClass("company")} onClick={() => selectTab("company")}>{t.usersCompany}</button>}
        <button type="button" className={tabClass("user")} onClick={() => selectTab("user")}>{t.usersCreate}</button>
        <button type="button" className={tabClass("role")} onClick={() => selectTab("role")}>{t.usersRole}</button>
        <button type="button" className={tabClass("permission")} onClick={() => selectTab("permission")}>{t.usersPermission}</button>
      </div>
      {error && (
        <p className="flex flex-wrap items-center gap-3 rounded-xl border border-rose-400/40 bg-rose-500/10 px-4 py-3 text-sm text-rose-100">
          <span>{error}</span>
          <button type="button" className="rounded-full border border-rose-300/50 px-3 py-1 text-xs font-semibold"
            onClick={() => { setError(""); if (!data) setInitialLoading(true); load().catch((err) => setError(String(err.message || err))); }}>
            {t.retry || "Retry"}
          </button>
        </p>
      )}
      {initialLoading && !data && <SkeletonRows count={6} />}
      {note && <p className="rounded-xl border border-emerald-400/30 bg-emerald-400/10 px-4 py-3 text-sm text-emerald-100">{note}</p>}

      {data && superuser && tab === "company" && (
        <div>
          {superuser && companyOpen && (
            <FloatPanel title={t.usersNew || "+ New"} onClose={() => setCompanyOpen(false)}>
            <form className="space-y-3" onSubmit={(event) => { event.preventDefault(); if (!companyDirty) return; save("company", "/api/admin/companies", "POST", { code: companyCode, name: companyName, industry: companyIndustry }, () => { setCompanyCode(""); setCompanyName(""); setCompanyIndustry(""); setCompanyOpen(false); }); }}>
              <label className={fieldLabel}>
                {t.usersCode}
                <input className={fieldInput} placeholder="e.g. nuvoclinic" autoComplete="off" value={companyCode} onChange={(e) => setCompanyCode(e.target.value)} />
              </label>
              <label className={fieldLabel}>
                {t.usersName}
                <input className={fieldInput} placeholder="e.g. Nuvo Clinic" autoComplete="off" value={companyName} onChange={(e) => setCompanyName(e.target.value)} />
              </label>
              <label className={fieldLabel}>
                {t.usersIndustry || "Industry"}
                <select className={fieldInput} value={companyIndustry} onChange={(e) => setCompanyIndustry(e.target.value)}>
                  <option value="">{t.usersIndustryChoose || "Choose industry"}</option>
                  {industries.map((row) => <option key={row.id} value={row.id}>{industryLabel(row.id, lang)}</option>)}
                </select>
              </label>
              <div className="flex gap-2">
                <button className={newClass} type="submit" disabled={!companyDirty || action.busy !== ""}>
                  {action.busy === "company" && <BusySpinner onDark />}
                  {action.busy === "company" ? t.knowledgeSaving : createLabel}
                  {action.busy === "company" && <SavingDots />}
                </button>
                <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]" onClick={() => setCompanyOpen(false)}>{t.usersCancel}</button>
              </div>
            </form>
            </FloatPanel>
          )}
          {action.busy === "company" && <BusyLine label={t.knowledgeSaving} />}
          <div className="overflow-x-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-card">
            <table className="w-full min-w-[42rem] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-[rgba(216,180,106,.25)] bg-[rgba(11,20,38,.65)]">
                  {pickHead("company", companyPick)}
                  <ColumnHead label={t.usersName} column="name" table={companyTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersCode} column="code" table={companyTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersColony} column="colony" table={companyTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersIndustry || "Industry"} column="industry" table={companyTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersStatus || "Status"} column="status" table={companyTable} placeholder={t.usersFilter} />
                  <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {companyRows.map((row: any) => {
                  const on = isOn(row);
                  return (
                    <tr key={row.code} className={lineClass(on) + " cursor-pointer"} onClick={() => openCompany(row)}>
                      {pickBox("company", String(row.code), false)}
                      <td className="px-3 py-2.5">{row.name}</td>
                      <td className="px-3 py-2.5">{row.code}</td>
                      <td className="px-3 py-2.5">
                        <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] bg-[rgba(216,180,106,.12)] px-2 py-0.5 text-[10px] font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.22)]" onClick={(event) => { event.stopPropagation(); onColony(colonyCode(row.colony, row.code)); }}>
                          {colonyPlan(t, colonyCode(row.colony, row.code)).title}
                        </button>
                      </td>
                      <td className="px-3 py-2.5">{industryLabel(String(row.industry || ""), lang)}</td>
                      {statusCell(row)}
                      <td className="px-3 py-2.5" onClick={(event) => event.stopPropagation()}>
                        {superuser && activateControl(on, () => turnOn("company-active", "/api/admin/companies/" + encodeURIComponent(row.code) + "/active", { active: true }))}
                        <button type="button" className="mr-2 rounded-full border border-[rgba(216,180,106,.4)] px-2.5 py-1 text-xs font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]" onClick={() => openCompany(row)}>{t.usersEdit}</button>
                        {superuser && <button type="button" className="rounded-full border border-rose-400/50 px-2.5 py-1 text-xs font-semibold text-rose-200 transition-colors hover:bg-rose-500/15" disabled={action.busy !== ""} onClick={() => remove("company-delete", "/api/admin/companies/" + encodeURIComponent(row.code))}>{t.usersDelete}</button>}
                      </td>
                    </tr>
                  );
                })}
                {companyRows.length === 0 && <tr><td className="px-3 py-4 text-slate-500" colSpan={7}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editCompany && (
            <FloatPanel title={editCompany.name || t.usersEdit} onClose={() => setEditCompany(null)}>
              <form className="space-y-3" onSubmit={(event) => {
                event.preventDefault();
                if (!companyEditDirty) return;
                save("company-edit", "/api/admin/companies/" + encodeURIComponent(editCompany.code), "PUT", {
                  name: editCompany.name,
                  industry: editCompany.industry,
                  chatSessionMinutes: companyChat,
                  idleMinutes: companyIdle
                }, () => {
                  if (editCompany.code === signedInCompany()) sessionStorage.setItem("idleMinutes", String(companyIdle));
                  setEditCompany(null);
                });
              }}>
                <p className="text-sm text-slate-400">{editCompany.code}</p>
                <label className={fieldLabel}>
                  {t.usersName}
                  <input className={fieldInput} placeholder="e.g. Nuvo Clinic" value={editCompany.name} disabled={!superuser} onChange={(e) => setEditCompany({ ...editCompany, name: e.target.value })} />
                </label>
                <label className={fieldLabel}>
                  {t.usersIndustry || "Industry"}
                  <select className={fieldInput} value={editCompany.industry} disabled={!superuser} onChange={(e) => setEditCompany({ ...editCompany, industry: e.target.value })}>
                    <option value="">{t.usersIndustryChoose || "Choose industry"}</option>
                    {industries.map((row) => <option key={row.id} value={row.id}>{industryLabel(row.id, lang)}</option>)}
                  </select>
                </label>
                <label className={fieldLabel}>
                  {t.chatTimeout || "Chat timeout (minutes)"}
                  <input className={fieldInput} type="number" min={1} max={10080} step={1} placeholder="e.g. 5" value={editCompany.chat} onChange={(e) => setEditCompany({ ...editCompany, chat: e.target.value })} />
                </label>
                <label className={fieldLabel}>
                  {t.loginKickout || "Login kick-out (minutes)"}
                  <input className={fieldInput} type="number" min={5} max={10080} step={1} placeholder="e.g. 10" value={editCompany.idle} onChange={(e) => setEditCompany({ ...editCompany, idle: e.target.value })} />
                </label>
                <div className="flex gap-2">
                  <button className={"inline-flex items-center gap-2 rounded-full bg-gold-grad font-bold text-[#1a1206] shadow-gold hover:brightness-105 px-4 py-2 disabled:opacity-70 "} type="submit" disabled={!companyEditDirty || action.busy !== ""}>
                    {action.busy === "company-edit" && <BusySpinner onDark />}
                    {action.busy === "company-edit" ? t.knowledgeSaving : t.usersSave}
                    {action.busy === "company-edit" && <SavingDots />}
                  </button>
                  <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]" onClick={() => setEditCompany(null)}>{t.usersCancel}</button>
                </div>
              </form>
              <div className="mt-6">
                <p className="mb-2 text-sm tabular-nums text-slate-300">{companyReady ? recordCountText(companyPeople.length, companyPeople.length) : ""}</p>
                {!companyReady && <SkeletonRows count={3} className="mb-3" />}
                <div className="max-h-48 overflow-y-auto overflow-x-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-card">
                  <table className="w-full min-w-[42rem] border-collapse text-left text-sm">
                    <thead>
                      <tr className="border-b border-[rgba(216,180,106,.25)] bg-[rgba(11,20,38,.65)]">
                        <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">{t.usersName}</th>
                        <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">{t.usersLogin}</th>
                        <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">{t.usersStatus || "Status"}</th>
                      </tr>
                    </thead>
                    <tbody>
                      {companyPeople.map((row: any) => {
                        const on = isOn(row);
                        return (
                          <tr key={row.login} className={lineClass(on) + " cursor-pointer"} onClick={() => setUserDetailLogin(row.login)}>
                            <td className="px-3 py-2.5">{row.name}</td>
                            <td className="px-3 py-2.5">{row.login}</td>
                            {statusCell(row)}
                          </tr>
                        );
                      })}
                      {companyReady && companyPeople.length === 0 && <tr><td className="px-3 py-4 text-slate-500" colSpan={4}>{t.usersEmpty}</td></tr>}
                    </tbody>
                  </table>
                </div>
              </div>
            </FloatPanel>
          )}
          {action.busy === "company-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}

      {data && tab === "role" && (
        <div>
          {roleOpen && (
            <FloatPanel title={t.usersNew || "+ New"} onClose={() => setRoleOpen(false)}>
            <form className="grid gap-2 sm:grid-cols-2" onSubmit={(event) => { event.preventDefault(); if (!roleDirty) return; save("role", "/api/admin/roles", "POST", { company: createRoleCompany, code: roleCode, name: roleName }, () => { setRoleCompany(""); setRoleCode(""); setRoleName(""); setRoleOpen(false); }); }}>
              {superuser && <select className="rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none" value={roleCompany} onChange={(e) => setRoleCompany(e.target.value)}>
                <option value="">{t.usersCompany}</option>
                {liveCompanies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
              </select>}
              <input className="rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none" placeholder={t.usersCode} value={roleCode} onChange={(e) => setRoleCode(e.target.value)} />
              <input className="rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none" placeholder={t.usersName} value={roleName} onChange={(e) => setRoleName(e.target.value)} />
              <div className="flex gap-2">
                <button className={newClass} type="submit" disabled={!roleDirty || action.busy !== ""}>
                  {action.busy === "role" && <BusySpinner onDark />}
                  {action.busy === "role" ? t.knowledgeSaving : createLabel}
                  {action.busy === "role" && <SavingDots />}
                </button>
                <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]" onClick={() => setRoleOpen(false)}>{t.usersCancel}</button>
              </div>
            </form>
            </FloatPanel>
          )}
          {action.busy === "role" && <BusyLine label={t.knowledgeSaving} />}
          <div className="overflow-x-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-card">
            <table className="w-full min-w-[42rem] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-[rgba(216,180,106,.25)] bg-[rgba(11,20,38,.65)]">
                  {pickHead("role", rolePick)}
                  <ColumnHead label={t.usersName} column="name" table={roleTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersCompany} column="companyName" table={roleTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersCode} column="code" table={roleTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersStatus || "Status"} column="status" table={roleTable} placeholder={t.usersFilter} />
                  <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {roleRows.map((row: any) => {
                  const on = isOn(row);
                  const locked = !!row.locked || !!row.builtin;
                  return (
                    <tr key={row.id} className={lineClass(on) + " cursor-pointer"} onClick={() => setRoleDetailId(row.id)}>
                      {pickBox("role", String(row.id), locked)}
                      <td className="px-3 py-2.5">{row.name}</td>
                      <td className="px-3 py-2.5">{row.companyName}</td>
                      <td className="px-3 py-2.5">{row.code}</td>
                      {statusCell(row)}
                      <td className="px-3 py-2.5" onClick={(event) => event.stopPropagation()}>
                        {activateControl(on, () => turnOn("role-active", "/api/admin/roles/" + row.id + "/active", { active: true }))}
                        <button type="button" className="mr-2 rounded-full border border-[rgba(216,180,106,.4)] px-2.5 py-1 text-xs font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]" onClick={() => setEditRole({ id: row.id, name: row.name || "", base: row.name || "" })}>{t.usersEdit}</button>
                        {superuser && <button type="button" className="rounded-full border border-rose-400/50 px-2.5 py-1 text-xs font-semibold text-rose-200 transition-colors hover:bg-rose-500/15 disabled:opacity-40" disabled={locked || action.busy !== ""} onClick={() => { if (locked) return; remove("role-delete", "/api/admin/roles/" + row.id); }}>{t.usersDelete}</button>}
                      </td>
                    </tr>
                  );
                })}
                {roleRows.length === 0 && <tr><td className="px-3 py-4 text-slate-500" colSpan={6}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editRole && (
            <FloatPanel title={t.usersEdit} onClose={() => setEditRole(null)}>
              <form className="space-y-3" onSubmit={(event) => {
                event.preventDefault();
                if (roleEditLocked || !roleEditDirty) return;
                save("role-edit", "/api/admin/roles/" + editRole.id, "PUT", { name: editRole.name }, () => setEditRole(null));
              }}>
                {roleEditLocked && <p className="text-sm text-amber-200">{ROLE_HAS_USERS}</p>}
                <label className={fieldLabel}>
                  {t.usersName}
                  <input className={fieldInput + " disabled:cursor-not-allowed disabled:opacity-60"} placeholder="e.g. Staff" value={editRole.name} disabled={roleEditLocked} onChange={(e) => { if (roleEditLocked) return; setEditRole({ ...editRole, name: e.target.value }); }} />
                </label>
                <div className="flex gap-2">
                  <button className={"inline-flex items-center gap-2 rounded-full bg-gold-grad font-bold text-[#1a1206] shadow-gold hover:brightness-105 px-4 py-2 disabled:opacity-70 "} type="submit" disabled={roleEditLocked || !roleEditDirty || action.busy !== ""}>
                    {action.busy === "role-edit" && <BusySpinner onDark />}
                    {action.busy === "role-edit" ? t.knowledgeSaving : t.usersSave}
                    {action.busy === "role-edit" && <SavingDots />}
                  </button>
                  <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]" onClick={() => setEditRole(null)}>{t.usersCancel}</button>
                </div>
              </form>
            </FloatPanel>
          )}
          {action.busy === "role-edit" && <BusyLine label={t.knowledgeSaving} />}
          {roleDetail && (
            <FloatPanel title={roleDetail.name || t.usersRole} onClose={() => { setRoleDetailId(""); closePerm(); }}>
              {roleHasAssignedUsers(roleDetail) && <p className="mb-3 text-sm text-amber-200">{ROLE_HAS_USERS}</p>}
              <DetailFields rows={[
                { label: t.usersName, value: roleDetail.name || "" },
                { label: t.usersCode, value: roleDetail.code || "" },
                { label: t.usersCompany, value: roleDetail.companyName || roleDetail.company || "" },
                { label: t.usersStatus || "Status", value: statusLabel(roleDetail, t) }
              ]} />
              <div className="mt-5">
                <div className="mb-2 flex items-center justify-between gap-2">
                  <p className="text-xs font-semibold uppercase tracking-wide text-slate-400">{t.usersPermission}</p>
                  {permMode !== "edit" && (
                    <button type="button" className="rounded-full border border-[rgba(216,180,106,.4)] px-2.5 py-1 text-xs font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]" onClick={() => openPerm(roleDetail, "edit")}>{t.usersEdit}</button>
                  )}
                </div>
                {permMode === "edit" && selectedRole === Number(roleDetail.id) ? (
                  <div>
                    <div className="grid gap-2 sm:grid-cols-2">
                      {permissions.map((item: any) => (
                        <label key={item.code} className="flex items-center gap-2 text-sm">
                          <input
                            type="checkbox"
                            checked={checks.indexOf(item.code) >= 0}
                            onChange={() => setChecks(checks.indexOf(item.code) >= 0 ? checks.filter((c: string) => c !== item.code) : checks.concat(item.code))}
                          />
                          {permissionLabel(item.code)}
                        </label>
                      ))}
                    </div>
                    <div className="mt-3 flex gap-2">
                      <button type="button" className={"inline-flex items-center gap-2 rounded-full bg-gold-grad font-bold text-[#1a1206] shadow-gold hover:brightness-105 px-3 py-1.5 text-sm disabled:opacity-70 "} disabled={!permDirty || action.busy !== ""} onClick={() => { if (!permDirty) return; save("permissions", "/api/admin/roles/" + roleDetail.id + "/permissions", "PUT", { permissions: checks }, () => setPermSnap(permKey(checks))); }}>
                        {action.busy === "permissions" && <BusySpinner onDark />}
                        {action.busy === "permissions" ? t.knowledgeSaving : t.usersSave}
                        {action.busy === "permissions" && <SavingDots />}
                      </button>
                      <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-4 py-1.5 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]" onClick={closePerm}>{t.usersCancel}</button>
                    </div>
                    {action.busy === "permissions" && <BusyLine label={t.knowledgeSaving} />}
                  </div>
                ) : (
                  <table className="w-full min-w-[42rem] border-collapse text-left text-sm">
                    <thead>
                      <tr className="border-b border-[rgba(216,180,106,.25)] bg-[rgba(11,20,38,.65)]">
                        <th className="pb-1 text-left text-xs font-medium text-slate-400">{t.usersPermission}</th>
                      </tr>
                    </thead>
                    <tbody>
                      {permissions
                        .filter((item: any) => (roleDetail.permissions || []).indexOf(item.code) >= 0)
                        .map((item: any) => (
                          <tr key={item.code} className="border-t border-[rgba(216,180,106,.12)] transition-colors hover:bg-[rgba(216,180,106,.06)]">
                            <td className="py-1.5 text-slate-200">{permissionLabel(item.code)}</td>
                          </tr>
                        ))}
                      {!(roleDetail.permissions || []).length && (
                        <tr><td className="py-2 text-slate-500">{t.usersEmpty}</td></tr>
                      )}
                    </tbody>
                  </table>
                )}
              </div>
            </FloatPanel>
          )}
        </div>
      )}

      {data && tab === "permission" && (
        <div className="overflow-x-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-card">
          <table className="w-full min-w-[42rem] border-collapse text-left text-sm">
            <thead>
              <tr className="border-b border-[rgba(216,180,106,.25)] bg-[rgba(11,20,38,.65)]">
                <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">#</th>
                <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">{t.usersPermission}</th>
              </tr>
            </thead>
            <tbody>
              {permissions.map((item: any, idx: number) => (
                <tr key={item.code} className="border-t border-[rgba(216,180,106,.12)] transition-colors hover:bg-[rgba(216,180,106,.06)]">
                  <td className="px-2 py-2 text-slate-500 tabular-nums">{idx + 1}</td>
                  <td className="px-2 py-2 text-slate-100">{permissionLabel(item.code)}</td>
                </tr>
              ))}
              {permissions.length === 0 && (
                <tr><td className="px-3 py-4 text-slate-500" colSpan={2}>{t.usersEmpty}</td></tr>
              )}
            </tbody>
          </table>
        </div>
      )}

      {data && tab === "user" && (
        <div>
          {userOpen && (
            <FloatPanel title={t.usersNew || "+ New"} onClose={() => setUserOpen(false)}>
            <form className="space-y-3" autoComplete="off" onSubmit={(event) => { event.preventDefault(); if (!userDirty) return; save("user", "/api/admin/users", "POST", { login, email, name: person, password, company: createCompanyCode, role: userRole }, () => { setLogin(""); setEmail(""); setPerson(""); setPassword(""); setShowPassword(false); setUserCompany(superuser ? "" : ownCompany); setUserRole(""); setUserOpen(false); }); }}>
              {/* Hidden decoy inputs absorb browser autofill before the real fields */}
              <input type="text" name="username" style={{ display: "none" }} readOnly autoComplete="username" />
              <input type="password" name="password" style={{ display: "none" }} readOnly autoComplete="current-password" />
              <label className={fieldLabel}>
                {t.usersLogin}
                <input className={fieldInput} placeholder="e.g. rainelim" autoComplete="new-password" name="new-login" value={login} onChange={(e) => setLogin(e.target.value)} />
              </label>
              <label className={fieldLabel}>
                {t.usersEmail || "Email"}
                <input className={fieldInput} placeholder="e.g. raine@example.com" autoComplete="new-password" name="new-email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
              </label>
              <label className={fieldLabel}>
                {t.usersName}
                <input className={fieldInput} placeholder="e.g. Raine Lim" autoComplete="new-password" name="new-name" value={person} onChange={(e) => setPerson(e.target.value)} />
              </label>
              <div>
                <label className={fieldLabel} htmlFor="new-user-password">{t.usersPassword}</label>
                <div className="relative mt-1">
                  <input id="new-user-password" className="w-full rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 pr-10 text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none" type={showPassword ? "text" : "password"} placeholder="e.g. at least 8 characters" autoComplete="new-password" value={password} onChange={(e) => setPassword(e.target.value)} />
                  <button type="button" aria-label={showPassword ? "Hide password" : "Show password"} className="absolute inset-y-0 right-0 flex items-center px-3 text-slate-400 hover:text-slate-200" onClick={() => setShowPassword((current) => !current)}>
                    {showPassword ? (
                      <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19M1 1l22 22" /><circle cx="12" cy="12" r="3" /></svg>
                    ) : (
                      <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" /><circle cx="12" cy="12" r="3" /></svg>
                    )}
                  </button>
                </div>
              </div>
              {superuser && <label className={fieldLabel}>
                {t.usersCompany}
                <select className={fieldInput} value={userCompany} onChange={(e) => { setUserCompany(e.target.value); setUserRole(""); }}>
                  <option value="">Choose a company</option>
                  {liveCompanies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
                </select>
              </label>}
              <label className={fieldLabel}>
                {t.usersRole}
                <select className={fieldInput} value={userRole} onChange={(e) => setUserRole(e.target.value)}>
                  <option value="">Choose a role</option>
                  {companyRoles.map((row: any) => <option key={row.id} value={row.code}>{accountRoleOptionLabel(row, t)}</option>)}
                </select>
              </label>
              <div className="flex gap-2">
                <button className={newClass} type="submit" disabled={!userDirty || action.busy !== ""}>
                  {action.busy === "user" && <BusySpinner onDark />}
                  {action.busy === "user" ? t.knowledgeSaving : createLabel}
                  {action.busy === "user" && <SavingDots />}
                </button>
                <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]" onClick={() => { setShowPassword(false); setUserOpen(false); }}>{t.usersCancel}</button>
              </div>
            </form>
            </FloatPanel>
          )}
          {action.busy === "user" && <BusyLine label={t.knowledgeSaving} />}
          <div className="overflow-x-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-card">
            <table className="w-full min-w-[42rem] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-[rgba(216,180,106,.25)] bg-[rgba(11,20,38,.65)]">
                  {pickHead("user", userPick)}
                  <ColumnHead label={t.usersName} column="name" table={userTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersLogin} column="login" table={userTable} placeholder={t.usersFilter} />
                  <ColumnHead label={t.usersEmail || "Email"} column="email" table={userTable} placeholder={t.usersFilter} />
                  {superuser && <ColumnHead label={t.usersCompany} column="companyName" table={userTable} placeholder={t.usersFilter} />}
                  <ColumnHead label={t.usersStatus || "Status"} column="status" table={userTable} placeholder={t.usersFilter} />
                  <th className="px-3 py-3 text-left align-top text-xs font-semibold uppercase tracking-wide text-[#f1dba4]">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {userRows.map((row: any) => {
                  const on = isOn(row);
                  return (
                    <tr key={row.login} className={lineClass(on) + " cursor-pointer"} onClick={() => setUserDetailLogin(row.login)}>
                      {pickBox("user", String(row.login), false)}
                      <td className="px-3 py-2.5">{row.name}</td>
                      <td className="px-3 py-2.5">{row.login}</td>
                      <td className="px-2 py-2 text-slate-400">{row.email || ""}</td>
                      {superuser && <td className="px-3 py-2.5">{row.companyName}</td>}
                      {statusCell(row)}
                      <td className="px-3 py-2.5" onClick={(event) => event.stopPropagation()}>
                        {activateControl(on, () => turnOn("user-active", "/api/admin/users/active", { login: row.login, active: true }))}
                        <button type="button" className="mr-2 rounded-full border border-[rgba(216,180,106,.4)] px-2.5 py-1 text-xs font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.12)]" onClick={() => { setShowEditPassword(false); setEditUser({ login: row.login, email: row.email || "", baseEmail: row.email || "", name: row.name || "", baseName: row.name || "", password: "", company: row.company || "", baseCompany: row.company || "", role: row.role || (row.roles || [])[0] || "", baseRole: row.role || (row.roles || [])[0] || "", lastOwner: !!row.lastOwner }); }}>{t.usersEdit}</button>
                        {superuser && <button type="button" className="rounded-full border border-rose-400/50 px-2.5 py-1 text-xs font-semibold text-rose-200 transition-colors hover:bg-rose-500/15 disabled:opacity-40" title={row.lastOwner ? t.usersKeepOwner : undefined} disabled={userDeleteRefused(row, superuser) || action.busy !== ""} onClick={() => { if (userDeleteRefused(row, superuser)) return; remove("user-delete", "/api/admin/users?login=" + encodeURIComponent(row.login)); }}>{t.usersDelete}</button>}
                      </td>
                    </tr>
                  );
                })}
                {userRows.length === 0 && <tr><td className="px-3 py-4 text-slate-500" colSpan={superuser ? 7 : 6}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editUser && (
            <FloatPanel title={t.usersEdit} onClose={() => { setShowEditPassword(false); setEditUser(null); }}>
              <form className="space-y-3" autoComplete="off" onSubmit={(event) => {
                event.preventDefault();
                if (!userEditDirty) return;
                save("user-edit", "/api/admin/users", "PUT", { login: editUser.login, email: editUser.email, name: editUser.name, password: editUser.password, company: editCompanyCode, role: editUser.role }, () => { setShowEditPassword(false); setEditUser(null); });
              }}>
                <input type="text" name="username" style={{ display: "none" }} readOnly autoComplete="username" />
                <input type="password" name="password" style={{ display: "none" }} readOnly autoComplete="current-password" />
                <div>
                  <div className={fieldLabel}>{t.usersLogin}</div>
                  <p className="mt-1 text-sm text-slate-100">{editUser.login}</p>
                </div>
                <label className={fieldLabel}>
                  {t.usersEmail || "Email"}
                  <input className={fieldInput} placeholder="e.g. raine@example.com" autoComplete="new-password" name="edit-email" type="email" value={editUser.email} onChange={(e) => setEditUser({ ...editUser, email: e.target.value })} />
                </label>
                <label className={fieldLabel}>
                  {t.usersName}
                  <input className={fieldInput} placeholder="e.g. Raine Lim" autoComplete="new-password" name="edit-name" value={editUser.name} onChange={(e) => setEditUser({ ...editUser, name: e.target.value })} />
                </label>
                <div>
                  <label className={fieldLabel} htmlFor="edit-user-password">{t.usersPassword}</label>
                  <div className="relative mt-1">
                    <input id="edit-user-password" className="w-full rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 pr-10 text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none" type={showEditPassword ? "text" : "password"} placeholder="e.g. at least 8 characters" autoComplete="new-password" value={editUser.password} onChange={(e) => setEditUser({ ...editUser, password: e.target.value })} />
                    <button type="button" aria-label={showEditPassword ? "Hide password" : "Show password"} className="absolute inset-y-0 right-0 flex items-center px-3 text-slate-400 hover:text-slate-200" onClick={() => setShowEditPassword((current) => !current)}>
                      {showEditPassword ? (
                        <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19M1 1l22 22" /><circle cx="12" cy="12" r="3" /></svg>
                      ) : (
                        <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" /><circle cx="12" cy="12" r="3" /></svg>
                      )}
                    </button>
                  </div>
                </div>
                {superuser && <label className={fieldLabel}>
                  {t.usersCompany}
                  <select className={fieldInput + " disabled:opacity-70"} value={editUser.company} disabled={editUser.lastOwner} onChange={(e) => setEditUser({ ...editUser, company: e.target.value, role: "" })}>
                    <option value="">Choose a company</option>
                    {companyChoices(editUser.company).map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
                  </select>
                </label>}
                <label className={fieldLabel}>
                  {t.usersRole}
                  <select className={fieldInput} value={editUser.role} onChange={(e) => setEditUser({ ...editUser, role: e.target.value })}>
                    <option value="">Choose a role</option>
                    {editRoles.map((row: any) => <option key={row.id} value={row.code}>{accountRoleOptionLabel(row, t)}</option>)}
                  </select>
                </label>
                {editUser.lastOwner && <p className="text-sm text-slate-400">{t.usersKeepOwner}</p>}
                <div className="flex gap-2">
                  <button className={"inline-flex items-center gap-2 rounded-full bg-gold-grad font-bold text-[#1a1206] shadow-gold hover:brightness-105 px-4 py-2 disabled:opacity-70 "} type="submit" disabled={!userEditDirty || action.busy !== ""}>
                    {action.busy === "user-edit" && <BusySpinner onDark />}
                    {action.busy === "user-edit" ? t.knowledgeSaving : t.usersSave}
                    {action.busy === "user-edit" && <SavingDots />}
                  </button>
                  <button type="button" className="rounded-full border border-[rgba(216,180,106,.45)] px-4 py-2 text-sm font-semibold text-[#f1dba4] transition hover:bg-[rgba(216,180,106,.1)]" onClick={() => { setShowEditPassword(false); setEditUser(null); }}>{t.usersCancel}</button>
                </div>
              </form>
            </FloatPanel>
          )}
          {action.busy === "user-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}
      {userDetail && (
        <FloatPanel title={userDetail.name || userDetail.login} onClose={() => setUserDetailLogin("")}>
          <DetailFields rows={[
            { label: t.usersLogin, value: userDetail.login || "" },
            { label: t.usersEmail || "Email", value: userDetail.email || "" },
            { label: t.usersName, value: userDetail.name || "" },
            { label: t.usersCompany, value: userDetail.companyName || userDetail.company || "" },
            { label: t.usersStatus || "Status", value: statusLabel(userDetail, t) }
          ]} />
          <div className="mt-4">
            <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-400">{t.usersRole}</p>
            {(() => {
              const roleCodes: string[] = Array.isArray(userDetail.roles) && userDetail.roles.length
                ? userDetail.roles
                : (userDetail.role ? [userDetail.role] : []);
              if (roleCodes.length === 0) {
                return <p className="text-sm text-slate-500">{t.usersEmpty}</p>;
              }
              return (
                <table className="w-full min-w-[42rem] border-collapse text-left text-sm">
                  <thead>
                    <tr className="border-b border-[rgba(216,180,106,.25)] bg-[rgba(11,20,38,.65)]">
                      <th className="pb-1 text-left text-xs font-medium text-slate-400">{t.usersRole}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {roleCodes.map((code: string) => (
                      <tr key={code} className="border-t border-[rgba(216,180,106,.12)] transition-colors hover:bg-[rgba(216,180,106,.06)]">
                        <td className="py-1.5 text-slate-200">{accountRoleLabel(code, t)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              );
            })()}
          </div>
        </FloatPanel>
      )}
      {confirmGate.dialog}
    </section>
  );
}
