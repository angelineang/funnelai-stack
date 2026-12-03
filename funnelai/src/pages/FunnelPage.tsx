import { type FormEvent, useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverActive, hoverSlate } from "../lib/hover";
import type { Lang } from "../lib/types";

const stageKey: Record<string, string> = {
  TOFU: "stageTofu",
  MOFU: "stageMofu",
  BOFU: "stageBofu",
  POST: "stagePost",
  ADVOCACY: "stageAdvocacy"
};

const templateBm: Record<string, string> = {
  beauty: "Kecantikan & kesejahteraan",
  fnb: "F&B / Restoran",
  healthcare: "Penjagaan kesihatan / Pergigian",
  education: "Pendidikan / Tuisyen",
  realestate: "Hartanah",
  ecommerce: "E-dagang",
  automotive: "Automotif",
  professional: "Perkhidmatan profesional"
};

const templateZh: Record<string, string> = {
  beauty: "美容与健康",
  fnb: "餐饮",
  healthcare: "医疗 / 牙科",
  education: "教育 / 补习",
  realestate: "房地产",
  ecommerce: "电商",
  automotive: "汽车",
  professional: "专业服务"
};

const funnelChannelPills = [
  { id: "tiktok", label: "TikTok" },
  { id: "instagram", label: "Instagram" },
  { id: "facebook", label: "Facebook" },
  { id: "xhs", label: "XHS/RedBook" },
  { id: "google-business", label: "Google" },
  { id: "telegram", label: "Telegram" }
];

function metricText(value: unknown) {
  if (typeof value === "number" && Number.isFinite(value)) return String(value);
  if (typeof value === "string" && value.trim() !== "") return value.trim();
  return "0";
}

