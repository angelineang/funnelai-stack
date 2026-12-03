import { type ChangeEvent, type FormEvent, useEffect, useRef, useState } from "react";
import { BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { colonyCode } from "../lib/colony";
import { nav } from "../lib/nav";
import type { Lang, Page } from "../lib/types";

const MAX_LOGO_BYTES = 3 * 1024 * 1024;

function logoProblem(file: File | null) {
  if (!file) return "";
  const name = file.name.toLowerCase();
  const extOk = /\.(png|jpe?g|webp|gif)$/.test(name);
  const typeOk = file.type === "" || file.type === "image/png" || file.type === "image/jpeg" || file.type === "image/webp" || file.type === "image/gif";
  if (!extOk && !typeOk) return "Use a PNG, JPG, WEBP, or GIF logo.";
  if (file.size > MAX_LOGO_BYTES) return "Logo must be 3MB or smaller.";
  return "";
}

export function Login({ t, onIn, lang, setLang }: { t: Record<string, string>; onIn: (code: string, name: string, logo: string, pages: Page[]) => void; lang: Lang; setLang: (l: Lang) => void }) {
  const [email, setEmail] = useState(() => localStorage.getItem("antcoreEmail") || "");
  const [password, setPassword] = useState("");
  const [remember, setRemember] = useState(() => !!localStorage.getItem("antcoreEmail"));
  const [logoFile, setLogoFile] = useState<File | null>(null);
  const [logoPreview, setLogoPreview] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();
  const [idle] = useState(sessionStorage.getItem("idleNotice") === "1");
  useEffect(() => { sessionStorage.removeItem("idleNotice"); }, []);
  void lang;
  void setLang;

  const loginReady = email.trim() !== "" && password.trim() !== "";

  const logoInput = useRef<HTMLInputElement>(null);

  function onLogo(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files && event.target.files[0] ? event.target.files[0] : null;
    const problem = logoProblem(file);
    setLogoFile(file);
    setError(problem);
    if (problem || !file) {
      setLogoPreview("");
      return;
    }
    const reader = new FileReader();
    reader.onload = () => setLogoPreview(typeof reader.result === "string" ? reader.result : "");
    reader.readAsDataURL(file);
  }

  function clearLogo() {
    setLogoFile(null);
    setLogoPreview("");
    setError("");
    if (logoInput.current) logoInput.current.value = "";
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!loginReady) return;
    const problem = logoProblem(logoFile);
    if (problem) {
      setError(problem);
      return;
    }
    if (logoFile && logoFile.size > MAX_LOGO_BYTES) {
      setError("Logo must be 3MB or smaller.");
      return;
    }
    if (!action.start("login")) return;
    setError("");
    try {
      const session = await api("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email, password })
      });
      let nextLogo = session.logo || "";
      if (logoFile) {
        if (logoFile.size > MAX_LOGO_BYTES) {
          throw new Error("Logo must be 3MB or smaller.");
        }
        const data = new FormData();
        data.append("file", logoFile);
        await api("/api/auth/logo", {
          method: "POST",
          headers: { Authorization: "Bearer " + (session.token || "") },
          body: data
        });
        nextLogo = "/api/auth/logo/" + encodeURIComponent(session.company) + "?v=" + Date.now();
      }
      const nextPages = Array.isArray(session.pages)
        ? nav.map((item) => item.id).filter((id) => session.pages.indexOf(id) >= 0)
        : nav.map((item) => item.id);
      sessionStorage.setItem("company", session.company);
      sessionStorage.setItem("companyName", session.name || "");
      sessionStorage.setItem("token", session.token || "");
      sessionStorage.setItem("logo", nextLogo);
      sessionStorage.setItem("email", session.email || email.trim());
      sessionStorage.setItem("tokenLabel", session.tokenLabel || "platform_tokens");
      sessionStorage.setItem("pages", JSON.stringify(nextPages));
      sessionStorage.setItem("idleMinutes", String(Number(session.idleMinutes) >= 0 ? session.idleMinutes : 10));
      sessionStorage.setItem("colony", colonyCode(session.colony, session.company));
      sessionStorage.removeItem("idleNotice");
      if (remember) localStorage.setItem("antcoreEmail", email.trim());
      else localStorage.removeItem("antcoreEmail");
      onIn(session.company, session.name || "", nextLogo, nextPages);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot reach antcore");
    } finally {
      action.finish();
    }
  }

  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-[#03060c]/80 p-4 backdrop-blur-md">
      <form onSubmit={submit} className="relative max-h-[calc(100vh-2rem)] w-full max-w-[420px] overflow-y-auto rounded-3xl border border-[#d8b46a]/20 bg-gradient-to-b from-[#101c35] to-[#081022] px-8 py-9 shadow-[0_40px_80px_-20px_rgba(0,0,0,.7)]">
        <img src="/antcore-wordmark.webp" alt="Antcore. Ai" className="mx-auto mb-6 h-8" />
        <h1 className="text-center font-serif text-3xl font-medium text-[#f4eee2]">Welcome back</h1>
        <p className="mb-6 mt-2 text-center text-sm text-[#a9b0bf]">Sign in to your Antcore workspace</p>
        {idle && <p className="mb-3 text-center text-sm text-amber-200">{t.idleSignedOut}</p>}
        <label className="mb-1.5 block text-sm text-[#a9b0bf]" htmlFor="signin-email">Email</label>
        <input id="signin-email" className="w-full rounded-xl border border-white/10 bg-transparent px-3 py-2.5 text-[#f4eee2] outline-none focus:border-[#d8b46a]" type="email" autoComplete="email" placeholder="you@company.com" value={email} onChange={(e) => setEmail(e.target.value)} />
        <label className="mb-1.5 mt-3.5 block text-sm text-[#a9b0bf]" htmlFor="signin-password">Password</label>
        <input id="signin-password" className="w-full rounded-xl border border-white/10 bg-transparent px-3 py-2.5 text-[#f4eee2] outline-none focus:border-[#d8b46a]" type="password" autoComplete="current-password" placeholder="••••••••" value={password} onChange={(e) => setPassword(e.target.value)} />
        <label className="mb-1.5 mt-3.5 block text-sm text-[#a9b0bf]" htmlFor="signin-logo">Company logo</label>
        <div className="rounded-xl border border-dashed border-[#d8b46a]/50 bg-white/5 px-3 py-3">
          <input ref={logoInput} id="signin-logo" className="block w-full text-sm text-[#f4eee2] file:mr-3 file:rounded-full file:border-0 file:bg-[#d8b46a] file:px-3 file:py-1.5 file:text-sm file:font-semibold file:text-[#1a1206]" type="file" accept="image/png,image/jpeg,image/webp,image/gif,.png,.jpg,.jpeg,.webp,.gif" aria-describedby="signin-logo-hint" onChange={onLogo} />
          <p id="signin-logo-hint" className="mt-2 text-xs text-[#a9b0bf]">PNG, JPG, WEBP, or GIF. 3MB or smaller.</p>
          {logoPreview ? <img src={logoPreview} alt="Company logo preview" className="mt-2 h-12 max-w-full object-contain object-left" /> : null}
          {logoFile ? <button type="button" className="mt-2 text-xs text-[#f1dba4]" onClick={clearLogo}>Remove logo</button> : null}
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
        {error && <p className="mt-3 min-h-[1.3em] text-center text-sm text-[#f0a08c]" role="alert">{error}</p>}
      </form>
    </div>
  );
}
