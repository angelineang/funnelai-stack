import { type ChangeEvent, useEffect, useRef, useState } from "react";
import { industryLabel } from "../lib/industries";
import { LOGO_ACCEPT, logoProblem, uploadCompanyLogo } from "../lib/logo";
import type { Lang } from "../lib/types";
import { SkeletonRows } from "../components/Skeleton";
import { api } from "../lib/api";
import { useRememberedTab } from "../lib/tabMemory";

function roleLabel(roles: string[], t: Record<string, string>) {
  if (roles.indexOf("superuser") >= 0) return t.roleSuperuser || "Superuser";
  if (roles.indexOf("owner") >= 0) return t.roleOwner || "Owner";
  if (roles.indexOf("admin") >= 0) return t.roleAdmin || "Admin";
  if (roles.indexOf("staff") >= 0) return t.roleStaff || "Staff";
  return roles[0] || "—";
}
function Field({ label, value }: { label: string; value: string }) {
  return <div><dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">{label}</dt><dd className="mt-1 break-all text-slate-100">{value || "—"}</dd></div>;
}
const inputCls = "mt-1 w-full rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-slate-100 placeholder:text-slate-500 focus:border-[rgba(216,180,106,.6)] focus:outline-none";
const labelCls = "text-xs font-semibold uppercase tracking-wide text-slate-500";
const btnCls = "rounded-full bg-teal-700 px-4 py-2 text-sm font-semibold text-white transition-colors hover:bg-teal-600 disabled:opacity-60";
type Settings = { contactPhone: string; billingContactName: string; billingContactEmail: string; billingContactPhone: string; notifyEmail: boolean; notifyWhatsapp: boolean; preferredLanguage: string; preferredTimezone: string; preferredCurrency: string; sessionSeenAt: string };
const empty: Settings = { contactPhone: "", billingContactName: "", billingContactEmail: "", billingContactPhone: "", notifyEmail: true, notifyWhatsapp: false, preferredLanguage: "", preferredTimezone: "Asia/Kuala_Lumpur", preferredCurrency: "MYR", sessionSeenAt: "" };

