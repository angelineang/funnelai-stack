import { useEffect, useState } from "react";
import { api } from "../lib/api";

const FALLBACK_CATEGORIES = ["CONFIG", "EVENT", "OUTBOUND", "INBOUND"];
const FALLBACK_MODULES = [
  "settings", "channel", "social", "whatsapp", "messenger", "telegram",
  "inbox", "booking", "funnel", "payment", "admin", "portal"
];

export function Telemetry({ company, t }: { company: string; t: Record<string, string> }) {
  const [telemetry, setTelemetry] = useState<any[]>([]);
  const [categories, setCategories] = useState<string[]>(FALLBACK_CATEGORIES);
  const [modules, setModules] = useState<string[]>(FALLBACK_MODULES);
  const [category, setCategory] = useState("all");
  const [module, setModule] = useState("all");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    setError("");
    const params = new URLSearchParams({ limit: "100" });
    if (category && category !== "all") params.set("category", category);
    if (module && module !== "all") params.set("module", module);
    api("/api/telemetry/" + company + "?" + params.toString())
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
  }, [company, category, module]);

  const fieldClass = "rounded-lg border border-slate-800 bg-[#0b1220] px-3 py-2 text-sm text-slate-100 outline-none focus:border-teal-700";

  return (
    <section className="space-y-4">
      <div>
        <h1 className="text-2xl font-semibold text-white">{t.telemetryTitle || "Telemetry log"}</h1>
        <p className="mt-1 text-sm text-slate-400">
          {t.telemetryIntro || "Config, portal events, and channel inbound/outbound on antcore."}
        </p>
      </div>
      <div className="flex flex-wrap gap-3">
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
      <div className="rounded-2xl border border-slate-800 bg-[#101624] p-4">
        {error && <p className="text-sm text-red-300">{error}</p>}
        {loading && !error && <p className="text-sm text-slate-500">Loading…</p>}
        {!loading && !error && telemetry.length === 0 && (
          <p className="text-sm text-slate-500">{t.telemetryEmpty || "No telemetry entries yet."}</p>
        )}
        {!loading && telemetry.length > 0 && (
          <ul className="max-h-[70vh] space-y-2 overflow-y-auto">
            {telemetry.map((row: any) => (
              <li key={row.id} className="rounded-xl bg-[#0b1020] px-4 py-3 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-medium text-teal-200">{row.category}</span>
                    {row.module && (
                      <span className="rounded-full border border-slate-700 px-2 py-0.5 text-[11px] text-slate-400">
                        {row.module}
                      </span>
                    )}
                    {row.statusCode != null && (
                      <span className="text-[11px] text-slate-500">{row.statusCode}</span>
                    )}
                  </div>
                  <span className="text-xs text-slate-500">{row.createdAt || ""}</span>
                </div>
                <div className="mt-1 text-slate-200">{row.action}</div>
                <div className="mt-1 text-xs text-slate-500">
                  {(row.actor || "system") + (row.resource ? " · " + row.resource : "")}
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  );
}
