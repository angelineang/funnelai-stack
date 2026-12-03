import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode, colonyPlan } from "../lib/colony";
import { hoverSlate, hoverTeal, hoverTealChip } from "../lib/hover";

function permKey(codes: string[]) {
  return codes.map((code) => String(code)).sort().join("\n");
}

function useDirectoryTable() {
  const [filter, setFilter] = useState("");
  const [sortKey, setSortKey] = useState("");
  const [sortDir, setSortDir] = useState<"asc" | "desc">("asc");
  function toggle(key: string) {
    setSortKey((current) => {
      if (current === key) {
        setSortDir((dir) => (dir === "asc" ? "desc" : "asc"));
        return current;
      }
      setSortDir("asc");
      return key;
    });
  }
  return { filter, setFilter, sortKey, sortDir, toggle };
}

function sortFilter(rows: any[], table: { filter: string; sortKey: string; sortDir: "asc" | "desc" }, textOf: (row: any) => string, valueOf: (row: any, key: string) => string) {
  const needle = table.filter.trim().toLowerCase();
  const matched = rows.filter((row) => !needle || textOf(row).toLowerCase().indexOf(needle) >= 0);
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

function SortHead({ label, column, table }: { label: string; column: string; table: { sortKey: string; sortDir: "asc" | "desc"; toggle: (key: string) => void } }) {
  const mark = table.sortKey === column ? (table.sortDir === "asc" ? " ↑" : " ↓") : "";
  return (
    <th className="px-2 py-2 text-left font-medium">
      <button type="button" className="text-xs uppercase tracking-wide text-slate-400 transition-colors hover:text-slate-200" onClick={() => table.toggle(column)}>
        {label}{mark}
      </button>
    </th>
  );
}

const ACCOUNT_ROLES = ["owner", "staff", "admin"];

function accountRoleLabel(code: string, t: Record<string, string>) {
  if (code === "owner") return t.roleOwner || "Owner";
  if (code === "staff") return t.roleStaff || "Staff";
  if (code === "admin") return t.roleAdmin || "Admin";
  return code;
}

function accountRoleOptionLabel(row: { code: string; name?: string }, t: Record<string, string>) {
  if (ACCOUNT_ROLES.indexOf(row.code) >= 0) return accountRoleLabel(row.code, t);
  return row.name || row.code;
}

function accountRoles(rows: any[], companyCode: string, current?: string) {
  return rows
    .filter((row) => row.company === companyCode && (ACCOUNT_ROLES.indexOf(row.code) >= 0 || (!!current && row.code === current)))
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

export function UserConfig({ t, onColony }: { t: Record<string, string>; onColony: (code: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [tab, setTab] = useState<"company" | "role" | "permission" | "user">("company");
  const [companyCode, setCompanyCode] = useState("");
  const [companyName, setCompanyName] = useState("");
  const [roleCompany, setRoleCompany] = useState("");
  const [roleCode, setRoleCode] = useState("");
  const [roleName, setRoleName] = useState("");
  const [selectedRole, setSelectedRole] = useState<number | "">("");
  const [checks, setChecks] = useState<string[]>([]);
  const [login, setLogin] = useState("");
  const [person, setPerson] = useState("");
  const [password, setPassword] = useState("");
  const [userCompany, setUserCompany] = useState("");
  const [userRole, setUserRole] = useState("");
  const [permSnap, setPermSnap] = useState("");
  const [editCompany, setEditCompany] = useState<{ code: string; name: string; base: string } | null>(null);
  const [editRole, setEditRole] = useState<{ id: number; name: string; base: string } | null>(null);
  const [editUser, setEditUser] = useState<{ login: string; name: string; baseName: string; password: string; company: string; baseCompany: string; role: string; baseRole: string; lastOwner: boolean } | null>(null);
  const companyTable = useDirectoryTable();
  const roleTable = useDirectoryTable();
  const permTable = useDirectoryTable();
  const userTable = useDirectoryTable();
  const action = useActionLock();
  const companyDirty = companyCode.trim() !== "" && companyName.trim() !== "";
  const roleDirty = roleCompany.trim() !== "" && roleCode.trim() !== "" && roleName.trim() !== "";
  const userDirty = login.trim() !== "" && person.trim() !== "" && password.trim() !== "" && userCompany.trim() !== "" && userRole.trim() !== "";
  const permDirty = permKey(checks) !== permSnap;
  const companyEditDirty = !!editCompany && editCompany.name.trim() !== "" && editCompany.name.trim() !== editCompany.base;
  const roleEditDirty = !!editRole && editRole.name.trim() !== "" && editRole.name.trim() !== editRole.base;
  const userEditDirty = !!editUser && editUser.name.trim() !== "" && editUser.company.trim() !== "" && editUser.role.trim() !== "" && (
    editUser.name.trim() !== editUser.baseName || editUser.password !== "" || editUser.company !== editUser.baseCompany || editUser.role !== editUser.baseRole
  );

  async function load() {
    setData(await api("/api/admin/directory"));
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, []);
  useEffect(() => {
    const list = data?.companies || [];
    if (list.length === 1) {
      setUserCompany((current) => current || list[0].code);
    }
  }, [data]);

  const companies = data?.companies || [];
  const roles = data?.roles || [];
  const permissions = data?.permissions || [];
  const users = data?.users || [];
  const role = roles.find((row: any) => row.id === selectedRole);
  const companyRoles = accountRoles(roles, userCompany);
  const editRoles = accountRoles(roles, editUser ? editUser.company : "", editUser ? editUser.role : "")
    .filter((row: any) => !editUser || !editUser.lastOwner || row.code === "owner");

  async function save(key: string, path: string, method: string, body: unknown, clear: () => void) {
    if (!action.start(key)) return;
    setError("");
    setNote("");
    try {
      await api(path, body == null
        ? { method }
        : { method, headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
      clear();
      setNote(t.usersSaved);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Save failed");
    } finally {
      action.finish();
    }
  }

  function remove(key: string, path: string) {
    if (!window.confirm(t.usersDelete + "?")) return;
    save(key, path, "DELETE", null, () => {
      setEditCompany(null);
      setEditRole(null);
      setEditUser(null);
    });
  }

  function openRole(row: any) {
    const id = Number(row.id);
    const nextChecks = Array.isArray(row.permissions) ? row.permissions.slice() : [];
    setSelectedRole(id);
    setChecks(nextChecks);
    setPermSnap(permKey(nextChecks));
  }

  const companyRows = sortFilter(companies, companyTable, (row) => [row.name, row.code, colonyCode(row.colony, row.code)].join(" "), (row, key) => key === "colony" ? colonyCode(row.colony, row.code) : String(row[key] || ""));
  const roleRows = sortFilter(roles, roleTable, (row) => [row.companyName, row.name, row.code].join(" "), (row, key) => String(row[key] || ""));
  const permRows = sortFilter(roles, permTable, (row) => [row.companyName, row.name, (row.permissions || []).join(" ")].join(" "), (row, key) => key === "permissions" ? (row.permissions || []).join(", ") : String(row[key] || ""));
  const userRows = sortFilter(users, userTable, (row) => [row.name, row.login, row.companyName, shownRoles(row, t)].join(" "), (row, key) => key === "roles" ? shownRoles(row, t) : String(row[key] || ""));

  const tabClass = (id: string) => "rounded-full px-3 py-1 text-sm " + (tab === id ? "bg-teal-800 text-white " + hoverTealChip : "text-slate-300 " + hoverSlate);

  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-semibold">{t.usersTitle}</h1>
      <div className="flex flex-wrap gap-2 border-b border-slate-800 pb-3">
        <button type="button" className={tabClass("company")} onClick={() => setTab("company")}>{t.usersCompany}</button>
        <button type="button" className={tabClass("role")} onClick={() => setTab("role")}>{t.usersRole}</button>
        <button type="button" className={tabClass("permission")} onClick={() => setTab("permission")}>{t.usersPermission}</button>
        <button type="button" className={tabClass("user")} onClick={() => setTab("user")}>{t.usersCreate}</button>
      </div>
      {error && <p className="text-sm text-red-300">{error}</p>}
      {note && <p className="text-sm text-teal-300">{note}</p>}

      {tab === "company" && (
        <div>
          <form className="grid gap-2 sm:grid-cols-2" onSubmit={(event) => { event.preventDefault(); if (!companyDirty) return; save("company", "/api/admin/companies", "POST", { code: companyCode, name: companyName }, () => { setCompanyCode(""); setCompanyName(""); }); }}>
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersCode} value={companyCode} onChange={(e) => setCompanyCode(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersName} value={companyName} onChange={(e) => setCompanyName(e.target.value)} />
            <button className={"inline-flex w-fit items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!companyDirty || action.busy !== ""}>
              {action.busy === "company" && <BusySpinner onDark />}
              {action.busy === "company" ? t.knowledgeSaving : t.usersSave}
              {action.busy === "company" && <SavingDots />}
            </button>
          </form>
          {action.busy === "company" && <BusyLine label={t.knowledgeSaving} />}
          <input className="mt-4 w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={companyTable.filter} onChange={(e) => companyTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersName} column="name" table={companyTable} />
                  <SortHead label={t.usersCode} column="code" table={companyTable} />
                  <SortHead label={t.usersColony} column="colony" table={companyTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {companyRows.map((row: any) => (
                  <tr key={row.code} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2">{row.code}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"rounded bg-teal-900 px-1.5 py-0.5 text-[10px] font-medium text-teal-100 " + hoverTealChip} onClick={() => onColony(colonyCode(row.colony, row.code))}>
                        {colonyPlan(t, colonyCode(row.colony, row.code)).title}
                      </button>
                    </td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setEditCompany({ code: row.code, name: row.name || "", base: row.name || "" })}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800" disabled={action.busy !== ""} onClick={() => remove("company-delete", "/api/admin/companies/" + encodeURIComponent(row.code))}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {companyRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={4}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editCompany && (
            <form className="mt-3 flex flex-wrap items-center gap-2" onSubmit={(event) => { event.preventDefault(); if (!companyEditDirty) return; save("company-edit", "/api/admin/companies/" + encodeURIComponent(editCompany.code), "PUT", { name: editCompany.name }, () => setEditCompany(null)); }}>
              <span className="text-sm text-slate-400">{editCompany.code}</span>
              <input className="rounded bg-slate-900 p-2" value={editCompany.name} onChange={(e) => setEditCompany({ ...editCompany, name: e.target.value })} />
              <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!companyEditDirty || action.busy !== ""}>
                {action.busy === "company-edit" && <BusySpinner onDark />}
                {action.busy === "company-edit" ? t.knowledgeSaving : t.usersSave}
                {action.busy === "company-edit" && <SavingDots />}
              </button>
              <button type="button" className={"rounded bg-slate-800 px-3 py-2 " + hoverSlate} onClick={() => setEditCompany(null)}>{t.usersCancel}</button>
            </form>
          )}
          {action.busy === "company-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}

      {tab === "role" && (
        <div>
          <form className="grid gap-2 sm:grid-cols-3" onSubmit={(event) => { event.preventDefault(); if (!roleDirty) return; save("role", "/api/admin/roles", "POST", { company: roleCompany, code: roleCode, name: roleName }, () => { setRoleCompany(""); setRoleCode(""); setRoleName(""); }); }}>
            <select className="rounded bg-slate-900 p-2" value={roleCompany} onChange={(e) => setRoleCompany(e.target.value)}>
              <option value="">{t.usersCompany}</option>
              {companies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
            </select>
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersCode} value={roleCode} onChange={(e) => setRoleCode(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersName} value={roleName} onChange={(e) => setRoleName(e.target.value)} />
            <button className={"inline-flex w-fit items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!roleDirty || action.busy !== ""}>
              {action.busy === "role" && <BusySpinner onDark />}
              {action.busy === "role" ? t.knowledgeSaving : t.usersSave}
              {action.busy === "role" && <SavingDots />}
            </button>
          </form>
          {action.busy === "role" && <BusyLine label={t.knowledgeSaving} />}
          <input className="mt-4 w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={roleTable.filter} onChange={(e) => roleTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersCompany} column="companyName" table={roleTable} />
                  <SortHead label={t.usersName} column="name" table={roleTable} />
                  <SortHead label={t.usersCode} column="code" table={roleTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {roleRows.map((row: any) => (
                  <tr key={row.id} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.companyName}</td>
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2">{row.code}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setEditRole({ id: row.id, name: row.name || "", base: row.name || "" })}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800 disabled:opacity-40" disabled={!!row.locked || !!row.builtin || action.busy !== ""} onClick={() => remove("role-delete", "/api/admin/roles/" + row.id)}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {roleRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={4}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editRole && (
            <form className="mt-3 flex flex-wrap items-center gap-2" onSubmit={(event) => { event.preventDefault(); if (!roleEditDirty) return; save("role-edit", "/api/admin/roles/" + editRole.id, "PUT", { name: editRole.name }, () => setEditRole(null)); }}>
              <input className="rounded bg-slate-900 p-2" value={editRole.name} onChange={(e) => setEditRole({ ...editRole, name: e.target.value })} />
              <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!roleEditDirty || action.busy !== ""}>
                {action.busy === "role-edit" && <BusySpinner onDark />}
                {action.busy === "role-edit" ? t.knowledgeSaving : t.usersSave}
                {action.busy === "role-edit" && <SavingDots />}
              </button>
              <button type="button" className={"rounded bg-slate-800 px-3 py-2 " + hoverSlate} onClick={() => setEditRole(null)}>{t.usersCancel}</button>
            </form>
          )}
          {action.busy === "role-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}

      {tab === "permission" && (
        <div>
          <input className="w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={permTable.filter} onChange={(e) => permTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersCompany} column="companyName" table={permTable} />
                  <SortHead label={t.usersRole} column="name" table={permTable} />
                  <SortHead label={t.usersPermission} column="permissions" table={permTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {permRows.map((row: any) => (
                  <tr key={row.id} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.companyName}</td>
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2 text-slate-300">{(row.permissions || []).join(", ") || "—"}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => openRole(row)}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800 disabled:opacity-40" disabled={!!row.locked || !(row.permissions || []).length || action.busy !== ""} onClick={() => { if (row.locked || !window.confirm(t.usersDelete + "?")) return; save("permissions", "/api/admin/roles/" + row.id + "/permissions", "PUT", { permissions: [] }, () => { setChecks([]); setPermSnap(permKey([])); setSelectedRole(""); }); }}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {permRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={4}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {role && (
            <div className="mt-4 space-y-2">
              {role.locked && <p className="text-sm text-slate-400">{t.usersLocked}</p>}
              <div className="grid gap-2 sm:grid-cols-2">
                {permissions.map((item: any) => (
                  <label key={item.code} className="flex items-center gap-2 text-sm">
                    <input
                      type="checkbox"
                      checked={role.locked || checks.indexOf(item.code) >= 0}
                      disabled={role.locked}
                      onChange={() => setChecks(checks.indexOf(item.code) >= 0 ? checks.filter((code) => code !== item.code) : checks.concat(item.code))}
                    />
                    {t[item.code] || item.code}
                  </label>
                ))}
              </div>
              {!role.locked && (
                <>
                  <button type="button" className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} disabled={!permDirty || action.busy !== ""} onClick={() => { if (!permDirty) return; save("permissions", "/api/admin/roles/" + role.id + "/permissions", "PUT", { permissions: checks }, () => setPermSnap(permKey(checks))); }}>
                    {action.busy === "permissions" && <BusySpinner onDark />}
                    {action.busy === "permissions" ? t.knowledgeSaving : t.usersSave}
                    {action.busy === "permissions" && <SavingDots />}
                  </button>
                  {action.busy === "permissions" && <BusyLine label={t.knowledgeSaving} />}
                </>
              )}
            </div>
          )}
        </div>
      )}

      {tab === "user" && (
        <div>
          <form className="grid gap-2 sm:grid-cols-2" onSubmit={(event) => { event.preventDefault(); if (!userDirty) return; save("user", "/api/admin/users", "POST", { login, name: person, password, company: userCompany, role: userRole }, () => { setLogin(""); setPerson(""); setPassword(""); setUserCompany(""); setUserRole(""); }); }}>
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersLogin} value={login} onChange={(e) => setLogin(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" placeholder={t.usersName} value={person} onChange={(e) => setPerson(e.target.value)} />
            <input className="rounded bg-slate-900 p-2" type="password" placeholder={t.usersPassword} value={password} onChange={(e) => setPassword(e.target.value)} />
            <select className="rounded bg-slate-900 p-2" value={userCompany} onChange={(e) => { setUserCompany(e.target.value); setUserRole(""); }}>
              <option value="">{t.usersCompany}</option>
              {companies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
            </select>
            <select className="rounded bg-slate-900 p-2" value={userRole} onChange={(e) => setUserRole(e.target.value)}>
              <option value="">{t.usersRole}</option>
              {companyRoles.map((row: any) => <option key={row.id} value={row.code}>{accountRoleOptionLabel(row, t)}</option>)}
            </select>
            <button className={"inline-flex w-fit items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!userDirty || action.busy !== ""}>
              {action.busy === "user" && <BusySpinner onDark />}
              {action.busy === "user" ? t.knowledgeSaving : t.usersSave}
              {action.busy === "user" && <SavingDots />}
            </button>
          </form>
          {action.busy === "user" && <BusyLine label={t.knowledgeSaving} />}
          <input className="mt-4 w-full max-w-xs rounded bg-slate-900 p-2 text-sm" placeholder={t.usersFilter} value={userTable.filter} onChange={(e) => userTable.setFilter(e.target.value)} />
          <div className="mt-2 overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr>
                  <SortHead label={t.usersName} column="name" table={userTable} />
                  <SortHead label={t.usersLogin} column="login" table={userTable} />
                  <SortHead label={t.usersCompany} column="companyName" table={userTable} />
                  <SortHead label={t.usersRole} column="roles" table={userTable} />
                  <th className="px-2 py-2 text-left text-xs uppercase tracking-wide text-slate-400">{t.usersActions}</th>
                </tr>
              </thead>
              <tbody>
                {userRows.map((row: any) => (
                  <tr key={row.login} className="border-t border-slate-800">
                    <td className="px-2 py-2">{row.name}</td>
                    <td className="px-2 py-2">{row.login}</td>
                    <td className="px-2 py-2">{row.companyName}</td>
                    <td className="px-2 py-2">{shownRoles(row, t)}</td>
                    <td className="px-2 py-2">
                      <button type="button" className={"mr-2 rounded bg-slate-800 px-2 py-1 text-xs " + hoverSlate} onClick={() => setEditUser({ login: row.login, name: row.name || "", baseName: row.name || "", password: "", company: row.company || "", baseCompany: row.company || "", role: row.role || (row.roles || [])[0] || "", baseRole: row.role || (row.roles || [])[0] || "", lastOwner: !!row.lastOwner })}>{t.usersEdit}</button>
                      <button type="button" className="rounded px-2 py-1 text-xs text-red-300 transition-colors hover:bg-slate-800 disabled:opacity-40" title={row.lastOwner ? t.usersKeepOwner : undefined} disabled={!!row.lastOwner || action.busy !== ""} onClick={() => { if (row.lastOwner) return; remove("user-delete", "/api/admin/users?login=" + encodeURIComponent(row.login)); }}>{t.usersDelete}</button>
                    </td>
                  </tr>
                ))}
                {userRows.length === 0 && <tr><td className="px-2 py-3 text-slate-500" colSpan={5}>{t.usersEmpty}</td></tr>}
              </tbody>
            </table>
          </div>
          {editUser && (
            <form className="mt-3 grid gap-2 sm:grid-cols-2" onSubmit={(event) => { event.preventDefault(); if (!userEditDirty) return; save("user-edit", "/api/admin/users", "PUT", { login: editUser.login, name: editUser.name, password: editUser.password, company: editUser.company, role: editUser.role }, () => setEditUser(null)); }}>
              <div className="text-sm text-slate-400 sm:col-span-2">{editUser.login}</div>
              <input className="rounded bg-slate-900 p-2" value={editUser.name} onChange={(e) => setEditUser({ ...editUser, name: e.target.value })} />
              <input className="rounded bg-slate-900 p-2" type="password" placeholder={t.usersPassword} value={editUser.password} onChange={(e) => setEditUser({ ...editUser, password: e.target.value })} />
              <select className="rounded bg-slate-900 p-2 disabled:opacity-70" value={editUser.company} disabled={editUser.lastOwner} onChange={(e) => setEditUser({ ...editUser, company: e.target.value, role: "" })}>
                <option value="">{t.usersCompany}</option>
                {companies.map((row: any) => <option key={row.code} value={row.code}>{row.name}</option>)}
              </select>
              <select className="rounded bg-slate-900 p-2" value={editUser.role} onChange={(e) => setEditUser({ ...editUser, role: e.target.value })}>
                <option value="">{t.usersRole}</option>
                {editRoles.map((row: any) => <option key={row.id} value={row.code}>{accountRoleOptionLabel(row, t)}</option>)}
              </select>
              {editUser.lastOwner && <p className="text-sm text-slate-400 sm:col-span-2">{t.usersKeepOwner}</p>}
              <div className="flex gap-2">
                <button className={"inline-flex items-center gap-2 rounded bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!userEditDirty || action.busy !== ""}>
                  {action.busy === "user-edit" && <BusySpinner onDark />}
                  {action.busy === "user-edit" ? t.knowledgeSaving : t.usersSave}
                  {action.busy === "user-edit" && <SavingDots />}
                </button>
                <button type="button" className={"rounded bg-slate-800 px-3 py-2 " + hoverSlate} onClick={() => setEditUser(null)}>{t.usersCancel}</button>
              </div>
            </form>
          )}
          {action.busy === "user-edit" && <BusyLine label={t.knowledgeSaving} />}
        </div>
      )}
    </section>
  );
}
