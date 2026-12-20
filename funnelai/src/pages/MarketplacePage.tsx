import { useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

export function Marketplace({ company, t }: { company: string; t: Record<string, string> }) {
  const [data, setData] = useState<any>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();

  async function load() {
    setData(await api("/api/marketplace/" + company));
  }
  useEffect(() => { load().catch((err) => setError(String(err.message || err))); }, [company]);

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  return (
    <section>
      <h1 className="text-4xl leading-none text-[#f4eee2]">{t.market}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.marketIntro} {t.noPayment}</p>
      <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3">
        {(data.listings || []).map((person: any) => (
          <article key={person.code} className="rounded-xl border border-slate-800 bg-slate-950 p-4">
            <div className="text-lg">{person.name}</div>
            <div className="text-sm text-slate-400">{person.role}</div>
            <div className="mt-2 text-sm">{t.rating} {person.rating} · RM {person.pricePerHourRm}{t.perHour}</div>
            <div className="mt-2 text-xs text-slate-500">{t.skills}</div>
            <div className="mt-1 flex flex-wrap gap-1">
              {(person.skills || []).map((skill: string) => (
                <span key={skill} className="rounded bg-slate-900 px-2 py-1 text-xs">{skill}</span>
              ))}
            </div>
            <div className="mt-2 text-xs text-slate-500">{(person.languages || []).join(" · ")} · {person.source}</div>
            {person.available ? (
              <>
                <button
                  type="button"
                  className={"mt-3 inline-flex w-full items-center justify-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 "}
                  disabled={action.busy !== ""}
                  onClick={async () => {
                    if (!action.start("hire:" + person.code)) return;
                    setError("");
                    try {
                      await api("/api/marketplace/hire", {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ tenantCode: company, listingCode: person.code })
                      });
                      setNote(person.name + " — " + t.hireSaved + " " + t.noPayment);
                      await load();
                    } catch (err) {
                      setError(err instanceof Error ? err.message : "Cannot save hire");
                    } finally {
                      action.finish();
                    }
                  }}
                >
                  {action.busy === "hire:" + person.code && <BusySpinner />}
                  {action.busy === "hire:" + person.code ? t.actionWorking : t.hireNow}
                  {action.busy === "hire:" + person.code && <SavingDots />}
                </button>
                {action.busy === "hire:" + person.code && <BusyLine label={t.actionWorking} />}
              </>
            ) : (
              <button type="button" className={"mt-3 w-full rounded bg-slate-800 px-3 py-2 text-sm text-slate-400 " + hoverSlate} disabled>
                {t.unavailable}
              </button>
            )}
          </article>
        ))}
      </div>
      {(data.listings || []).length === 0 && <p className="mt-4 text-sm text-slate-500">0</p>}
      {note && <p className="mt-3 text-sm text-slate-300">{note}</p>}
      {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      <h2 className="mt-6 text-lg">{t.requests}</h2>
      <ul className="mt-2 space-y-2 text-sm">
        {(data.requests || []).map((row: any) => (
          <li key={row.id} className="rounded bg-slate-900 p-3">
            {row.name} · {row.status} · {t.noPayment}
          </li>
        ))}
        {(data.requests || []).length === 0 && <li className="text-slate-500">0</li>}
      </ul>
    </section>
  );
}
