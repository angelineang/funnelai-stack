import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import type { Lang } from "../lib/types";
import { ANTCORE_TEST_PHONE, isAntcoreTestWaba, wabaPermissionBlocked, wabaText } from "../lib/waba";
import { BusyLine, BusySpinner } from "../components/Busy";
import { SkeletonBlock, SkeletonRows } from "../components/Skeleton";

declare global {
  interface Window {
    FB?: any;
    fbAsyncInit?: () => void;
  }
}

const inputCls = "w-full rounded-xl border border-slate-700 bg-[#0c1220] px-3 py-2 text-sm text-slate-100";
const labelCls = "block text-xs font-semibold text-slate-300";
const cardCls = "rounded-2xl border border-slate-800 bg-[#101624] p-4";
const goldBtn = "rounded-full bg-gold-grad px-4 py-1.5 text-sm font-bold text-[#1a1206] shadow-gold disabled:opacity-60";
const slateBtn = "rounded-full bg-slate-800 px-3 py-1.5 text-sm text-slate-200 disabled:opacity-60 " + hoverSlate;

function when(value: any): string {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString();
}

export function WabaPage({ company, lang }: { company: string; lang: Lang }) {
  const s = wabaText(lang);
  const [status, setStatus] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState("");
  const [form, setForm] = useState({ wabaId: "", phoneNumberId: "", displayPhone: "", accessToken: "" });
  const [test, setTest] = useState({ to: "", templateName: "" });
  const [mode, setMode] = useState<"existing" | "new">("existing");

  async function load() {
    try {
      const body = await api("/api/whatsapp/" + company + "/setup");
      setStatus(body);
      setForm((prev) => ({
        ...prev,
        // Only a saved numeric ID may prefill; anything else (e.g. a username
        // stored by mistake) is dropped so the field starts empty.
        wabaId: /^[0-9]{5,32}$/.test(String(body.wabaId || "")) ? String(body.wabaId) : "",
        phoneNumberId: /^[0-9]{5,32}$/.test(String(body.phoneNumberId || "")) ? String(body.phoneNumberId) : "",
        displayPhone: body.displayPhone || "",
        accessToken: "",
      }));
    } catch (err) {
      setError(err instanceof Error ? err.message : s.notConnected);
    } finally {
      setInitialLoading(false);
    }
  }

  useEffect(() => {
    setInitialLoading(true);
    setStatus(null);
    setError("");
    void load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  async function run(key: string, path: string, body?: any) {
    if (busy) return null;
    setBusy(key);
    setError("");
    setNotice("");
    try {
      const out = await api("/api/whatsapp/" + company + path, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body || {}),
      });
      setStatus(out);
      setForm((prev) => ({ ...prev, accessToken: "" }));
      setNotice(s.done);
      return out;
    } catch (err) {
      setError(err instanceof Error ? err.message : s.notConnected);
      return null;
    } finally {
      setBusy("");
    }
  }

  function startEmbedded(coexistence = false) {
    const embedded = status?.embeddedSignup || {};
    if (!embedded.ready || busy) return;
    setBusy("embedded");
    setError("");
    setNotice("");
    let session: any = {};
    const listener = (event: MessageEvent) => {
      if (!String(event.origin).endsWith("facebook.com")) return;
      try {
        const data = typeof event.data === "string" ? JSON.parse(event.data) : event.data;
        if (data?.type === "WA_EMBEDDED_SIGNUP") {
          session = data.data || {};
        }
      } catch {
        // not our message
      }
    };
    window.addEventListener("message", listener);
    const launch = () => {
      window.FB.init({ appId: embedded.appId, autoLogAppEvents: true, xfbml: true, version: "v27.0" });
      window.FB.login(
        (response: any) => {
          window.removeEventListener("message", listener);
          const code = response?.authResponse?.code;
          if (!code) {
            setBusy("");
            setError((s as any).embeddedCancelled || s.embeddedNotReady);
            return;
          }
          setBusy("");
          void run("embedded", "/setup/embedded", {
            code,
            wabaId: session.waba_id || (session.messaging_account_ids || [])[0] || "",
            phoneNumberId: session.phone_number_id || "",
            coexistence: coexistence || session.is_on_biz_app === true
              || String(session.event || "").includes("WHATSAPP_BUSINESS_APP"),
            featureType: coexistence ? "whatsapp_business_app_onboarding" : "",
          });
        },
        {
          config_id: embedded.configId,
          response_type: "code",
          override_default_response_type: true,
          extras: { setup: {}, featureType: coexistence ? "whatsapp_business_app_onboarding" : "", sessionInfoVersion: 3 },
        }
      );
    };
    if (window.FB) {
      launch();
    } else {
      window.fbAsyncInit = launch;
      const script = document.createElement("script");
      script.src = "https://connect.facebook.net/en_US/sdk.js";
      script.async = true;
      script.defer = true;
      script.crossOrigin = "anonymous";
      script.onerror = () => {
        window.removeEventListener("message", listener);
        setBusy("");
        setError(s.embeddedNotReady);
      };
      document.body.appendChild(script);
    }
  }

  const dirty = status && (
    form.wabaId !== (status.wabaId || "")
    || form.phoneNumberId !== (status.phoneNumberId || "")
    || form.displayPhone !== (status.displayPhone || "")
    || form.accessToken.trim() !== ""
  );
  const valid = /^[0-9]{5,32}$/.test(form.wabaId.trim()) && /^[0-9]{5,32}$/.test(form.phoneNumberId.trim());
  const embeddedReady = status?.embeddedSignup?.ready === true;
  const permissionBlocked = wabaPermissionBlocked(status);
  const testWaba = isAntcoreTestWaba(status);
  const honestConnected = !!status?.connected && !permissionBlocked;
  const showSkeleton = initialLoading && !status;

  return (
    <div className="mx-auto max-w-5xl space-y-4 p-4">
      <div>
        <h2 className="text-xl font-bold text-slate-100">{s.title}</h2>
        <p className="mt-1 text-sm text-slate-400">{s.sub}</p>
        {status?.mockMeta && <p className="mt-2 rounded-lg border border-amber-500/40 bg-amber-950/40 px-3 py-2 text-xs text-amber-100">{s.mock}</p>}
        {error && (
          <div className="mt-2 rounded-lg border border-red-500/40 bg-red-950/40 px-3 py-2 text-sm text-red-200">
            <p className="flex flex-wrap items-center gap-3">
              <span>{(s as any).plainError || error}</span>
              <button type="button" className={slateBtn} onClick={() => { setError(""); if (!status) setInitialLoading(true); void load(); }}>
                {(s as any).retry || "Retry"}
              </button>
            </p>
            <details className="mt-1">
              <summary className="cursor-pointer text-xs text-red-200/70">{(s as any).technicalDetails || "Technical details"}</summary>
              <p className="mt-1 break-words text-xs text-red-200/80">{error}</p>
            </details>
          </div>
        )}
        {notice && !error && <p className="mt-2 rounded-lg border border-emerald-500/40 bg-emerald-950/40 px-3 py-2 text-sm text-emerald-200">{notice}</p>}
      </div>

      {!showSkeleton && (permissionBlocked || testWaba) && (
        <section className={cardCls + " border-amber-500/50 bg-amber-950/20"} role="alert">
          <h3 className="font-semibold text-amber-100">{(s as any).honestTitle}</h3>
          <p className="mt-1 text-sm text-amber-100/90">{(s as any).honestBody}</p>
          <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-slate-200">
            {testWaba && (
              <li>{String((s as any).honestTestWaba || "")
                .replace("{wabaId}", String(status?.wabaId || ""))
                .replace("{phone}", ANTCORE_TEST_PHONE)}</li>
            )}
            {testWaba && <li>{(s as any).honestTemplate}</li>}
            {testWaba && status?.phoneNumberId && (
              <li>{String((s as any).honestOldPhoneId || "")
                .replace("{phoneNumberId}", String(status.phoneNumberId))}</li>
            )}
            {permissionBlocked && <li>{(s as any).honestWhy}</li>}
          </ul>
          <p className="mt-3 text-sm font-semibold text-amber-100">{(s as any).honestFixTitle}</p>
          <ol className="mt-1 list-decimal space-y-1 pl-5 text-sm text-slate-200">
            {(((s as any).honestFix || []) as string[]).map((step) => <li key={step}>{step}</li>)}
          </ol>
          <p className="mt-2 text-xs text-slate-400">{(s as any).honestNoSend}</p>
          <button type="button" className={slateBtn + " mt-3"} disabled={busy !== "" || !status?.wabaId}
            onClick={() => void run("templates", "/setup/templates-sync")}>
            {busy === "templates" ? s.saving : (s as any).retrySync || s.templatesSync}
          </button>
        </section>
      )}

      {!showSkeleton && status?.incomplete && (
        <section className={cardCls + " border-amber-500/50 bg-amber-950/20"} role="alert">
          <h3 className="font-semibold text-amber-100">{(s as any).incompleteTitle}</h3>
          <p className="mt-1 text-sm text-amber-100/90">{(s as any).incompleteBody}</p>
          <button type="button" className={goldBtn + " mt-3"} disabled={busy !== "" || !status?.wabaId}
            onClick={() => void run("retry", "/setup/retry")}>
            {busy === "retry" ? s.saving : (s as any).retrySetup}
          </button>
        </section>
      )}

      <section className={cardCls}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="font-semibold text-slate-100">{s.status}</h3>
          {showSkeleton ? <SkeletonBlock className="h-6 w-24 rounded-full" /> : (
          <span className={"rounded-full px-2.5 py-1 text-xs font-bold " + (honestConnected ? "bg-emerald-500/15 text-emerald-300" : "bg-amber-500/15 text-amber-200")}>
            {honestConnected ? s.connected : s.notConnected}
          </span>
          )}
        </div>
        {showSkeleton ? <SkeletonRows count={4} className="mt-3" /> : (
        <>
        <dl className="mt-3 grid gap-2 text-sm text-slate-300 sm:grid-cols-2">
          <div><dt className="text-xs text-slate-500">{s.wabaId}</dt><dd>{status?.wabaId || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.phoneNumberId}</dt><dd>{status?.phoneNumberId || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.displayPhone}</dt><dd>{status?.displayPhone || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.verifiedName}</dt><dd>{status?.verifiedName || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.accessToken}</dt><dd>{status?.tokenSet ? s.companyToken : status?.usingPlatformToken ? s.platformToken : s.noToken}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.source}</dt><dd>{status?.source || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.webhook}</dt><dd>{status?.webhookSubscribedAt ? s.webhookDone + " · " + when(status.webhookSubscribedAt) : s.webhookPending}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.webhookUrl}</dt><dd className="break-all">{status?.webhookUrl || "—"}</dd></div>
          <div><dt className="text-xs text-slate-500">{s.lastSync}</dt><dd>{status?.whatsappLastSyncAt || status?.templatesSyncedAt
            ? when(status.whatsappLastSyncAt || status.templatesSyncedAt)
            : (s as any).lastSyncNever || "—"}</dd></div>
        </dl>
        <p className="mt-2 text-xs text-slate-500">{(s as any).webhookGuide}</p>
        {status?.lastError && (
          <div className="mt-3 text-sm text-red-200">
            <p>{s.lastError}: {(s as any).plainError}</p>
            <details className="mt-1">
              <summary className="cursor-pointer text-xs text-red-200/70">{(s as any).technicalDetails || "Technical details"}</summary>
              <p className="mt-1 break-words text-xs text-red-200/80">{status.lastError}</p>
            </details>
          </div>
        )}
        <div className="mt-3 flex flex-wrap gap-2">
          <button type="button" className={slateBtn} disabled={busy !== "" || !status?.wabaId}
            onClick={() => void run("webhook", "/setup/webhook-subscribe")}>
            {busy === "webhook" ? s.saving : s.webhookSubscribe}
          </button>
          <button type="button" className={slateBtn} disabled={busy !== "" || !status?.wabaId}
            onClick={() => void run("templates", "/setup/templates-sync")}>
            {busy === "templates" ? s.saving : s.templatesSync}
          </button>
        </div>
        </>
        )}
      </section>

      <section className={cardCls + " border-amber-500/30"}>
        <h3 className="text-lg font-semibold text-slate-100">{s.embedded}</h3>
        {showSkeleton ? <SkeletonRows count={2} className="mt-3" /> : (
        <>
        <p className="mt-1 text-sm text-slate-400">{embeddedReady ? s.embeddedHint : s.embeddedNotReady}</p>
        {embeddedReady && (
          <ol className="mt-3 list-decimal space-y-1 pl-5 text-sm text-slate-300">
            {((s as any).embeddedSteps || []).map((step: string) => <li key={step}>{step}</li>)}
          </ol>
        )}
        {embeddedReady && (
          <div className="mt-4 grid gap-3 sm:grid-cols-2" role="radiogroup" aria-label={s.embedded}>
            {([
              { key: "existing", title: (s as any).choiceExisting, hint: (s as any).choiceExistingHint },
              { key: "new", title: (s as any).choiceNew, hint: (s as any).choiceNewHint },
            ] as const).map((option) => (
              <button key={option.key} type="button" role="radio" aria-checked={mode === option.key}
                disabled={busy !== ""} onClick={() => setMode(option.key)}
                className={"rounded-2xl border p-3 text-left " + (mode === option.key
                  ? "border-amber-400/70 bg-amber-950/30" : "border-slate-700 bg-[#0c1220]")}>
                <span className="block text-sm font-semibold text-slate-100">{option.title}</span>
                <span className="mt-1 block text-xs text-slate-400">{option.hint}</span>
              </button>
            ))}
          </div>
        )}
        <button type="button" className={goldBtn + " mt-4 inline-flex items-center gap-2 px-6 py-2.5 text-base"} disabled={!embeddedReady || busy !== ""} aria-busy={busy === "embedded"} onClick={() => startEmbedded(mode === "existing")}>
          {busy === "embedded" && <BusySpinner />}
          {busy === "embedded" ? s.connecting + "…" : s.embeddedStart}
        </button>
        <p className="mt-3 text-xs text-amber-200/80">{(s as any).appReviewNote}</p>
        {status?.coexistence && <p className="mt-2 text-xs font-semibold text-emerald-300">{(s as any).coexistenceBadge}</p>}
        {busy === "embedded" && <BusyLine label={s.connecting} />}
        {busy === "embedded" && <p className="mt-2 text-xs text-slate-400">{s.connectingHint}</p>}
        {!embeddedReady && status?.embeddedSignup?.viewerSuperuser && (
          <div className="mt-4 rounded-xl border border-amber-500/40 bg-amber-950/30 p-3 text-sm text-amber-100">
            <p className="font-semibold">{(s as any).superuserGuideTitle}</p>
            {(status.embeddedSignup.missing || []).length > 0 && (
              <p className="mt-1 text-xs">{(s as any).missingLabel}: {(status.embeddedSignup.missing || []).join(", ")}</p>
            )}
            <ol className="mt-2 list-decimal space-y-1 pl-5">
              {((s as any).superuserGuide || []).map((step: string) => <li key={step}>{step}</li>)}
            </ol>
          </div>
        )}
        </>
        )}
      </section>

      <details className={cardCls}>
        <summary className="cursor-pointer font-semibold text-slate-100">{(s as any).advanced || s.manual}</summary>
        <p className="mt-1 text-sm text-slate-400">{s.manualHint}</p>
        {showSkeleton ? <SkeletonRows count={3} className="mt-3" /> : (
        <>
        <div className="mt-3 grid gap-3 sm:grid-cols-2">
          <label className={labelCls}>{s.wabaId}
            <input className={inputCls + " mt-1"} value={form.wabaId} inputMode="numeric"
              name="whatsapp-business-account-id" autoComplete="off" data-1p-ignore data-lpignore="true"
              placeholder="e.g. 1234567890123456"
              onChange={(e) => setForm({ ...form, wabaId: e.target.value })} />
          </label>
          <label className={labelCls}>{s.phoneNumberId}
            <input className={inputCls + " mt-1"} value={form.phoneNumberId} inputMode="numeric"
              name="whatsapp-phone-number-id" autoComplete="off" data-1p-ignore data-lpignore="true"
              onChange={(e) => setForm({ ...form, phoneNumberId: e.target.value })} />
          </label>
          <label className={labelCls}>{s.displayPhone}
            <input className={inputCls + " mt-1"} value={form.displayPhone}
              name="whatsapp-display-phone" autoComplete="off" data-1p-ignore data-lpignore="true"
              onChange={(e) => setForm({ ...form, displayPhone: e.target.value })} />
          </label>
          <label className={labelCls}>{s.accessToken}
            <input className={inputCls + " mt-1"} type="password" autoComplete="new-password" name="whatsapp-access-token" data-1p-ignore data-lpignore="true" value={form.accessToken}
              placeholder={status?.tokenSet ? s.tokenKeep : ""}
              onChange={(e) => setForm({ ...form, accessToken: e.target.value })} />
          </label>
        </div>
        {dirty && !valid && (
          <p className="mt-2 text-xs text-amber-300">{(s as any).numericIds || "WABA ID and Phone number ID must be numbers only — copy them from Meta WhatsApp Manager / API Setup."}</p>
        )}
        <button type="button" className={goldBtn + " mt-4"} disabled={!dirty || !valid || busy !== ""}
          onClick={() => void run("manual", "/setup/manual", form)}>
          {busy === "manual" ? s.saving : s.save}
        </button>
        </>
        )}
      </details>

      <section className={cardCls}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="font-semibold text-slate-100">{s.templates}</h3>
          {!showSkeleton && <span className="text-xs text-slate-500">{s.lastSync}: {when(status?.templatesSyncedAt)}{status?.templatesCount != null ? " · " + status.templatesCount : ""}</span>}
        </div>
        {showSkeleton && <SkeletonRows count={3} className="mt-3" />}
        {!showSkeleton && (!status?.templates || status.templates.length === 0) && (
          <p className="mt-2 text-sm text-slate-400">{permissionBlocked
            ? (s as any).syncBlockedEmpty || s.templatesEmpty : s.templatesEmpty}</p>
        )}
        {!showSkeleton && (
        <ul className="mt-2 divide-y divide-slate-800">
          {(status?.templates || []).map((row: any) => (
            <li key={row.name + row.language} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
              <span className="text-slate-200">{row.name} <span className="text-slate-500">· {row.language} · {row.category}</span></span>
              <span className={"rounded-full px-2 py-0.5 text-xs font-bold " + (row.status === "APPROVED" ? "bg-emerald-500/15 text-emerald-300" : row.status === "REJECTED" ? "bg-red-500/15 text-red-300" : "bg-amber-500/15 text-amber-200")}>{row.status}</span>
            </li>
          ))}
        </ul>
        )}
      </section>

      <section className={cardCls}>
        <h3 className="font-semibold text-slate-100">{s.test}</h3>
        <p className="mt-1 text-sm text-slate-400">{s.testHint}</p>
        {permissionBlocked && <p className="mt-1 text-sm text-amber-200">{(s as any).testBlocked}</p>}
        {showSkeleton ? <SkeletonRows count={2} className="mt-3" /> : (
        <>
        <div className="mt-3 grid gap-3 sm:grid-cols-2">
          <label className={labelCls}>{s.testTo}
            <input className={inputCls + " mt-1"} value={test.to} inputMode="tel"
              onChange={(e) => setTest({ ...test, to: e.target.value })} />
          </label>
          <label className={labelCls}>{s.testTemplate}
            <input className={inputCls + " mt-1"} value={test.templateName}
              onChange={(e) => setTest({ ...test, templateName: e.target.value })} />
          </label>
        </div>
        <button type="button" className={goldBtn + " mt-4"} disabled={busy !== "" || permissionBlocked || !test.to.trim() || !status?.phoneNumberId}
          onClick={() => void run("test", "/setup/test-send", test)}>
          {busy === "test" ? s.saving : s.testSend}
        </button>
        </>
        )}
      </section>
    </div>
  );
}
