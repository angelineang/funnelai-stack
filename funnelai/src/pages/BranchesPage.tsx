import { useEffect, useState } from "react";
import { api } from "../lib/api";
import { isDirty, submitDisabled } from "../lib/dirty";
import { SkeletonCards, SkeletonRows } from "../components/Skeleton";
import type { Lang } from "../lib/types";

const card = "rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad p-5 shadow-lift";
const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60";
const inputCls = "w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100";
const pill = (active: boolean) => "rounded-full border px-3 py-1.5 text-sm font-medium " + (active
  ? "border-[rgba(216,180,106,.8)] bg-[rgba(216,180,106,.18)] text-[#f4e4b8]"
  : "border-slate-700 text-slate-300");

function rm(v: unknown) {
  return "RM " + Number(v || 0).toLocaleString("en-MY", { maximumFractionDigits: 0 });
}

export function BranchesPage({ company, lang, onNavigate }: { company: string; lang: Lang; onNavigate?: (target: string) => void }) {
  const [data, setData] = useState<any>(null);
  const [selected, setSelected] = useState<number | null>(null);
  const [error, setError] = useState("");
  const [initialLoading, setInitialLoading] = useState(true);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");
  const blank = { id: null as number | null, name: "", area: "", openingHours: "", whatsapp: "", inheritKnowledgePricing: true, staffIds: [] as number[] };
  const [form, setForm] = useState(blank);
  const [formSaved, setFormSaved] = useState(blank);
  const [formOpen, setFormOpen] = useState(false);

  async function load(branchId: number | null) {
    const out = await api("/api/branches/" + company + (branchId ? "?branchId=" + branchId : ""));
    setData(out);
    return out;
  }
  async function reloadInitial() {
    setError("");
    if (!data) setInitialLoading(true);
    try {
      await load(selected);
    } catch (e: any) {
      setError(e.message || "Could not load branches");
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => {
    if (!formOpen) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") { setForm(blank); setFormSaved(blank); setFormOpen(false); } };
    document.addEventListener("keydown", onKey);
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => { document.removeEventListener("keydown", onKey); document.body.style.overflow = prevOverflow; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [formOpen]);
  useEffect(() => {
    void reloadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company, selected]);

  async function run(label: string, action: () => Promise<any>, done?: string) {
    if (busy) return;
    setBusy(label); setError(""); setNote("");
    try {
      const out = await action();
      if (out && out.branches) setData(out);
      if (done) setNote(done);
    } catch (e: any) {
      setError(e.message || "Something went wrong");
    } finally { setBusy(""); }
  }

  const branches: any[] = data?.branches || [];
  const kpis = data?.kpis || {};
  const selectedName = data?.selectedName || "All branches";
  const canManage = data?.canManage === true;
  const maxBookings = Math.max(1, ...(data?.reports || []).map((r: any) => Number(r.bookingsConfirmed || 0)));

  const kpiCards = [
    { label: "Chats", value: Number(kpis.chats || 0).toLocaleString(), sub: selectedName, target: "child" },
    { label: "Bookings confirmed", value: Number(kpis.bookingsConfirmed || 0).toLocaleString(), sub: "after team confirm", target: "calendar" },
    { label: "Revenue", value: rm(kpis.revenueRm), sub: "paid bookings only", target: "payments" },
    { label: "No-show rate", value: kpis.noShowRate === null || kpis.noShowRate === undefined ? "—" : kpis.noShowRate + "%", sub: (kpis.noShows || 0) + " no-shows", target: "payments" }
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div>
        <h1 className="text-2xl font-semibold text-[#f4e4b8]">Multi-outlet Branches</h1>
        <p className="mt-1 max-w-3xl text-sm text-slate-400">
          One company, many outlets. Each branch gets its own calendar, staff, channels and knowledge — while brand, customers and reporting stay shared.
        </p>
      </div>
      <p className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-200">
        🛡 Team-confirm preserved: a booking request at any branch holds the slot as <em>pending team confirm</em> — the bot never auto-confirms outside a configured branch calendar.
      </p>
      {error && <p className="rounded-xl border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-200">{error}{" "}
        <button type="button" className="underline" onClick={() => void reloadInitial()}>Retry</button></p>}
      {note && <p className="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-200">{note}</p>}

      {initialLoading && !data ? (
        <div className="space-y-5">
          <SkeletonCards count={4} gridClassName="grid grid-cols-2 gap-3 xl:grid-cols-4" />
          <SkeletonCards count={2} gridClassName="grid gap-5 lg:grid-cols-2" />
          <SkeletonRows count={4} />
          <SkeletonCards count={5} gridClassName="grid gap-3 sm:grid-cols-2 xl:grid-cols-5" />
          <SkeletonCards count={2} gridClassName="grid gap-5 lg:grid-cols-2" />
        </div>
      ) : data && (<>
      <section className={card}>
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="text-lg text-slate-100">Branch switcher</h2>
            <p className="mt-1 text-xs text-slate-400">The whole portal scopes to the selected branch. Try switching — KPIs, staff and calendar below follow.</p>
          </div>
          <span className="rounded-full bg-[rgba(216,180,106,.18)] px-2.5 py-1 text-xs font-semibold text-[#f4e4b8]">{data?.companyName || company}</span>
        </div>
        <div className="mt-4 flex flex-wrap gap-2">
          <button type="button" className={pill(selected === null)} onClick={() => setSelected(null)}>All branches</button>
          {branches.map((b) => (
            <button key={b.id} type="button" className={pill(selected === b.id)} onClick={() => setSelected(b.id)}>{b.name}</button>
          ))}
        </div>
        <div className="mt-4 grid grid-cols-2 gap-3 xl:grid-cols-4">
          {kpiCards.map((k) => (
            <button key={k.label} type="button" onClick={() => onNavigate && onNavigate(k.target)}
              className="group cursor-pointer rounded-[16px] border border-[rgba(216,180,106,.25)] bg-[linear-gradient(135deg,#071224,#0b1e3a)] p-4 text-left transition hover:border-[rgba(216,180,106,.55)] hover:bg-[#12203c] focus:outline-none focus:ring-2 focus:ring-gold-500/60">
              <div className="flex items-start justify-between gap-2">
                <div className="text-xs uppercase tracking-wide text-[#e6c96a]">{k.label}</div>
                <span className="shrink-0 text-[11px] font-medium text-gold-200/70 transition group-hover:text-gold-200">View →</span>
              </div>
              <div className="mt-1 font-mono text-2xl text-white">{k.value}</div>
              <div className="mt-1 text-xs text-slate-400">{k.sub}</div>
            </button>
          ))}
        </div>
      </section>

      <div>
        <section className={card}>
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h2 className="text-lg text-slate-100">Branches</h2>
              <p className="mt-1 text-xs text-slate-400">HQ plus outlets. Use “Add branch” for a new outlet, or “Edit” to change one.</p>
            </div>
            {canManage && (
              <button type="button" className={goldBtn} onClick={() => { setForm(blank); setFormSaved(blank); setFormOpen(true); }}>Add branch</button>
            )}
          </div>
          <div className="mt-3 space-y-2">
            {branches.map((b) => (
              <div key={b.id} className="flex items-center gap-3 rounded-[14px] border border-slate-700/70 bg-slate-900/40 px-4 py-3">
                <div className="min-w-0 flex-1">
                  <div className="truncate font-medium text-slate-100">{b.name}</div>
                  <div className="truncate text-xs text-slate-400">{[b.area, b.openingHours].filter(Boolean).join(" · ") || "—"}</div>
                  <div className="truncate text-xs text-slate-400">{b.whatsapp ? "WhatsApp " + b.whatsapp : "No branch WhatsApp yet"}</div>
                  <div className="truncate text-xs text-slate-400">Staff: {(data?.staff || []).filter((s: any) => s.userId && (s.branchIds || []).indexOf(b.id) >= 0).map((s: any) => s.name).join(", ") || "none assigned — click Edit"}</div>
                </div>
                <span className={"shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold " + (b.defaultBranch ? "bg-[rgba(216,180,106,.2)] text-[#f4e4b8]" : b.active ? "bg-emerald-500/20 text-emerald-300" : "bg-slate-700 text-slate-300")}>
                  {b.defaultBranch ? "HQ" : b.active ? "ACTIVE" : "INACTIVE"}
                </span>
                {canManage && (
                  <button type="button" className={ghostBtn} onClick={() => {
                    const next = { id: b.id, name: b.name || "", area: b.area || "", openingHours: b.openingHours || "", whatsapp: b.whatsapp || "", inheritKnowledgePricing: b.inheritKnowledgePricing !== false, staffIds: (data?.staff || []).filter((s: any) => s.userId && (s.branchIds || []).indexOf(b.id) >= 0).map((s: any) => s.userId) };
                    setForm(next); setFormSaved(next); setFormOpen(true);
                  }}>Edit</button>
                )}
              </div>
            ))}
            {!canManage && <p className="text-xs text-slate-400">Only the company owner or admin can add or edit branches.</p>}
            {branches.length === 0 && <p className="text-sm text-slate-400">No branches yet. Click “Add branch” to create the first outlet.</p>}
          </div>
        </section>

        {formOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-3 backdrop-blur-sm sm:p-6" role="presentation"
          onMouseDown={(e) => { if (e.target === e.currentTarget) { setForm(blank); setFormSaved(blank); setFormOpen(false); } }}>
        <section role="dialog" aria-modal="true" aria-label={form.id ? "Edit branch" : "Add branch"}
          className={card + " max-h-[92vh] w-full max-w-2xl overflow-y-auto"}>
          <div className="flex items-start justify-between gap-3">
            <h2 className="text-lg text-slate-100">{form.id ? "Edit branch — " + form.name : "Add branch"}</h2>
            <button type="button" aria-label="Close branch form" className={ghostBtn} onClick={() => { setForm(blank); setFormSaved(blank); setFormOpen(false); }}>×</button>
          </div>
          <p className="mt-1 text-xs text-slate-400">{canManage ? "Saving creates or updates the branch for this company." : "Only the company owner or admin can add or edit branches."}</p>
          <div className="mt-4 grid gap-3 md:grid-cols-2">
            <label className="text-sm text-slate-300">Branch name
              <input autoFocus className={inputCls + " mt-1"} placeholder="e.g. Bangsar" disabled={!canManage} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
            </label>
            <label className="text-sm text-slate-300">Area / city
              <input className={inputCls + " mt-1"} placeholder="e.g. Kuala Lumpur" disabled={!canManage} value={form.area} onChange={(e) => setForm({ ...form, area: e.target.value })} />
            </label>
            <label className="text-sm text-slate-300">Opening hours
              <input className={inputCls + " mt-1"} placeholder="Mon–Sat 10:00–19:00" disabled={!canManage} value={form.openingHours} onChange={(e) => setForm({ ...form, openingHours: e.target.value })} />
            </label>
            <label className="text-sm text-slate-300">Branch WhatsApp
              <input className={inputCls + " mt-1"} placeholder="+60 1X-XXX XXXX" disabled={!canManage} value={form.whatsapp} onChange={(e) => setForm({ ...form, whatsapp: e.target.value })} />
            </label>
          </div>
          {canManage && !form.name.trim() && <p className="mt-2 text-xs text-amber-300">Branch name is required before saving.</p>}
          <div className="mt-4">
            <div className="text-sm text-slate-300">Assign staff to this branch</div>
            <p className="mt-1 text-xs text-slate-400">Tick staff who work at this branch. Staff can be assigned to more than one branch.</p>
            <div className="mt-2 flex flex-wrap gap-2">
              {(data?.staff || []).filter((s: any) => s.userId).length === 0 && <span className="text-sm text-slate-400">No staff accounts yet.</span>}
              {(data?.staff || []).filter((s: any) => s.userId).map((s: any) => {
                const on = form.staffIds.indexOf(s.userId) >= 0;
                return (
                  <label key={s.userId} className={"flex cursor-pointer items-center gap-2 rounded-full border px-3 py-1.5 text-sm " + (on ? "border-[rgba(216,180,106,.8)] bg-[rgba(216,180,106,.18)] text-[#f4e4b8]" : "border-slate-700 text-slate-300")}>
                    <input type="checkbox" className="accent-[#d8b46a]" disabled={!canManage} checked={on}
                      onChange={(e) => setForm({ ...form, staffIds: e.target.checked ? [...form.staffIds, s.userId] : form.staffIds.filter((id) => id !== s.userId) })} />
                    {s.name}
                  </label>
                );
              })}
            </div>
          </div>
          <label className="mt-4 flex items-center gap-2 text-sm text-slate-200">
            <input type="checkbox" className="accent-[#d8b46a]" disabled={!canManage} checked={form.inheritKnowledgePricing}
              onChange={(e) => setForm({ ...form, inheritKnowledgePricing: e.target.checked })} />
            Inherit company-wide knowledge &amp; pricing
          </label>
          {canManage && (
            <div className="mt-4 flex flex-wrap gap-2">
              <button type="button" className={goldBtn}
                disabled={submitDisabled({ busy, dirty: isDirty(formSaved, form), valid: !!form.name.trim() })}
                onClick={() => run("save", async () => {
                  const { staffIds, ...branchForm } = form;
                  let out = await api("/api/branches/" + company, {
                    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(branchForm)
                  });
                  const branchId = out.selectedBranchId || form.id;
                  if (branchId) {
                    for (const s of (data?.staff || []).filter((x: any) => x.userId)) {
                      const current: number[] = s.branchIds || [];
                      const want = staffIds.indexOf(s.userId) >= 0;
                      const has = current.indexOf(branchId) >= 0;
                      if (want !== has) {
                        out = await api("/api/branches/" + company + "/staff", {
                          method: "POST", headers: { "Content-Type": "application/json" },
                          body: JSON.stringify({ userId: s.userId, branchIds: want ? [...current, branchId] : current.filter((id: number) => id !== branchId) })
                        });
                      }
                    }
                  }
                  setSelected(out.selectedBranchId || branchId || null);
                  setForm(blank); setFormSaved(blank); setFormOpen(false);
                  return out;
                }, "Branch saved")}>Save branch</button>
              <button type="button" className={ghostBtn + " px-4 py-2 text-sm"} disabled={!isDirty(formSaved, form)} onClick={() => setForm(formSaved)}>Clear</button>
              <button type="button" className={ghostBtn + " px-4 py-2 text-sm"} onClick={() => { setForm(blank); setFormSaved(blank); setFormOpen(false); }}>Cancel</button>
            </div>
          )}
        </section>
        </div>
        )}
      </div>

      <div className="grid gap-5 lg:grid-cols-2">
        <section className={card}>
          <h2 className="text-lg text-slate-100">Assign staff to branch</h2>
          <p className="mt-1 text-xs text-slate-400">Click a branch name under each staff member to assign or unassign. Or use Branches → Edit → Assign staff to this branch. Staff can belong to one branch or float across several.</p>
          <div className="mt-3 space-y-2">
            {(data?.staff || []).length === 0 && <p className="text-sm text-slate-400">No staff yet. Assign staff after saving.</p>}
            {(data?.staff || []).map((s: any, i: number) => (
              <div key={(s.userId || s.resourceId || i) + "-" + i} className="rounded-[14px] border border-slate-700/70 bg-slate-900/40 px-4 py-3">
                <div className="flex items-center gap-3">
                  <div className="min-w-0 flex-1">
                    <div className="truncate font-medium text-slate-100">{s.name}</div>
                    <div className="truncate text-xs text-slate-400">Branch: {s.branchesLabel || "not assigned"}</div>
                  </div>
                  <span className="rounded-full bg-slate-700 px-2.5 py-1 text-xs font-semibold text-slate-300">{s.userId ? "STAFF" : "RESOURCE"}</span>
                </div>
                {canManage && s.userId && branches.length > 0 && (
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {branches.map((b) => {
                      const on = (s.branchIds || []).indexOf(b.id) >= 0;
                      return (
                        <button key={b.id} type="button" className={pill(on) + " px-2 py-1 text-xs"} disabled={busy !== ""}
                          onClick={() => run("staff" + s.userId, () => api("/api/branches/" + company + "/staff", {
                            method: "POST", headers: { "Content-Type": "application/json" },
                            body: JSON.stringify({ userId: s.userId, branchIds: on ? (s.branchIds || []).filter((id: number) => id !== b.id) : [...(s.branchIds || []), b.id] })
                          }))}>{b.name}</button>
                      );
                    })}
                  </div>
                )}
              </div>
            ))}
          </div>
        </section>

        <section className={card}>
          <h2 className="text-lg text-slate-100">Channels per branch</h2>
          <p className="mt-1 text-xs text-slate-400">Each branch can own its WhatsApp number / Page, or share the company channel with branch routing in chat.</p>
          <div className="mt-3 space-y-2">
            {(data?.channels || []).map((c: any) => (
              <div key={c.key + c.name} className="flex items-center gap-3 rounded-[14px] border border-slate-700/70 bg-slate-900/40 px-4 py-3">
                <div className="min-w-0 flex-1">
                  <div className="truncate font-medium text-slate-100">{c.name}</div>
                  <div className="truncate text-xs text-slate-400">{c.detail}</div>
                </div>
                <label className="flex shrink-0 items-center gap-2 text-sm text-slate-200">
                  <input type="checkbox" className="accent-[#d8b46a]" checked={!!c.on} disabled={!canManage || busy !== ""}
                    onChange={(e) => run("channel" + c.key, () => api("/api/branches/" + company + "/channel", {
                      method: "POST", headers: { "Content-Type": "application/json" },
                      body: JSON.stringify({ branchId: selected, key: c.key, on: e.target.checked })
                    }))} />
                  On
                </label>
              </div>
            ))}
          </div>
        </section>
      </div>

      <section className={card}>
        <h2 className="text-lg text-slate-100">Calendar — {selectedName} (this week)</h2>
        <p className="mt-1 text-xs text-slate-400">
          Per-branch calendar with staff &amp; room resources. <span className="rounded bg-amber-500/20 px-1.5 py-0.5 font-semibold text-amber-300">Held</span> = awaiting team confirm · <span className="rounded bg-emerald-500/20 px-1.5 py-0.5 font-semibold text-emerald-300">Free</span> = bot may offer · confirmed only after team approves.
        </p>
        <div className="mt-4 grid gap-3 sm:grid-cols-2 xl:grid-cols-5">
          {(data?.calendar || []).map((d: any) => (
            <div key={d.day} className="min-h-[118px] rounded-[14px] border border-slate-700/70 bg-slate-900/40 p-3">
              <div className="text-xs font-semibold uppercase tracking-wide text-slate-400">{d.day}</div>
              <div className="mt-2 space-y-2">
                {(d.slots || []).map((s: any, i: number) => (
                  <div key={i} className={"rounded-lg border px-2 py-1.5 text-xs " + (s.status === "Held"
                    ? "border-amber-500/50 bg-amber-500/10 text-amber-200"
                    : s.status === "Free" ? "border-emerald-500/40 bg-emerald-500/10 text-emerald-200"
                    : "border-slate-600 bg-slate-800 text-slate-200")}>
                    {s.time ? s.time + " " : ""}{s.label}
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      </section>

      <div className="grid gap-5 lg:grid-cols-2">
        <section className={card}>
          <h2 className="text-lg text-slate-100">Knowledge routing</h2>
          <p className="mt-1 text-xs text-slate-400">Company-wide docs are the base; branch docs override them. Branch wins on conflict.</p>
          <ol className="mt-4 space-y-3 text-sm text-slate-200">
            {[
              "Customer asks on the " + selectedName + " branch channel.",
              "Bot searches " + selectedName + " branch docs first (" + (data?.knowledge?.branchDocuments || 0) + " branch documents).",
              "Company-wide docs (" + (data?.knowledge?.sharedDocuments || 0) + " shared) are the base — branch price or hours win on conflict.",
              "No branch doc? Falls back to company-wide knowledge automatically."
            ].map((step, i) => (
              <li key={i} className="flex gap-3">
                <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-[linear-gradient(135deg,#071224,#0b1e3a)] font-mono text-xs text-[#e6c96a]">{i + 1}</span>
                <span>{step}</span>
              </li>
            ))}
          </ol>
          <p className="mt-3 text-xs text-slate-500">
            {data?.knowledge?.inheritKnowledgePricing ? "This branch inherits company-wide knowledge & pricing." : "This branch does not inherit company-wide knowledge & pricing."}
          </p>
        </section>

        <section className={card}>
          <h2 className="text-lg text-slate-100">Branch reports — comparison</h2>
          <p className="mt-1 text-xs text-slate-400">Bookings confirmed per branch, with revenue beside it.</p>
          <div className="mt-4 space-y-2">
            {(data?.reports || []).map((r: any) => (
              <div key={r.branchId} className="flex items-center gap-3 text-sm">
                <span className="w-36 shrink-0 truncate text-slate-200">{r.name}</span>
                <span className="h-3 flex-1 overflow-hidden rounded-full bg-slate-800">
                  <span className="block h-full rounded-full bg-[linear-gradient(90deg,#0b1e3a,#c9a227)]" style={{ width: Math.max(2, Number(r.bookingsConfirmed || 0) * 100 / maxBookings) + "%" }} />
                </span>
                <span className="w-20 shrink-0 text-right font-mono text-slate-200">{r.bookingsConfirmed} bkgs</span>
              </div>
            ))}
          </div>
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead><tr className="text-xs uppercase tracking-wide text-slate-400">
                <th className="py-2 pr-3">Branch</th><th className="py-2 pr-3">Chats</th><th className="py-2 pr-3">Bookings</th><th className="py-2 pr-3">No-show</th><th className="py-2">Revenue</th>
              </tr></thead>
              <tbody>
                {(data?.reports || []).map((r: any) => (
                  <tr key={r.branchId} className="border-t border-slate-700/60 text-slate-200">
                    <td className="py-2 pr-3">{r.name}</td>
                    <td className="py-2 pr-3 font-mono">{r.chats}</td>
                    <td className="py-2 pr-3 font-mono">{r.bookingsConfirmed}</td>
                    <td className="py-2 pr-3 font-mono">{r.noShowRate === null || r.noShowRate === undefined ? "—" : r.noShowRate + "%"}</td>
                    <td className="py-2 font-mono">{rm(r.revenueRm)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      </div>
      </>)}
      <span className="hidden">{lang}</span>
    </div>
  );
}
