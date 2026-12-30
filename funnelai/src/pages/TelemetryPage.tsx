import { useCallback, useEffect, useMemo, useRef, useState, type KeyboardEvent } from "react";
import { SkeletonRows } from "../components/Skeleton";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

const PAGE_SIZE = 50;
const FALLBACK_CATEGORIES = ["RQI", "RPO", "HTTP_REQ", "HTTP_RES", "CONFIG", "EVENT", "OUTBOUND", "INBOUND"];
const FALLBACK_MODULES = [
  "settings", "channel", "social", "whatsapp", "messenger", "telegram",
  "inbox", "booking", "funnel", "payment", "admin", "portal", "llm", "external"
];

type CompanyOption = { code: string; name?: string };
type TelemetryRow = {
  id?: number | string;
  messageId?: string;
  tenantCode?: string;
  actor?: string;
  category?: string;
  module?: string;
  action?: string;
  operationName?: string;
  resource?: string;
  httpMethod?: string;
  detail?: string;
  statusCode?: number | null;
  errorCode?: string | null;
  errorReason?: string | null;
  errorSource?: string | null;
  deviceIp?: string | null;
  createdAt?: string | null;
  auditParam?: string;
  remoteAddress?: string;
  username?: string;
  userId?: string;
  referenceId?: string;
};

function companyLabel(row: CompanyOption) {
  return row.name ? row.name + " (" + row.code + ")" : row.code;
}

/** datetime-local is a Malaysia wall clock. End of a minute includes :59. */
function malaysiaInstant(value: string, end: boolean) {
  const trimmed = value.trim();
  if (!trimmed) return "";
  let local = trimmed;
  if (local.length === 16) local += end ? ":59" : ":00";
  return local + "+08:00";
}

function cell(value: unknown) {
  if (value == null || value === "") return "—";
  return String(value);
}

function formatWhen(iso: string | null | undefined) {
  if (!iso) return "—";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  const parts: Record<string, string> = {};
  new Intl.DateTimeFormat("en-GB", {
    timeZone: "Asia/Kuala_Lumpur",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hourCycle: "h23"
  }).formatToParts(date).forEach((part) => {
    parts[part.type] = part.value;
  });
  const ms = String(date.getMilliseconds()).padStart(3, "0");
  return parts.year + "-" + parts.month + "-" + parts.day + " " + parts.hour + ":" + parts.minute + ":" + parts.second + "." + ms;
}

/** Operation name is the API name (METHOD path / host+path). */
function operationName(row: TelemetryRow) {
  const named = String(row.operationName || row.action || "").trim();
  if (named) return named.length > 72 ? named.slice(0, 69) + "…" : named;
  const method = String(row.httpMethod || "").trim();
  const resource = String(row.resource || "").trim();
  if (method && resource) return method + " " + resource;
  return resource || method || "—";
}

function auditType(category: string | undefined) {
  const c = String(category || "").toUpperCase();
  if (c === "API_REQ" || c === "RQI") return "RQI";
  if (c === "API_RES" || c === "RPO") return "RPO";
  if (c === "HTTP_REQ") return "HTTP_REQ";
  if (c === "HTTP_RES") return "HTTP_RES";
  return c || "—";
}

function eventTone(category: string | undefined) {
  const c = auditType(category);
  if (c === "RQI") return "text-sky-300";
  if (c === "RPO") return "text-violet-300";
  if (c === "HTTP_REQ") return "text-amber-300";
  if (c === "HTTP_RES") return "text-emerald-300";
  return "text-teal-200";
}

function payloadPreview(value: unknown) {
  const text = cell(value);
  if (text === "—") return text;
  return text.length > 80 ? text.slice(0, 77) + "…" : text;
}

function DetailField({ label, value, mono, pre }: {
  label: string;
  value: unknown;
  mono?: boolean;
  pre?: boolean;
}) {
  const text = cell(value);
  return (
    <div>
      <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">{label}</dt>
      <dd
        className={
          "mt-1 break-words text-slate-100 "
          + (mono ? "font-mono text-xs text-slate-300 " : "")
          + (pre ? "whitespace-pre-wrap " : "")
        }
      >
        {text}
      </dd>
    </div>
  );
}

