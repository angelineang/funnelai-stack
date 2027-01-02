import { type FormEvent, useEffect, useRef, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "./Busy";
import { EngineLogo } from "./EngineLogo";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { hoverSlate } from "../lib/hover";

/** Language models this server can call. ChatGPT is the direct OpenAI model. */
const LLM_OPTIONS = [
  { id: "openai", label: "ChatGPT / GPT-4o" },
  { id: "claude", label: "Claude" },
  { id: "gemini", label: "Gemini" },
  { id: "grok", label: "Grok" },
  { id: "deepseek", label: "DeepSeek" },
  { id: "qwen", label: "Qwen" },
  { id: "llama", label: "Llama" },
  { id: "muse-spark", label: "Muse Spark" },
  { id: "muse-ember", label: "Muse Ember" }
];

export const PERSONALITIES = [
  { id: "gentle", emoji: "😊" },
  { id: "professional", emoji: "🎩" },
  { id: "playful", emoji: "🎉" },
  { id: "confident", emoji: "😎" },
  { id: "calm", emoji: "🧘" },
  { id: "chatty", emoji: "🌸" },
  { id: "expert", emoji: "🔬" },
  { id: "brief", emoji: "✂️" },
  { id: "pleasing", emoji: "🤝" },
  { id: "salesfriendly", emoji: "🛍️" },
  { id: "salesconsultant", emoji: "🧭" },
  { id: "salescloser", emoji: "🎯" },
  { id: "friendly", emoji: "💬" },
  { id: "malaysia", emoji: "🇲🇾" }
];

const CREATE_LEAD = "Give your bot a name and a voice. Each bot gets its own Azure AI Search index and its own QA cache — fully isolated from any other clinic.";
const CONTEXT_HINT = "Anything the bot should always remember — policies, tone, what not to say. Facts go in the Knowledge tab after you create the chatbot.";

const LANGUAGES = [
  { id: "en", key: "langEnglish" },
  { id: "ms", key: "langMalay" },
  { id: "zh", key: "langMandarin" },
  { id: "yue", key: "langCantonese" }
];

const labelClass = "text-[11px] font-medium uppercase tracking-wide text-slate-400";
const fieldClass = "mt-1 w-full rounded-lg border border-slate-700 bg-[#0b1426] px-3 py-2 text-sm text-slate-100 outline-none placeholder:text-slate-500 focus:border-orange-500";
const emojiStyle = { fontFamily: '"Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji", emoji, sans-serif' };

export function personalityEmoji(id: string) {
  const found = PERSONALITIES.find((item) => item.id === id);
  return found ? found.emoji : "🤖";
}

export function modelType(id: string) {
  const key = id.trim().toLowerCase().replace(/_/g, "-");
  if (key === "") return "";
  if (key === "azure" || key === "azure-openai") return "ChatGPT / GPT-4o";
  if (key === "anthropic") return "Claude";
  if (key === "xai" || key === "grok-4") return "Grok";
  const option = LLM_OPTIONS.find((item) => item.id === key);
  if (option) return option.label;
  return id.trim();
}

export function CreateChatbotDialog({
  company,
  t,
  open,
  onClose,
  onCreated,
  onFailed
}: {
  company: string;
  t: Record<string, string>;
  open: boolean;
  onClose: () => void;
  onCreated: (saved: any) => void;
  onFailed?: (message: string) => void;
}) {
  const [botName, setBotName] = useState("");
  const [botIndustry, setBotIndustry] = useState("");
  const [botLanguage, setBotLanguage] = useState("en");
  const [botProvider, setBotProvider] = useState("openai");
  const [botGreeting, setBotGreeting] = useState("");
  const [botPersonality, setBotPersonality] = useState("gentle");
  const [botContext, setBotContext] = useState("");
  const [error, setError] = useState("");
  const [modelOptions, setModelOptions] = useState(LLM_OPTIONS);
  const action = useActionLock();
  const wasOpen = useRef(false);

  function resetForm() {
    setBotName("");
    setBotIndustry("");
    setBotGreeting("");
    setBotContext("");
    setBotPersonality("gentle");
    setBotLanguage("en");
    setBotProvider("openai");
  }

  function closeDialog() {
    if (action.busy !== "") return;
    resetForm();
    setError("");
    onClose();
  }

  useEffect(() => {
    if (open && !wasOpen.current) {
      resetForm();
      setError("");
      setModelOptions(LLM_OPTIONS);
    }
    wasOpen.current = open;
  }, [open]);

  useEffect(() => {
    if (!open || !company) return;
    let live = true;
    api("/api/engines/" + company)
      .then((view) => {
        if (!live) return;
        const engines = view && Array.isArray(view.engines) ? view.engines : [];
        const keyed = engines
          .filter((engine: any) => String(engine.companyKey || "").trim() !== "")
          .map((engine: any) => String(engine.id || ""));
        const limited = engines.some((engine: any) => String(engine.note || "").indexOf("Not enabled") === 0);
        const connected = engines
          .filter((engine: any) => engine.connected === true)
          .map((engine: any) => String(engine.id || ""));
        const allowed = keyed.length ? keyed : (limited ? connected : []);
        const next = allowed.length ? LLM_OPTIONS.filter((item) => allowed.indexOf(item.id) >= 0) : LLM_OPTIONS;
        setModelOptions(next.length ? next : LLM_OPTIONS);
        setBotProvider((current) => (next.some((item) => item.id === current) ? current : (next[0] ? next[0].id : "openai")));
      })
      .catch(() => { /* keep the full list when the engine list cannot be read */ });
    return () => { live = false; };
  }, [open, company]);

  useEffect(() => {
    if (!open) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape" && action.busy === "") {
        resetForm();
        setError("");
        onClose();
      }
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, action.busy, onClose]);

  async function createBot(event: FormEvent) {
    event.preventDefault();
    if (botName.trim() === "" || !action.start("create-bot")) return;
    setError("");
    try {
      const saved = await api("/api/child/" + company + "/agents", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: botName.trim(),
          industry: botIndustry.trim(),
          language: botLanguage,
          llmProvider: botProvider || "openai",
          greeting: botGreeting.trim(),
          personality: botPersonality,
          context: botContext.trim()
        })
      });
      resetForm();
      setError("");
      onCreated(saved);
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      setError(message);
      if (onFailed) onFailed(message);
    } finally {
      action.finish();
    }
  }

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
      onClick={closeDialog}
    >
      <form
        role="dialog"
        aria-modal="true"
        aria-labelledby="create-chatbot-title"
        className="mt-6 w-full max-w-5xl space-y-4 rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-5 shadow-2xl"
        onClick={(event) => event.stopPropagation()}
        onSubmit={createBot}
      >
        <div>
          <h2 id="create-chatbot-title" className="text-2xl font-medium text-white">Create new chatbot agent</h2>
          <p className="mt-1 max-w-3xl text-sm text-slate-400">{CREATE_LEAD}</p>
        </div>
        <section className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
          <h3 className="text-sm font-medium text-white">{t.chatBasics}</h3>
          <div className="mt-3 space-y-3">
            <label className="block">
              <span className={labelClass}>{t.chatBotName}</span>
              <input className={fieldClass} placeholder={t.chatNamePh || "e.g. Luna from Glow Clinic"} value={botName} autoFocus onChange={(e) => setBotName(e.target.value)} />
            </label>
            <div className="grid gap-3 md:grid-cols-[minmax(0,1.3fr)_minmax(0,0.8fr)_minmax(0,1.2fr)]">
              <label className="block">
                <span className={labelClass}>{t.chatIndustry}</span>
                <input className={fieldClass} placeholder={t.chatIndustryPh || "e.g. aesthetic clinic"} value={botIndustry} onChange={(e) => setBotIndustry(e.target.value)} />
              </label>
              <label className="block">
                <span className={labelClass}>{t.chatLanguage}</span>
                <select className={fieldClass} value={botLanguage} onChange={(e) => setBotLanguage(e.target.value)}>
                  {LANGUAGES.map((item) => <option key={item.id} value={item.id}>{t[item.key]}</option>)}
                </select>
              </label>
              <label className="block">
                <span className={labelClass + " flex items-center gap-1.5"}><EngineLogo id={botProvider} className="h-4 w-4" />{t.chatProvider}</span>
                <select className={fieldClass} value={botProvider} onChange={(e) => setBotProvider(e.target.value)}>
                  {modelOptions.map((item) => (
                    <option key={item.id} value={item.id}>{item.label}</option>
                  ))}
                </select>
              </label>
            </div>
            <label className="block">
              <span className={labelClass}>{t.chatGreeting}</span>
              <input className={fieldClass} placeholder={t.chatGreetingPh || "Leave blank for default"} value={botGreeting} onChange={(e) => setBotGreeting(e.target.value)} />
            </label>
          </div>
        </section>
        <section className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
          <h3 className="text-sm font-medium text-white">{t.chatPersonality}</h3>
          <p className="mt-1 text-sm text-slate-400">{t.chatVibe}</p>
          <div className="mt-3 grid grid-cols-2 gap-2 md:grid-cols-4" role="radiogroup" aria-label={t.chatPersonality}>
            {PERSONALITIES.map((item) => {
              const selected = botPersonality === item.id;
              const key = "bot" + item.id.charAt(0).toUpperCase() + item.id.slice(1);
              return (
                <button
                  key={item.id}
                  type="button"
                  role="radio"
                  aria-checked={selected}
                  className={`rounded-xl border-2 px-3 py-3 text-left ${selected ? "border-orange-500 bg-[#0b1426]" : "border-slate-800 bg-[#0b1426] hover:border-slate-600"}`}
                  onClick={() => setBotPersonality(item.id)}
                >
                  <span className="block text-2xl leading-none" style={emojiStyle} aria-hidden="true">{item.emoji}</span>
                  <span className="mt-2 block text-sm font-medium text-slate-100">{t[key]}</span>
                  <span className="mt-1 block text-xs leading-snug text-slate-400">{t[key + "Detail"]}</span>
                </button>
              );
            })}
          </div>
        </section>
        <section className="rounded-[20px] border border-[rgba(216,180,106,.18)] bg-card-grad shadow-card p-4">
          <label className="block">
            <span className="text-sm font-medium text-white">{t.chatContext}</span>
            <span className="mt-1 block text-xs text-slate-500">{CONTEXT_HINT}</span>
            <textarea className={fieldClass + " h-24"} placeholder={t.chatContextPh || "e.g. We only book appointments Mon–Sat 10am–7pm."} value={botContext} onChange={(e) => setBotContext(e.target.value)} />
          </label>
        </section>
        {error && <p className="text-sm text-red-300">{error}</p>}
        {action.busy === "create-bot" && <BusyLine label={t.knowledgeSaving} />}
        <div className="flex flex-wrap gap-2">
          <button className={"rounded-full border border-slate-600 px-4 py-2 text-sm text-slate-100 " + hoverSlate} type="button" onClick={closeDialog}>
            {t.chatCancel}
          </button>
          <button className="inline-flex items-center gap-2 rounded-full bg-orange-500 px-4 py-2 text-sm font-medium text-white transition-colors enabled:hover:bg-orange-400 disabled:opacity-70" type="submit" disabled={botName.trim() === "" || action.busy !== ""}>
            {action.busy === "create-bot" && <BusySpinner onDark />}
            {action.busy === "create-bot" ? t.knowledgeSaving : t.chatCreateBot}
            {action.busy === "create-bot" && <SavingDots />}
          </button>
        </div>
      </form>
    </div>
  );
}