export function UserDetails({ t, displayName, email, username, contactPhone, onContactPhone, company, companyName, roles, logo, canEdit, industry, lang, setLang, onLogo }: {
  t: Record<string, string>; displayName: string; email: string; username: string; contactPhone: string;
  onContactPhone: (next: string) => void; company: string; companyName: string; roles: string[]; logo: string;
  canEdit: boolean; industry: string; lang: Lang; setLang: (l: Lang) => void; onLogo: (code: string, next: string) => void;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [error, setError] = useState(""); const [busy, setBusy] = useState(false); const [broken, setBroken] = useState(false);
  const [s, setS] = useState<Settings>({ ...empty, contactPhone: contactPhone || "" });
  const [base, setBase] = useState<Settings>({ ...empty, contactPhone: contactPhone || "" });
  const [note, setNote] = useState(""); const [saving, setSaving] = useState(false);
  const [curPw, setCurPw] = useState(""); const [newPw, setNewPw] = useState(""); const [pwNote, setPwNote] = useState("");
  const companyLabel = companyName.trim() || company; const shown = logo || "";
  useEffect(() => { setBroken(false); }, [shown]);
  useEffect(() => {
    let stopped = false;
    api("/api/auth/account-settings").then((body: any) => {
      if (stopped) return;
      const next: Settings = { ...empty, ...body, notifyEmail: body.notifyEmail !== false, notifyWhatsapp: body.notifyWhatsapp === true };
      setS(next); setBase(next);
      if (next.preferredLanguage === "en" || next.preferredLanguage === "ms" || next.preferredLanguage === "zh") setLang(next.preferredLanguage);
    }).catch(() => { /* keep defaults */ });
    return () => { stopped = true; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  const dirty = JSON.stringify({ ...s, sessionSeenAt: "" }) !== JSON.stringify({ ...base, sessionSeenAt: "" });
  async function saveSettings() {
    setSaving(true); setNote("");
    try {
      const body = await api("/api/auth/account-settings", { method: "PUT", body: JSON.stringify(s) });
      const next: Settings = { ...empty, ...body, notifyEmail: body.notifyEmail !== false, notifyWhatsapp: body.notifyWhatsapp === true };
      setS(next); setBase(next); onContactPhone(next.contactPhone);
      if (next.preferredLanguage === "en" || next.preferredLanguage === "ms" || next.preferredLanguage === "zh") setLang(next.preferredLanguage);
      setNote(t.accountSettingsSaved || "Settings saved.");
    } catch (err) { setNote(err instanceof Error ? err.message : "Could not save settings."); }
    finally { setSaving(false); }
  }
  async function onFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files && event.target.files[0] ? event.target.files[0] : null;
    event.target.value = ""; if (!canEdit) return;
    const problem = logoProblem(file);
    if (problem || !file) { setError(problem); return; }
    setError(""); setBusy(true);
    try { onLogo(company, await uploadCompanyLogo(file, company)); }
    catch (err) { setError(err instanceof Error ? err.message : "Logo must be 3MB or smaller."); }
    finally { setBusy(false); }
  }
  const text = (label: string, key: keyof Settings, type = "text", ph = "", autoComplete = "off") => (
    <label className="block"><span className={labelCls}>{label}</span>
      <input className={inputCls} name={key} type={type} autoComplete={autoComplete} inputMode={type === "tel" ? "tel" : type === "email" ? "email" : undefined} placeholder={ph} value={String(s[key] || "")} onChange={(e) => { setS({ ...s, [key]: e.target.value }); setNote(""); }} /></label>
  );
  const [section, setSection] = useRememberedTab("accountSection", "", ["", "profile", "contact", "billing", "notifications", "preferences", "security"] as const);
  const photoBlock = (
    <div className="mt-6 flex flex-col items-center text-center">
      {shown && !broken ? <img src={shown} alt="Company logo" className="mx-auto mb-4 h-16 max-w-full object-contain object-center" onError={() => setBroken(true)} /> : null}
      {canEdit ? <>
        <button type="button" className={btnCls} disabled={busy} onClick={() => { if (input.current) input.current.click(); }}>{t.editPhoto || "Edit photo"}</button>
        <input ref={input} className="hidden" type="file" accept={LOGO_ACCEPT} onChange={onFile} />
        <p className="mt-2 text-xs text-slate-400">{t.editPhotoHint || "PNG, JPG, WEBP, or GIF. 3MB or smaller."}</p>
        <p className="mt-1 text-xs text-slate-400">{t.editPhotoCompany || "This is the company photo. Every person in this company sees it."}</p>
        {error ? <p className="mt-2 text-sm text-red-300" role="alert">{error}</p> : null}
      </> : null}
    </div>
  );
  const saveBlock = (
    <>
      <button type="button" className={btnCls + " mt-5"} disabled={saving || !dirty} onClick={saveSettings}>{t.accountSaveSettings || "Save settings"}</button>
      {note ? <p className="mt-2 text-sm text-slate-300" role="status">{note}</p> : null}
    </>
  );
  const sections: { id: typeof section; label: string; hint: string }[] = [
    { id: "profile", label: t.accountProfile || "Profile", hint: displayName.trim() || email },
    { id: "contact", label: t.accountContactSection || "Contact", hint: s.contactPhone || "" },
    { id: "billing", label: t.accountBillingContact || "Billing contact", hint: s.billingContactEmail || s.billingContactName || "" },
    { id: "notifications", label: t.accountNotifications || "Notification preferences", hint: "" },
    { id: "preferences", label: t.accountPreferences || "Preferences", hint: s.preferredCurrency || "" },
    { id: "security", label: t.accountSecurity || "Security", hint: "" },
  ];
  const sectionLabel = sections.find((x) => x.id === section)?.label || "";
  const loading = !displayName.trim() && !email.trim() && !username.trim() && !company.trim();
  return (
    <section className="mx-auto max-w-lg">
      {section ? (
        <button type="button" className="mb-3 text-sm font-semibold text-amber-200 hover:text-amber-100" onClick={() => setSection("")}>‹ {t.accountBack || "Back"}</button>
      ) : null}
      <h1 id="account-details-title" className="pr-10 text-2xl font-medium text-white">{section ? sectionLabel : (t.accountTitle || "User details")}</h1>
      {loading ? <SkeletonRows count={6} className="mt-6" /> : !section ? (
        <>
          {photoBlock}
          <nav className="mt-6 divide-y divide-slate-800 rounded-2xl border border-slate-800">
            {sections.map((x) => (
              <button key={x.id} type="button" className="flex w-full items-center justify-between gap-3 px-4 py-4 text-left transition hover:bg-slate-800/60" onClick={() => setSection(x.id)}>
                <span><span className="block text-slate-100">{x.label}</span>{x.hint ? <span className="mt-0.5 block break-all text-xs text-slate-400">{x.hint}</span> : null}</span>
                <span aria-hidden="true" className="text-slate-400">›</span>
              </button>
            ))}
          </nav>
        </>
      ) : section === "profile" ? (
        <>
          {photoBlock}
          <dl className="mt-6 space-y-4 text-sm">
            <Field label={t.accountName || "Name"} value={displayName.trim()} />
            <Field label={t.accountEmail || "Email"} value={email} />
            <Field label={t.accountUsername || "Username"} value={username} />
            <Field label={t.accountCompany || "Company"} value={companyLabel} />
            <Field label={t.usersIndustry || "Industry"} value={industryLabel(industry, lang) || industry || "—"} />
            <Field label={t.accountRole || "Role"} value={roleLabel(roles, t)} />
          </dl>
        </>
      ) : section === "contact" ? (
        <div className="mt-6 space-y-3">
          {text(t.accountContact || "Contact phone / WhatsApp", "contactPhone", "tel", "+60 12-345 6789", "tel")}
          {saveBlock}
        </div>
      ) : section === "billing" ? (
        <div className="mt-6 space-y-3">
          {text(t.accountBillingName || "Billing contact name", "billingContactName", "text", "", "section-billing name")}
          {text(t.accountBillingEmail || "Billing contact email", "billingContactEmail", "email", "", "section-billing email")}
          {text(t.accountBillingPhone || "Billing contact phone", "billingContactPhone", "tel", "+60 12-345 6789", "section-billing tel")}
          {saveBlock}
        </div>
      ) : section === "notifications" ? (
        <div className="mt-6">
          <div className="space-y-2 text-sm text-slate-200">
            <label className="flex items-center gap-2"><input type="checkbox" checked={s.notifyEmail} onChange={(e) => setS({ ...s, notifyEmail: e.target.checked })} />{t.accountNotifyEmail || "Email notifications"}</label>
            <label className="flex items-center gap-2"><input type="checkbox" checked={s.notifyWhatsapp} onChange={(e) => setS({ ...s, notifyWhatsapp: e.target.checked })} />{t.accountNotifyWhatsapp || "WhatsApp notifications"}</label>
          </div>
          {saveBlock}
        </div>
      ) : section === "preferences" ? (
        <div className="mt-6">
          <div className="space-y-3">
            <label className="block"><span className={labelCls}>{t.accountLanguage || "Language"}</span>
              <select name="preferredLanguage" autoComplete="language" className={inputCls} value={s.preferredLanguage || lang} onChange={(e) => setS({ ...s, preferredLanguage: e.target.value })}>
                <option value="en">English</option><option value="ms">Bahasa Malaysia</option><option value="zh">中文</option>
              </select></label>
            <label className="block"><span className={labelCls}>{t.accountTimezone || "Timezone"}</span>
              <select name="preferredTimezone" autoComplete="off" className={inputCls} value={s.preferredTimezone} onChange={(e) => setS({ ...s, preferredTimezone: e.target.value })}>
                {["Asia/Kuala_Lumpur", "Asia/Singapore", "Asia/Jakarta", "Asia/Bangkok", "Asia/Hong_Kong", "Asia/Taipei", "UTC"].map((z) => <option key={z} value={z}>{z}</option>)}
              </select></label>
            <label className="block"><span className={labelCls}>{t.accountCurrency || "Currency"}</span>
              <select name="preferredCurrency" autoComplete="off" className={inputCls} value={s.preferredCurrency} onChange={(e) => setS({ ...s, preferredCurrency: e.target.value })}>
                <option value="MYR">MYR (RM)</option><option value="USD">USD ($)</option><option value="SGD">SGD (S$)</option>
              </select></label>
          </div>
          {saveBlock}
        </div>
      ) : (
        <div className="mt-6 space-y-3">
          <label className="block"><span className={labelCls}>{t.accountCurrentPassword || "Current password"}</span>
            <input name="currentPassword" className={inputCls} type="password" autoComplete="current-password" value={curPw} onChange={(e) => setCurPw(e.target.value)} /></label>
          <label className="block"><span className={labelCls}>{t.accountNewPassword || "New password"}</span>
            <input name="newPassword" className={inputCls} type="password" autoComplete="new-password" value={newPw} onChange={(e) => setNewPw(e.target.value)} /></label>
          <button type="button" className={btnCls} disabled={!curPw || newPw.length < 8} onClick={async () => {
            setPwNote("");
            try { await api("/api/auth/change-password", { method: "POST", body: JSON.stringify({ currentPassword: curPw, newPassword: newPw }) }); setCurPw(""); setNewPw(""); setPwNote(t.accountPasswordChanged || "Password changed."); }
            catch (err) { setPwNote(err instanceof Error ? err.message : "Could not change password."); }
          }}>{t.accountChangePassword || "Change password"}</button>
          {pwNote ? <p className="text-sm text-slate-300" role="status">{pwNote}</p> : null}
          <p className="text-sm text-slate-300">{t.account2fa || "Two-factor authentication"}: {t.account2faOff || "Not available yet"}</p>
          <p className="text-sm text-slate-300">{t.accountSessions || "Sessions"}: {t.accountSessionCurrent || "This device"}{s.sessionSeenAt ? " · " + s.sessionSeenAt : ""}</p>
          <button type="button" className="rounded-full border border-rose-400/50 px-4 py-2 text-sm font-semibold text-rose-200 transition hover:bg-rose-500/15" onClick={async () => {
            try { await api("/api/auth/logout", { method: "POST", body: "{}" }); } catch { /* sign out locally anyway */ }
            sessionStorage.clear(); window.location.reload();
          }}>{t.accountSignOutAll || "Sign out all sessions"}</button>
        </div>
      )}
    </section>
  );
}
