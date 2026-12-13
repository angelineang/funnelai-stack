import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from "react";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

const FALLBACK_CATEGORIES = ["CONFIG", "EVENT", "OUTBOUND", "INBOUND"];
const FALLBACK_MODULES = [
  "settings", "channel", "social", "whatsapp", "messenger", "telegram",
  "inbox", "booking", "funnel", "payment", "admin", "portal"
];

type CompanyOption = { code: string; name?: string };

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

export function Telemetry({ company, t }: { company: string; t: Record<string, string> }) {
  const [telemetry, setTelemetry] = useState<any[]>([]);
  const [categories, setCategories] = useState<string[]>(FALLBACK_CATEGORIES);
  const [modules, setModules] = useState<string[]>(FALLBACK_MODULES);
  const [companies, setCompanies] = useState<CompanyOption[]>([]);
  const [companyQuery, setCompanyQuery] = useState("");
  const [companyFilter, setCompanyFilter] = useState("");
  const [suggestOpen, setSuggestOpen] = useState(false);
  const [highlight, setHighlight] = useState(0);
  const [category, setCategory] = useState("all");
  const [module, setModule] = useState("all");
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
  const tdClass = "px-3 py-2 align-top text-slate-200";

  return (
    <section className="flex h-full min-h-0 flex-col gap-4">
      <div className="shrink-0">
        <h1 className="text-2xl font-semibold text-white">{t.telemetryTitle || "Telemetry log"}</h1>
        <p className="mt-1 text-sm text-slate-400">
          {t.telemetryIntro || "Config, portal events, and channel inbound/outbound on antcore."}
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
                  <th className={thClass}>{t.telemetryCompany || "Company"}</th>
                  <th className={thClass}>{t.telemetryEventType || "Event type"}</th>
                  <th className={thClass}>{t.telemetryModule || "Module"}</th>
                  <th className={thClass}>{t.telemetryAction || "Action"}</th>
                  <th className={thClass}>{t.telemetryActor || "Actor"}</th>
                  <th className={thClass}>{t.telemetryResource || "Resource"}</th>
                  <th className={thClass}>{t.telemetryMethod || "Method"}</th>
                  <th className={thClass}>{t.telemetryStatus || "Status"}</th>
                  <th className={thClass}>{t.telemetryDetail || "Detail"}</th>
                </tr>
              </thead>
              <tbody>
                {telemetry.map((row: any) => (
                  <tr key={row.id} className="border-t border-slate-800/80 hover:bg-slate-900/40">
                    <td className={tdClass + " whitespace-nowrap text-xs text-slate-400"}>
                      {formatWhen(row.createdAt)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-teal-200/90"}>
                      {cell(row.tenantCode)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap text-teal-200"}>{cell(row.category)}</td>
                    <td className={tdClass + " whitespace-nowrap text-slate-300"}>{cell(row.module)}</td>
                    <td className={tdClass + " max-w-[16rem] break-words"}>{cell(row.action)}</td>
                    <td className={tdClass + " whitespace-nowrap text-slate-300"}>{cell(row.actor || "system")}</td>
                    <td className={tdClass + " max-w-[12rem] break-all font-mono text-xs text-slate-400"}>
                      {cell(row.resource)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap font-mono text-xs text-slate-400"}>
                      {cell(row.httpMethod)}
                    </td>
                    <td className={tdClass + " whitespace-nowrap tabular-nums text-slate-300"}>
                      {cell(row.statusCode)}
                    </td>
                    <td className={tdClass + " max-w-[18rem] break-words text-xs text-slate-400"} title={cell(row.detail)}>
                      {cell(row.detail)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}
