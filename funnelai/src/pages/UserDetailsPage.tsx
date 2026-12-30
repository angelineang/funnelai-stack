import { type ChangeEvent, useEffect, useRef, useState } from "react";
import { industryLabel } from "../lib/industries";
import { LOGO_ACCEPT, logoProblem, uploadCompanyLogo } from "../lib/logo";
import type { Lang } from "../lib/types";
import { SkeletonRows } from "../components/Skeleton";

function roleLabel(roles: string[], t: Record<string, string>) {
  if (roles.indexOf("superuser") >= 0) return t.roleSuperuser || "Superuser";
  if (roles.indexOf("owner") >= 0) return t.roleOwner || "Owner";
  if (roles.indexOf("admin") >= 0) return t.roleAdmin || "Admin";
  if (roles.indexOf("staff") >= 0) return t.roleStaff || "Staff";
  return roles[0] || "—";
}

function Field({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">{label}</dt>
      <dd className="mt-1 break-all text-slate-100">{value || "—"}</dd>
    </div>
  );
}

export function UserDetails({
  t,
  displayName,
  email,
  username,
  company,
  companyName,
  roles,
  logo,
  canEdit,
  industry,
  lang,
  onLogo
}: {
  t: Record<string, string>;
  displayName: string;
  email: string;
  username: string;
  company: string;
  companyName: string;
  roles: string[];
  logo: string;
  canEdit: boolean;
  industry: string;
  lang: Lang;
  onLogo: (code: string, next: string) => void;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [broken, setBroken] = useState(false);
  const companyLabel = companyName.trim() || company;
  const shown = logo || "";

  useEffect(() => { setBroken(false); }, [shown]);

  async function onFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files && event.target.files[0] ? event.target.files[0] : null;
    event.target.value = "";
    if (!canEdit) return;
    const problem = logoProblem(file);
    if (problem || !file) {
      setError(problem);
      return;
    }
    setError("");
    setBusy(true);
    try {
      const next = await uploadCompanyLogo(file, company);
      onLogo(company, next);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Logo must be 3MB or smaller.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="mx-auto max-w-lg">
      <h1 id="account-details-title" className="pr-10 text-2xl font-medium text-white">{t.accountTitle || "User details"}</h1>
      {!displayName.trim() && !email.trim() && !username.trim() && !company.trim() ? (
        <SkeletonRows count={6} className="mt-6" />
      ) : (
      <dl className="mt-6 space-y-4 text-sm">
        <Field label={t.accountName || "Name"} value={displayName.trim()} />
        <Field label={t.accountEmail || "Email"} value={email} />
        <Field label={t.accountUsername || "Username"} value={username} />
        <Field label={t.accountCompany || "Company"} value={companyLabel} />
        <Field label={t.usersIndustry || "Industry"} value={industryLabel(industry, lang) || industry || "—"} />
        <Field label={t.accountRole || "Role"} value={roleLabel(roles, t)} />
      </dl>
      )}
      <div className="mt-8">
        {shown && !broken ? (
          <img src={shown} alt="Company logo" className="mb-4 h-16 max-w-full object-contain object-left" onError={() => setBroken(true)} />
        ) : null}
        {canEdit ? (
          <>
            <button
              type="button"
              className="rounded-full bg-teal-700 px-4 py-2 text-sm font-semibold text-white transition-colors hover:bg-teal-600 disabled:opacity-60"
              disabled={busy}
              onClick={() => { if (input.current) input.current.click(); }}
            >
              {t.editPhoto || "Edit photo"}
            </button>
            <input ref={input} className="hidden" type="file" accept={LOGO_ACCEPT} onChange={onFile} />
            <p className="mt-2 text-xs text-slate-400">{t.editPhotoHint || "PNG, JPG, WEBP, or GIF. 3MB or smaller."}</p>
            <p className="mt-1 text-xs text-slate-400">{t.editPhotoCompany || "This is the company photo. Every person in this company sees it."}</p>
            {error ? <p className="mt-2 text-sm text-red-300" role="alert">{error}</p> : null}
          </>
        ) : null}
      </div>
    </section>
  );
}
