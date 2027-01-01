import { useEffect, useMemo, useState } from "react";
import { useRememberedTab } from "../lib/tabMemory";
import { BusySpinner, SavingDots } from "../components/Busy";
import { EngineLogo } from "../components/EngineLogo";
import { SkeletonRows } from "../components/Skeleton";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";
import {
  LLM_PRICE_AS_OF,
  findOption,
  optionsFor,
  priceTooltip,
  type LlmModelOption
} from "../lib/llmModelCatalog";
import {
  VIDEO_PRICE_AS_OF,
  findVideoOption,
  videoOptionsFor,
  videoPriceTooltip,
  type VideoModelOption
} from "../lib/videoModelCatalog";
import {
  VOICE_PRICE_AS_OF,
  findVoiceOption,
  voiceOptionsFor,
  voicePriceTooltip,
  type VoiceModelOption
} from "../lib/voiceModelCatalog";

const LABELS: Record<string, string> = {
  openai: "ChatGPT",
  claude: "Claude",
  gemini: "Gemini",
  grok: "Grok",
  deepseek: "DeepSeek",
  qwen: "Qwen",
  llama: "Llama",
  "muse-spark": "Muse Spark",
  "muse-ember": "Muse Ember"
};

type ModelRow = {
  provider: string;
  saved: string;
  envDefault: string;
  effective: string;
  source: string;
};

type VideoRow = {
  engine: string;
  name: string;
  vendor: string;
  saved: string;
  envDefault: string;
  effective: string;
  source: string;
};

function optionLabel(option: LlmModelOption) {
  if (option.input != null && option.output != null) {
    return option.label + " · $" + option.input + "/$" + option.output;
  }
  return option.label;
}

function videoOptionLabel(option: VideoModelOption) {
  if (option.perSecond != null) {
    return option.label + " · ~$" + option.perSecond + "/s";
  }
  return option.label;
}

function voiceOptionLabel(option: VoiceModelOption) {
  return option.price ? option.label + " · " + option.price : option.label;
}

