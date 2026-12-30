import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { SkeletonRows } from "./Skeleton";

const goldBtn = "rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold hover:brightness-105 disabled:opacity-60";
const ghostBtn = "rounded-full border border-slate-600 px-3 py-1.5 text-xs text-slate-100 disabled:opacity-60";
const card = "rounded-[16px] border border-[rgba(216,180,106,.25)] bg-[rgba(6,11,22,.55)] p-4";

export function Waveform({ bars = 26, tone = "#c9a227" }: { bars?: number; tone?: string }) {
  return (
    <span className="flex items-center gap-[2px]" aria-hidden="true">
      {Array.from({ length: bars }).map((_, i) => (
        <span key={i} className="w-[3px] rounded-full" style={{ height: 6 + Math.abs(Math.sin(i * 1.7)) * 18, background: tone }} />
      ))}
    </span>
  );
}

export function VoiceBubble({ company, chatId, side, transcript, detectedLanguage, channelLabel }: {
  company: string; chatId: number | null; side: "question" | "answer";
  transcript?: string; detectedLanguage?: string; channelLabel?: string;
}) {
  const [playing, setPlaying] = useState(false);
  const [lang, setLang] = useState("EN");
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [src, setSrc] = useState("");
  const [loadingAudio, setLoadingAudio] = useState(false);

  async function toggle() {
    if (!chatId) return;
    if (playing && audioRef.current) { audioRef.current.pause(); setPlaying(false); return; }
    if (!src) {
      setLoadingAudio(true);
      const token = sessionStorage.getItem("token") || localStorage.getItem("token") || "";
      let res: Response;
      try {
        res = await fetch("/api/inbox/" + company + "/media/" + chatId + "?side=" + side, {
          headers: token ? { Authorization: "Bearer " + token } : {}
        });
      } finally {
        setLoadingAudio(false);
      }
      if (!res.ok) return;
      const url = URL.createObjectURL(await res.blob());
      setSrc(url);
      const audio = new Audio(url);
      audioRef.current = audio;
      audio.onended = () => setPlaying(false);
      await audio.play();
      setPlaying(true);
      return;
    }
    if (!audioRef.current) audioRef.current = new Audio(src);
    audioRef.current.onended = () => setPlaying(false);
    await audioRef.current.play();
    setPlaying(true);
  }

  return (
    <div className="mb-2">
      <div className="flex items-center gap-3">
        <button type="button" aria-label="Play voice note" onClick={toggle} disabled={loadingAudio} aria-busy={loadingAudio}
          className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-gold-grad text-[#1a1206] shadow-gold disabled:opacity-60">
          {loadingAudio ? <span className="h-4 w-4 animate-spin rounded-full border-2 border-[#1a1206] border-t-transparent" aria-hidden="true" /> : playing ? "❚❚" : "▶"}
        </button>
        <span className={loadingAudio ? "animate-pulse" : ""}><Waveform /></span>
        <span className="font-mono text-[11px] opacity-80">{channelLabel || "Voice note"}</span>
      </div>
      <div className="mt-2 flex flex-wrap gap-1.5">
        {["EN", "BM", "中文"].map((l) => (
          <button key={l} type="button" onClick={() => setLang(l)}
            className={"rounded-full border px-2.5 py-1 text-[11px] font-semibold " + (lang === l
              ? "border-[rgba(216,180,106,.8)] bg-[rgba(216,180,106,.2)]"
              : "border-slate-600 opacity-70")}>
            Transcript · {l}
          </button>
        ))}
      </div>
      {transcript && <p className="mt-2 text-sm">“{transcript}”</p>}
      {detectedLanguage && <p className="mt-1 text-[11px] opacity-70">Detected language: {detectedLanguage}</p>}
    </div>
  );
}

export function StaffVoiceComposer({ company, waUser, onSent }: {
  company: string; waUser: string; onSent: () => void;
}) {
  const [recording, setRecording] = useState(false);
  const [seconds, setSeconds] = useState(0);
  const [blob, setBlob] = useState<Blob | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const recorderRef = useRef<any>(null);
  const chunksRef = useRef<Blob[]>([]);
  const timerRef = useRef<number | null>(null);

  async function toggleRecord() {
    setError("");
    if (recording) {
      recorderRef.current?.stop();
      setRecording(false);
      if (timerRef.current) window.clearInterval(timerRef.current);
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const recorder = new (window as any).MediaRecorder(stream);
      chunksRef.current = [];
      recorder.ondataavailable = (e: any) => { if (e.data.size) chunksRef.current.push(e.data); };
      recorder.onstop = () => {
        stream.getTracks().forEach((t: any) => t.stop());
        setBlob(new Blob(chunksRef.current, { type: recorder.mimeType || "audio/webm" }));
      };
      recorderRef.current = recorder;
      setBlob(null); setSeconds(0);
      recorder.start();
      setRecording(true);
      timerRef.current = window.setInterval(() => setSeconds((s) => s + 1), 1000);
    } catch {
      setError("Microphone permission is needed to record a voice reply.");
    }
  }

  async function send() {
    if (!blob) return;
    setBusy(true); setError("");
    try {
      const form = new FormData();
      form.append("waUser", waUser);
      form.append("file", blob, blob.type.includes("mp4") ? "voice.m4a" : "voice.webm");
      const token = sessionStorage.getItem("token") || localStorage.getItem("token") || "";
      const res = await fetch("/api/inbox/" + company + "/reply-voice", {
        method: "POST",
        headers: token ? { Authorization: "Bearer " + token } : {},
        body: form
      });
      if (!res.ok) throw new Error((await res.text()) || "Voice reply failed");
      setBlob(null); setSeconds(0);
      onSent();
    } catch (e: any) {
      setError(e.message || "Voice reply failed");
    } finally { setBusy(false); }
  }

  const mm = Math.floor(seconds / 60);
  const ss = String(seconds % 60).padStart(2, "0");
  return (
    <div className={card}>
      <h3 className="text-sm font-semibold text-slate-100">Staff voice reply composer</h3>
      <p className="mt-1 text-xs text-slate-400">Record in the inbox instead of typing.</p>
      <div className="mt-3 flex flex-wrap items-center gap-3">
        <button type="button" onClick={toggleRecord}
          className="rounded-full border border-rose-500/60 px-4 py-2 text-sm font-semibold text-rose-200">
          {recording ? "■ Stop" : "● Record"}
        </button>
        <span className="font-mono text-sm text-slate-200">{mm}:{ss}</span>
        {(recording || blob) && <Waveform bars={Math.min(24, 4 + seconds * 2)} tone="#fda4af" />}
      </div>
      <div className="mt-3 flex gap-2">
        <button type="button" className={goldBtn} disabled={!blob || busy} onClick={send}>Send voice reply</button>
        <button type="button" className={ghostBtn} disabled={!blob || busy}
          onClick={() => { setBlob(null); setSeconds(0); }}>Discard</button>
      </div>
      <p className="mt-2 text-xs text-slate-400">Sent voice replies also store a transcript, so the conversation stays searchable and the bot can learn from it.</p>
      {error && <p className="mt-2 text-xs text-rose-300">{error}</p>}
    </div>
  );
}

export function BotVoiceSettings({ company }: { company: string }) {
  const [settings, setSettings] = useState<any>(null);
  const [showNotConfigured, setShowNotConfigured] = useState(false);
  const [busy, setBusy] = useState(false);
  const [initialLoading, setInitialLoading] = useState(true);
  const [loadError, setLoadError] = useState("");

  function loadSettings() {
    setLoadError("");
    api("/api/voice-notes/" + company)
      .then(setSettings)
      .catch((err) => { setSettings(null); setLoadError(err instanceof Error ? err.message : String(err)); })
      .finally(() => setInitialLoading(false));
  }

  useEffect(() => {
    setSettings(null);
    setInitialLoading(true);
    loadSettings();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [company]);

  async function save(patch: any) {
    if (!settings || busy) return;
    const next = { ...settings, ...patch };
    setSettings(next); setBusy(true);
    try {
      setSettings(await api("/api/voice-notes/" + company, {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          transcriptionEnabled: next.transcriptionEnabled,
          botVoiceEnabled: next.botVoiceEnabled,
          textFallback: next.textFallback,
          botVoiceLanguage: next.botVoiceLanguage
        })
      }));
    } catch { /* keep optimistic */ } finally { setBusy(false); }
  }

  if (!settings) {
    if (initialLoading) {
      return (
        <div className="space-y-3">
          <div className={card}>
            <h3 className="text-sm font-semibold text-slate-100">Bot voice reply settings</h3>
            <SkeletonRows count={4} className="mt-3" />
          </div>
          <div className={card}>
            <h3 className="text-sm font-semibold text-slate-100">Honest state: transcription not configured</h3>
            <SkeletonRows count={2} className="mt-3" />
          </div>
        </div>
      );
    }
    if (loadError) {
      return (
        <div className={card}>
          <h3 className="text-sm font-semibold text-slate-100">Bot voice reply settings</h3>
          <p className="mt-2 flex flex-wrap items-center gap-3 text-sm text-rose-300">
            <span>{loadError}</span>
            <button type="button" className={ghostBtn} onClick={() => { setInitialLoading(true); loadSettings(); }}>Retry</button>
          </p>
        </div>
      );
    }
    return null;
  }
  const notice = !settings.botVoiceEnabled
    ? "Bot voice OFF: bot always replies in text, even to voice notes. Staff can still send voice replies manually."
    : settings.textFallback
      ? "Bot voice ON: replies to voice notes go back as a short voice note with the same text underneath, so customers in noisy places can still read it."
      : "Bot voice ON: replies to voice notes go back as a short voice note without text — risky if the customer can’t listen; text fallback is recommended.";

  return (
    <div className="space-y-3">
      <div className={card}>
        <h3 className="text-sm font-semibold text-slate-100">Bot voice reply settings</h3>
        <label className="mt-3 flex items-center gap-2 text-sm text-slate-200">
          <input type="checkbox" className="accent-[#d8b46a]" checked={!!settings.botVoiceEnabled}
            onChange={(e) => save({ botVoiceEnabled: e.target.checked })} />
          Bot may reply with a voice note
        </label>
        <label className="mt-2 flex items-center gap-2 text-sm text-slate-200">
          <input type="checkbox" className="accent-[#d8b46a]" checked={!!settings.textFallback}
            onChange={(e) => save({ textFallback: e.target.checked })} />
          Always include text fallback under bot voice
        </label>
        <p className="mt-3 rounded-xl border border-dashed border-[rgba(216,180,106,.4)] px-3 py-2 text-xs text-slate-300">{notice}</p>
        <label className="mt-3 block text-sm text-slate-300">Bot voice language
          <select className="mt-1 w-full rounded border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-slate-100"
            value={settings.botVoiceLanguage || "match"}
            onChange={(e) => save({ botVoiceLanguage: e.target.value })}>
            <option value="match">Match customer language (EN / BM / 中文)</option>
            <option value="en">English only</option>
            <option value="ms">Bahasa Malaysia only</option>
            <option value="zh">中文 only</option>
          </select>
        </label>
      </div>
      <div className={card}>
        <h3 className="text-sm font-semibold text-slate-100">Honest state: transcription not configured</h3>
        <p className="mt-1 text-xs text-slate-400">If a tenant hasn’t enabled transcription, the inbox must say so — never silently drop the voice note.</p>
        <button type="button" className={ghostBtn + " mt-3"} onClick={() => setShowNotConfigured(!showNotConfigured)}>
          {showNotConfigured ? "Hide not-configured state" : "Preview not-configured state"}
        </button>
        {(showNotConfigured || !settings.transcriptionConfigured) && (
          <div className="mt-3 rounded-xl border border-dashed border-rose-500/50 bg-rose-500/10 px-4 py-3 text-sm text-rose-100">
            <p className="font-semibold">🎙 Voice note received — transcription not configured</p>
            <p className="mt-1 text-xs">The bot can’t read this yet. Staff can play it here, or enable transcription in Settings → AI Engine → Voice. The customer gets: “Thanks for your voice note! Our team will listen and reply shortly.”</p>
            <button type="button" className="mt-3 rounded-full bg-[linear-gradient(135deg,#071224,#0b1e3a)] px-4 py-2 text-sm font-semibold text-[#e6c96a]"
              onClick={() => save({ transcriptionEnabled: true })}>
              Enable transcription
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
