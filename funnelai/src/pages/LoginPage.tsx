import { type FormEvent, useEffect, useState } from "react";
import { BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode } from "../lib/colony";
import { nav } from "../lib/nav";
import type { Lang, Page } from "../lib/types";

export function Login({ t, onIn, lang, setLang }: { t: Record<string, string>; onIn: (code: string, name: string, logo: string, pages: Page[]) => void; lang: Lang; setLang: (l: Lang) => void }) {
  const [login, setLogin] = useState(() => localStorage.getItem("antcoreEmail") || "");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [remember, setRemember] = useState(() => !!localStorage.getItem("antcoreEmail"));
  const [error, setError] = useState("");
  const action = useActionLock();
  const [idle] = useState(sessionStorage.getItem("idleNotice") === "1");
  useEffect(() => { sessionStorage.removeItem("idleNotice"); }, []);
  void lang;
  void setLang;

  const loginReady = login.trim() !== "" && password.trim() !== "";

  function applySession(session: any, fallbackEmail: string) {
    const nextLogo = session.logo || "";
    const nextPages = Array.isArray(session.pages)
      ? nav.map((item) => item.id).filter((id) => session.pages.indexOf(id) >= 0)
      : nav.map((item) => item.id);
    sessionStorage.setItem("company", session.company);
    sessionStorage.setItem("companyName", session.name || "");
    sessionStorage.setItem("token", session.token || "");
    sessionStorage.setItem("logo", nextLogo);
    if (String(session.company || "").trim().toLowerCase() === "antcore" && nextLogo) sessionStorage.setItem("logoCustom", "1");
    else sessionStorage.removeItem("logoCustom");
    sessionStorage.setItem("email", session.email || fallbackEmail);
    sessionStorage.setItem("displayName", typeof session.displayName === "string" ? session.displayName : "");
    sessionStorage.setItem("username", typeof session.username === "string" ? session.username : "");
    sessionStorage.setItem("roles", JSON.stringify(Array.isArray(session.roles) ? session.roles : []));
    sessionStorage.setItem("tokenLabel", session.tokenLabel || "platform_tokens");
    sessionStorage.setItem("pages", JSON.stringify(nextPages));
    sessionStorage.setItem("idleMinutes", String(Number(session.idleMinutes) >= 5 ? session.idleMinutes : 10));
    sessionStorage.setItem("colony", colonyCode(session.colony, session.company));
    sessionStorage.setItem("industry", typeof session.industry === "string" ? session.industry : "");
    sessionStorage.setItem("subscriptionExpired", session.subscriptionExpired === true ? "1" : "0");
    sessionStorage.removeItem("idleNotice");
    window.dispatchEvent(new Event("antcore-session"));
    return { code: session.company, name: session.name || "", logo: nextLogo, pages: nextPages };
  }

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const googleError = params.get("google_error");
    const ticket = params.get("google");
    if (!googleError && !ticket) return;
    window.history.replaceState({}, "", window.location.pathname);
    if (googleError) {
      const messages: Record<string, string> = {
        not_configured: "Google sign-in is not set up on this server yet.",
        unknown: "No Antcore workspace uses this Google email. Ask an admin to invite it.",
        denied: "Google sign-in was cancelled.",
        failed: "Google sign-in did not finish. Try again."
      };
      setError(messages[googleError] || messages.failed);
      return;
    }
    let stopped = false;
    api("/api/auth/google/exchange", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ticket })
    }).then((session) => {
      if (stopped) return;
      const next = applySession(session, session.email || "");
      onIn(next.code, next.name, next.logo, next.pages);
    }).catch((err) => {
      if (stopped) return;
      setError(err instanceof Error ? err.message : "Google sign-in did not finish. Try again.");
    });
    return () => { stopped = true; };
  }, []);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!loginReady) return;
    if (!action.start("login")) return;
    setError("");
    try {
      const session = await api("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: login, password })
      });
      if (remember) localStorage.setItem("antcoreEmail", login.trim());
      else localStorage.removeItem("antcoreEmail");
      const next = applySession(session, login.trim());
      onIn(next.code, next.name, next.logo, next.pages);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot reach antcore");
    } finally {
      action.finish();
    }
  }

  function closeSignIn() {
    window.location.assign("/landing.html");
  }

  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-[#03060c]/80 p-4 backdrop-blur-md" onClick={(event) => { if (event.target === event.currentTarget) closeSignIn(); }}>
      <form onSubmit={submit} className="relative max-h-[calc(100vh-2rem)] w-full max-w-[420px] overflow-y-auto rounded-3xl border border-[#d8b46a]/20 bg-gradient-to-b from-[#101c35] to-[#081022] px-8 py-9 shadow-[0_40px_80px_-20px_rgba(0,0,0,.7)]">
        <button type="button" aria-label="Close" className="absolute right-3 top-3 flex h-11 w-11 items-center justify-center rounded-full text-2xl leading-none text-[#a9b0bf] transition hover:bg-white/5 hover:text-[#f1dba4]" onClick={closeSignIn}>×</button>
        <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="mx-auto mb-6 h-8" />
        <h1 className="text-center font-serif text-3xl font-medium text-[#f4eee2]">Welcome back</h1>
        <p className="mb-6 mt-2 text-center text-sm text-[#a9b0bf]">Sign in to your Antcore workspace</p>
        {idle && <p className="mb-3 text-center text-sm text-amber-200">{t.idleSignedOut}</p>}
        {error && <p className="mb-3 min-h-[1.3em] text-center text-sm text-[#f0a08c]" role="alert">{error}</p>}
        <a href="/api/auth/google/start" className="mb-3 flex w-full items-center justify-center gap-2 rounded-full border border-[#d8b46a]/40 bg-transparent px-4 py-3 text-sm font-semibold text-[#f4eee2] transition hover:border-[#f1dba4]">
          Continue with Google
        </a>
        <p className="mb-4 text-center text-xs text-[#a9b0bf]">or use email and password</p>
        <label className="mb-1.5 block text-sm text-[#a9b0bf]" htmlFor="signin-email">Email or username</label>
        <input id="signin-email" className="w-full rounded-xl border border-white/10 bg-transparent px-3 py-2.5 text-[#f4eee2] outline-none focus:border-[#d8b46a]" type="text" autoComplete="username" placeholder="you@company.com or username" value={login} onChange={(e) => setLogin(e.target.value)} />
        <label className="mb-1.5 mt-3.5 block text-sm text-[#a9b0bf]" htmlFor="signin-password">Password</label>
        <div className="relative">
          <input
            id="signin-password"
            className="w-full rounded-xl border border-white/10 bg-transparent px-3 py-2.5 pr-11 text-[#f4eee2] outline-none focus:border-[#d8b46a]"
            type={showPassword ? "text" : "password"}
            autoComplete="current-password"
            placeholder="••••••••"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <button
            type="button"
            aria-label={showPassword ? "Hide password" : "Show password"}
            className="absolute inset-y-0 right-0 flex items-center px-3 text-[#a9b0bf] transition hover:text-[#f1dba4]"
            onClick={() => setShowPassword((current) => !current)}
          >
            {showPassword ? (
              <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19M1 1l22 22" />
                <path d="M14.12 14.12a3 3 0 1 1-4.24-4.24" />
              </svg>
            ) : (
              <svg className="h-4 w-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
                <circle cx="12" cy="12" r="3" />
              </svg>
            )}
          </button>
        </div>
        <div className="mt-3 flex items-center justify-between text-sm text-[#a9b0bf]">
          <label className="flex items-center gap-2">
            <input type="checkbox" className="h-4 w-4 accent-[#d8b46a]" checked={remember} onChange={(e) => setRemember(e.target.checked)} />
            Remember me
          </label>
          <a className="text-[#f1dba4]" href="/landing.html#access">No account?</a>
        </div>
        <button className="mt-5 inline-flex w-full items-center justify-center gap-2 rounded-full bg-gradient-to-br from-[#f6e2ad] via-[#d8b46a] to-[#9c7838] px-4 py-3 text-sm font-semibold text-[#1a1206] transition hover:brightness-110 disabled:opacity-70" type="submit" disabled={!loginReady || action.busy !== ""}>
          {action.busy === "login" && <BusySpinner />}
          {action.busy === "login" ? t.actionSigningIn : "Sign in"}
          {action.busy === "login" && <SavingDots />}
        </button>
      </form>
    </div>
  );
}
