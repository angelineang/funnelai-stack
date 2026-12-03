import { type FormEvent, useEffect, useState } from "react";
import { BusyLine, BusySpinner, SavingDots } from "../components/Busy";
import { useActionLock } from "../lib/actionLock";
import { api } from "../lib/api";
import { fieldKey } from "../lib/fieldKey";
import { hoverSlate, hoverTeal } from "../lib/hover";

function personaKey(row: any) {
  return fieldKey([
    row?.persona || "",
    !!row?.qualify,
    !!row?.book,
    !!row?.followUp,
    !!row?.handoff,
    !!row?.voiceCold,
    !!row?.voicePostTreatment,
    !!row?.voiceWinBack
  ]);
}

const BOT_PERSONALITIES: { id: string; title: string; detail: string }[] = [
  { id: "gentle", title: "Gentle & Empathetic", detail: "Warm, patient, soft-spoken. Healthcare, wellness, counseling." },
  { id: "professional", title: "Professional & Direct", detail: "Clear, concise. B2B, legal, finance, consulting." },
  { id: "playful", title: "Playful & Friendly", detail: "Chatty, fun, emojis. F&B, lifestyle, fashion, youth." },
  { id: "confident", title: "Confident & Cocky", detail: "Bold, assertive. Luxury, performance, lifestyle premium." },
  { id: "calm", title: "Calm & Trustworthy", detail: "Measured, reassuring. Insurance, medical, financial." },
  { id: "chatty", title: "Chatty & Warm", detail: "Hospitality-first. Hotels, restaurants, aesthetics." },
  { id: "expert", title: "Expert & Technical", detail: "Deep product knowledge, precise. Engineering, automotive, specialty equipment." }
];

const BOT_LANGUAGES = [
  { id: "en", label: "English" },
  { id: "ms", label: "Bahasa Malaysia" },
  { id: "zh", label: "Mandarin" },
  { id: "yue", label: "Cantonese" }
];