export function Telemetry({ company, t }: { company: string; t: Record<string, string> }) {
  const [telemetry, setTelemetry] = useState<TelemetryRow[]>([]);
  const [categories, setCategories] = useState<string[]>(FALLBACK_CATEGORIES);
  const [modules, setModules] = useState<string[]>(FALLBACK_MODULES);
  const [companies, setCompanies] = useState<CompanyOption[]>([]);
  const [companyQuery, setCompanyQuery] = useState("");
  const [companyFilter, setCompanyFilter] = useState("");
  const [suggestOpen, setSuggestOpen] = useState(false);
  const [highlight, setHighlight] = useState(0);
  const [category, setCategory] = useState("all");
  const [module, setModule] = useState("all");
  const [fromLocal, setFromLocal] = useState("");
  const [toLocal, setToLocal] = useState("");
  const [usernameQuery, setUsernameQuery] = useState("");
  const [usernameFilter, setUsernameFilter] = useState("");
  const usernameDebounceRef = useRef<number | null>(null);
  const [selected, setSelected] = useState<TelemetryRow | null>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [reloadTick, setReloadTick] = useState(0);
  const [loadingMore, setLoadingMore] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const boxRef = useRef<HTMLDivElement | null>(null);
  const scrollRef = useRef<HTMLDivElement | null>(null);
  const sentinelRef = useRef<HTMLTableRowElement | null>(null);
  const debounceRef = useRef<number | null>(null);
  const requestRef = useRef(0);
  const loadingMoreRef = useRef(false);
  const loadedRef = useRef(0);

  useEffect(() => {
    api("/api/admin/directory")
      .then((body: any) => {
        const rows = Array.isArray(body?.companies) ? body.companies : [];
        const options: CompanyOption[] = rows
          .map((row: any) => ({
            code: String(row.code || "").trim(),
            name: row.name ? String(row.name) : undefined
          }))
          .filter((row: CompanyOption) => row.code.length > 0)
          .sort((a: CompanyOption, b: CompanyOption) => a.code.localeCompare(b.code));
        setCompanies(options);
      })
      .catch(() => {
        // Suggestions stay empty; free-text filter still works.
      });
  }, []);

  useEffect(() => {
    function onDoc(event: MouseEvent) {
      if (!boxRef.current || boxRef.current.contains(event.target as Node)) return;
      setSuggestOpen(false);
    }
    document.addEventListener("mousedown", onDoc);
    return () => document.removeEventListener("mousedown", onDoc);
  }, []);

  useEffect(() => {
    if (!selected) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape") setSelected(null);
    }
    window.addEventListener("keydown", onKey as any);
    return () => window.removeEventListener("keydown", onKey as any);
  }, [selected]);

  function pageParams(offset: number) {
    const params = new URLSearchParams({ limit: String(PAGE_SIZE), offset: String(offset) });
    if (companyFilter.trim()) params.set("company", companyFilter.trim());
    if (category && category !== "all") params.set("category", category);
    if (module && module !== "all") params.set("module", module);
    const from = malaysiaInstant(fromLocal, false);
    const to = malaysiaInstant(toLocal, true);
    if (from) params.set("from", from);
    if (to) params.set("to", to);
    if (usernameFilter.trim()) params.set("username", usernameFilter.trim());
    return params;
  }

  useEffect(() => {
    const requestId = requestRef.current + 1;
    requestRef.current = requestId;
    loadingMoreRef.current = false;
    loadedRef.current = 0;
    setLoading(true);
    setLoadingMore(false);
    setHasMore(false);
    setError("");
    if (scrollRef.current) scrollRef.current.scrollTop = 0;
    api("/api/telemetry?" + pageParams(0).toString())
      .then((body: any) => {
        if (requestId !== requestRef.current) return;
        const entries = Array.isArray(body?.entries) ? body.entries : [];
        loadedRef.current = entries.length;
        setTelemetry(entries);
        setHasMore(entries.length >= PAGE_SIZE);
        if (Array.isArray(body?.categories) && body.categories.length) setCategories(body.categories);
        if (Array.isArray(body?.modules) && body.modules.length) setModules(body.modules);
      })
      .catch((err) => {
        if (requestId !== requestRef.current) return;
        setTelemetry([]);
        setHasMore(false);
        setError(err instanceof Error ? err.message : String(err));
      })
      .finally(() => {
        if (requestId === requestRef.current) setLoading(false);
      });
  }, [companyFilter, category, module, fromLocal, toLocal, usernameFilter, reloadTick]);

  const loadMore = useCallback(() => {
    if (loadingMoreRef.current || !hasMore) return;
    loadingMoreRef.current = true;
    setLoadingMore(true);
    const requestId = requestRef.current;
    const offset = loadedRef.current;
    api("/api/telemetry?" + pageParams(offset).toString())
      .then((body: any) => {
        if (requestId !== requestRef.current) return;
        const entries: TelemetryRow[] = Array.isArray(body?.entries) ? body.entries : [];
        loadedRef.current = offset + entries.length;
        setTelemetry((prev) => {
          const seen = new Set(prev.map((row) => String(row.id ?? "")));
          const extra = entries.filter((row) => !seen.has(String(row.id ?? "")));
          return extra.length > 0 ? prev.concat(extra) : prev;
        });
        setHasMore(entries.length >= PAGE_SIZE);
      })
      .catch((err) => {
        if (requestId !== requestRef.current) return;
        setHasMore(false);
        setError(err instanceof Error ? err.message : String(err));
      })
      .finally(() => {
        loadingMoreRef.current = false;
        if (requestId === requestRef.current) setLoadingMore(false);
      });
  }, [hasMore, companyFilter, category, module, fromLocal, toLocal, usernameFilter]);

  useEffect(() => {
    const root = scrollRef.current;
    if (!root || !hasMore || loading) return;
    function onScroll() {
      const node = scrollRef.current;
      if (!node || loadingMoreRef.current) return;
      const remaining = node.scrollHeight - node.scrollTop - node.clientHeight;
      if (node.scrollTop > 24 && remaining < 48) loadMore();
    }
    root.addEventListener("scroll", onScroll, { passive: true });
    return () => root.removeEventListener("scroll", onScroll);
  }, [hasMore, loading, loadMore, telemetry.length]);

  const suggestions = useMemo(() => {
    const q = companyQuery.trim().toLowerCase();
    const list = companies.length > 0
      ? companies
      : Array.from(new Set(telemetry.map((row) => String(row.tenantCode || "").trim()).filter(Boolean)))
          .map((code) => ({ code } as CompanyOption));
    if (!q) return list.slice(0, 12);
    return list
      .filter((row) => {
        const code = row.code.toLowerCase();
        const name = (row.name || "").toLowerCase();
        return code.includes(q) || name.includes(q);
      })
      .slice(0, 12);
  }, [companies, companyQuery, telemetry]);

  function applyCompanyFilter(value: string) {
    const next = value.trim();
    setCompanyQuery(next);
    setCompanyFilter(next);
    setSuggestOpen(false);
  }

  function onCompanyInput(value: string) {
    setCompanyQuery(value);
    setSuggestOpen(true);
    setHighlight(0);
    if (debounceRef.current != null) window.clearTimeout(debounceRef.current);
    debounceRef.current = window.setTimeout(() => {
      setCompanyFilter(value.trim());
    }, 300);
  }

  function onCompanyKey(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Escape") {
      setSuggestOpen(false);
      return;
    }
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setSuggestOpen(true);
      setHighlight((i) => Math.min(i + 1, Math.max(suggestions.length - 1, 0)));
      return;
    }
    if (event.key === "ArrowUp") {
      event.preventDefault();
      setHighlight((i) => Math.max(i - 1, 0));
      return;
    }
    if (event.key === "Enter") {
      event.preventDefault();
      if (suggestOpen && suggestions[highlight]) {
        applyCompanyFilter(suggestions[highlight].code);
      } else {
        applyCompanyFilter(companyQuery);
      }
    }
  }

  const fieldClass = "w-full rounded-lg border border-slate-800 bg-[#0b1220] px-3 py-2 text-sm text-slate-100 outline-none focus:border-teal-700";
  const thClass = "whitespace-nowrap px-3 py-2 font-medium";
  const tdClass = "px-3 py-2 align-middle text-slate-200";

  return (
    <section className="flex h-full min-h-0 flex-col gap-4">
      <div className="shrink-0">
        <h1 className="text-4xl leading-none text-[#f4eee2]">{t.telemetryTitle || "Telemetry log"}</h1>
        <p className="mt-1 text-sm text-slate-400">
          {t.telemetryIntro || "RQI and RPO are our own API. HTTP_REQ and HTTP_RES are a call to an external API. Operation name is the API name."}
        </p>
        <p className="mt-1 text-xs text-slate-500">
          {t.telemetrySummaryHint || "Summary list — click a row for payload detail."}
        </p>
      </div>

      <form
        className="shrink-0 rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4"
        onSubmit={(event) => {
          event.preventDefault();
          applyCompanyFilter(companyQuery);
        }}
      >
        <p className="mb-3 text-[11px] font-medium uppercase tracking-wide text-slate-500">
          {t.telemetryFilters || "Filters"}
        </p>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <div className="relative text-sm text-slate-400" ref={boxRef}>
            <label className="block">
              <span className="mb-1 block text-[11px] uppercase tracking-wide text-slate-500">{t.telemetryCompany || "Company"}</span>
              <input
                className={fieldClass}
                type="search"
                autoComplete="off"
                placeholder={t.telemetryCompanyPlaceholder || "Filter company (all if empty)"}
                value={companyQuery}
                onChange={(e) => onCompanyInput(e.target.value)}
                onFocus={() => setSuggestOpen(true)}
                onKeyDown={onCompanyKey}
              />
            </label>
            {suggestOpen && suggestions.length > 0 && (
              <ul
                role="listbox"
                className="absolute left-0 right-0 z-20 mt-1 max-h-56 overflow-y-auto rounded-lg border border-slate-700 bg-[#0b1426] py-1 shadow-xl"
              >
                <li>
                  <button
                    type="button"
                    className={"block w-full px-3 py-1.5 text-left text-xs text-slate-400 " + hoverSlate}
                    onClick={() => applyCompanyFilter("")}
                  >
                    {t.telemetryAllCompanies || "All companies"}
                  </button>
                </li>
                {suggestions.map((row, index) => (
                  <li key={row.code}>
                    <button
                      type="button"
                      role="option"
                      aria-selected={index === highlight}
                      className={"block w-full px-3 py-1.5 text-left text-sm text-slate-100 "
                        + (index === highlight ? "bg-slate-800 " : "")
                        + hoverSlate}
                      onMouseEnter={() => setHighlight(index)}
                      onClick={() => applyCompanyFilter(row.code)}
                    >
                      {companyLabel(row)}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
          <label className="text-sm text-slate-400">
            <span className="mb-1 block text-[11px] uppercase tracking-wide text-slate-500">{t.telemetryUsername || "Username"}</span>
            <input
              className={fieldClass}
              type="search"
              autoComplete="off"
              placeholder={t.telemetryUsernamePlaceholder || "Filter username"}
              value={usernameQuery}
              onChange={(e) => {
                const value = e.target.value;
                setUsernameQuery(value);
                if (usernameDebounceRef.current != null) window.clearTimeout(usernameDebounceRef.current);
                usernameDebounceRef.current = window.setTimeout(() => {
                  setUsernameFilter(value.trim());
                }, 300);
              }}
            />
          </label>
          <label className="text-sm text-slate-400">
            <span className="mb-1 block text-[11px] uppercase tracking-wide text-slate-500">{t.telemetryEventType || "Event type"}</span>
            <select className={fieldClass} value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="all">{t.telemetryAll || "All"}</option>
              {categories.map((c) => (
                <option key={c} value={c}>{c}</option>
              ))}
            </select>
          </label>
          <label className="text-sm text-slate-400">
            <span className="mb-1 block text-[11px] uppercase tracking-wide text-slate-500">{t.telemetryFrom || "Start"}</span>
            <input
              className={fieldClass + " [color-scheme:dark]"}
              type="datetime-local"
              value={fromLocal}
              onChange={(e) => setFromLocal(e.target.value)}
            />
          </label>
          <label className="text-sm text-slate-400">
            <span className="mb-1 block text-[11px] uppercase tracking-wide text-slate-500">{t.telemetryTo || "End"}</span>
            <input
              className={fieldClass + " [color-scheme:dark]"}
              type="datetime-local"
              value={toLocal}
              onChange={(e) => setToLocal(e.target.value)}
            />
          </label>
          <label className="text-sm text-slate-400">
            <span className="mb-1 block text-[11px] uppercase tracking-wide text-slate-500">{t.telemetryModule || "Module"}</span>
            <select className={fieldClass} value={module} onChange={(e) => setModule(e.target.value)}>
              <option value="all">{t.telemetryAll || "All"}</option>
              {modules.map((m) => (
                <option key={m} value={m}>{m}</option>
              ))}
            </select>
          </label>
        </div>
      </form>

      <div className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card">
        {error && (
          <p className="flex shrink-0 flex-wrap items-center gap-3 p-4 text-sm text-red-300">
            <span>{error}</span>
            <button type="button" className="rounded border border-slate-700 px-3 py-1 text-xs text-slate-200"
              onClick={() => setReloadTick((n) => n + 1)}>
              {t.retry || "Retry"}
            </button>
          </p>
        )}
        {loading && telemetry.length === 0 && !error && <SkeletonRows count={8} className="shrink-0 p-4" />}
        {!loading && !error && telemetry.length === 0 && (
          <p className="shrink-0 p-4 text-sm text-slate-500">
            {(t.telemetryEmpty || "No telemetry entries yet.")
              + (companyFilter ? " (" + companyFilter + ")" : "")}
          </p>
        )}
        {telemetry.length > 0 && (
          <div ref={scrollRef} className="min-h-0 flex-1 overflow-auto">
            <table className="w-full min-w-[80rem] border-collapse text-left text-sm">
              <thead className="sticky top-0 z-10 bg-slate-900/95 text-xs uppercase tracking-wide text-slate-400 backdrop-blur">
                <tr>
                  <th className={thClass}>MESSAGE_ID</th>
                  <th className={thClass}>OPERATION_NAME</th>
                  <th className={thClass}>AUDIT_TYPE</th>
                  <th className={thClass}>AUDIT_DATE_TIME</th>
                  <th className={thClass}>AUDIT_PARAM</th>
                  <th className={thClass}>PAYLOAD</th>
                  <th className={thClass}>REMOTE_ADDRESS</th>
                  <th className={thClass}>USERNAME</th>
                  <th className={thClass}>USERID</th>
                  <th className={thClass}>REFERENCE_ID</th>
                </tr>
              </thead>
              <tbody>
                {telemetry.map((row, index) => (
                  <tr
                    key={(row.messageId || "") + "-" + (row.id ?? index) + "-" + (row.category || "")}
                    className="cursor-pointer border-t border-slate-800/80 hover:bg-slate-900/60"
                    onClick={() => setSelected(row)}
                    onKeyDown={(event) => {
                      if (event.key === "Enter" || event.key === " ") {
                        event.preventDefault();
                        setSelected(row);
                      }
                    }}
                    tabIndex={0}
                    title={t.telemetryOpenDetail || "Open detail"}
                  >
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-slate-300"}>
                      {cell(row.messageId)}
                    </td>
                    <td className={tdClass + " max-w-[18rem] truncate font-mono text-xs text-slate-100"}>
                      {operationName(row)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs " + eventTone(row.category)}>
                      {auditType(row.category)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap text-xs text-slate-400"}>
                      {formatWhen(row.createdAt)}
                    </td>
                    <td className={tdClass + " max-w-[16rem] truncate font-mono text-xs text-slate-300"}>
                      {cell(row.auditParam)}
                    </td>
                    <td className={tdClass + " max-w-[20rem] truncate font-mono text-xs text-slate-400"}>
                      {payloadPreview(row.detail)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-slate-400"}>
                      {cell(row.remoteAddress || row.deviceIp)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap text-xs text-slate-200"}>
                      {cell(row.username || row.actor)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-slate-500"}>
                      {cell(row.userId)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-slate-500"}>
                      {cell(row.referenceId)}
                    </td>
                  </tr>
                ))}
                {hasMore && (
                  <tr ref={sentinelRef}>
                    <td className="px-3 py-3 text-center text-xs text-slate-500" colSpan={10}>
                      {loadingMore ? (t.telemetryLoadingMore || "Loading more…") : ""}
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {selected && (
        <div
          className="fixed inset-0 z-[60] flex items-start justify-center overflow-y-auto bg-slate-950/75 p-4 sm:p-8"
          onClick={() => setSelected(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="telemetry-detail-title"
            className="mt-12 w-full max-w-2xl rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-4 shadow-2xl sm:p-5"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 id="telemetry-detail-title" className="text-lg text-slate-100">
                  {t.telemetryDetailTitle || "Telemetry detail"}
                </h3>
                <p className="mt-1 text-xs text-slate-500">
                  {auditType(selected.category)
                    + " · "
                    + operationName(selected)
                    + (selected.tenantCode ? " · " + selected.tenantCode : "")}
                </p>
              </div>
              <button
                type="button"
                className={"rounded bg-slate-800 px-2 py-1 text-slate-100 " + hoverSlate}
                aria-label={t.close || "Close"}
                onClick={() => setSelected(null)}
              >
                ×
              </button>
            </div>

            <dl className="mt-4 space-y-3 text-sm">
              <div className="grid gap-3 sm:grid-cols-2">
                <DetailField label={t.telemetryMessageId || "Message id"} value={selected.messageId} mono />
                <DetailField label={t.telemetryWhen || "When"} value={formatWhen(selected.createdAt)} />
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <DetailField label="AUDIT_TYPE" value={auditType(selected.category)} />
                <DetailField label={t.telemetryOperation || "Operation"} value={operationName(selected)} mono />
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <DetailField label={t.telemetryCompany || "Company"} value={selected.tenantCode} mono />
                <DetailField label={t.telemetryDeviceIp || "Device IP"} value={selected.deviceIp} mono />
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <DetailField label={t.telemetryActor || "Actor"} value={selected.actor || "system"} />
                <DetailField label={t.telemetryModule || "Module"} value={selected.module} />
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <DetailField label={t.telemetryMethod || "Method"} value={selected.httpMethod} mono />
                <DetailField
                  label={t.telemetryStatus || "Status"}
                  value={selected.statusCode == null || selected.statusCode === 0 ? "—" : selected.statusCode}
                />
              </div>
              <div className="grid gap-3 sm:grid-cols-3">
                <DetailField label={t.telemetryErrorCode || "Error code"} value={selected.errorCode} mono />
                <DetailField label={t.telemetryErrorReason || "Error reason"} value={selected.errorReason} />
                <DetailField label={t.telemetryErrorSource || "Error source"} value={selected.errorSource} />
              </div>
              <DetailField label={t.telemetryResource || "Resource"} value={selected.resource} mono />
              <div>
                <dt className="text-[11px] uppercase tracking-[0.14em] text-slate-500">
                  {t.telemetryPayload || "Payload"}
                </dt>
                <dd className="mt-1 max-h-[40vh] overflow-auto rounded-lg border border-slate-800 bg-[#080d18] p-3 font-mono text-xs leading-relaxed text-slate-200 whitespace-pre-wrap break-words">
                  {cell(selected.detail)}
                </dd>
              </div>
            </dl>
          </div>
        </div>
      )}
    </section>
  );
}
