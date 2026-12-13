import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

const FALLBACK_CATEGORIES = ["API_REQ", "API_RES", "CONFIG", "EVENT", "OUTBOUND", "INBOUND"];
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
};

function companyLabel(row: CompanyOption) {
  return row.name ? row.name + " (" + row.code + ")" : row.code;
}

function cell(value: unknown) {
  if (value == null || value === "") return "—";
  return String(value);
}

function formatWhen(iso: string | null | undefined) {
  if (!iso) return "—";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" });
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

function statusTone(code: number | null | undefined) {
  if (code == null || code === 0) return "text-slate-400";
  if (code >= 500) return "text-red-300";
  if (code >= 400) return "text-amber-300";
  if (code >= 200 && code < 300) return "text-emerald-300";
  return "text-slate-300";
}

function eventTone(category: string | undefined) {
  const c = String(category || "").toUpperCase();
  if (c === "API_REQ") return "text-sky-300";
  if (c === "API_RES") return "text-violet-300";
  return "text-teal-200";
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
  const [selected, setSelected] = useState<TelemetryRow | null>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const boxRef = useRef<HTMLDivElement | null>(null);
  const debounceRef = useRef<number | null>(null);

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

  useEffect(() => {
    setLoading(true);
    setError("");
    const params = new URLSearchParams({ limit: "200" });
    if (companyFilter.trim()) params.set("company", companyFilter.trim());
    if (category && category !== "all") params.set("category", category);
    if (module && module !== "all") params.set("module", module);
    api("/api/telemetry?" + params.toString())
      .then((body: any) => {
        setTelemetry(Array.isArray(body?.entries) ? body.entries : []);
        if (Array.isArray(body?.categories) && body.categories.length) setCategories(body.categories);
        if (Array.isArray(body?.modules) && body.modules.length) setModules(body.modules);
      })
      .catch((err) => {
        setTelemetry([]);
        setError(err instanceof Error ? err.message : String(err));
      })
      .finally(() => setLoading(false));
  }, [companyFilter, category, module]);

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
        <h1 className="text-2xl font-semibold text-white">{t.telemetryTitle || "Telemetry log"}</h1>
        <p className="mt-1 text-sm text-slate-400">
          {t.telemetryIntro || "API REQ/RES hops on antcore and third-party calls, grouped by message id."}
        </p>
        <p className="mt-1 text-xs text-slate-500">
          {t.telemetrySummaryHint || "Summary list — click a row for payload detail."}
        </p>
      </div>

      <form
        className="shrink-0 rounded-xl border border-slate-800 bg-[#101624] p-4"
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
                className="absolute left-0 right-0 z-20 mt-1 max-h-56 overflow-y-auto rounded-lg border border-slate-700 bg-[#0c1220] py-1 shadow-xl"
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
            <span className="mb-1 block text-[11px] uppercase tracking-wide text-slate-500">{t.telemetryEventType || "Event type"}</span>
            <select className={fieldClass} value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="all">{t.telemetryAll || "All"}</option>
              {categories.map((c) => (
                <option key={c} value={c}>{c}</option>
              ))}
            </select>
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

      <div className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-xl border border-slate-800 bg-[#101624]">
        {error && <p className="shrink-0 p-4 text-sm text-red-300">{error}</p>}
        {loading && !error && <p className="shrink-0 p-4 text-sm text-slate-500">Loading…</p>}
        {!loading && !error && telemetry.length === 0 && (
          <p className="shrink-0 p-4 text-sm text-slate-500">
            {(t.telemetryEmpty || "No telemetry entries yet.")
              + (companyFilter ? " (" + companyFilter + ")" : "")}
          </p>
        )}
        {!loading && telemetry.length > 0 && (
          <div className="min-h-0 flex-1 overflow-auto">
            <table className="w-full min-w-[72rem] border-collapse text-left text-sm">
              <thead className="sticky top-0 z-10 bg-slate-900/95 text-xs uppercase tracking-wide text-slate-400 backdrop-blur">
                <tr>
                  <th className={thClass}>{t.telemetryWhen || "When"}</th>
                  <th className={thClass}>{t.telemetryMessageId || "Message id"}</th>
                  <th className={thClass}>{t.telemetryCompany || "Company"}</th>
                  <th className={thClass}>{t.telemetryDeviceIp || "Device IP"}</th>
                  <th className={thClass}>{t.telemetryEventType || "Event type"}</th>
                  <th className={thClass}>{t.telemetryOperation || "Operation"}</th>
                  <th className={thClass}>{t.telemetryStatus || "Status"}</th>
                  <th className={thClass}>{t.telemetryErrorCode || "Error code"}</th>
                  <th className={thClass}>{t.telemetryErrorReason || "Error reason"}</th>
                  <th className={thClass}>{t.telemetryErrorSource || "Error source"}</th>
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
                    <td className={tdClass + " whitespace-nowrap text-xs text-slate-400"}>
                      {formatWhen(row.createdAt)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-slate-300"}>
                      {cell(row.messageId)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-teal-200/90"}>
                      {cell(row.tenantCode)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-slate-400"}>
                      {cell(row.deviceIp)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs " + eventTone(row.category)}>
                      {cell(row.category)}
                    </td>
                    <td className={tdClass + " max-w-[28rem] truncate font-mono text-xs text-slate-100"}>
                      {operationName(row)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap tabular-nums " + statusTone(row.statusCode)}>
                      {row.statusCode == null || row.statusCode === 0 ? "—" : cell(row.statusCode)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-amber-200/90"}>
                      {cell(row.errorCode)}
                    </td>
                    <td className={tdClass + " max-w-[14rem] truncate text-xs text-slate-300"}>
                      {cell(row.errorReason)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap text-xs text-slate-400"}>
                      {cell(row.errorSource)}
                    </td>
                  </tr>
                ))}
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
            className="mt-12 w-full max-w-2xl rounded-2xl border border-slate-700 bg-[#0c1220] p-4 shadow-2xl sm:p-5"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h3 id="telemetry-detail-title" className="text-lg text-slate-100">
                  {t.telemetryDetailTitle || "Telemetry detail"}
                </h3>
                <p className="mt-1 text-xs text-slate-500">
                  {cell(selected.category)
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
                <DetailField label={t.telemetryEventType || "Event type"} value={selected.category} />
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