export function FunnelBuilder({ company, t, lang }: { company: string; t: Record<string, string>; lang: Lang }) {
  const [data, setData] = useState<any>(null);
  const [stage, setStage] = useState("TOFU");
  const [prompt, setPrompt] = useState("");
  const [error, setError] = useState("");
  const action = useActionLock();

  useEffect(() => {
    api("/api/funnel/" + company + "/builder").then(setData).catch((err) => setError(String(err.message || err)));
  }, [company]);

  if (error && !data) return <p className="text-red-300">{error}</p>;
  if (!data) return <p>Loading…</p>;

  const selected = (data.stages || []).find((row: any) => row.id === stage) || data.stages?.[0];
  const staff = (data.strategies || []).filter((row: any) => row.stage === stage && row.template === data.template);
  const metrics = [
    { id: "reach", label: t.reach, value: metricText(selected?.reach) },
    { id: "ctr", label: t.ctr, value: metricText(selected?.ctr) },
    { id: "cost", label: t.cost, value: metricText(selected?.cost) }
  ];

  function templateLabel(row: any) {
    if (lang === "ms") return templateBm[row.id] || row.name;
    if (lang === "zh") return templateZh[row.id] || row.name;
    return row.name;
  }

  async function chooseTemplate(template: string) {
    if (!action.start("template:" + template)) return;
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/template", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ template })
      }));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot save template");
    } finally {
      action.finish();
    }
  }

  async function generate(event: FormEvent) {
    event.preventDefault();
    const strategyDirty = prompt.trim() !== "";
    if (!strategyDirty) return;
    if (!action.start("generate")) return;
    setError("");
    try {
      setData(await api("/api/funnel/" + company + "/strategy", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ stage, prompt })
      }));
      setPrompt("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Cannot save strategy");
    } finally {
      action.finish();
    }
  }

  return (
    <section>
      <h1 className="text-2xl font-semibold tracking-tight">{t.funnel}</h1>
      <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.funnelSubtitle}</p>
      <div className="mt-4 flex flex-wrap gap-2">
        {(data.stages || []).map((row: any) => (
          <button
            key={row.id}
            type="button"
            className={`rounded-full border px-3 py-1.5 text-xs sm:text-sm ${stage === row.id ? `border-blue-500 bg-blue-600 text-white ${hoverActive}` : `border-slate-700 bg-[#121a2f] text-slate-300 ${hoverSlate}`}`}
            onClick={() => setStage(row.id)}
          >
            {t[stageKey[row.id]] || row.id}
          </button>
        ))}
      </div>
      <div className="mt-4 grid items-start gap-4 xl:grid-cols-[minmax(0,1.25fr)_minmax(18rem,0.9fr)]">
        <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
          <h2 className="flex items-center gap-2 text-sm font-medium text-slate-100">
            <span className="text-sky-400" aria-hidden="true">✦</span>
            {t.strategies}
          </h2>
          <ul className="mt-3 space-y-2 text-sm">
            {staff.map((row: any, index: number) => {
              const title = String(row.title || "").trim();
              const text = String(row.prompt || "").trim();
              return (
                <li key={stage + "-" + index} className="flex items-start gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2.5">
                  <span className="mt-0.5 text-sky-400" aria-hidden="true">✓</span>
                  <div className="min-w-0">
                    <div className="break-words">{title || text}</div>
                    {text !== "" && text !== title && <div className="mt-1 break-words text-slate-300">{text}</div>}
                    <div className="text-xs text-slate-500">{t.staffSaved}</div>
                  </div>
                </li>
              );
            })}
            {staff.length === 0 && (
              <li className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-3 text-slate-500">
                {(t.noStrategies || "").replace("{stage}", t[stageKey[stage]] || stage)}
              </li>
            )}
          </ul>
          <form onSubmit={generate} className="mt-4 space-y-2">
            <textarea className="w-full rounded-lg border border-slate-800 bg-[#101828] p-2 text-sm" rows={2} placeholder={t.prompt} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
            <button className={"flex w-full items-center justify-center gap-2 rounded-lg border border-slate-700 bg-[#101828] px-4 py-2.5 text-sm text-sky-300 disabled:opacity-70 " + hoverSlate} type="submit" disabled={prompt.trim() === "" || action.busy !== ""}>
              {action.busy === "generate" ? <BusySpinner onDark /> : <span aria-hidden="true">✦</span>}
              {action.busy === "generate" ? t.actionWorking : t.generate}
              {action.busy === "generate" && <SavingDots />}
            </button>
            {action.busy === "generate" && <BusyLine label={t.actionWorking} />}
          </form>
          {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
        </div>
        <div className="space-y-4">
          <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
            <h2 className="text-sm font-medium text-slate-100">{t.stageMetrics}</h2>
            <div className="mt-3 grid grid-cols-3 gap-2">
              {metrics.map((metric) => (
                <div key={metric.id} className="rounded-lg border border-slate-800 bg-[#101828] px-2 py-3 text-center">
                  <div className="text-[10px] font-medium uppercase tracking-wider text-slate-500">{metric.label}</div>
                  <div className="mt-1 text-lg font-semibold text-sky-400 sm:text-xl">{metric.value}</div>
                </div>
              ))}
            </div>
            <p className="mt-3 text-xs text-slate-500">{t.noAd}</p>
          </div>
          <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
            <h2 className="text-sm font-medium text-slate-100">{t.channels}</h2>
            <div className="mt-3 flex flex-wrap gap-2">
              {funnelChannelPills.map((pill) => {
                const row = (data.channels || []).find((item: any) => item.id === pill.id);
                const live = row?.active === true;
                return (
                  <span
                    key={pill.id}
                    className={`rounded-full border px-3 py-1 text-xs ${live ? "border-sky-500/50 bg-sky-500/10 text-sky-200" : "border-slate-800 bg-[#101828] text-slate-500"}`}
                  >
                    {pill.label}
                  </span>
                );
              })}
            </div>
          </div>
          <div className="rounded-xl border border-slate-800 bg-[#0c1222] p-4">
            <h2 className="text-sm font-medium text-slate-100">{t.industryTemplates}</h2>
            <p className="mt-1 text-xs text-slate-500">{t.funnelIntro}</p>
            {!data.loaded && (
              <p className="mt-2 text-sm text-amber-200">{data.templateName}. {t.notLoaded}</p>
            )}
            <div className="mt-3 grid grid-cols-2 gap-2">
              {(data.templates || []).map((row: any) => (
                <button
                  key={row.id}
                  type="button"
                  className={`inline-flex w-full items-center justify-center gap-2 rounded-lg border px-3 py-3 text-center text-sm disabled:opacity-70 ${data.template === row.id ? `border-sky-500/70 bg-sky-500/10 text-white ${hoverActive}` : `border-slate-800 bg-[#101828] text-slate-300 ${hoverSlate}`}`}
                  disabled={action.busy !== ""}
                  onClick={() => chooseTemplate(row.id)}
                >
                  {action.busy === "template:" + row.id && <BusySpinner onDark />}
                  {action.busy === "template:" + row.id ? t.actionWorking : templateLabel(row)}
                  {action.busy === "template:" + row.id && <SavingDots />}
                </button>
              ))}
            </div>
            {action.busy.indexOf("template:") === 0 && <BusyLine label={t.actionWorking} />}
          </div>
        </div>
      </div>
    </section>
  );
}
