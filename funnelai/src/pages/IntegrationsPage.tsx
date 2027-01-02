import { useEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { api } from "../lib/api";
import { isDirty, submitDisabled } from "../lib/dirty";
import { INTEGRATION_CATEGORIES, MARKETPLACE_EXTRAS, PROVIDER_CATEGORY, integrationsCopy, statusLabel, statusTone } from "../lib/integrations";
import type { Lang } from "../lib/types";
import { IntegrationLogo } from "../components/IntegrationLogo";
import { SkeletonCards } from "../components/Skeleton";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-50 disabled:cursor-not-allowed";
const ghostBtn = "rounded-full border border-[rgba(216,180,106,.45)] px-3 py-1.5 text-xs font-semibold text-amber-100 disabled:opacity-50 disabled:cursor-not-allowed";
const inputCls = "w-full rounded-lg border border-slate-700 bg-[#0d1424] px-3 py-2 text-sm text-slate-100";
const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-card";
const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

function fmt(v: any, never: string) {
  if (!v) return never;
  const d = new Date(v);
  return isNaN(d.getTime()) ? String(v) : d.toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" });
}

function draftOf(conn: any, meta: any) {
  const draft: any = { displayName: conn?.displayName || "", enabled: conn ? !!conn.enabled : true, config: {}, secrets: {} };
  (meta?.configFields || []).forEach((f: string) => { draft.config[f] = conn?.config?.[f] || ""; });
  (meta?.secretFields || []).forEach((f: string) => { draft.secrets[f] = ""; });
  return draft;
}

function draftValid(provider: string, draft: any): boolean {
  const cfg = draft.config || {};
  if (cfg.webhookUrl && !/^https:\/\//i.test(cfg.webhookUrl.trim())) return false;
  if (cfg.siteUrl && !/^https:\/\//i.test(cfg.siteUrl.trim())) return false;
  if (provider === "shopify" && cfg.shopDomain && !/\.myshopify\.com$/i.test(cfg.shopDomain.trim())) return false;
  return true;
}

export function IntegrationsPage({ company, lang }: { company: string; lang: Lang }) {
  const s = integrationsCopy(lang);
  const [data, setData] = useState<any>(null);
  const [error, setError] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const busyRef = useRef("");
  const [drafts, setDrafts] = useState<Record<string, any>>({});
  const [snapshots, setSnapshots] = useState<Record<string, any>>({});
  const [newProvider, setNewProvider] = useState("google_sheets");
  const [filter, setFilter] = useRememberedTab("integrationsFilter", "all", ["all", "connected", "not"] as const);
  const [search, setSearch] = useState("");
  const [category, setCategory] = useRememberedTab("integrationsCategory", "all", ["all", ...INTEGRATION_CATEGORIES] as const);
  const [setupOpen, setSetupOpen] = useState(false);
  useEffect(() => {
    if (!setupOpen) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setSetupOpen(false); };
    document.addEventListener("keydown", onKey);
    const prev = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => { document.removeEventListener("keydown", onKey); document.body.style.overflow = prev; };
  }, [setupOpen]);
  const detailRef = useRef<HTMLDivElement>(null);
  const [onceSecret, setOnceSecret] = useState("");
  const [keyForm, setKeyForm] = useState<any>({ name: "", scopes: ["leads:read"], rateLimitPerMin: 60 });
  const keyInitial = { name: "", scopes: ["leads:read"], rateLimitPerMin: 60 };

  function load() {
    api("/api/integrations/" + company)
      .then((d) => {
        setData(d);
        const nextDrafts: Record<string, any> = {};
        const nextSnaps: Record<string, any> = {};
        (d.connections || []).forEach((c: any) => {
          const meta = (d.providers || []).filter((p: any) => p.id === c.provider)[0];
          const draft = draftOf(c, meta);
          nextDrafts[String(c.id)] = draft;
          nextSnaps[String(c.id)] = JSON.parse(JSON.stringify(draft));
        });
        const newMeta = (d.providers || []).filter((p: any) => p.id === newProvider)[0];
        nextDrafts["new"] = draftOf(null, newMeta);
        nextSnaps["new"] = JSON.parse(JSON.stringify(nextDrafts["new"]));
        setDrafts(nextDrafts);
        setSnapshots(nextSnaps);
      })
      .catch((e: any) => setError(e.message || s.loadError));
  }
  useEffect(load, [company]);

  async function act(key: string, fn: () => Promise<any>, okMsg?: string) {
    if (busyRef.current) return;
    busyRef.current = key;
    setBusy(key);
    setError("");
    try {
      const out = await fn();
      if (out?.webhookSecretOnce) setOnceSecret(s.secretOnce + "\n" + out.webhookSecretOnce);
      if (out?.apiKeyOnce) setOnceSecret(s.keyOnce + "\n" + out.apiKeyOnce);
      setNote(out?.message || okMsg || s.saved);
      load();
      return out;
    } catch (e: any) {
      setError(e.message || "Failed");
    } finally {
      busyRef.current = "";
      setBusy("");
    }
  }

  if (!data) {
    return (
      <div className="mx-auto max-w-7xl space-y-5">
        <div>
          <h1 className="font-display text-3xl text-ivory">{s.title}</h1>
          <p className="mt-1 text-sm text-slate-400">{s.subtitle}</p>
        </div>
        {error
          ? <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}</div>
          : <SkeletonCards count={6} gridClassName="grid gap-3 md:grid-cols-2 xl:grid-cols-3" />}
      </div>
    );
  }
  const providers = data.providers || [];
  const metaOf = (id: string) => providers.filter((p: any) => p.id === id)[0];

  function connectionCard(conn: any) {
    const meta = metaOf(conn.provider);
    const key = String(conn.id);
    const draft = drafts[key] || draftOf(conn, meta);
    const dirty = isDirty(snapshots[key], draft);
    const valid = draftValid(conn.provider, draft);
    const setDraft = (patch: any) => setDrafts({ ...drafts, [key]: { ...draft, ...patch } });
    return (
      <div key={key} className={cardCls}>
        <div className="flex flex-wrap items-center gap-2">
          <IntegrationLogo id={conn.provider} className="h-8 w-8" />
          <h3 className="font-display text-lg text-ivory">{meta?.name || conn.provider}</h3>
          <span className={"rounded-full border px-2 py-0.5 text-[11px] font-semibold " + statusTone(conn.enabled ? conn.status : "DISABLED")}>
            {statusLabel(conn.enabled ? conn.status : "DISABLED", lang)}
          </span>
          <span className="ml-auto text-xs text-slate-400">
            {s.lastTest}: {fmt(conn.lastTestAt, s.never)} · {s.lastSync}: {fmt(conn.lastSyncAt, s.never)}
          </span>
        </div>
        <p className="mt-1 text-xs text-slate-400">{s.hints[conn.provider]}</p>
        {conn.missing?.length > 0 && (
          <p className="mt-2 text-xs text-amber-200">{s.missing}: {conn.missing.join(", ")}</p>
        )}
        {conn.lastError && <p className="mt-2 break-words text-xs text-rose-300">{conn.lastError}</p>}
        <div className="mt-3 grid gap-3 md:grid-cols-2">
          <label><span className={labelCls}>{s.displayName}</span>
            <input className={inputCls} value={draft.displayName}
              onChange={(e) => setDraft({ displayName: e.target.value })} /></label>
          <label className="flex items-end gap-2 pb-2 text-sm text-slate-200">
            <input type="checkbox" checked={!!draft.enabled}
              onChange={(e) => setDraft({ enabled: e.target.checked })} /> {s.enabled}
          </label>
          {(meta?.configFields || []).map((f: string) => (
            <label key={f}><span className={labelCls}>{s.fields[f] || f}</span>
              <input className={inputCls} value={draft.config[f] || ""}
                onChange={(e) => setDraft({ config: { ...draft.config, [f]: e.target.value } })} /></label>
          ))}
          {(meta?.secretFields || []).map((f: string) => (
            <label key={f}><span className={labelCls}>{s.fields[f] || f} · {conn.secretSet?.[f] ? s.secretSet : s.secretBlank}</span>
              {f === "serviceAccountJson"
                ? <textarea className={inputCls} rows={3} value={draft.secrets[f] || ""} autoComplete="off"
                    onChange={(e) => setDraft({ secrets: { ...draft.secrets, [f]: e.target.value } })} />
                : <input type="password" className={inputCls} value={draft.secrets[f] || ""} autoComplete="off"
                    onChange={(e) => setDraft({ secrets: { ...draft.secrets, [f]: e.target.value } })} />}</label>
          ))}
        </div>
        {(conn.provider === "zapier" || conn.provider === "make" || conn.provider === "webhook") && (
          <p className="mt-3 break-all text-xs text-slate-400">{s.inbound}: {window.location.origin}{conn.inboundPath}</p>
        )}
        <div className="mt-4 flex flex-wrap gap-2">
          <button type="button" className={goldBtn} title={!dirty ? s.noChanges : undefined}
            disabled={submitDisabled({ busy, dirty, valid })}
            onClick={() => act("save-" + key, () => api("/api/integrations/" + company + "/connections/" + conn.id, {
              method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(draft)
            }), s.saved)}>{busy === "save-" + key ? "…" : s.save}</button>
          <button type="button" className={ghostBtn} disabled={!!busy || dirty}
            onClick={() => { if (window.confirm(s.testConfirm)) act("test-" + key, () => api("/api/integrations/" + company + "/connections/" + conn.id + "/test", { method: "POST" })); }}>
            {busy === "test-" + key ? s.testing : s.test}</button>
          {(meta?.actions || []).filter((a: string) => a !== "send_test").map((a: string) => (
            <button key={a} type="button" className={ghostBtn} disabled={!!busy || dirty}
              onClick={() => act(a + "-" + key, () => api("/api/integrations/" + company + "/connections/" + conn.id + "/sync", {
                method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ action: a })
              }))}>{busy === a + "-" + key ? "…" : (s.actions[a] || a)}</button>
          ))}
          {(conn.provider === "zapier" || conn.provider === "make" || conn.provider === "webhook") && (
            <button type="button" className={ghostBtn} disabled={!!busy}
              onClick={() => act("rotate-" + key, () => api("/api/integrations/" + company + "/connections/" + conn.id + "/rotate-secret", { method: "POST" }))}>
              {s.rotate}</button>
          )}
          <button type="button" className="text-xs font-semibold text-rose-300 disabled:opacity-50" disabled={!!busy}
            onClick={() => { if (window.confirm(s.removeConfirm)) act("del-" + key, () => api("/api/integrations/" + company + "/connections/" + conn.id, { method: "DELETE" })); }}>
            {s.disconnect}</button>
        </div>
      </div>
    );
  }

  const newMeta = metaOf(newProvider);
  const newDraft = drafts["new"] || draftOf(null, newMeta);
  const newDirty = isDirty(snapshots["new"], newDraft);
  const newValid = draftValid(newProvider, newDraft)
    && ((newMeta?.configFields || []).some((f: string) => (newDraft.config[f] || "").trim())
      || (newMeta?.secretFields || []).some((f: string) => (newDraft.secrets[f] || "").trim())
      || newProvider === "hubspot");
  const keyDirty = isDirty(keyInitial, keyForm);
  const keyValid = !!keyForm.name.trim() && keyForm.scopes.length > 0
    && Number(keyForm.rateLimitPerMin) >= 1 && Number(keyForm.rateLimitPerMin) <= 600;

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="font-display text-3xl text-ivory">{s.marketplace}</h1>
        <p className="mt-1 text-sm text-slate-400">{s.subtitle}</p>
        <p className="mt-1 text-xs text-slate-500">
          {s.envNote}: Google Sheets {data.env?.googleSheetsServiceAccount ? s.configured : s.notConfigured}
          {" · "}Meta CAPI {data.env?.metaCapiDataset && data.env?.metaCapiToken ? s.configured : s.notConfigured}
          {" · "}TikTok {data.env?.tiktokPixel && data.env?.tiktokToken ? s.configured : s.notConfigured}
          {" · "}{s.retryQueue}: {data.retryQueue ?? 0}
        </p>
      </div>
      {error && <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">{error}</div>}
      {note && <div className="rounded-xl border border-[rgba(216,180,106,.4)] bg-[#171204] px-4 py-3 text-sm text-amber-100">{note}</div>}
      {onceSecret && (
        <div className="whitespace-pre-wrap break-all rounded-xl border border-[rgba(216,180,106,.5)] bg-[#171204] px-4 py-3 font-mono text-xs text-amber-100">
          {onceSecret}
          <button type="button" className={ghostBtn + " ml-3"} onClick={() => setOnceSecret("")}>×</button>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2">
        {[["all", s.filterAll], ["connected", s.filterConnected], ["not", s.filterNotConnected]].map(([value, label]) => (
          <button key={value} type="button" onClick={() => setFilter(value as typeof filter)}
            className={"rounded-full border px-3.5 py-1.5 text-sm font-medium "
              + (filter === value
                ? "border-[rgba(216,180,106,.7)] bg-[rgba(216,180,106,.15)] text-[#f4e4b8]"
                : "border-slate-700 text-slate-300")}>
            {label}
          </button>
        ))}
        <select className={inputCls + " max-w-[190px]"} value={category} aria-label={s.allCategories}
          onChange={(e) => setCategory(e.target.value as typeof category)}>
          <option value="all">{s.allCategories}</option>
          {INTEGRATION_CATEGORIES.map((c) => <option key={c} value={c}>{s.categories[c]}</option>)}
        </select>
        <input className={inputCls + " ml-auto max-w-xs"} placeholder={s.searchProviders}
          value={search} onChange={(e) => setSearch(e.target.value)} />
      </div>

      {(() => {
        const connsOf = (pid: string) => (data.connections || []).filter((c: any) => c.provider === pid);
        const isConnected = (pid: string) => connsOf(pid).some((c: any) => c.enabled && c.status === "CONNECTED");
        const catalog = [...providers, ...MARKETPLACE_EXTRAS];
        const visible = catalog.filter((p: any) => {
          const cat = p.category || PROVIDER_CATEGORY[p.id];
          if (category !== "all" && cat !== category) return false;
          if (filter === "connected" && !isConnected(p.id)) return false;
          if (filter === "not" && isConnected(p.id)) return false;
          if (search && (p.name + " " + (s.hints[p.id] || "") + " " + (s.categories[cat] || "")).toLowerCase().indexOf(search.toLowerCase()) < 0) return false;
          return true;
        });
        if (visible.length === 0) return <p className="text-sm text-slate-400">{s.noMatch}</p>;
        return (
          <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
            {visible.map((p: any) => {
              const conns = connsOf(p.id);
              const connected = isConnected(p.id);
              const hasError = conns.some((c: any) => c.enabled && c.status === "ERROR");
              const lastSync = conns.map((c: any) => c.lastSyncAt).filter(Boolean).sort().pop();
              const selected = setupOpen && newProvider === p.id;
              const cat = p.category || PROVIDER_CATEGORY[p.id];
              const setupNeeded = conns.length > 0 && !connected;
              const statusText = p.availability === "coming_soon" ? s.comingSoon
                : p.availability === "external" ? s.setupElsewhere
                : connected ? s.connected : hasError ? s.error : setupNeeded ? s.setupNeeded : s.notConnected;
              const openSetup = () => {
                setNewProvider(p.id);
                const draft = draftOf(null, metaOf(p.id));
                setDrafts({ ...drafts, new: draft });
                setSnapshots({ ...snapshots, new: JSON.parse(JSON.stringify(draft)) });
                setSetupOpen(true);
              };
              return (
                <div key={p.id} className={cardCls + (selected ? " border-[rgba(216,180,106,.7)]" : "")}>
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-3">
                      <IntegrationLogo id={p.id} />
                      <div>
                        <h3 className="font-display text-lg text-ivory">{p.name}</h3>
                        <p className="text-[11px] uppercase tracking-wide text-slate-500">{s.categories[cat] || cat}</p>
                      </div>
                    </div>
                    <span className={"shrink-0 rounded-full border px-2 py-0.5 text-[11px] font-semibold "
                      + statusTone(connected ? "CONNECTED" : hasError ? "ERROR" : "NOT_CONNECTED")}>
                      {statusText}
                    </span>
                  </div>
                  <p className="mt-1 min-h-[2.5rem] text-xs text-slate-400">{s.hints[p.id]}</p>
                  <p className="mt-2 text-xs text-slate-500">
                    {s.lastSync}: {fmt(lastSync, s.never)}
                    {conns.length > 1 ? " · " + conns.length + "×" : ""}
                  </p>
                  <div className="mt-3 flex flex-wrap gap-2">
                    {p.availability === "coming_soon" ? (
                      <button type="button" className={ghostBtn} disabled>{s.comingSoon}</button>
                    ) : p.availability === "external" ? (
                      <a className={goldBtn} href={p.href}>{s.openSetup}</a>
                    ) : (
                      <>
                        <button type="button" className={connected || conns.length > 0 ? ghostBtn : goldBtn} onClick={openSetup}>
                          {connected ? s.reconnect : conns.length > 0 ? s.manage : s.connect}
                        </button>
                        {conns.length > 0 && (
                          <button type="button" className="text-xs font-semibold text-rose-300 disabled:opacity-50" disabled={!!busy}
                            onClick={() => {
                              if (!window.confirm(s.disconnectConfirm)) return;
                              act("disconnect-" + p.id, async () => {
                                for (const c of conns) {
                                  await api("/api/integrations/" + company + "/connections/" + c.id, { method: "DELETE" });
                                }
                              });
                            }}>{s.disconnect}</button>
                        )}
                      </>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        );
      })()}

      {setupOpen && (
      <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/70 p-3 backdrop-blur-sm sm:p-6"
        role="dialog" aria-modal="true" aria-label={s.detail + ": " + (newMeta?.name || newProvider)}
        onClick={() => setSetupOpen(false)}>
      <div ref={detailRef} className="w-full max-w-3xl space-y-5 rounded-[24px] border border-[rgba(216,180,106,.35)] bg-[#0a1120] p-4 shadow-card sm:p-6"
        onClick={(e) => e.stopPropagation()}>
        <div className="flex items-start justify-between gap-3">
          <h2 className="font-display text-xl text-ivory">
            {s.detail}: {newMeta?.name || newProvider}
          </h2>
          <button type="button" className={ghostBtn} onClick={() => setSetupOpen(false)}>✕ {s.close}</button>
        </div>
        {(data.connections || []).filter((c: any) => c.provider === newProvider).map(connectionCard)}
        <div className={cardCls}>
          <h3 className="font-display text-lg text-ivory">{s.add} — {newMeta?.name || newProvider}</h3>
          <div className="mt-3 grid gap-3 md:grid-cols-2">
            <p className="text-xs text-slate-400 md:col-span-2">{s.hints[newProvider]}</p>
            {(newMeta?.configFields || []).map((f: string) => (
              <label key={f}><span className={labelCls}>{s.fields[f] || f}</span>
                <input className={inputCls} value={newDraft.config[f] || ""}
                  onChange={(e) => setDrafts({ ...drafts, new: { ...newDraft, config: { ...newDraft.config, [f]: e.target.value } } })} /></label>
            ))}
            {(newMeta?.secretFields || []).map((f: string) => (
              <label key={f}><span className={labelCls}>{s.fields[f] || f}</span>
                {f === "serviceAccountJson"
                  ? <textarea className={inputCls} rows={3} value={newDraft.secrets[f] || ""} autoComplete="off"
                      onChange={(e) => setDrafts({ ...drafts, new: { ...newDraft, secrets: { ...newDraft.secrets, [f]: e.target.value } } })} />
                  : <input type="password" className={inputCls} value={newDraft.secrets[f] || ""} autoComplete="off"
                      onChange={(e) => setDrafts({ ...drafts, new: { ...newDraft, secrets: { ...newDraft.secrets, [f]: e.target.value } } })} />}</label>
            ))}
          </div>
          <button type="button" className={goldBtn + " mt-4"} title={!newDirty ? s.noChanges : undefined}
            disabled={submitDisabled({ busy, dirty: newDirty, valid: newValid })}
            onClick={() => act("add", () => api("/api/integrations/" + company + "/connections", {
              method: "POST", headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ provider: newProvider, ...newDraft })
            }), s.saved)}>{busy === "add" ? "…" : s.connect}</button>
        </div>
      </div>
      </div>
      )}

      <div className="grid gap-5 lg:grid-cols-2">
        <div className={cardCls}>
          <h3 className="font-display text-lg text-ivory">{s.attribution}</h3>
          <div className="mt-3 flex flex-wrap gap-4 text-sm text-slate-200">
            <span><b className="text-ivory">{data.attribution?.attributedLeads ?? 0}</b> {s.attrLeads}</span>
            <span>→ <b className="text-ivory">{data.attribution?.bookings ?? 0}</b> {s.attrBookings}</span>
            <span>→ <b className="text-ivory">{data.attribution?.paidDeposits ?? 0}</b> {s.attrDeposits}
              {data.attribution?.paidDepositSen ? " (RM" + (data.attribution.paidDepositSen / 100).toFixed(2) + ")" : ""}</span>
          </div>
          {Object.keys(data.attribution?.byPlatform || {}).length > 0 && (
            <p className="mt-2 text-xs text-amber-200">
              {Object.keys(data.attribution.byPlatform).map((k) => k + ": " + data.attribution.byPlatform[k]).join(" · ")}
            </p>
          )}
          <p className="mt-2 text-xs text-slate-400">{s.attrNote}</p>
          <p className="mt-3 text-xs text-slate-400">{s.eventsTitle}: {(data.events || []).join(", ")}</p>
          <h4 className="mt-5 font-semibold text-amber-100">{s.recipes}</h4>
          <p className="mt-1 text-xs text-slate-400">{s.recipesHint}</p>
          {(data.recipes || []).map((r: any) => (
            <div key={r.id} className="mt-2 text-sm text-slate-200">
              <b>{s.recipeNames[r.id] || r.id}</b> <span className="font-mono text-xs text-slate-400">{r.event}</span>
              <span className="block text-xs text-slate-400">{s.recipeSteps[r.id] || ""}</span>
            </div>
          ))}
        </div>
        <div className={cardCls}>
          <h3 className="font-display text-lg text-ivory">{s.apiKeys}</h3>
          {(data.apiKeys || []).map((k: any) => (
            <div key={k.id} className="mt-3 flex flex-wrap items-center gap-2 text-sm text-slate-200">
              <span><b>{k.name}</b> · <span className="font-mono text-xs">{k.prefix}</span>
                <span className="block text-xs text-slate-400">{(k.scopes || []).join(", ")} · {k.rateLimitPerMin}/min
                  {" · "}{s.lastUsed}: {fmt(k.lastUsedAt, s.never)}{k.revoked ? " · " + s.revoked : ""}</span></span>
              {!k.revoked && (
                <button type="button" className={ghostBtn + " ml-auto"} disabled={!!busy}
                  onClick={() => act("revoke-" + k.id, () => api("/api/integrations/" + company + "/api-keys/" + k.id + "/revoke", { method: "POST" }))}>
                  {s.revoke}</button>
              )}
            </div>
          ))}
          <div className="mt-4 grid gap-3">
            <label><span className={labelCls}>{s.apiKeyName}</span>
              <input className={inputCls} value={keyForm.name}
                onChange={(e) => setKeyForm({ ...keyForm, name: e.target.value })} /></label>
            <div>
              <span className={labelCls}>{s.scopes}</span>
              <div className="flex flex-wrap gap-3 text-sm text-slate-200">
                {(data.scopes || []).map((scope: string) => (
                  <label key={scope} className="flex items-center gap-1">
                    <input type="checkbox" checked={keyForm.scopes.indexOf(scope) >= 0}
                      onChange={(e) => setKeyForm({
                        ...keyForm,
                        scopes: e.target.checked
                          ? [...keyForm.scopes, scope]
                          : keyForm.scopes.filter((x: string) => x !== scope)
                      })} /> {scope}
                  </label>
                ))}
              </div>
            </div>
            <label><span className={labelCls}>{s.rate}</span>
              <input type="number" min={1} max={600} className={inputCls} value={keyForm.rateLimitPerMin}
                onChange={(e) => setKeyForm({ ...keyForm, rateLimitPerMin: Number(e.target.value) })} /></label>
          </div>
          <button type="button" className={goldBtn + " mt-4"} title={!keyDirty ? s.noChanges : undefined}
            disabled={submitDisabled({ busy, dirty: keyDirty, valid: keyValid })}
            onClick={() => act("key", async () => {
              const out = await api("/api/integrations/" + company + "/api-keys", {
                method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(keyForm)
              });
              setKeyForm({ name: "", scopes: ["leads:read"], rateLimitPerMin: 60 });
              return out;
            })}>{busy === "key" ? "…" : s.createKey}</button>
          <h4 className="mt-6 font-semibold text-amber-100">{s.docs}</h4>
          <div className="mt-2 space-y-1 text-xs text-slate-300">
            <p className="font-mono">{data.docs?.auth}</p>
            <p>{data.docs?.rateLimit}</p>
            {(data.docs?.endpoints || []).map((e: any, i: number) => (
              <p key={i} className="font-mono">{e.method} {e.path}{e.scope ? "  [" + e.scope + "]" : ""} — {e.description}</p>
            ))}
            <p className="break-words">{data.docs?.webhooks}</p>
            {data.docs?.conversions && <p className="break-words">{data.docs.conversions}</p>}
            {data.docs?.retry && <p className="break-words">{data.docs.retry}</p>}
          </div>
        </div>

        <div className={cardCls}>
          <h3 className="font-display text-lg text-ivory">{s.records}</h3>
          {Object.keys(data.recordCounts || {}).length > 0 && (
            <p className="mt-1 text-xs text-amber-200">
              {Object.keys(data.recordCounts).map((k) => k + ": " + data.recordCounts[k]).join(" · ")}
            </p>
          )}
          {(data.records || []).length === 0
            ? <p className="mt-2 text-sm text-slate-400">{s.noRecords}</p>
            : (data.records || []).map((r: any, i: number) => (
              <div key={i} className="mt-2 flex justify-between gap-2 text-sm text-slate-200">
                <span>{r.title || r.externalId}<span className="block text-xs text-slate-500">{r.provider} · {r.kind}</span></span>
                <span className="text-xs text-slate-400">{fmt(r.syncedAt, s.never)}</span>
              </div>
            ))}
          <h3 className="mt-6 font-display text-lg text-ivory">{s.logs}</h3>
          {(data.logs || []).length === 0
            ? <p className="mt-2 text-sm text-slate-400">{s.noLogs}</p>
            : (data.logs || []).map((l: any) => (
              <div key={l.id} className="mt-2 text-sm text-slate-200">
                <span className={"mr-2 rounded-full border px-2 py-0.5 text-[11px] font-semibold "
                  + (l.status === "SUCCESS" ? statusTone("CONNECTED") : statusTone("ERROR"))}>{l.status}</span>
                <span className="text-xs text-slate-400">{l.provider} · {l.direction} · {l.action} · {fmt(l.createdAt, s.never)}</span>
                <span className="block break-words text-xs text-slate-300">{l.message}
                  {l.attemptCount > 1 ? " · " + s.attempt + " " + l.attemptCount : ""}
                  {l.nextRetryAt ? " · " + s.nextRetry + " " + fmt(l.nextRetryAt, s.never) : ""}
                  {l.eventId ? " · " + l.eventId : ""}</span>
                {l.retryable && (
                  <button type="button" className={ghostBtn + " mt-1"} disabled={!!busy}
                    onClick={() => act("retry-" + l.id, () => api("/api/integrations/" + company + "/logs/" + l.id + "/retry", { method: "POST" }))}>
                    {busy === "retry-" + l.id ? "…" : s.retry}</button>
                )}
              </div>
            ))}
        </div>
      </div>
    </div>
  );
}
