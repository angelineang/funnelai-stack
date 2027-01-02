import { useEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import {
  MARKET_CATEGORIES, MARKET_LANGUAGES, availabilityLabel, categoryLabel,
  expertApi, expertStatusLabel, languageLabel, marketCopy, payoutLabel,
  rateText, rm, statusLabel
} from "../lib/marketplace";
import type { Lang } from "../lib/types";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import {
  Chip, JobMoney, MessageThread, cardCls, fmtDate, ghostBtn, goldBtn,
  inputCls, labelCls
} from "./MarketplacePage";

const emptyForm = {
  email: "", password: "", displayName: "", headline: "", bio: "",
  categories: [] as string[], skills: "", languages: ["en"] as string[],
  location: "", remote: true, hourlyRateRm: "", fixedRateRm: "",
  portfolioUrls: "", avatarUrl: "", linkedinUrl: "", phone: "", whatsapp: "",
  availability: "AVAILABLE", availabilityNote: "",
  kycDocType: "MYKAD", kycDocRef: "",
  payoutBank: "", payoutName: "", payoutAccount: "", termsAccepted: false
};

function formFromExpert(e: any) {
  return {
    ...emptyForm,
    email: e.email || "",
    displayName: e.name || "",
    headline: e.headline || "",
    bio: e.bio || "",
    categories: e.categories || [],
    skills: (e.skills || []).join(", "),
    languages: e.languages || [],
    location: e.location || "",
    remote: !!e.remote,
    hourlyRateRm: e.hourlyRateSen ? String(e.hourlyRateSen / 100) : "",
    fixedRateRm: e.fixedRateSen ? String(e.fixedRateSen / 100) : "",
    portfolioUrls: (e.portfolioUrls || []).join("\n"),
    avatarUrl: e.avatarUrl || "",
    linkedinUrl: e.linkedinUrl || "",
    phone: e.phone || "",
    whatsapp: e.whatsapp || "",
    availability: e.availability || "AVAILABLE",
    availabilityNote: e.availabilityNote || "",
    kycDocType: e.kycDocType || "MYKAD",
    kycDocRef: e.kycDocRef || "",
    payoutBank: e.payoutBank || "",
    payoutName: e.payoutName || "",
    payoutAccount: "",
    termsAccepted: true
  };
}

export function ExpertPortal({ lang, setLang }: { lang: Lang; setLang: (l: Lang) => void }) {
  const copy = marketCopy(lang);
  const [mode, setMode] = useState<"signup" | "login">("signup");
  const [tab, setTab] = useRememberedTab("expertTab", "dashboard", ["dashboard", "jobs", "profile"] as const);
  const [expert, setExpert] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(() => {
    try { return !!sessionStorage.getItem("expertToken"); } catch { return false; }
  });
  const [dataLoading, setDataLoading] = useState(false);
  const [dashboard, setDashboard] = useState<any>(null);
  const [jobs, setJobs] = useState<any[]>([]);
  const [form, setForm] = useState<any>(emptyForm);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const busyRef = useRef("");
  const [openJob, setOpenJob] = useState<any>(null);
  const [quoteForm, setQuoteForm] = useState<any>({ quoteRm: "", quoteNote: "" });
  const [deliverForm, setDeliverForm] = useState<any>({ note: "", attachmentUrl: "" });
  const [msgText, setMsgText] = useState("");
  const [signupResume, setSignupResume] = useState<File | null>(null);

  function run(key: string, fn: () => Promise<void>) {
    if (busyRef.current) return;
    busyRef.current = key;
    setBusy(key);
    setError("");
    fn().catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => { busyRef.current = ""; setBusy(""); });
  }

  async function loadAll() {
    setDataLoading(true);
    try {
      const me = await expertApi("/api/marketplace/expert/me");
      setExpert(me);
      setForm(formFromExpert(me));
      setDashboard(await expertApi("/api/marketplace/expert/dashboard"));
      const res = await expertApi("/api/marketplace/expert/jobs");
      setJobs(res.jobs || []);
    } finally {
      setDataLoading(false);
      setInitialLoading(false);
    }
  }

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const verify = params.get("verify");
    if (verify) {
      expertApi("/api/marketplace/expert/verify", {
        method: "POST",
        body: JSON.stringify({ token: verify })
      }).then((res) => setNote(res.message || "Verified."))
        .catch((err) => setError(err instanceof Error ? err.message : String(err)));
      window.history.replaceState({}, "", "/expert");
    }
    if (sessionStorage.getItem("expertToken")) {
      loadAll().catch(() => {
        sessionStorage.removeItem("expertToken");
        setExpert(null);
      }).finally(() => setInitialLoading(false));
    } else {
      setInitialLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  function profileBody() {
    return {
      displayName: form.displayName,
      headline: form.headline,
      bio: form.bio,
      categories: form.categories,
      skills: form.skills.split(",").map((s: string) => s.trim()).filter(Boolean),
      languages: form.languages,
      location: form.location,
      remote: form.remote,
      hourlyRateRm: form.hourlyRateRm,
      fixedRateRm: form.fixedRateRm,
      portfolioUrls: form.portfolioUrls.split("\n").map((s: string) => s.trim()).filter(Boolean),
      avatarUrl: form.avatarUrl,
      linkedinUrl: form.linkedinUrl,
      phone: form.phone,
      whatsapp: form.whatsapp,
      availability: form.availability,
      availabilityNote: form.availabilityNote,
      kycDocType: form.kycDocType,
      kycDocRef: form.kycDocRef,
      payoutBank: form.payoutBank,
      payoutName: form.payoutName,
      payoutAccount: form.payoutAccount
    };
  }

  function toggleList(key: string, value: string) {
    const list: string[] = form[key] || [];
    setForm({
      ...form,
      [key]: list.indexOf(value) >= 0
        ? list.filter((v) => v !== value)
        : list.concat([value])
    });
  }

  function jobAction(job: any, action: string, body: any, after?: () => void) {
    run(action + ":" + job.id, async () => {
      await expertApi("/api/marketplace/expert/jobs/" + job.id + "/" + action, {
        method: "POST",
        body: JSON.stringify(body || {})
      });
      if (after) after();
      await loadAll();
      if (openJob && openJob.id === job.id) {
        setOpenJob(await expertApi("/api/marketplace/expert/jobs/" + job.id));
      }
    });
  }

  const profileFields = (withAccount: boolean) => (
    <div className="grid gap-3 md:grid-cols-2">
      {withAccount && (
        <>
          <div>
            <label className={labelCls}>{copy.email}</label>
            <input className={inputCls} type="email" name="expert-email" autoComplete="email" value={form.email}
              onChange={(e) => setForm({ ...form, email: e.target.value })} />
          </div>
          <div>
            <label className={labelCls}>{copy.password}</label>
            <input className={inputCls} type="password" name="expert-password" autoComplete="new-password" value={form.password}
              onChange={(e) => setForm({ ...form, password: e.target.value })} />
          </div>
        </>
      )}
      <div>
        <label className={labelCls}>{copy.name}</label>
        <input className={inputCls} name="expert-display-name" autoComplete="name" value={form.displayName}
          onChange={(e) => setForm({ ...form, displayName: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.headline}</label>
        <input className={inputCls} value={form.headline}
          onChange={(e) => setForm({ ...form, headline: e.target.value })} />
      </div>
      <div className="md:col-span-2">
        <label className={labelCls}>{copy.bio}</label>
        <textarea className={inputCls} rows={3} value={form.bio}
          onChange={(e) => setForm({ ...form, bio: e.target.value })} />
      </div>
      <div className="md:col-span-2">
        <label className={labelCls}>{copy.categories}</label>
        <div className="flex flex-wrap gap-2">
          {MARKET_CATEGORIES.map((c) => (
            <button key={c} type="button"
              className={"rounded-full px-3 py-1.5 text-xs font-semibold " + ((form.categories || []).indexOf(c) >= 0
                ? "bg-gold-grad text-[#1a1206]"
                : "border border-slate-600 text-slate-200")}
              onClick={() => toggleList("categories", c)}>
              {categoryLabel(copy, c)}
            </button>
          ))}
        </div>
      </div>
      <div>
        <label className={labelCls}>{copy.skillsHint}</label>
        <input className={inputCls} value={form.skills}
          onChange={(e) => setForm({ ...form, skills: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.languagesHint}</label>
        <div className="flex flex-wrap gap-2">
          {MARKET_LANGUAGES.map((l) => (
            <button key={l} type="button"
              className={"rounded-full px-3 py-1.5 text-xs font-semibold " + ((form.languages || []).indexOf(l) >= 0
                ? "bg-gold-grad text-[#1a1206]"
                : "border border-slate-600 text-slate-200")}
              onClick={() => toggleList("languages", l)}>
              {languageLabel(copy, l)}
            </button>
          ))}
        </div>
      </div>
      <div>
        <label className={labelCls}>{copy.location}</label>
        <input className={inputCls} value={form.location}
          onChange={(e) => setForm({ ...form, location: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.availability}</label>
        <select className={inputCls} value={form.availability}
          onChange={(e) => setForm({ ...form, availability: e.target.value })}>
          <option value="AVAILABLE">{copy.available}</option>
          <option value="BUSY">{copy.busy}</option>
          <option value="UNAVAILABLE">{copy.unavailable}</option>
        </select>
      </div>
      <label className="flex items-center gap-2 text-sm text-slate-300">
        <input type="checkbox" checked={form.remote}
          onChange={(e) => setForm({ ...form, remote: e.target.checked })} />
        {copy.remoteWork}
      </label>
      <div>
        <label className={labelCls}>{copy.availabilityNote}</label>
        <input className={inputCls} value={form.availabilityNote}
          onChange={(e) => setForm({ ...form, availabilityNote: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.hourlyRate}</label>
        <input className={inputCls} inputMode="decimal" value={form.hourlyRateRm}
          onChange={(e) => setForm({ ...form, hourlyRateRm: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.fixedRateInput}</label>
        <input className={inputCls} inputMode="decimal" value={form.fixedRateRm}
          onChange={(e) => setForm({ ...form, fixedRateRm: e.target.value })} />
      </div>
      <div className="md:col-span-2">
        <label className={labelCls}>{copy.portfolioHint}</label>
        <textarea className={inputCls} rows={2} value={form.portfolioUrls}
          onChange={(e) => setForm({ ...form, portfolioUrls: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.avatarUrl}</label>
        <input className={inputCls} value={form.avatarUrl}
          onChange={(e) => setForm({ ...form, avatarUrl: e.target.value })} />
        <label className={labelCls + " mt-3"}>LinkedIn</label>
        <input className={inputCls} value={form.linkedinUrl} placeholder="https://www.linkedin.com/in/your-name"
          onChange={(e) => setForm({ ...form, linkedinUrl: e.target.value })} />
        <p className="mt-1 text-xs text-slate-500">Optional. Shown publicly on your expert profile.</p>
      </div>
      <div>
        <label className={labelCls}>{copy.phone}</label>
        <input className={inputCls} name="expert-phone" autoComplete="tel" value={form.phone}
          onChange={(e) => setForm({ ...form, phone: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.whatsapp}</label>
        <input className={inputCls} name="expert-whatsapp" autoComplete="off" value={form.whatsapp}
          onChange={(e) => setForm({ ...form, whatsapp: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.kycDocType}</label>
        <select className={inputCls} name="expert-kyc-doc-type" autoComplete="off" value={form.kycDocType}
          onChange={(e) => setForm({ ...form, kycDocType: e.target.value })}>
          <option value="MYKAD">MyKad</option>
          <option value="PASSPORT">Passport</option>
          <option value="SSM">SSM</option>
          <option value="OTHER">Other</option>
        </select>
      </div>
      <div className="md:col-span-2">
        <label className={labelCls}>{copy.kycDocRef}</label>
        <input className={inputCls} name="expert-kyc-doc-ref" autoComplete="off" value={form.kycDocRef}
          onChange={(e) => setForm({ ...form, kycDocRef: e.target.value })} />
        <p className="mt-1 text-xs text-slate-500">{copy.kycHint}</p>
      </div>
      <div>
        <label className={labelCls}>{copy.payoutBank}</label>
        <input className={inputCls} name="expert-payout-bank" autoComplete="off" value={form.payoutBank}
          onChange={(e) => setForm({ ...form, payoutBank: e.target.value })} />
      </div>
      <div>
        <label className={labelCls}>{copy.payoutName}</label>
        <input className={inputCls} name="expert-payout-account-name" autoComplete="off" placeholder="" value={form.payoutName}
          onChange={(e) => setForm({ ...form, payoutName: e.target.value })} />
      </div>
      <div className="md:col-span-2">
        <label className={labelCls}>
          {copy.payoutAccount}
          {expert && expert.payoutAccountMasked ? " · " + expert.payoutAccountMasked : ""}
        </label>
        <input className={inputCls} name="expert-payout-account-number" autoComplete="off" inputMode="numeric" value={form.payoutAccount}
          onChange={(e) => setForm({ ...form, payoutAccount: e.target.value })} />
      </div>
      {withAccount && (
        <div className="md:col-span-2">
          <label className={labelCls}>Resume (optional)</label>
          <input className={inputCls} type="file" name="expert-resume" accept=".pdf,.doc,.docx"
            onChange={(e) => setSignupResume(e.target.files && e.target.files[0] ? e.target.files[0] : null)} />
          <p className="mt-1 text-xs text-slate-500">
            PDF, DOC or DOCX, max 5 MB. Private: only you, Antcore admin approval, and a hiring
            business after deposit/contact unlock can download it. Never public.
            {signupResume ? " Selected: " + signupResume.name : ""}
          </p>
        </div>
      )}
    </div>
  );

  return (
    <div className="min-h-screen bg-[linear-gradient(180deg,#0b1426,#060b16)] px-4 py-8 text-slate-100">
      <div className="mx-auto max-w-5xl">
        <header className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-3xl text-[#f4eee2]">Antcore AI — {copy.portalTitle}</h1>
            <p className="mt-1 max-w-2xl text-sm text-slate-400">{copy.portalSub}</p>
          </div>
          <div className="flex gap-2">
            {(["en", "ms", "zh"] as Lang[]).map((l) => (
              <button key={l} type="button" onClick={() => setLang(l)}
                className={"rounded-full px-3 py-1.5 text-xs font-semibold " + (lang === l
                  ? "bg-gold-grad text-[#1a1206]"
                  : "border border-[rgba(216,180,106,.35)] text-[#f1dba4]")}>
                {l === "en" ? "EN" : l === "ms" ? "BM" : "中文"}
              </button>
            ))}
            <a className={ghostBtn} href="/">{copy.backHome}</a>
            {expert && (
              <button type="button" className={ghostBtn} disabled={busy !== ""}
                onClick={() => run("logout", async () => {
                  await expertApi("/api/marketplace/expert/logout", { method: "POST" });
                  sessionStorage.removeItem("expertToken");
                  setExpert(null);
                  setDashboard(null);
                  setJobs([]);
                })}>{copy.logout}</button>
            )}
          </div>
        </header>

        {note && <p className="mt-4 rounded-xl border border-emerald-500/40 bg-emerald-950/30 p-3 text-sm text-emerald-200">{note}</p>}
        {error && <p className="mt-4 rounded-xl border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-200">{error}</p>}

        {initialLoading && !expert && (
          <div className="mt-6 space-y-4">
            <SkeletonCards count={3} gridClassName="grid gap-3 md:grid-cols-3" />
            <SkeletonRows count={4} />
          </div>
        )}

        {!expert && !initialLoading && (
          <div className={cardCls + " mt-6"}>
            <div className="mb-4 flex gap-2">
              <button type="button" onClick={() => setMode("signup")}
                className={"rounded-full px-4 py-2 text-sm font-semibold " + (mode === "signup"
                  ? "bg-gold-grad text-[#1a1206] shadow-gold"
                  : "border border-slate-600 text-slate-200")}>{copy.signup}</button>
              <button type="button" onClick={() => setMode("login")}
                className={"rounded-full px-4 py-2 text-sm font-semibold " + (mode === "login"
                  ? "bg-gold-grad text-[#1a1206] shadow-gold"
                  : "border border-slate-600 text-slate-200")}>{copy.login}</button>
            </div>
            {mode === "login" ? (
              <div className="grid gap-3 md:grid-cols-2">
                <div>
                  <label className={labelCls}>{copy.email}</label>
                  <input className={inputCls} type="email" name="expert-email" autoComplete="email" value={form.email}
                    onChange={(e) => setForm({ ...form, email: e.target.value })} />
                </div>
                <div>
                  <label className={labelCls}>{copy.password}</label>
                  <input className={inputCls} type="password" name="expert-password" autoComplete="current-password" value={form.password}
                    onChange={(e) => setForm({ ...form, password: e.target.value })} />
                </div>
                <button type="button" className={goldBtn + " md:col-span-2"}
                  disabled={busy !== "" || !form.email || !form.password}
                  onClick={() => run("login", async () => {
                    const res = await expertApi("/api/marketplace/expert/login", {
                      method: "POST",
                      body: JSON.stringify({ email: form.email, password: form.password })
                    });
                    sessionStorage.setItem("expertToken", res.token);
                    await loadAll();
                  })}>{copy.login}</button>
              </div>
            ) : (
              <>
                {profileFields(true)}
                <label className="mt-4 flex items-start gap-2 text-sm text-slate-300">
                  <input type="checkbox" className="mt-1" checked={form.termsAccepted}
                    onChange={(e) => setForm({ ...form, termsAccepted: e.target.checked })} />
                  {copy.terms}
                </label>
                <button type="button" className={goldBtn + " mt-4 w-full"}
                  disabled={busy !== "" || !form.termsAccepted}
                  onClick={() => run("signup", async () => {
                    const res = await expertApi("/api/marketplace/expert/signup", {
                      method: "POST",
                      body: JSON.stringify({
                        email: form.email,
                        password: form.password,
                        termsAccepted: form.termsAccepted,
                        ...profileBody()
                      })
                    });
                    sessionStorage.setItem("expertToken", res.token);
                    if (res.message) setNote(res.message);
                    if (signupResume) {
                      const body = new FormData();
                      body.append("file", signupResume);
                      const up = await fetch("/api/marketplace/expert/me/resume", {
                        method: "POST", body, headers: { Authorization: "Bearer " + res.token }
                      });
                      if (!up.ok) {
                        const err = await up.json().catch(() => ({}));
                        setError("Account created, but resume upload failed: " + (err.message || "please upload it in your Career profile."));
                      } else {
                        setSignupResume(null);
                      }
                    }
                    await loadAll();
                  })}>{copy.signup}</button>
              </>
            )}
          </div>
        )}

        {expert && (
          <>
            <div className="mt-6 rounded-[20px] border border-[rgba(216,180,106,.35)] bg-slate-950 p-4 text-sm">
              {copy.statusBanner}: <b className="text-[#f1dba4]">{expertStatusLabel(copy, expert.status)}</b>
              {" · "}{expert.emailVerified ? copy.emailVerified : copy.emailNotVerified}
              {" · "}{copy.kyc}: {expert.kycStatus}
              {" · "}{availabilityLabel(copy, expert.availability)}
              {" · "}{rateText(copy, expert)}
              {expert.adminNote && (
                <div className="mt-1 text-amber-200">{copy.adminNoteLabel}: {expert.adminNote}</div>
              )}
              {!expert.emailVerified && (
                <button type="button" className={ghostBtn + " mt-2"} disabled={busy !== ""}
                  onClick={() => run("resend", async () => {
                    await expertApi("/api/marketplace/expert/resend-verification", { method: "POST" });
                    setNote(copy.verifyTitle + " — " + expert.email);
                  })}>{copy.resendVerify}</button>
              )}
            </div>

            <div className="mt-4 flex flex-wrap gap-2">
              {(["dashboard", "jobs", "profile"] as const).map((id) => (
                <button key={id} type="button" onClick={() => setTab(id)}
                  className={"rounded-full px-4 py-2 text-sm font-semibold " + (tab === id
                    ? "bg-gold-grad text-[#1a1206] shadow-gold"
                    : "border border-slate-600 text-slate-200")}>
                  {id === "dashboard" ? copy.dashboard
                    : id === "jobs" ? copy.myJobs + " (" + jobs.length + ")"
                    : "Career"}
                </button>
              ))}
            </div>

            {tab === "dashboard" && !dashboard && dataLoading && (
              <>
                <SkeletonCards count={6} gridClassName="mt-4 grid gap-3 md:grid-cols-3" />
                <SkeletonRows count={3} className="mt-4" />
              </>
            )}
            {tab === "dashboard" && dashboard && (
              <>
                <div className="mt-4 grid gap-3 md:grid-cols-3">
                  {[
                    [copy.earningsGross, dashboard.grossSen],
                    [copy.earningsNet, dashboard.netSen],
                    [copy.paidOut, dashboard.paidOutSen],
                    [copy.payoutDue, dashboard.payoutDueSen],
                    [copy.inProgressEarnings, dashboard.inProgressSen]
                  ].map(([label, value]: any) => (
                    <div key={label} className={cardCls}>
                      <div className="text-xs text-slate-400">{label}</div>
                      <div className="mt-1 text-2xl text-[#f1dba4]">{rm(value)}</div>
                    </div>
                  ))}
                  <div className={cardCls}>
                    <div className="text-xs text-slate-400">{copy.myJobs}</div>
                    <div className="mt-1 text-2xl text-[#f1dba4]">
                      {dashboard.openJobs}
                      <span className="ml-2 text-sm text-slate-400">
                        {dashboard.awaitingQuote} {copy.awaitingQuote}
                      </span>
                    </div>
                    <div className="text-xs text-slate-400">
                      {copy.rating} {expert.ratingCount > 0 ? expert.rating + " (" + expert.ratingCount + ")" : "—"}
                      {" · "}{expert.completedJobs} {copy.jobsDone}
                    </div>
                  </div>
                </div>
                <h2 className="mt-6 text-xl text-[#f4eee2]">{copy.ledger}</h2>
                <div className="mt-2 space-y-2">
                  {(dashboard.ledger || []).map((row: any) => (
                    <div key={row.id} className="rounded-xl bg-slate-900 p-3 text-sm text-slate-200">
                      {row.kind} · {rm(row.amountSen)} · {row.status}
                      {row.provider ? " · " + row.provider : ""}
                      {row.externalRef ? " · " + row.externalRef : ""}
                      {" · "}{fmtDate(row.paidAt || row.createdAt)}
                    </div>
                  ))}
                  {(dashboard.ledger || []).length === 0 && (
                    <p className="text-sm text-slate-500">—</p>
                  )}
                </div>
              </>
            )}

            {tab === "jobs" && (
              <div className="mt-4 space-y-3">
                {dataLoading && jobs.length === 0 && <SkeletonRows count={3} />}
                {!dataLoading && jobs.length === 0 && <div className={cardCls + " text-sm text-slate-300"}>{copy.noExpertJobs}</div>}
                {jobs.map((job: any) => (
                  <article key={job.id} className={cardCls}>
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <div className="text-lg text-[#f4eee2]">{job.title}</div>
                        <div className="text-sm text-slate-400">{job.tenantCode}</div>
                      </div>
                      <Chip>{statusLabel(copy, job.status)} · {copy.payout} {payoutLabel(copy, job.payoutStatus)}</Chip>
                    </div>
                    <p className="mt-2 whitespace-pre-wrap text-sm text-slate-300">{job.brief}</p>
                    {job.budgetSen ? <div className="mt-1 text-xs text-slate-400">{copy.budget}: {rm(job.budgetSen)}</div> : null}
                    {job.deadline ? <div className="text-xs text-slate-400">{copy.deadline}: {job.deadline}</div> : null}
                    <JobMoney copy={copy} job={job} />
                    <div className="mt-3 flex flex-wrap gap-2">
                      <button type="button" className={ghostBtn} disabled={busy !== ""}
                        onClick={() => run("job:" + job.id, async () => {
                          setOpenJob(await expertApi("/api/marketplace/expert/jobs/" + job.id));
                          setQuoteForm({ quoteRm: job.quoteSen ? String(job.quoteSen / 100) : "", quoteNote: job.quoteNote || "" });
                          setDeliverForm({ note: "", attachmentUrl: "" });
                          setMsgText("");
                        })}>{copy.messages}</button>
                      {(job.status === "REQUESTED" || job.status === "QUOTED") && (
                        <button type="button" className={ghostBtn} disabled={busy !== ""}
                          onClick={() => jobAction(job, "decline", {})}>{copy.decline}</button>
                      )}
                    </div>
                  </article>
                ))}
              </div>
            )}

            {tab === "profile" && (
              <div className={cardCls + " mt-4"}>
                <div className="mb-4 rounded-xl border border-slate-800 bg-slate-950/40 p-4">
                  <div className="text-sm font-semibold text-[#f4eee2]">Resume (optional)</div>
                  <p className="mt-1 text-xs leading-5 text-slate-400">
                    PDF, DOC or DOCX, max 5 MB. Private: only you, Antcore admin approval,
                    and a hiring business after deposit/contact unlock can download it. Never public.
                  </p>
                  {expert?.resumeFilename
                    ? <p className="mt-2 text-sm text-slate-200">{expert.resumeFilename}
                        {expert.resumeSize ? " · " + Math.max(1, Math.round(expert.resumeSize / 1024)) + " KB" : ""}</p>
                    : <p className="mt-2 text-sm text-slate-500">No resume uploaded yet.</p>}
                  <div className="mt-3 flex flex-wrap items-center gap-2">
                    <label className={ghostBtn + " cursor-pointer"}>
                      {expert?.resumeFilename ? "Replace resume" : "Upload resume"}
                      <input type="file" accept=".pdf,.doc,.docx" className="hidden"
                        onChange={(e) => {
                          const file = e.target.files && e.target.files[0];
                          e.target.value = "";
                          if (!file) return;
                          run("resume-upload", async () => {
                            const body = new FormData();
                            body.append("file", file);
                            const token = sessionStorage.getItem("expertToken");
                            const res = await fetch("/api/marketplace/expert/me/resume", {
                              method: "POST", body,
                              headers: token ? { Authorization: "Bearer " + token } : undefined
                            });
                            if (!res.ok) {
                              const err = await res.json().catch(() => ({}));
                              throw new Error(err.message || "Resume upload failed");
                            }
                            setNote("Resume uploaded.");
                            await loadAll();
                          });
                        }} />
                    </label>
                    {expert?.resumeFilename && (
                      <>
                        <button type="button" className={ghostBtn} disabled={busy !== ""}
                          onClick={() => run("resume-download", async () => {
                            const token = sessionStorage.getItem("expertToken");
                            const res = await fetch("/api/marketplace/expert/me/resume", {
                              headers: token ? { Authorization: "Bearer " + token } : undefined
                            });
                            if (!res.ok) throw new Error("Resume download failed");
                            const url = URL.createObjectURL(await res.blob());
                            const a = document.createElement("a");
                            a.href = url; a.download = expert.resumeFilename; a.click();
                            URL.revokeObjectURL(url);
                          })}>Download</button>
                        <button type="button" className={ghostBtn + " text-red-300"} disabled={busy !== ""}
                          onClick={() => run("resume-remove", async () => {
                            await expertApi("/api/marketplace/expert/me/resume", { method: "DELETE" });
                            setNote("Resume removed.");
                            await loadAll();
                          })}>Remove</button>
                      </>
                    )}
                  </div>
                </div>
                {profileFields(false)}
                <button type="button" className={goldBtn + " mt-4 w-full"} disabled={busy !== ""}
                  onClick={() => run("save-profile", async () => {
                    await expertApi("/api/marketplace/expert/me", {
                      method: "PUT",
                      body: JSON.stringify(profileBody())
                    });
                    setNote(copy.profileSaved);
                    await loadAll();
                  })}>{copy.saveProfile}</button>
              </div>
            )}
          </>
        )}

        {openJob && (
          <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/70 p-4"
            onClick={() => setOpenJob(null)}>
            <div className={cardCls + " mt-8 w-full max-w-2xl"} onClick={(e) => e.stopPropagation()}>
              <div className="flex items-start justify-between gap-3">
                <div>
                  <div className="text-2xl text-[#f4eee2]">{openJob.title}</div>
                  <div className="text-sm text-slate-400">
                    {openJob.tenantCode} · {statusLabel(copy, openJob.status)}
                  </div>
                </div>
                <button type="button" className={ghostBtn} onClick={() => setOpenJob(null)}>× {copy.close}</button>
              </div>
              <p className="mt-2 whitespace-pre-wrap text-sm text-slate-300">{openJob.brief}</p>
              <JobMoney copy={copy} job={openJob} />

              {(openJob.status === "REQUESTED" || openJob.status === "QUOTED") && (
                <div className="mt-4 border-t border-slate-800 pt-4">
                  <div className="grid gap-2 md:grid-cols-2">
                    <div>
                      <label className={labelCls}>{copy.quoteRm}</label>
                      <input className={inputCls} inputMode="decimal" value={quoteForm.quoteRm}
                        onChange={(e) => setQuoteForm({ ...quoteForm, quoteRm: e.target.value })} />
                    </div>
                    <div>
                      <label className={labelCls}>{copy.quoteNote}</label>
                      <input className={inputCls} value={quoteForm.quoteNote}
                        onChange={(e) => setQuoteForm({ ...quoteForm, quoteNote: e.target.value })} />
                    </div>
                  </div>
                  <button type="button" className={goldBtn + " mt-3"}
                    disabled={busy !== "" || !quoteForm.quoteRm}
                    onClick={() => jobAction(openJob, "quote", quoteForm)}>{copy.sendQuote}</button>
                </div>
              )}

              {(openJob.status === "IN_PROGRESS" || openJob.status === "DELIVERED") && (
                <div className="mt-4 border-t border-slate-800 pt-4">
                  <label className={labelCls}>{copy.deliver}</label>
                  <textarea className={inputCls} rows={3} placeholder={copy.deliverNote}
                    value={deliverForm.note}
                    onChange={(e) => setDeliverForm({ ...deliverForm, note: e.target.value })} />
                  <input className={inputCls + " mt-2"} placeholder={copy.deliverUrl}
                    value={deliverForm.attachmentUrl}
                    onChange={(e) => setDeliverForm({ ...deliverForm, attachmentUrl: e.target.value })} />
                  <button type="button" className={goldBtn + " mt-3"}
                    disabled={busy !== "" || (!deliverForm.note.trim() && !deliverForm.attachmentUrl.trim())}
                    onClick={() => jobAction(openJob, "deliver", deliverForm,
                      () => setDeliverForm({ note: "", attachmentUrl: "" }))}>{copy.deliver}</button>
                </div>
              )}

              <h3 className="mt-5 text-sm font-semibold text-[#f1dba4]">{copy.messages}</h3>
              <MessageThread copy={copy} messages={openJob.messages || []} />
              <div className="mt-3 flex gap-2">
                <input className={inputCls} placeholder={copy.message} value={msgText}
                  onChange={(e) => setMsgText(e.target.value)} />
                <button type="button" className={goldBtn}
                  disabled={busy !== "" || !msgText.trim()}
                  onClick={() => jobAction(openJob, "message", { body: msgText },
                    () => setMsgText(""))}>{copy.send}</button>
              </div>
              {openJob.review && (
                <p className="mt-4 text-sm text-slate-300">
                  {copy.review}: ★ {openJob.review.rating} — {openJob.review.text}
                </p>
              )}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