export function Child({ company, t }: { company: string; t: Record<string, string> }) {
  const [child, setChild] = useState<any>(null);
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");
  const [callNote, setCallNote] = useState("");
  const [error, setError] = useState("");
  const [personaSnap, setPersonaSnap] = useState("");
  const [agents, setAgents] = useState<any[]>([]);
  const [providers, setProviders] = useState<{ id: string; label: string }[]>([{ id: "azure-openai", label: "Azure OpenAI (platform)" }]);
  const [botName, setBotName] = useState("");
  const [botIndustry, setBotIndustry] = useState("");
  const [botLanguage, setBotLanguage] = useState("en");
  const [botProvider, setBotProvider] = useState("azure-openai");
  const [botGreeting, setBotGreeting] = useState("");
  const [botPersonality, setBotPersonality] = useState("gentle");
  const [botContext, setBotContext] = useState("");
  const [botNote, setBotNote] = useState("");
  const action = useActionLock();
  const personaDirty = !!child && personaKey(child) !== personaSnap;
  const questionDirty = question.trim() !== "";
  const botDirty = botName.trim() !== "";

  useEffect(() => {
    api("/api/child/" + company).then((body) => {
      setChild(body);
      setPersonaSnap(personaKey(body));
    }).catch((err) => setError(String(err.message || err)));
  }, [company]);

  useEffect(() => {
    api("/api/child/" + company + "/agents").then((body) => setAgents(body.agents || [])).catch(() => setAgents([]));
    api("/api/engines/" + company).then((body) => {
      const connected = (body.engines || []).filter((engine: any) => engine.group === "llm" && engine.connected);
      const azure = body.provider === "AZURE";
      const options: { id: string; label: string }[] = [{ id: "azure-openai", label: "Azure OpenAI (platform)" }];
      connected.forEach((engine: any) => {
        if (engine.id === "openai" && azure) return;
        if (options.some((option) => option.id === engine.id)) return;
        options.push({ id: String(engine.id), label: String(engine.name || engine.id) });
      });
      setProviders(options);
      setBotProvider((current) => options.some((option) => option.id === current) ? current : options[0].id);
    }).catch(() => setProviders([{ id: "azure-openai", label: "Azure OpenAI (platform)" }]));
  }, [company]);

  if (!child) return error ? <p className="text-red-300">{error}</p> : <p>Loading…</p>;

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!personaDirty) return;
    if (!action.start("save")) return;
    setError("");
    try {
    const saved = await api("/api/child/" + company, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        persona: child.persona,
        qualify: String(child.qualify),
        book: String(child.book),
        followUp: String(child.followUp),
        handoff: String(child.handoff),
        voiceCold: String(!!child.voiceCold),
        voicePostTreatment: String(!!child.voicePostTreatment),
        voiceWinBack: String(!!child.voiceWinBack)
      })
    });
    setChild(saved);
    setPersonaSnap(personaKey(saved));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      action.finish();
    }
  }

  const skills = [
    ["qualify", "qualify"],
    ["book", "book"],
    ["followUp", "followUp"],
    ["handoff", "handoff"]
  ] as const;

  return (
    <section className="space-y-4">
      <div>
        <h1 className="text-2xl font-semibold">{t.child}</h1>
        <p className="mt-1 max-w-3xl text-sm text-slate-400">{t.noVoiceKey}</p>
        {error && <p className="mt-2 text-sm text-red-300">{error}</p>}
      </div>
      <form
        className="space-y-4 rounded-xl border border-slate-800 bg-[#0c1222] p-4"
        onSubmit={async (event) => {
          event.preventDefault();
          if (!botDirty) return;
          if (!action.start("create-bot")) return;
          setError("");
          setBotNote("");
          try {
            const saved = await api("/api/child/" + company + "/agents", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({
                name: botName.trim(),
                industry: botIndustry.trim(),
                language: botLanguage,
                llmProvider: botProvider,
                greeting: botGreeting.trim(),
                personality: botPersonality,
                context: botContext.trim()
              })
            });
            setAgents(saved.agents || []);
            const next = await api("/api/child/" + company);
            setChild(next);
            setPersonaSnap(personaKey(next));
            setBotName("");
            setBotIndustry("");
            setBotGreeting("");
            setBotContext("");
            setBotPersonality("gentle");
            setBotLanguage("en");
            setBotNote(saved.agent && saved.agent.name ? String(saved.agent.name) : "");
          } catch (err) {
            setError(err instanceof Error ? err.message : String(err));
          } finally {
            action.finish();
          }
        }}
      >
        <h2 className="text-lg font-medium">Create chatbot</h2>
        <div className="grid gap-3 md:grid-cols-2">
          <label className="block text-sm text-slate-300">Bot name
            <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" placeholder="Shown to customers" value={botName} onChange={(e) => setBotName(e.target.value)} />
          </label>
          <label className="block text-sm text-slate-300">Industry
            <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botIndustry} onChange={(e) => setBotIndustry(e.target.value)} />
          </label>
          <label className="block text-sm text-slate-300">Primary language
            <select className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botLanguage} onChange={(e) => setBotLanguage(e.target.value)}>
              {BOT_LANGUAGES.map((item) => <option key={item.id} value={item.id}>{item.label}</option>)}
            </select>
          </label>
          <label className="block text-sm text-slate-300">LLM provider
            <select className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botProvider} onChange={(e) => setBotProvider(e.target.value)}>
              {providers.map((item) => <option key={item.id} value={item.id}>{item.label}</option>)}
            </select>
          </label>
        </div>
        <label className="block text-sm text-slate-300">Greeting message
          <input className="mt-1 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" placeholder="Blank means the default greeting" value={botGreeting} onChange={(e) => setBotGreeting(e.target.value)} />
        </label>
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium text-slate-100">Personality</legend>
          {BOT_PERSONALITIES.map((item) => (
            <label key={item.id} className="flex items-start gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-sm">
              <input className="mt-1" type="radio" name="bot-personality" checked={botPersonality === item.id} onChange={() => setBotPersonality(item.id)} />
              <span><span className="font-medium text-slate-100">{item.title}</span><span className="block text-slate-400">{item.detail}</span></span>
            </label>
          ))}
        </fieldset>
        <label className="block text-sm text-slate-300">Extra business context
          <textarea className="mt-1 h-24 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={botContext} onChange={(e) => setBotContext(e.target.value)} />
        </label>
        <p className="text-xs text-slate-400">Optional. Facts also go in Knowledge after you create the chatbot.</p>
        <div className="flex flex-wrap gap-2">
          <button
            className={"rounded-lg border border-slate-700 bg-[#101828] px-4 py-2 " + hoverSlate}
            type="button"
            onClick={() => {
              setBotName("");
              setBotIndustry("");
              setBotGreeting("");
              setBotContext("");
              setBotPersonality("gentle");
              setBotLanguage("en");
              setBotProvider(providers[0] ? providers[0].id : "azure-openai");
              setBotNote("");
            }}
          >
            Cancel
          </button>
          <button className={"inline-flex items-center gap-2 rounded-lg bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!botDirty || action.busy !== ""}>
            {action.busy === "create-bot" && <BusySpinner onDark />}
            {action.busy === "create-bot" ? t.knowledgeSaving : "Create chatbot"}
            {action.busy === "create-bot" && <SavingDots />}
          </button>
        </div>
        {action.busy === "create-bot" && <BusyLine label={t.knowledgeSaving} />}
        {botNote && <p className="text-sm text-teal-200">Created {botNote}.</p>}
        {agents.length > 0 && (
          <ul className="space-y-2 text-sm">
            {agents.map((agent) => (
              <li key={agent.id} className="rounded-lg border border-slate-800 bg-[#101828] px-3 py-2">
                <div className="font-medium text-slate-100">{agent.name}</div>
                <div className="text-slate-400">{agent.personalityLabel || agent.personality} · {agent.language} · {agent.llmProvider}{agent.industry ? " · " + agent.industry : ""}</div>
              </li>
            ))}
          </ul>
        )}
      </form>
      <div className="grid items-start gap-4 lg:grid-cols-2">
        <form onSubmit={save} className="space-y-3 rounded-xl border border-slate-800 bg-[#0c1222] p-4">
          <label className="block text-sm text-slate-300">{t.persona}</label>
          <textarea className="h-28 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" value={child.persona || ""} onChange={(e) => setChild({ ...child, persona: e.target.value })} />
          <h2 className="text-sm font-medium text-slate-100">{t.skills}</h2>
          <div className="grid gap-2 sm:grid-cols-2">
            {skills.map(([key, label]) => (
              <label key={key} className="flex items-center gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-sm">
                <input type="checkbox" checked={!!child[key]} onChange={(e) => setChild({ ...child, [key]: e.target.checked })} />
                {label}
              </label>
            ))}
          </div>
          <h2 className="text-sm font-medium text-slate-100">{t.spoken}</h2>
          {([
            ["voiceCold", t.voiceCold],
            ["voicePostTreatment", t.voicePost],
            ["voiceWinBack", t.voiceWin]
          ] as const).map(([key, label]) => (
            <label key={key} className="flex items-center gap-2 rounded-lg border border-slate-800 bg-[#101828] px-3 py-2 text-sm">
              <input type="checkbox" checked={!!child[key]} onChange={(e) => setChild({ ...child, [key]: e.target.checked })} />
              {label}
            </label>
          ))}
          <div className="flex flex-wrap gap-2">
            <button className={"inline-flex items-center gap-2 rounded-lg bg-teal-600 px-4 py-2 disabled:opacity-70 " + hoverTeal} type="submit" disabled={!personaDirty || action.busy !== ""}>
              {action.busy === "save" && <BusySpinner onDark />}
              {action.busy === "save" ? t.knowledgeSaving : t.save}
              {action.busy === "save" && <SavingDots />}
            </button>
            <button
              className={"inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-[#101828] px-4 py-2 disabled:opacity-70 " + hoverSlate}
              type="button"
              disabled={action.busy !== ""}
              onClick={async () => {
                if (!action.start("call")) return;
                setError("");
                try {
                  const body = await api("/api/voice/" + company + "/call", { method: "POST" });
                  setCallNote(body.sent ? "" : t.noVoiceKey);
                } catch (err) {
                  setError(err instanceof Error ? err.message : String(err));
                } finally {
                  action.finish();
                }
              }}
            >
              {action.busy === "call" && <BusySpinner onDark />}
              {action.busy === "call" ? t.actionWorking : t.placeCall}
              {action.busy === "call" && <SavingDots />}
            </button>
          </div>
          {(action.busy === "save" || action.busy === "call") && <BusyLine label={action.busy === "save" ? t.knowledgeSaving : t.actionWorking} />}
          {callNote && <p className="text-sm text-amber-200">{callNote}</p>}
        </form>
        <form
          className="space-y-3 rounded-xl border border-slate-800 bg-[#0c1222] p-4"
          onSubmit={async (event) => {
            event.preventDefault();
            if (!questionDirty) return;
            if (!action.start("ask")) return;
            setError("");
            try {
              const body = await api("/api/ask", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ tenantCode: company, waUser: "60110001111", question })
              });
              setAnswer((body.emotion ? "[" + body.emotion + "] " : "") + (body.answer || ""));
            } catch (err) {
              setError(err instanceof Error ? err.message : String(err));
            } finally {
              action.finish();
            }
          }}
        >
          <h2 className="text-base font-medium text-white">{t.ask}</h2>
          <textarea className="h-28 w-full rounded-lg border border-slate-800 bg-[#101828] p-2" placeholder={t.question} value={question} onChange={(e) => setQuestion(e.target.value)} />
          <button className={"inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-[#101828] px-4 py-2 text-sm disabled:opacity-70 " + hoverSlate} type="submit" disabled={!questionDirty || action.busy !== ""}>
            {action.busy === "ask" && <BusySpinner onDark />}
            {action.busy === "ask" ? t.actionWorking : t.send}
            {action.busy === "ask" && <SavingDots />}
          </button>
          {action.busy === "ask" && <BusyLine label={t.actionWorking} />}
          {answer && <p className="rounded-lg border border-slate-800 bg-[#101828] p-3 text-sm">{answer}</p>}
          <label className="block text-sm text-slate-300">{t.upload}</label>
          <input
            type="file"
            accept=".txt"
            disabled={action.busy !== ""}
            onChange={async (event) => {
              const file = event.target.files?.[0];
              if (!file || !action.start("file")) return;
              setError("");
              try {
                const form = new FormData();
                form.set("tenantCode", company);
                form.set("title", file.name);
                form.set("file", file);
                await api("/api/ingest/file", { method: "POST", body: form });
              } catch (err) {
                setError(err instanceof Error ? err.message : String(err));
              } finally {
                action.finish();
              }
            }}
          />
          {action.busy === "file" && <BusyLine label={t.knowledgeSaving} />}
        </form>
      </div>
    </section>
  );
}
