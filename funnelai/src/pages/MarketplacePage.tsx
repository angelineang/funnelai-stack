import { useEffect, useRef, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import {
  MARKET_CATEGORY_GROUPS, MARKET_LANGUAGES, availabilityLabel, categoryGroupLabel, categoryLabel,
  languageLabel, marketCopy, payoutLabel, rateText, rm,
  statusLabel, type MarketCopy
} from "../lib/marketplace";
import type { Lang } from "../lib/types";

export const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
export const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60 " + hoverSlate;
export const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
export const cardCls = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";
export const labelCls = "mb-1 block text-xs font-semibold text-[#f1dba4]";

export function Chip({ children }: { children: any }) {
  return <span className="rounded-full border border-[rgba(216,180,106,.35)] bg-slate-900 px-2 py-0.5 text-[11px] text-[#f1dba4]">{children}</span>;
}

export function LinkedInLink({ url }: { url?: string }) {
  if (!url) return null;
  return <a className="inline-flex items-center gap-1 rounded-full bg-[#0a66c2] px-2 py-0.5 text-[11px] font-bold text-white hover:brightness-110"
    href={url} target="_blank" rel="noreferrer" onClick={(e) => e.stopPropagation()}>in LinkedIn</a>;
}

export function fmtDate(value: any): string {
  if (!value) return "—";
  const d = new Date(value);
  return isNaN(d.getTime()) ? String(value) : d.toLocaleString();
}

export function JobMoney({ copy, job }: { copy: MarketCopy; job: any }) {
  if (!job.quoteSen) return null;
  return (
    <div className="mt-2 grid grid-cols-2 gap-2 text-xs text-slate-300 md:grid-cols-3">
      <div>{copy.quote}: <b className="text-[#f1dba4]">{rm(job.quoteSen)}</b></div>
      <div>{copy.deposit} ({job.depositPercent}%): {rm(job.depositSen)}{job.depositPaidAt ? " ✓" : ""}</div>
      <div>{copy.balance}: {rm(job.balanceSen)}{job.balancePaidAt ? " ✓" : ""}</div>
      <div>{copy.commission} ({job.commissionPercent}%): {rm(job.commissionSen)}</div>
      <div>{copy.expertNet}: {rm(job.expertNetSen)}</div>
      <div>{copy.payout}: {payoutLabel(copy, job.payoutStatus)}{job.payoutRef ? " · " + job.payoutRef : ""}</div>
    </div>
  );
}

export function MessageThread({ copy, messages }: { copy: MarketCopy; messages: any[] }) {
  return (
    <div className="mt-3 space-y-2">
      {(messages || []).map((m: any) => (
        <div key={m.id} className={"rounded-xl p-3 text-sm " + (m.senderType === "SYSTEM"
          ? "border border-[rgba(216,180,106,.25)] bg-slate-950 text-slate-300"
          : "bg-slate-900 text-slate-100")}>
          <div className="text-[11px] text-slate-500">
            {m.senderLabel || m.senderType} · {fmtDate(m.createdAt)}
            {m.deliverable ? " · " + copy.deliverable : ""}
          </div>
          <div className="mt-1 whitespace-pre-wrap">{m.body}</div>
          {m.attachmentUrl && (
            <a className="mt-1 block text-xs text-[#f1dba4] underline" href={m.attachmentUrl} target="_blank" rel="noreferrer">
              {m.attachmentUrl}
            </a>
          )}
        </div>
      ))}
    </div>
  );
}

type Tab = "browse" | "jobs" | "career";

/**
 * Tenant Human Marketplace — company-admin browse/hire only. Expert
 * approval, commission, payouts and disputes live on the separate
 * superuser Expert approvals page, never here.
 */
export function Marketplace({ company, lang }:
  { company: string; lang: Lang }) {
  const copy = marketCopy(lang);
  const [tab, setTab] = useRememberedTab<Tab>("marketTab", "browse", ["browse", "jobs", "career"] as const);
  const [data, setData] = useState<any>(null);
  const [jobs, setJobs] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [browseLoading, setBrowseLoading] = useState(true);
  const [jobsLoading, setJobsLoading] = useState(true);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const busyRef = useRef("");
  const [q, setQ] = useState("");
  const [category, setCategory] = useState("");
  const [language, setLanguage] = useState("");
  const [location, setLocation] = useState("");
  const locationInputRef = useRef<HTMLInputElement | null>(null);
  const [placesReady, setPlacesReady] = useState(false);
  const [locOpen, setLocOpen] = useState(false);
  const [locHighlight, setLocHighlight] = useState(0);
  const [view, setView] = useState<"cards" | "table">(() => {
    try {
      return window.localStorage.getItem("antcore-market-view") === "table" ? "table" : "cards";
    } catch { return "cards"; }
  });
  function changeView(next: "cards" | "table") {
    setView(next);
    try { window.localStorage.setItem("antcore-market-view", next); } catch { /* ignore */ }
  }
  const [availableOnly, setAvailableOnly] = useState(false);
  const [sort, setSort] = useState("rating");
  const [detail, setDetail] = useState<any>(null);
  const [hireForm, setHireForm] = useState<any>({ title: "", brief: "", budgetRm: "", deadline: "" });
  const [openJob, setOpenJob] = useState<any>(null);
  const [msgText, setMsgText] = useState("");
  const [reviewForm, setReviewForm] = useState<any>({ rating: 5, text: "" });
  const [disputeText, setDisputeText] = useState("");

  function run(key: string, fn: () => Promise<void>) {
    if (busyRef.current) return;
    busyRef.current = key;
    setBusy(key);
    setError("");
    fn().catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => { busyRef.current = ""; setBusy(""); });
  }

  async function loadBrowse() {
    const params = new URLSearchParams();
    if (q.trim()) params.set("q", q.trim());
    if (category) params.set("category", category);
    if (language) params.set("language", language);
    if (location) params.set("location", location);
    if (availableOnly) params.set("availableOnly", "true");
    params.set("sort", sort);
    setBrowseLoading(true);
    try {
      setData(await api("/api/marketplace/" + company + "?" + params.toString()));
    } finally {
      setBrowseLoading(false);
    }
  }
  async function loadJobs() {
    setJobsLoading(true);
    try {
      const res = await api("/api/marketplace/" + company + "/jobs");
      setJobs(res.jobs || []);
    } finally {
      setJobsLoading(false);
    }
  }
  async function refresh() {
    await loadBrowse();
    await loadJobs();
  }

  async function reloadInitial() {
    setError("");
    if (!data && jobs.length === 0) setInitialLoading(true);
    try {
      await refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    void reloadInitial();
    // Stripe return: confirm server-side, never trust the browser claim alone.
    const params = new URLSearchParams(window.location.search);
    const sessionId = params.get("session_id");
    if (params.get("marketPaid") && sessionId) {
      api("/api/marketplace/confirm-payment", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode: company, sessionId })
      }).then(() => { setNote(copy.paidNote); setTab("jobs"); return reloadInitial(); })
        .catch((err) => setError(err instanceof Error ? err.message : String(err)));
      window.history.replaceState({}, "", window.location.pathname + "?page=market&marketTab=jobs");
    } else if (params.get("marketCancelled")) {
      setNote(copy.cancelledNote);
      window.history.replaceState({}, "", window.location.pathname + "?page=market");
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      loadBrowse().catch((err) => setError(err instanceof Error ? err.message : String(err)));
    }, 300);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q, category, language, location, availableOnly, sort]);

  // Google Places Autocomplete for the location filter when a browser key
  // is configured (browse response googleMapsApiKey). No key / load failure
  // keeps the custom themed dropdown of expert locations below.
  const googleMapsApiKey = (data && data.googleMapsApiKey) || "";
  useEffect(() => {
    if (!googleMapsApiKey || !locationInputRef.current) return;
    let cancelled = false;
    let autocomplete: any = null;
    const attach = () => {
      const g = (window as any).google;
      if (cancelled || !g || !g.maps || !g.maps.places || !locationInputRef.current) return;
      autocomplete = new g.maps.places.Autocomplete(locationInputRef.current, {
        // (regions) not (cities): (cities) is locality + admin_level_3 only and
        // excludes sublocalities/towns like Puchong, Sri Petaling, Cheras.
        // (regions) adds sublocality, postal_code, admin_level_1/2, country.
        types: ["(regions)"],
        componentRestrictions: { country: ["my", "sg"] },
        fields: ["name", "formatted_address", "address_components"]
      });
      autocomplete.addListener("place_changed", () => {
        const place = autocomplete.getPlace() || {};
        const comps = place.address_components || [];
        const pick = (type: string) => {
          const c = comps.find((x: any) => (x.types || []).indexOf(type) >= 0);
          return c ? c.long_name : "";
        };
        // Sublocality first so Puchong stays Puchong, not its parent city.
        const city = pick("sublocality_level_1") || pick("sublocality")
          || pick("locality") || pick("administrative_area_level_2")
          || pick("administrative_area_level_1") || place.name || "";
        if (city) setLocation(city);
      });
      setPlacesReady(true);
      setLocOpen(false);
      // Google sizes .pac-container inline; force it to the field width so
      // the dropdown lines up with the input, same theme as custom list.
      const syncPacWidth = () => {
        const pac = document.querySelector(".pac-container") as HTMLElement | null;
        if (pac && locationInputRef.current) {
          pac.style.setProperty("width", locationInputRef.current.offsetWidth + "px", "important");
          pac.style.setProperty("min-width", locationInputRef.current.offsetWidth + "px", "important");
        }
      };
      locationInputRef.current.addEventListener("input", syncPacWidth);
      locationInputRef.current.addEventListener("focus", syncPacWidth);
    };
    const w = window as any;
    if (w.google && w.google.maps && w.google.maps.places) {
      attach();
    } else if (!w.__antcoreGooglePlacesLoading) {
      w.__antcoreGooglePlacesLoading = true;
      const script = document.createElement("script");
      // No loading=async: that mode requires google.maps.importLibrary("places")
      // and leaves google.maps.places undefined on script onload, so attach()
      // silently no-opped. Classic load populates google.maps.places directly.
      script.src = "https://maps.googleapis.com/maps/api/js?key="
        + encodeURIComponent(googleMapsApiKey) + "&libraries=places";
      script.async = true;
      script.onload = () => {
        attach();
        if (!autocomplete) {
          // Places may still be initialising / key or referrer rejected:
          // poll briefly, then surface it in console instead of failing silent.
          let tries = 0;
          const timer = window.setInterval(() => {
            tries += 1;
            attach();
            if (autocomplete || tries >= 20) {
              window.clearInterval(timer);
              if (!autocomplete) {
                w.__antcoreGooglePlacesLoading = false;
                console.warn("[AntcoreAI] Google Places Autocomplete did not initialise. Check GOOGLE_MAPS_API_KEY, Places API enabled, and HTTP referrer restriction for this domain.");
              }
            }
          }, 300);
        }
      };
      script.onerror = () => { w.__antcoreGooglePlacesLoading = false; };
      document.head.appendChild(script);
    } else {
      const timer = window.setInterval(() => {
        if (w.google && w.google.maps && w.google.maps.places) {
          window.clearInterval(timer);
          attach();
        }
      }, 300);
      window.setTimeout(() => window.clearInterval(timer), 10000);
    }
    return () => {
      cancelled = true;
      const g = (window as any).google;
      if (autocomplete && g && g.maps && g.maps.event) {
        g.maps.event.clearInstanceListeners(autocomplete);
      }
    };
  }, [googleMapsApiKey, tab]);

  async function post(path: string, body: any) {
    return api(path, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ tenantCode: company, ...body })
    });
  }

  function openExpert(expert: any) {
    run("detail:" + expert.id, async () => {
      setDetail(await api("/api/marketplace/" + company + "/experts/" + expert.id));
      setHireForm({ title: "", brief: "", budgetRm: "", deadline: "" });
    });
  }

  function openJobDetail(job: any) {
    run("job:" + job.id, async () => {
      setOpenJob(await api("/api/marketplace/" + company + "/jobs/" + job.id));
      setMsgText("");
      setDisputeText("");
    });
  }

  function jobAction(job: any, action: string, body: any, after?: (res: any) => void) {
    run(action + ":" + job.id, async () => {
      const res = await post("/api/marketplace/jobs/" + job.id + "/" + action, body || {});
      if (res && res.checkoutUrl) {
        window.location.href = res.checkoutUrl;
        return;
      }
      if (res && res.mockPayment) setNote(copy.mockNote);
      if (after) after(res);
      await refresh();
      if (openJob && openJob.id === job.id) {
        setOpenJob(await api("/api/marketplace/" + company + "/jobs/" + job.id));
      }
    });
  }

  const experts = (data && data.experts) || [];
  const locationDisplay = location === "__remote" ? copy.remote : location;
  const locationSuggestions = Array.from(new Set([
    ...((data && data.locations) || []),
    // Common MY towns/suburbs so fallback suggests e.g. Puchong
    // even when no expert is based there / Google key is absent.
    "Puchong", "Sri Petaling", "Cheras", "Subang Jaya", "Petaling Jaya",
    "Shah Alam", "Klang", "Ampang", "Kepong", "Setapak", "Bangsar",
    "Mont Kiara", "Damansara", "Kajang", "Cyberjaya", "Putrajaya",
    "Johor Bahru", "Penang", "George Town", "Ipoh", "Kuching",
    "Kota Kinabalu", "Melaka", "Seremban", "Kuantan", "Kuala Lumpur",
    ...((data && data.hasRemote) ? [copy.remote] : [])
  ])).filter((loc: string) =>
    !locationDisplay.trim()
    || loc.toLowerCase().indexOf(locationDisplay.trim().toLowerCase()) >= 0
  ).slice(0, 8);
  const showLocationList = locOpen && !placesReady && locationSuggestions.length > 0;
  function pickLocation(loc: string) {
    setLocation(loc);
    setLocOpen(false);
    setLocHighlight(0);
  }

  return (
    <section>
      <style>{".pac-container{z-index:9999!important;background:#0b1220!important;border:1px solid rgba(216,180,106,.45)!important;border-radius:6px!important;font-family:inherit!important;box-shadow:0 18px 40px rgba(0,0,0,.55)!important;box-sizing:border-box!important;margin-top:4px}"
        + ".pac-item{color:#e2e8f0!important;border-top:1px solid #1e293b!important;padding:8px 12px!important;cursor:pointer;font-size:14px!important;line-height:1.4!important}"
        + ".pac-item:first-child{border-top:none!important}"
        + ".pac-item:hover,.pac-item-selected{background:#1e293b!important;color:#f1dba4!important}"
        + ".pac-item-query{color:#f4eee2!important;font-size:14px!important}.pac-matched{color:#f1dba4!important}"
        + ".pac-icon{display:none!important}.pac-logo:after{display:none!important}"}</style>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{copy.title}</h1>
      <p className="mt-2 max-w-3xl text-sm text-slate-400">{copy.sub}</p>
      <p className="mt-1 text-xs text-slate-500">
        <a className="text-[#f1dba4] underline" href="/expert" target="_blank" rel="noreferrer">{copy.becomeExpert}</a>
        {data ? " · " + copy.commission + " " + data.commissionPercent + "% · " + copy.deposit + " " + data.depositPercent + "%" : ""}
      </p>

      <div className="mt-4 flex flex-wrap gap-2">
        {(["browse", "jobs", "career"] as Tab[]).map((id) => (
          <button key={id} type="button" onClick={() => setTab(id)}
            className={"rounded-full px-4 py-2 text-sm font-semibold " + (tab === id
              ? "bg-gold-grad text-[#1a1206] shadow-gold"
              : "border border-slate-600 text-slate-200 " + hoverSlate)}>
            {id === "browse" ? copy.tabBrowse : id === "career" ? "Career" : copy.tabJobs + (initialLoading && jobs.length === 0 ? "" : " (" + jobs.length + ")")}
          </button>
        ))}
      </div>

      {note && <p className="mt-3 rounded-xl border border-emerald-500/40 bg-emerald-950/30 p-3 text-sm text-emerald-200">{note}</p>}
      {error && <p className="mt-3 rounded-xl border border-red-500/40 bg-red-950/30 p-3 text-sm text-red-200">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>{(copy as any).retry || "Retry"}</button></p>}

      {tab === "browse" && (
        <>
          <div className="mt-4 grid gap-2 md:grid-cols-6">
            <input className={inputCls + " md:col-span-2"} placeholder={copy.search}
              value={q} onChange={(e) => setQ(e.target.value)} />
            <select className={inputCls} value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="">{copy.allCategories}</option>
              {MARKET_CATEGORY_GROUPS.map((g) => (
                <optgroup key={g.id} label={categoryGroupLabel(copy, g.id)}>
                  {g.categories.map((c) => <option key={c} value={c}>{categoryLabel(copy, c)}</option>)}
                </optgroup>
              ))}
            </select>
            <select className={inputCls} value={language} onChange={(e) => setLanguage(e.target.value)}>
              <option value="">{copy.allLanguages}</option>
              {MARKET_LANGUAGES.map((l) => <option key={l} value={l}>{languageLabel(copy, l)}</option>)}
            </select>
            <div className="relative">
              <input ref={locationInputRef} className={inputCls + " pr-8"}
                placeholder={copy.locationPlaceholder} aria-label={copy.allLocations}
                role="combobox" aria-expanded={showLocationList}
                aria-controls="market-location-list"
                aria-activedescendant={showLocationList ? "market-location-" + locHighlight : undefined}
                autoComplete="off"
                value={locationDisplay}
                onFocus={() => { setLocOpen(true); setLocHighlight(0); }}
                onBlur={() => window.setTimeout(() => setLocOpen(false), 120)}
                onChange={(e) => { setLocation(e.target.value); setLocOpen(true); setLocHighlight(0); }}
                onKeyDown={(e) => {
                  if (placesReady || !showLocationList) {
                    if (e.key === "ArrowDown") { setLocOpen(true); }
                    return;
                  }
                  if (e.key === "ArrowDown") {
                    e.preventDefault();
                    setLocHighlight((h) => Math.min(h + 1, locationSuggestions.length - 1));
                  } else if (e.key === "ArrowUp") {
                    e.preventDefault();
                    setLocHighlight((h) => Math.max(h - 1, 0));
                  } else if (e.key === "Enter") {
                    e.preventDefault();
                    pickLocation(locationSuggestions[locHighlight]);
                  } else if (e.key === "Escape") {
                    setLocOpen(false);
                  }
                }} />
              {location && (
                <button type="button" aria-label={copy.clearLocation} title={copy.clearLocation}
                  className="absolute right-2 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-100"
                  onMouseDown={(e) => e.preventDefault()}
                  onClick={() => { setLocation(""); setLocHighlight(0); setLocOpen(true); locationInputRef.current?.focus(); }}>×</button>
              )}
              {showLocationList && (
                <ul id="market-location-list" role="listbox"
                  className="absolute left-0 right-0 top-full z-50 mt-1 max-h-64 overflow-y-auto rounded border border-[rgba(216,180,106,.45)] bg-[#0b1220] py-1 shadow-[0_18px_40px_rgba(0,0,0,.55)]">
                  {locationSuggestions.map((loc: string, i: number) => (
                    <li key={loc} id={"market-location-" + i} role="option"
                      aria-selected={i === locHighlight}
                      className={"cursor-pointer px-3 py-2 text-sm " + (i === locHighlight
                        ? "bg-slate-800 text-[#f1dba4]"
                        : "text-slate-100 hover:bg-slate-800 hover:text-[#f1dba4]")}
                      onMouseEnter={() => setLocHighlight(i)}
                      onMouseDown={(e) => { e.preventDefault(); pickLocation(loc); }}>
                      {loc}
                    </li>
                  ))}
                </ul>
              )}
            </div>
            <select className={inputCls} value={sort} onChange={(e) => setSort(e.target.value)}>
              <option value="rating">{copy.sortRating}</option>
              <option value="rate-low">{copy.sortRateLow}</option>
              <option value="rate-high">{copy.sortRateHigh}</option>
              <option value="newest">{copy.sortNewest}</option>
            </select>
          </div>
          <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
            <label className="flex items-center gap-2 text-sm text-slate-300">
              <input type="checkbox" checked={availableOnly}
                onChange={(e) => setAvailableOnly(e.target.checked)} />
              {copy.availableOnly}
            </label>
            <div className="flex gap-1">
              {(["cards", "table"] as const).map((id) => (
                <button key={id} type="button" onClick={() => changeView(id)}
                  className={"rounded-full px-3 py-1.5 text-xs font-semibold " + (view === id
                    ? "bg-gold-grad text-[#1a1206] shadow-gold"
                    : "border border-slate-600 text-slate-200 " + hoverSlate)}>
                  {id === "cards" ? copy.viewCards : copy.viewTable}
                </button>
              ))}
            </div>
          </div>

          {(initialLoading || browseLoading) && experts.length === 0 && (
            <SkeletonCards count={6} gridClassName="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3" />
          )}
          {data && !browseLoading && experts.length === 0 && (
            <div className={cardCls + " mt-4 text-sm text-slate-300"}>{copy.noExperts}</div>
          )}
          {view === "table" && experts.length > 0 && (
            <div className="mt-4 overflow-x-auto rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift">
              <table className="w-full min-w-[820px] text-left text-sm">
                <thead>
                  <tr className="border-b border-slate-800 text-[11px] uppercase tracking-wide text-[#f1dba4]">
                    <th className="px-4 py-3">{copy.colExpert}</th>
                    <th className="px-4 py-3">{copy.colCategorySkills}</th>
                    <th className="px-4 py-3">{copy.colLocation}</th>
                    <th className="px-4 py-3">{copy.languages}</th>
                    <th className="px-4 py-3">{copy.colRate}</th>
                    <th className="px-4 py-3">{copy.colRatingJobs}</th>
                    <th className="px-4 py-3">{copy.colAction}</th>
                  </tr>
                </thead>
                <tbody>
                  {experts.map((expert: any) => (
                    <tr key={expert.id} className="border-b border-slate-800/60 align-top last:border-0">
                      <td className="px-4 py-3">
                        <div className="text-[#f4eee2]">{expert.name}</div>
                        <div className="text-xs text-slate-400">{expert.headline}</div>
                        <div className="mt-1 flex flex-wrap gap-1">
                          <Chip>{availabilityLabel(copy, expert.availability)}</Chip>
                          {expert.isSample && <Chip>{copy.sample}</Chip>}
                          <LinkedInLink url={expert.linkedinUrl} />
                        </div>
                      </td>
                      <td className="px-4 py-3 text-slate-300">
                        <div>{(expert.categories || []).map((c: string) => categoryLabel(copy, c)).join(" · ")}</div>
                        <div className="mt-1 flex flex-wrap gap-1">
                          {(expert.skills || []).slice(0, 4).map((sk: string) => <Chip key={sk}>{sk}</Chip>)}
                        </div>
                      </td>
                      <td className="px-4 py-3 text-slate-300">
                        {expert.location || "—"}{expert.remote ? " · " + copy.remote : ""}
                      </td>
                      <td className="px-4 py-3 text-slate-300">
                        {(expert.languages || []).map((l: string) => languageLabel(copy, l)).join(" · ")}
                      </td>
                      <td className="px-4 py-3 text-slate-200">{rateText(copy, expert)}</td>
                      <td className="px-4 py-3 text-slate-300">
                        {expert.ratingCount > 0
                          ? copy.rating + " " + expert.rating + " (" + expert.ratingCount + ") · "
                            + expert.completedJobs + " " + copy.jobsDone
                          : copy.newExpert}
                      </td>
                      <td className="px-4 py-3">
                        <button type="button" className={goldBtn}
                          disabled={busy !== ""} onClick={() => openExpert(expert)}>
                          {copy.viewProfile}{expert.isSample ? "" : " · " + copy.hire}
                        </button>
                        {expert.isSample && (
                          <div className="mt-1 text-[11px] text-slate-500">{copy.sampleNote}</div>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {view === "cards" && (
          <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3">
            {experts.map((expert: any) => (
              <article key={expert.id} className={cardCls}>
                <div className="flex items-start gap-3">
                  {expert.avatarUrl
                    ? <img src={expert.avatarUrl} alt="" className="h-12 w-12 rounded-full object-cover" />
                    : <div className="flex h-12 w-12 items-center justify-center rounded-full bg-gold-grad text-lg font-bold text-[#1a1206]">
                        {(expert.name || "?").slice(0, 1)}
                      </div>}
                  <div className="min-w-0">
                    <div className="truncate text-lg text-[#f4eee2]">{expert.name}</div>
                    <div className="text-sm text-slate-400">{expert.headline}</div>
                  </div>
                </div>
                <div className="mt-2 flex flex-wrap gap-1">
                  <Chip>{availabilityLabel(copy, expert.availability)}</Chip>
                  {expert.isSample && <Chip>{copy.sample}</Chip>}
                  {expert.kycVerified && <Chip>{copy.kycVerified}</Chip>}
                  {expert.remote && <Chip>{copy.remote}</Chip>}
                  {expert.location && <Chip>{expert.location}</Chip>}
                  <LinkedInLink url={expert.linkedinUrl} />
                </div>
                <div className="mt-2 text-sm text-slate-200">
                  {rateText(copy, expert)}
                  {" · "}{expert.ratingCount > 0
                    ? copy.rating + " " + expert.rating + " (" + expert.ratingCount + ") · " + expert.completedJobs + " " + copy.jobsDone
                    : copy.newExpert}
                </div>
                <div className="mt-2 flex flex-wrap gap-1">
                  {(expert.skills || []).slice(0, 6).map((s: string) => <Chip key={s}>{s}</Chip>)}
                </div>
                <div className="mt-2 text-xs text-slate-500">
                  {(expert.categories || []).map((c: string) => categoryLabel(copy, c)).join(" · ")}
                  {" · "}{(expert.languages || []).map((l: string) => languageLabel(copy, l)).join(" · ")}
                </div>
                <div className="mt-1 text-xs text-slate-500">{expert.isSample ? copy.sampleNote : copy.contactMasked}</div>
                <button type="button" className={goldBtn + " mt-3 w-full"}
                  disabled={busy !== ""} onClick={() => openExpert(expert)}>
                  {copy.viewProfile} · {copy.hire}
                </button>
              </article>
            ))}
          </div>
          )}
        </>
      )}

      {tab === "career" && (
        <div className={cardCls + " mt-4"}>
          <h2 className="text-xl text-[#f4eee2]">Career</h2>
          <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-400">
            Join as an expert, sign in, or update your expert profile, rates, LinkedIn and availability.
            Experts are listed after approval. Public signup stays at /expert.
          </p>
          <div className="mt-4 flex flex-wrap gap-2">
            <a className={goldBtn} href="/expert" target="_blank" rel="noreferrer">Expert signup / sign-in</a>
            <a className={ghostBtn} href="/expert" target="_blank" rel="noreferrer">My expert profile</a>
          </div>
        </div>
      )}

      {tab === "jobs" && (
        <div className="mt-4 space-y-3">
          {(initialLoading || jobsLoading) && jobs.length === 0
            ? <SkeletonRows count={3} />
            : jobs.length === 0 && <div className={cardCls + " text-sm text-slate-300"}>{copy.noJobs}</div>}
          {jobs.map((job: any) => (
            <article key={job.id} className={cardCls}>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="text-lg text-[#f4eee2]">{job.title}</div>
                  <div className="text-sm text-slate-400">{job.expertName} · {job.expertHeadline}</div>
                </div>
                <Chip>{statusLabel(copy, job.status)}</Chip>
              </div>
              <JobMoney copy={copy} job={job} />
              <div className="mt-3 flex flex-wrap gap-2">
                <button type="button" className={ghostBtn} disabled={busy !== ""}
                  onClick={() => openJobDetail(job)}>{copy.messages}</button>
                {job.status === "QUOTED" && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "accept", {})}>{copy.acceptQuote}</button>
                )}
                {job.status === "ACCEPTED" && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "pay", { kind: "DEPOSIT" })}>
                    {copy.payDeposit} {rm(job.depositSen)}
                  </button>
                )}
                {(job.status === "DELIVERED" || job.status === "CONFIRMED")
                  && !job.balancePaidAt && job.balanceSen > 0 && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "pay", { kind: "BALANCE" })}>
                    {copy.payBalance} {rm(job.balanceSen)}
                  </button>
                )}
                {job.status === "DELIVERED" && (
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "confirm", {})}>{copy.confirmDelivery}</button>
                )}
                {!job.depositPaidAt && ["REQUESTED", "QUOTED", "ACCEPTED"].indexOf(job.status) >= 0 && (
                  <button type="button" className={ghostBtn} disabled={busy !== ""}
                    onClick={() => jobAction(job, "cancel", {})}>{copy.cancelJob}</button>
                )}
              </div>
            </article>
          ))}
        </div>
      )}

      {detail && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/70 p-4"
          onClick={() => setDetail(null)}>
          <div className={cardCls + " mt-8 w-full max-w-2xl"} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-2xl text-[#f4eee2]">{detail.name}</div>
                <div className="text-sm text-slate-400">{detail.headline}</div>
              </div>
              <button type="button" className={ghostBtn} onClick={() => setDetail(null)}>× {copy.close}</button>
            </div>
            <div className="mt-2 flex flex-wrap gap-1">
              <Chip>{availabilityLabel(copy, detail.availability)}</Chip>
              {detail.kycVerified && <Chip>{copy.kycVerified}</Chip>}
              {detail.remote && <Chip>{copy.remote}</Chip>}
              {detail.location && <Chip>{detail.location}</Chip>}
              <LinkedInLink url={detail.linkedinUrl} />
            </div>
            <div className="mt-2 text-sm text-slate-200">
              {rateText(copy, detail)} · {detail.ratingCount > 0
                ? copy.rating + " " + detail.rating + " (" + detail.ratingCount + ")"
                : copy.newExpert}
            </div>
            {detail.bio && <p className="mt-2 whitespace-pre-wrap text-sm text-slate-300">{detail.bio}</p>}
            <div className="mt-3 text-xs font-semibold text-[#f1dba4]">{copy.skills}</div>
            <div className="mt-1 flex flex-wrap gap-1">
              {(detail.skills || []).map((s: string) => <Chip key={s}>{s}</Chip>)}
            </div>
            <div className="mt-3 text-xs font-semibold text-[#f1dba4]">{copy.languages}</div>
            <div className="text-sm text-slate-300">
              {(detail.languages || []).map((l: string) => languageLabel(copy, l)).join(" · ")}
            </div>
            {(detail.portfolioUrls || []).length > 0 && (
              <>
                <div className="mt-3 text-xs font-semibold text-[#f1dba4]">{copy.portfolio}</div>
                {(detail.portfolioUrls || []).map((u: string) => (
                  <a key={u} className="block text-sm text-[#f1dba4] underline" href={u} target="_blank" rel="noreferrer">{u}</a>
                ))}
              </>
            )}
            <div className="mt-3 text-xs text-slate-500">{copy.contactMasked}
              {detail.hasResume ? " Resume available after deposit/contact unlock." : ""}</div>
            <div className="mt-4 text-xs font-semibold text-[#f1dba4]">{copy.reviews}</div>
            {(detail.reviews || []).length === 0 && <p className="text-sm text-slate-500">{copy.noReviews}</p>}
            {(detail.reviews || []).map((r: any, i: number) => (
              <p key={i} className="mt-1 text-sm text-slate-300">★ {r.rating} — {r.text}</p>
            ))}
            {detail.isSample ? (
              <div className="mt-5 border-t border-slate-800 pt-4 text-sm text-amber-200">{copy.sampleNote}</div>
            ) : (
            <div className="mt-5 border-t border-slate-800 pt-4">
              <div className="text-lg text-[#f4eee2]">{copy.hire} {detail.name}</div>
              <label className={labelCls + " mt-3"}>{copy.hireTitle}</label>
              <input className={inputCls} value={hireForm.title}
                onChange={(e) => setHireForm({ ...hireForm, title: e.target.value })} />
              <label className={labelCls + " mt-3"}>{copy.hireBrief}</label>
              <textarea className={inputCls} rows={4} value={hireForm.brief}
                onChange={(e) => setHireForm({ ...hireForm, brief: e.target.value })} />
              <div className="mt-3 grid gap-2 md:grid-cols-2">
                <div>
                  <label className={labelCls}>{copy.hireBudget}</label>
                  <input className={inputCls} inputMode="decimal" value={hireForm.budgetRm}
                    onChange={(e) => setHireForm({ ...hireForm, budgetRm: e.target.value })} />
                </div>
                <div>
                  <label className={labelCls}>{copy.hireDeadline}</label>
                  <input className={inputCls} type="date" value={hireForm.deadline}
                    onChange={(e) => setHireForm({ ...hireForm, deadline: e.target.value })} />
                </div>
              </div>
              <button type="button" className={goldBtn + " mt-4 w-full"}
                disabled={busy !== "" || !hireForm.title.trim() || hireForm.brief.trim().length < 10}
                onClick={() => run("hire:" + detail.id, async () => {
                  await post("/api/marketplace/hire", { expertId: detail.id, ...hireForm });
                  setDetail(null);
                  setNote(copy.requestSent);
                  setTab("jobs");
                  await refresh();
                })}>{copy.sendRequest}</button>
            </div>
            )}
          </div>
        </div>
      )}

      {openJob && (
        <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/70 p-4"
          onClick={() => setOpenJob(null)}>
          <div className={cardCls + " mt-8 w-full max-w-2xl"} onClick={(e) => e.stopPropagation()}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-2xl text-[#f4eee2]">{openJob.title}</div>
                <div className="text-sm text-slate-400">
                  {openJob.expertName} · {statusLabel(copy, openJob.status)}
                </div>
              </div>
              <button type="button" className={ghostBtn} onClick={() => setOpenJob(null)}>× {copy.close}</button>
            </div>
            <p className="mt-2 whitespace-pre-wrap text-sm text-slate-300">{openJob.brief}</p>
            {openJob.budgetSen ? <div className="mt-1 text-xs text-slate-400">{copy.budget}: {rm(openJob.budgetSen)}</div> : null}
            {openJob.deadline ? <div className="text-xs text-slate-400">{copy.deadline}: {openJob.deadline}</div> : null}
            {openJob.quoteNote && <p className="mt-2 text-sm text-slate-300">{copy.quote}: {openJob.quoteNote}</p>}
            <JobMoney copy={copy} job={openJob} />
            {openJob.contactRevealed && openJob.contact ? (
              <div className="mt-3 rounded-xl bg-slate-900 p-3 text-sm text-slate-200">
                {copy.contact}: {openJob.contact.email}
                {openJob.contact.phone ? " · " + openJob.contact.phone : ""}
                {openJob.contact.whatsapp ? " · WhatsApp " + openJob.contact.whatsapp : ""}
                {openJob.hasResume && (
                  <button type="button" className={ghostBtn + " ml-3"} disabled={busy !== ""}
                    onClick={() => run("resume", async () => {
                      const token = sessionStorage.getItem("token");
                      const res = await fetch("/api/marketplace/" + company + "/experts/" + openJob.expertId + "/resume", {
                        headers: token ? { Authorization: "Bearer " + token } : undefined
                      });
                      if (!res.ok) throw new Error("Resume download failed");
                      const url = URL.createObjectURL(await res.blob());
                      const a = document.createElement("a");
                      a.href = url; a.download = "expert-resume"; a.click();
                      URL.revokeObjectURL(url);
                    })}>Download resume</button>
                )}
              </div>
            ) : (
              <div className="mt-3 text-xs text-slate-500">{copy.contactMasked}</div>
            )}
            <div className="mt-3 flex flex-wrap gap-2">
              {openJob.status === "QUOTED" && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "accept", {})}>{copy.acceptQuote}</button>
              )}
              {openJob.status === "ACCEPTED" && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "pay", { kind: "DEPOSIT" })}>
                  {copy.payDeposit} {rm(openJob.depositSen)}
                </button>
              )}
              {(openJob.status === "DELIVERED" || openJob.status === "CONFIRMED")
                && !openJob.balancePaidAt && openJob.balanceSen > 0 && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "pay", { kind: "BALANCE" })}>
                  {copy.payBalance} {rm(openJob.balanceSen)}
                </button>
              )}
              {openJob.status === "DELIVERED" && (
                <button type="button" className={goldBtn} disabled={busy !== ""}
                  onClick={() => jobAction(openJob, "confirm", {})}>{copy.confirmDelivery}</button>
              )}
            </div>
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
            {openJob.depositPaidAt && openJob.status !== "DISPUTED"
              && openJob.status !== "CANCELLED" && (
              <div className="mt-5 border-t border-slate-800 pt-4">
                <label className={labelCls}>{copy.dispute}</label>
                <div className="flex gap-2">
                  <input className={inputCls} placeholder={copy.disputeReason} value={disputeText}
                    onChange={(e) => setDisputeText(e.target.value)} />
                  <button type="button" className={ghostBtn}
                    disabled={busy !== "" || disputeText.trim().length < 10}
                    onClick={() => jobAction(openJob, "dispute", { reason: disputeText },
                      () => setDisputeText(""))}>{copy.dispute}</button>
                </div>
              </div>
            )}
            {openJob.status === "CONFIRMED" && !openJob.review && (
              <div className="mt-5 border-t border-slate-800 pt-4">
                <label className={labelCls}>{copy.review}</label>
                <div className="flex flex-wrap gap-2">
                  <select className={inputCls + " max-w-[110px]"} value={reviewForm.rating}
                    onChange={(e) => setReviewForm({ ...reviewForm, rating: Number(e.target.value) })}>
                    {[5, 4, 3, 2, 1].map((n) => <option key={n} value={n}>★ {n}</option>)}
                  </select>
                  <input className={inputCls + " flex-1"} placeholder={copy.reviewText}
                    value={reviewForm.text}
                    onChange={(e) => setReviewForm({ ...reviewForm, text: e.target.value })} />
                  <button type="button" className={goldBtn} disabled={busy !== ""}
                    onClick={() => jobAction(openJob, "review", reviewForm)}>{copy.submitReview}</button>
                </div>
              </div>
            )}
            {openJob.review && (
              <p className="mt-4 text-sm text-slate-300">
                {copy.review}: ★ {openJob.review.rating} — {openJob.review.text}
              </p>
            )}
          </div>
        </div>
      )}
    </section>
  );
}
