import { useEffect, useState } from "react";
import { api } from "../lib/api";

export function Telemetry({ company, t }: { company: string; t: Record<string, string> }) {
  const [telemetry, setTelemetry] = useState<any[]>([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    setError("");
    api("/api/telemetry/" + company + "?limit=100")
      .then((body: any) => setTelemetry(Array.isArray(body?.entries) ? body.entries : []))
      .catch((err) => {
        setTelemetry([]);
        setError(err instanceof Error ? err.message : String(err));
      })
      .finally(() => setLoading(false));
  }, [company]);

  return (
    <section className="space-y-4">
      <div>
        <h1 className="text-2xl font-semibold text-white">{t.telemetryTitle || "Telemetry log"}</h1>
        <p className="mt-1 text-sm text-slate-400">
          {t.telemetryIntro || "Settings, configuration, and portal event changes on antcore."}
        </p>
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
                  <span className="font-medium text-teal-200">{row.category}</span>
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