export function LlmModels({ t }: { t: Record<string, string> }) {
  const [tab, setTab] = useRememberedTab("modelsTab", "chat", ["chat", "video", "voice"] as const);
  const [rows, setRows] = useState<ModelRow[]>([]);
  const [videoRows, setVideoRows] = useState<VideoRow[]>([]);
  const [voiceRows, setVoiceRows] = useState<VideoRow[]>([]);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [videoDrafts, setVideoDrafts] = useState<Record<string, string>>({});
  const [voiceDrafts, setVoiceDrafts] = useState<Record<string, string>>({});
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const action = useActionLock();

  function applyChat(body: any) {
    const list: ModelRow[] = Array.isArray(body?.models) ? body.models : [];
    setRows(list);
    const next: Record<string, string> = {};
    for (const row of list) next[row.provider] = row.saved || "";
    setDrafts(next);
  }

  function applyVideo(body: any) {
    const list: VideoRow[] = Array.isArray(body?.models) ? body.models : [];
    setVideoRows(list);
    const next: Record<string, string> = {};
    for (const row of list) next[row.engine] = row.saved || "";
    setVideoDrafts(next);
  }

  function applyVoice(body: any) {
    const list: VideoRow[] = Array.isArray(body?.models) ? body.models : [];
    setVoiceRows(list);
    const next: Record<string, string> = {};
    for (const row of list) next[row.engine] = row.saved || "";
    setVoiceDrafts(next);
  }

  function loadModels() {
    setLoading(true);
    setError("");
    return Promise.all([api("/api/admin/llm-models"), api("/api/admin/video-models"), api("/api/admin/voice-models")])
      .then(([chat, video, voice]) => {
        applyChat(chat);
        applyVideo(video);
        applyVoice(voice);
      })
      .catch((err) => setError(err instanceof Error ? err.message : String(err)))
      .finally(() => setLoading(false));
  }

  useEffect(() => {
    void loadModels();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const dirtyPrices = useMemo(() => {
    const lines: string[] = [];
    for (const row of rows) {
      const draft = (drafts[row.provider] || "").trim();
      const saved = (row.saved || "").trim();
      if (draft === saved) continue;
      const option = findOption(row.provider, draft);
      const name = LABELS[row.provider] || row.provider;
      if (!draft) {
        lines.push(name + ": env default");
        continue;
      }
      lines.push(name + ": " + draft + " — " + priceTooltip(option, row.envDefault));
    }
    return lines;
  }, [rows, drafts]);

  const dirtyVideoPrices = useMemo(() => {
    const lines: string[] = [];
    for (const row of videoRows) {
      const draft = (videoDrafts[row.engine] || "").trim();
      const saved = (row.saved || "").trim();
      if (draft === saved) continue;
      const option = findVideoOption(row.engine, draft);
      if (!draft) {
        lines.push(row.name + ": built-in default");
        continue;
      }
      lines.push(row.name + ": " + draft + " — " + videoPriceTooltip(option, row.envDefault));
    }
    return lines;
  }, [videoRows, videoDrafts]);

  const saveTitle =
    dirtyPrices.length > 0
      ? (t.modelsSavePriceHint || "Prices before save") + ":\n" + dirtyPrices.join("\n")
      : t.modelsNoChanges || "No changes to save.";

  const videoSaveTitle =
    dirtyVideoPrices.length > 0
      ? (t.modelsSavePriceHint || "Prices before save") + ":\n" + dirtyVideoPrices.join("\n")
      : t.modelsNoChanges || "No changes to save.";

  const dirtyVoicePrices = useMemo(() => {
    const lines: string[] = [];
    for (const row of voiceRows) {
      const draft = (voiceDrafts[row.engine] || "").trim();
      const saved = (row.saved || "").trim();
      if (draft === saved) continue;
      const option = findVoiceOption(row.engine, draft);
      if (!draft) {
        lines.push(row.name + ": built-in default");
        continue;
      }
      lines.push(row.name + ": " + draft + " — " + voicePriceTooltip(option, row.envDefault));
    }
    return lines;
  }, [voiceRows, voiceDrafts]);

  const voiceSaveTitle =
    dirtyVoicePrices.length > 0
      ? (t.modelsSavePriceHint || "Prices before save") + ":\n" + dirtyVoicePrices.join("\n")
      : t.modelsNoChanges || "No changes to save.";

  async function saveChat() {
    if (dirtyPrices.length === 0) return;
    if (!action.start("save-models")) return;
    setError("");
    setNote("");
    const models: Record<string, string> = {};
    for (const row of rows) models[row.provider] = (drafts[row.provider] || "").trim();
    try {
      const body = await api("/api/admin/llm-models", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ models })
      });
      applyChat(body);
      setNote(t.modelsSaved || "Model ids saved.");
    } catch (err) {
      setError(err instanceof Error ? err.message : t.modelsSaveFailed || "Could not save model ids.");
    } finally {
      action.finish();
    }
  }

  async function saveVideo() {
    if (dirtyVideoPrices.length === 0) return;
    if (!action.start("save-video-models")) return;
    setError("");
    setNote("");
    const models: Record<string, string> = {};
    for (const row of videoRows) models[row.engine] = (videoDrafts[row.engine] || "").trim();
    try {
      const body = await api("/api/admin/video-models", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ models })
      });
      applyVideo(body);
      setNote(t.videoModelsSaved || "Video model ids saved.");
    } catch (err) {
      setError(err instanceof Error ? err.message : t.modelsSaveFailed || "Could not save model ids.");
    } finally {
      action.finish();
    }
  }

  async function saveVoice() {
    if (dirtyVoicePrices.length === 0) return;
    if (!action.start("save-voice-models")) return;
    setError("");
    setNote("");
    const models: Record<string, string> = {};
    for (const row of voiceRows) models[row.engine] = (voiceDrafts[row.engine] || "").trim();
    try {
      const body = await api("/api/admin/voice-models", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ models })
      });
      applyVoice(body);
      setNote(t.voiceModelsSaved || "Voice model ids saved.");
    } catch (err) {
      setError(err instanceof Error ? err.message : t.modelsSaveFailed || "Could not save model ids.");
    } finally {
      action.finish();
    }
  }

  const allEmpty = rows.length === 0 && videoRows.length === 0 && voiceRows.length === 0;
  const showSkeleton = loading && allEmpty;
  const showLoadError = !loading && !!error && allEmpty;

  return (
    <section className="flex h-full min-h-0 flex-col gap-4">
      <div className="shrink-0">
        <h2 className="text-lg font-semibold text-white">{t.modelsTitle || "LLM models"}</h2>
        <div className="mt-3 flex gap-1 border-b border-slate-800">
          <button
            type="button"
            className={
              "rounded-t px-3 py-1.5 text-sm " +
              (tab === "chat" ? "bg-slate-800 text-white" : "text-slate-400 hover:text-slate-200")
            }
            onClick={() => {
              setTab("chat");
              setNote("");
              setError("");
            }}
          >
            {t.modelsChatTab || "Chat"}
          </button>
          <button
            type="button"
            className={
              "rounded-t px-3 py-1.5 text-sm " +
              (tab === "video" ? "bg-slate-800 text-white" : "text-slate-400 hover:text-slate-200")
            }
            onClick={() => {
              setTab("video");
              setNote("");
              setError("");
            }}
          >
            {t.modelsVideoTab || "Video"}
          </button>
          <button
            type="button"
            className={
              "rounded-t px-3 py-1.5 text-sm " +
              (tab === "voice" ? "bg-slate-800 text-white" : "text-slate-400 hover:text-slate-200")
            }
            onClick={() => {
              setTab("voice");
              setNote("");
              setError("");
            }}
          >
            {t.modelsVoiceTab || "Voice"}
          </button>
        </div>
      </div>

      {error && (
        <p className="flex shrink-0 flex-wrap items-center gap-3 text-sm text-red-300">
          <span>{error}</span>
          {allEmpty && (
            <button type="button" className={"rounded border border-slate-700 px-3 py-1 text-xs text-slate-200 " + hoverSlate} onClick={() => void loadModels()}>
              {t.retry || "Retry"}
            </button>
          )}
        </p>
      )}
      {showSkeleton && <SkeletonRows count={8} />}
      {note && <p className="shrink-0 text-sm text-emerald-300">{note}</p>}

      {tab === "chat" && !showSkeleton && !showLoadError && (
        <>
          <p className="shrink-0 text-sm text-slate-400">
            {t.modelsHint || "Pick a chat model for each platform LLM. Leave as env default to keep the server setting."}
          </p>
          <p className="shrink-0 text-xs text-slate-500">
            {(t.modelsPriceNote || "List prices are USD per 1M tokens (input / output), as of") +
              " " +
              LLM_PRICE_AS_OF +
              "."}
          </p>

          <div className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-lg border border-slate-800 bg-[#0f1a31]">
            <div className="min-h-0 flex-1 overflow-auto">
              <table className="min-w-full text-left text-sm">
                <thead className="sticky top-0 z-10 bg-slate-900/95 text-xs uppercase tracking-wide text-slate-400 backdrop-blur">
                  <tr>
                    <th className="px-3 py-2 font-medium">{t.modelsProvider || "Provider"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsDbModel || "Database model"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsPrice || "Price"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsEnv || "Env default"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsEffective || "Effective"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsSource || "Source"}</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((row) => {
                    const value = drafts[row.provider] ?? "";
                    const choices = optionsFor(row.provider, value);
                    const selected = findOption(row.provider, value);
                    const tip = priceTooltip(selected, row.envDefault);
                    return (
                      <tr key={row.provider} className="border-t border-slate-800 align-top">
                        <td className="px-3 py-2 text-slate-100"><span className="flex items-center gap-2"><EngineLogo id={row.provider} name={LABELS[row.provider] || row.provider} className="h-4 w-4" />{LABELS[row.provider] || row.provider}</span></td>
                        <td className="px-3 py-2">
                          <div className="group relative min-w-[16rem]">
                            <select
                              className="w-full rounded border border-slate-700 bg-slate-950 px-2 py-1.5 text-xs text-slate-100 outline-none focus:border-teal-600"
                              value={value}
                              title={tip}
                              onChange={(e) =>
                                setDrafts((current) => ({ ...current, [row.provider]: e.target.value }))
                              }
                            >
                              <option value="">{t.modelsUseEnv || "Env default"}
                                {row.envDefault ? " (" + row.envDefault + ")" : ""}
                              </option>
                              {choices.map((option) => (
                                <option key={option.id} value={option.id}>
                                  {optionLabel(option)}
                                </option>
                              ))}
                            </select>
                          </div>
                        </td>
                        <td className="px-3 py-2 text-xs text-amber-200/90">
                          {selected && selected.input != null && selected.output != null ? (
                            <span title={tip}>
                              ${selected.input} / ${selected.output}
                              <span className="ml-1 text-slate-500">{t.modelsPerMillion || "/1M"}</span>
                            </span>
                          ) : (
                            <span className="text-slate-500">{value ? "—" : (t.modelsEnvPrice || "env")}</span>
                          )}
                        </td>
                        <td className="px-3 py-2 font-mono text-xs text-slate-400">{row.envDefault || "—"}</td>
                        <td className="px-3 py-2 font-mono text-xs text-teal-300">{row.effective || "—"}</td>
                        <td className="px-3 py-2 text-xs text-slate-400">
                          {row.source === "database" ? (t.modelsSourceDb || "database") : (t.modelsSourceEnv || "env")}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          {dirtyPrices.length > 0 && (
            <div className="shrink-0 rounded-lg border border-amber-900/60 bg-amber-950/30 px-3 py-2 text-xs text-amber-100/90">
              <p className="font-medium text-amber-200">{t.modelsSavePriceHint || "Prices before save"}</p>
              <ul className="mt-1 list-disc space-y-0.5 pl-4">
                {dirtyPrices.map((line) => (
                  <li key={line}>{line}</li>
                ))}
              </ul>
            </div>
          )}

          <div className="flex shrink-0 items-center gap-3">
            <button
              type="button"
              className={"rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-1.5 text-sm font-medium font-bold text-[#1a1206] disabled:cursor-not-allowed disabled:opacity-50 "}
              disabled={action.busy !== "" || dirtyPrices.length === 0}
              title={saveTitle}
              onClick={() => saveChat()}
            >
              {action.busy === "save-models" ? (
                <span className="inline-flex items-center gap-1">
                  {t.saving || "Saving"}
                  <SavingDots />
                </span>
              ) : (
                t.modelsSave || "Save models"
              )}
            </button>
            {action.busy === "save-models" && <BusySpinner />}
            <button
              type="button"
              className={"rounded px-3 py-1.5 text-sm text-slate-300 disabled:opacity-50 " + hoverSlate}
              disabled={action.busy !== ""}
              onClick={() => {
                const next: Record<string, string> = {};
                for (const row of rows) next[row.provider] = row.saved || "";
                setDrafts(next);
                setNote("");
                setError("");
              }}
            >
              {t.cancel || "Cancel"}
            </button>
          </div>
        </>
      )}

      {tab === "video" && !showSkeleton && !showLoadError && (
        <>
          <p className="shrink-0 text-sm text-slate-400">
            {t.videoModelsHint ||
              "Pick the Runway Dev model id for each video engine. One RUNWAY_API_KEY powers all of these."}
          </p>
          <p className="shrink-0 text-xs text-slate-500">
            {(t.videoModelsPriceNote || "Approx USD per second of output (Runway credits, 1 credit = $0.01), as of") +
              " " +
              VIDEO_PRICE_AS_OF +
              "."}
          </p>

          <div className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-lg border border-slate-800 bg-[#0f1a31]">
            <div className="min-h-0 flex-1 overflow-auto">
              <table className="min-w-full text-left text-sm">
                <thead className="sticky top-0 z-10 bg-slate-900/95 text-xs uppercase tracking-wide text-slate-400 backdrop-blur">
                  <tr>
                    <th className="px-3 py-2 font-medium">{t.modelsProvider || "Engine"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsDbModel || "Database model"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsPrice || "Price"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsEnv || "Default"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsEffective || "Effective"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsSource || "Source"}</th>
                  </tr>
                </thead>
                <tbody>
                  {videoRows.map((row) => {
                    const value = videoDrafts[row.engine] ?? "";
                    const choices = videoOptionsFor(row.engine, value);
                    const selected = findVideoOption(row.engine, value);
                    const tip = videoPriceTooltip(selected, row.envDefault);
                    return (
                      <tr key={row.engine} className="border-t border-slate-800 align-top">
                        <td className="px-3 py-2 text-slate-100"><span className="flex items-center gap-2"><EngineLogo id={row.engine} name={row.name} className="h-4 w-4" />{row.name}</span></td>
                        <td className="px-3 py-2">
                          <select
                            className="w-full min-w-[16rem] rounded border border-slate-700 bg-slate-950 px-2 py-1.5 text-xs text-slate-100 outline-none focus:border-teal-600"
                            value={value}
                            title={tip}
                            onChange={(e) =>
                              setVideoDrafts((current) => ({ ...current, [row.engine]: e.target.value }))
                            }
                          >
                            <option value="">
                              {t.modelsUseEnv || "Default"}
                              {row.envDefault ? " (" + row.envDefault + ")" : ""}
                            </option>
                            {choices.map((option) => (
                              <option key={option.id} value={option.id}>
                                {videoOptionLabel(option)}
                              </option>
                            ))}
                          </select>
                        </td>
                        <td className="px-3 py-2 text-xs text-amber-200/90">
                          {selected && selected.perSecond != null ? (
                            <span title={tip}>~${selected.perSecond}/s</span>
                          ) : (
                            <span className="text-slate-500">—</span>
                          )}
                        </td>
                        <td className="px-3 py-2 font-mono text-xs text-slate-400">{row.envDefault || "—"}</td>
                        <td className="px-3 py-2 font-mono text-xs text-teal-300">{row.effective || "—"}</td>
                        <td className="px-3 py-2 text-xs text-slate-400">
                          {row.source === "database" ? (t.modelsSourceDb || "database") : (t.modelsSourceEnv || "default")}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          {dirtyVideoPrices.length > 0 && (
            <div className="shrink-0 rounded-lg border border-amber-900/60 bg-amber-950/30 px-3 py-2 text-xs text-amber-100/90">
              <p className="font-medium text-amber-200">{t.modelsSavePriceHint || "Prices before save"}</p>
              <ul className="mt-1 list-disc space-y-0.5 pl-4">
                {dirtyVideoPrices.map((line) => (
                  <li key={line}>{line}</li>
                ))}
              </ul>
            </div>
          )}

          <div className="flex shrink-0 items-center gap-3">
            <button
              type="button"
              className={"rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-1.5 text-sm font-medium font-bold text-[#1a1206] disabled:cursor-not-allowed disabled:opacity-50 "}
              disabled={action.busy !== "" || dirtyVideoPrices.length === 0}
              title={videoSaveTitle}
              onClick={() => saveVideo()}
            >
              {action.busy === "save-video-models" ? (
                <span className="inline-flex items-center gap-1">
                  {t.saving || "Saving"}
                  <SavingDots />
                </span>
              ) : (
                t.videoModelsSave || "Save video models"
              )}
            </button>
            {action.busy === "save-video-models" && <BusySpinner />}
            <button
              type="button"
              className={"rounded px-3 py-1.5 text-sm text-slate-300 disabled:opacity-50 " + hoverSlate}
              disabled={action.busy !== ""}
              onClick={() => {
                const next: Record<string, string> = {};
                for (const row of videoRows) next[row.engine] = row.saved || "";
                setVideoDrafts(next);
                setNote("");
                setError("");
              }}
            >
              {t.cancel || "Cancel"}
            </button>
          </div>
        </>
      )}

      {tab === "voice" && !showSkeleton && !showLoadError && (
        <>
          <p className="shrink-0 text-sm text-slate-400">
            {t.voiceModelsHint ||
              "Pick the Runway Dev speech model for each voice engine. Same RUNWAY_API_KEY as video."}
          </p>
          <p className="shrink-0 text-xs text-slate-500">
            {(t.voiceModelsPriceNote || "Runway Dev audio pricing as of") + " " + VOICE_PRICE_AS_OF + "."}
          </p>

          <div className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-lg border border-slate-800 bg-[#0f1a31]">
            <div className="min-h-0 flex-1 overflow-auto">
              <table className="min-w-full text-left text-sm">
                <thead className="sticky top-0 z-10 bg-slate-900/95 text-xs uppercase tracking-wide text-slate-400 backdrop-blur">
                  <tr>
                    <th className="px-3 py-2 font-medium">{t.modelsProvider || "Engine"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsDbModel || "Database model"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsPrice || "Price"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsEnv || "Default"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsEffective || "Effective"}</th>
                    <th className="px-3 py-2 font-medium">{t.modelsSource || "Source"}</th>
                  </tr>
                </thead>
                <tbody>
                  {voiceRows.map((row) => {
                    const value = voiceDrafts[row.engine] ?? "";
                    const choices = voiceOptionsFor(row.engine, value);
                    const selected = findVoiceOption(row.engine, value);
                    const tip = voicePriceTooltip(selected, row.envDefault);
                    return (
                      <tr key={row.engine} className="border-t border-slate-800 align-top">
                        <td className="px-3 py-2 text-slate-100"><span className="flex items-center gap-2"><EngineLogo id={row.engine} name={row.name} className="h-4 w-4" />{row.name}</span></td>
                        <td className="px-3 py-2">
                          <select
                            className="w-full min-w-[16rem] rounded border border-slate-700 bg-slate-950 px-2 py-1.5 text-xs text-slate-100 outline-none focus:border-teal-600"
                            value={value}
                            title={tip}
                            onChange={(e) =>
                              setVoiceDrafts((current) => ({ ...current, [row.engine]: e.target.value }))
                            }
                          >
                            <option value="">
                              {t.modelsUseEnv || "Default"}
                              {row.envDefault ? " (" + row.envDefault + ")" : ""}
                            </option>
                            {choices.map((option) => (
                              <option key={option.id} value={option.id}>
                                {voiceOptionLabel(option)}
                              </option>
                            ))}
                          </select>
                        </td>
                        <td className="px-3 py-2 text-xs text-amber-200/90">
                          {selected?.price ? <span title={tip}>{selected.price}</span> : <span className="text-slate-500">—</span>}
                        </td>
                        <td className="px-3 py-2 font-mono text-xs text-slate-400">{row.envDefault || "—"}</td>
                        <td className="px-3 py-2 font-mono text-xs text-teal-300">{row.effective || "—"}</td>
                        <td className="px-3 py-2 text-xs text-slate-400">
                          {row.source === "database" ? (t.modelsSourceDb || "database") : (t.modelsSourceEnv || "default")}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          {dirtyVoicePrices.length > 0 && (
            <div className="shrink-0 rounded-lg border border-amber-900/60 bg-amber-950/30 px-3 py-2 text-xs text-amber-100/90">
              <p className="font-medium text-amber-200">{t.modelsSavePriceHint || "Prices before save"}</p>
              <ul className="mt-1 list-disc space-y-0.5 pl-4">
                {dirtyVoicePrices.map((line) => (
                  <li key={line}>{line}</li>
                ))}
              </ul>
            </div>
          )}

          <div className="flex shrink-0 items-center gap-3">
            <button
              type="button"
              className={"rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-3 py-1.5 text-sm font-medium font-bold text-[#1a1206] disabled:cursor-not-allowed disabled:opacity-50 "}
              disabled={action.busy !== "" || dirtyVoicePrices.length === 0}
              title={voiceSaveTitle}
              onClick={() => saveVoice()}
            >
              {action.busy === "save-voice-models" ? (
                <span className="inline-flex items-center gap-1">
                  {t.saving || "Saving"}
                  <SavingDots />
                </span>
              ) : (
                t.voiceModelsSave || "Save voice models"
              )}
            </button>
            {action.busy === "save-voice-models" && <BusySpinner />}
            <button
              type="button"
              className={"rounded px-3 py-1.5 text-sm text-slate-300 disabled:opacity-50 " + hoverSlate}
              disabled={action.busy !== ""}
              onClick={() => {
                const next: Record<string, string> = {};
                for (const row of voiceRows) next[row.engine] = row.saved || "";
                setVoiceDrafts(next);
                setNote("");
                setError("");
              }}
            >
              {t.cancel || "Cancel"}
            </button>
          </div>
        </>
      )}
    </section>
  );
}
