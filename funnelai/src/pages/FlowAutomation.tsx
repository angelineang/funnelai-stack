import { useEffect, useState } from "react";
import { BusySpinner } from "../components/Busy";
import { SkeletonRows } from "../components/Skeleton";
import { api } from "../lib/api";
import { isDirty, submitDisabled } from "../lib/dirty";
import type { Lang } from "../lib/types";

const card = "rounded-2xl border border-slate-800 bg-[#0f1a31] p-5 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]";
const input = "w-full rounded-lg border border-slate-800 bg-[#0b1220] px-3 py-2.5 text-sm text-slate-100 outline-none transition placeholder:text-slate-500 focus:border-[#d8b46a]/60 [color-scheme:dark]";
const goldBtn = "inline-flex items-center gap-2 rounded-full bg-gold-grad px-4 py-2 text-sm font-bold text-[#1a1206] shadow-gold transition hover:brightness-105 disabled:opacity-50";
const ghostBtn = "inline-flex items-center gap-2 rounded-full border border-slate-700 px-3.5 py-1.5 text-xs font-semibold text-slate-200 transition hover:bg-slate-800 disabled:opacity-50";
const label = "mb-1.5 block text-[11px] font-medium uppercase tracking-[0.14em] text-slate-500";

type Step = { type: string; text: string; tag: string };
type FlowForm = {
  id: number | null; name: string; channel: string; keyword: string;
  matchType: string; steps: Step[]; enabled: boolean;
};

const STR: Record<string, Record<string, string>> = {
  en: {
    title: "Chat keyword flows",
    intro: "When a customer chat message (WhatsApp, Messenger or Instagram DM) matches your keyword, the flow runs your steps in order: reply, ask for a booking, hand over to your team, add a tag, or save them as a lead. Comment-to-DM above is for post comments; flows are for chat messages.",
    safeguards: "Safeguards: one run per customer message (no duplicate replies on retries), the same flow will not re-fire for the same customer within a minute, flows never run while your team owns the chat, and a booking step only asks — your team always confirms the slot.",
    newFlow: "New flow", editFlow: "Edit flow",
    noFlows: "No chat flows yet. Create one — e.g. keyword PRICE → reply with your price list, then tag price-lead.",
    flows: "Flows", on: "On", off: "Off", edit: "Edit", del: "Delete",
    deleteAsk: "Delete this flow? Past runs stay in history.",
    confirmDelete: "Yes, delete", cancel: "Cancel", save: "Save flow", saving: "Working…",
    name: "Flow name", nameHint: "e.g. Price list flow",
    trigger: "Trigger — customer message",
    channel: "Channel", anyChannel: "Any channel", whatsapp: "WhatsApp", facebook: "Messenger", instagram: "Instagram DM",
    keyword: "Keyword", keywordHint: "e.g. PRICE",
    matchType: "Match", contains: "Contains keyword", exact: "Exact message only", startsWith: "Starts with keyword",
    steps: "Steps (run top to bottom)", addStep: "Add step",
    stepReply: "Send reply", stepBooking: "Ask for booking", stepHandover: "Hand over to team",
    stepTag: "Add CRM tag", stepLead: "Save as CRM lead",
    replyHint: "e.g. Hi {name}, here is our price list…  ({name} = customer first name, {keyword})",
    bookingHint: "Optional custom message. Leave empty for the standard ask — your team confirms the slot, the bot never promises one.",
    handoverHint: "Chat is handed to your team and the flow stops here. Later steps do not run.",
    tagHint: "e.g. price-lead",
    leadHint: "Keeps this customer in CRM leads with the flow noted as the source.",
    moveUp: "Move up", moveDown: "Move down", removeStep: "Remove step",
    startEnabled: "Flow on after saving",
    preview: "Test preview (sample)", previewIntro: "Type a sample customer message. Nothing is sent and history does not change.",
    sampleMsg: "Sample message", sampleHint: "e.g. hi, price please",
    test: "Test", wouldFire: "Would fire", noFire: "No flow would fire",
    matched: "matched", notMatched: "no match", flowOff: "flow off",
    sampleReply: "Sample reply",
    history: "Recent flow runs", historyEmpty: "No flow runs yet. When a customer message matches, it will appear here.",
    statusCompleted: "completed", statusHandover: "handed over", statusFailed: "failed",
    loading: "Loading flows…", loadFailed: "Flows failed to load", keywordCol: "keyword"
  },
  ms: {
    title: "Aliran kata kunci sembang",
    intro: "Apabila mesej sembang pelanggan (WhatsApp, Messenger atau DM Instagram) sepadan dengan kata kunci anda, aliran menjalankan langkah anda mengikut urutan: balas, tanya tempahan, serah kepada pasukan, tambah tag, atau simpan sebagai prospek. Komen-ke-DM di atas untuk komen siaran; aliran untuk mesej sembang.",
    safeguards: "Perlindungan: satu larian setiap mesej pelanggan (tiada balasan pendua), aliran sama tidak tercetus semula untuk pelanggan sama dalam seminit, aliran tidak berjalan semasa pasukan anda mengendalikan sembang, dan langkah tempahan hanya bertanya — pasukan anda sentiasa mengesahkan slot.",
    newFlow: "Aliran baharu", editFlow: "Edit aliran",
    noFlows: "Belum ada aliran sembang. Cipta satu — cth. kata kunci PRICE → balas senarai harga, kemudian tag price-lead.",
    flows: "Aliran", on: "Aktif", off: "Mati", edit: "Edit", del: "Padam",
    deleteAsk: "Padam aliran ini? Larian lepas kekal dalam sejarah.",
    confirmDelete: "Ya, padam", cancel: "Batal", save: "Simpan aliran", saving: "Sedang proses…",
    name: "Nama aliran", nameHint: "cth. Aliran senarai harga",
    trigger: "Pencetus — mesej pelanggan",
    channel: "Saluran", anyChannel: "Mana-mana saluran", whatsapp: "WhatsApp", facebook: "Messenger", instagram: "DM Instagram",
    keyword: "Kata kunci", keywordHint: "cth. PRICE",
    matchType: "Padanan", contains: "Mengandungi kata kunci", exact: "Mesej tepat sahaja", startsWith: "Bermula dengan kata kunci",
    steps: "Langkah (berjalan atas ke bawah)", addStep: "Tambah langkah",
    stepReply: "Hantar balasan", stepBooking: "Tanya tempahan", stepHandover: "Serah kepada pasukan",
    stepTag: "Tambah tag CRM", stepLead: "Simpan sebagai prospek CRM",
    replyHint: "cth. Hai {name}, ini senarai harga kami…  ({name} = nama pertama pelanggan, {keyword})",
    bookingHint: "Mesej tersuai pilihan. Kosongkan untuk soalan standard — pasukan anda mengesahkan slot, bot tidak pernah menjanjikannya.",
    handoverHint: "Sembang diserah kepada pasukan anda dan aliran berhenti di sini. Langkah selepasnya tidak berjalan.",
    tagHint: "cth. price-lead",
    leadHint: "Menyimpan pelanggan ini dalam prospek CRM dengan aliran dicatat sebagai sumber.",
    moveUp: "Naik", moveDown: "Turun", removeStep: "Buang langkah",
    startEnabled: "Aliran aktif selepas simpan",
    preview: "Pratonton ujian (sampel)", previewIntro: "Taip mesej pelanggan sampel. Tiada apa dihantar dan sejarah tidak berubah.",
    sampleMsg: "Mesej sampel", sampleHint: "cth. hai, harga please",
    test: "Uji", wouldFire: "Akan tercetus", noFire: "Tiada aliran akan tercetus",
    matched: "sepadan", notMatched: "tidak sepadan", flowOff: "aliran mati",
    sampleReply: "Balasan sampel",
    history: "Larian aliran terkini", historyEmpty: "Belum ada larian aliran. Apabila mesej pelanggan sepadan, ia akan muncul di sini.",
    statusCompleted: "selesai", statusHandover: "diserahkan", statusFailed: "gagal",
    loading: "Memuatkan aliran…", loadFailed: "Aliran gagal dimuatkan", keywordCol: "kata kunci"
  },
  zh: {
    title: "聊天关键词流程",
    intro: "当客户聊天消息（WhatsApp、Messenger 或 Instagram 私信）匹配你的关键词时，流程会按顺序执行你的步骤：回复、询问预约、转交团队、添加标签，或保存为线索。上面的评论转私信用于帖子评论；流程用于聊天消息。",
    safeguards: "安全保护：每条客户消息只运行一次（重试不会重复回复）、同一流程一分钟内不会对同一客户重复触发、团队接管聊天时流程不运行，预约步骤只会询问——时段永远由你的团队确认。",
    newFlow: "新建流程", editFlow: "编辑流程",
    noFlows: "还没有聊天流程。创建一个吧——例如关键词 PRICE → 回复价目表，然后打上 price-lead 标签。",
    flows: "流程", on: "开启", off: "关闭", edit: "编辑", del: "删除",
    deleteAsk: "删除这个流程？过去的运行记录会保留在历史中。",
    confirmDelete: "是，删除", cancel: "取消", save: "保存流程", saving: "处理中…",
    name: "流程名称", nameHint: "例如 价目表流程",
    trigger: "触发 — 客户消息",
    channel: "渠道", anyChannel: "任意渠道", whatsapp: "WhatsApp", facebook: "Messenger", instagram: "Instagram 私信",
    keyword: "关键词", keywordHint: "例如 PRICE",
    matchType: "匹配", contains: "包含关键词", exact: "仅完全一致的消息", startsWith: "以关键词开头",
    steps: "步骤（从上到下执行）", addStep: "添加步骤",
    stepReply: "发送回复", stepBooking: "询问预约", stepHandover: "转交团队",
    stepTag: "添加 CRM 标签", stepLead: "保存为 CRM 线索",
    replyHint: "例如 你好 {name}，这是我们的价目表…（{name} = 客户名字，{keyword}）",
    bookingHint: "可选的自定义消息。留空则使用标准询问——时段由你的团队确认，机器人永远不会承诺时段。",
    handoverHint: "聊天转交你的团队，流程在此停止。后续步骤不会执行。",
    tagHint: "例如 price-lead",
    leadHint: "把这位客户保存在 CRM 线索中，并记录流程为来源。",
    moveUp: "上移", moveDown: "下移", removeStep: "移除步骤",
    startEnabled: "保存后开启流程",
    preview: "测试预览（样本）", previewIntro: "输入一条样本客户消息。不会发送任何内容，历史记录也不会改变。",
    sampleMsg: "样本消息", sampleHint: "例如 你好，请问价格",
    test: "测试", wouldFire: "会触发", noFire: "没有流程会触发",
    matched: "已匹配", notMatched: "未匹配", flowOff: "流程已关闭",
    sampleReply: "样本回复",
    history: "最近的流程运行", historyEmpty: "还没有流程运行记录。客户消息匹配时会出现在这里。",
    statusCompleted: "已完成", statusHandover: "已转交", statusFailed: "失败",
    loading: "正在加载流程…", loadFailed: "流程加载失败", keywordCol: "关键词"
  }
};

const STEP_TYPES = ["REPLY", "ASK_BOOKING", "HANDOVER", "TAG", "CREATE_LEAD"];

function emptyForm(): FlowForm {
  return {
    id: null, name: "", channel: "ANY", keyword: "", matchType: "CONTAINS",
    steps: [{ type: "REPLY", text: "", tag: "" }], enabled: true
  };
}

export function FlowAutomation({ company, lang }: { company: string; lang: Lang }) {
  const s = STR[lang] || STR.en;
  const [data, setData] = useState<any>(null);
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState("");
  const [form, setForm] = useState<FlowForm | null>(null);
  const [formSaved, setFormSaved] = useState<FlowForm | null>(null);
  const [formError, setFormError] = useState("");
  const [deleteId, setDeleteId] = useState<number | null>(null);
  const [simChannel, setSimChannel] = useState("whatsapp");
  const [simText, setSimText] = useState("");
  const [simResult, setSimResult] = useState<any>(null);

  async function load() {
    try {
      const body = await api("/api/social/" + company + "/automation/flows");
      setData(body);
      setError("");
    } catch (err) {
      setError(err instanceof Error ? err.message : s.loadFailed);
    } finally {
      setInitialLoading(false);
    }
  }
  useEffect(() => { load(); }, [company]);
  useEffect(() => {
    if (!form) return;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setForm(null); };
    window.addEventListener("keydown", onKey);
    return () => { document.body.style.overflow = prevOverflow; window.removeEventListener("keydown", onKey); };
  }, [!!form]);

  const flows: any[] = data?.flows || [];
  const runs: any[] = data?.flowRuns || [];

  function stepLabel(type: string) {
    if (type === "REPLY") return s.stepReply;
    if (type === "ASK_BOOKING") return s.stepBooking;
    if (type === "HANDOVER") return s.stepHandover;
    if (type === "TAG") return s.stepTag;
    return s.stepLead;
  }
  function channelLabel(channel: string) {
    if (channel === "WHATSAPP") return s.whatsapp;
    if (channel === "FACEBOOK") return s.facebook;
    if (channel === "INSTAGRAM") return s.instagram;
    return s.anyChannel;
  }
  function statusLabel(status: string) {
    if (status === "STOPPED_HANDOVER") return s.statusHandover;
    if (status === "FAILED") return s.statusFailed;
    return s.statusCompleted;
  }

  function openCreate() {
    setForm(emptyForm());
    setFormSaved(emptyForm());
    setFormError("");
  }
  function openEdit(flow: any) {
    const next: FlowForm = {
      id: Number(flow.id), name: flow.name || "", channel: flow.channel || "ANY",
      keyword: flow.keyword || "", matchType: flow.matchType || "CONTAINS",
      steps: (flow.steps || []).map((step: any) => ({
        type: step.type || "REPLY", text: step.text || "", tag: step.tag || ""
      })),
      enabled: flow.enabled !== false
    };
    if (!next.steps.length) next.steps = [{ type: "REPLY", text: "", tag: "" }];
    setForm(next);
    setFormSaved(JSON.parse(JSON.stringify(next)));
    setFormError("");
  }

  function setStep(index: number, patch: Partial<Step>) {
    if (!form) return;
    const steps = form.steps.map((step, i) => (i === index ? { ...step, ...patch } : step));
    setForm({ ...form, steps });
  }
  function moveStep(index: number, delta: number) {
    if (!form) return;
    const target = index + delta;
    if (target < 0 || target >= form.steps.length) return;
    const steps = [...form.steps];
    const [moved] = steps.splice(index, 1);
    steps.splice(target, 0, moved);
    setForm({ ...form, steps });
  }

  const formValid = !!form && !!form.name.trim() && !!form.keyword.trim() && form.steps.length > 0
    && form.steps.every((step) =>
      (step.type !== "REPLY" || !!step.text.trim()) && (step.type !== "TAG" || !!step.tag.trim()));

  async function saveFlow(event: React.FormEvent) {
    event.preventDefault();
    if (!form || busy) return;
    setBusy("save");
    setFormError("");
    try {
      const payload = {
        name: form.name, channel: form.channel, keyword: form.keyword,
        matchType: form.matchType, enabled: form.enabled,
        steps: form.steps.map((step) => ({ type: step.type, text: step.text, tag: step.tag }))
      };
      if (form.id == null) {
        await api("/api/social/" + company + "/automation/flows", {
          method: "POST", headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload)
        });
      } else {
        await api("/api/social/" + company + "/automation/flows/" + form.id, {
          method: "PUT", headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload)
        });
      }
      setForm(null);
      await load();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : s.loadFailed);
    } finally {
      setBusy("");
    }
  }

  async function toggleFlow(flow: any) {
    if (busy) return;
    setBusy("toggle-" + flow.id);
    try {
      await api("/api/social/" + company + "/automation/flows/" + flow.id + "/enabled", {
        method: "PUT", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ enabled: !(flow.enabled !== false) })
      });
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : s.loadFailed);
    } finally {
      setBusy("");
    }
  }

  async function deleteFlow(flowId: number) {
    if (busy) return;
    setBusy("delete");
    try {
      await api("/api/social/" + company + "/automation/flows/" + flowId, { method: "DELETE" });
      setDeleteId(null);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : s.loadFailed);
    } finally {
      setBusy("");
    }
  }

  async function simulate() {
    if (busy || !simText.trim()) return;
    setBusy("simulate");
    try {
      const body = await api("/api/social/" + company + "/automation/flows/simulate", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text: simText, channel: simChannel })
      });
      setSimResult(body);
    } catch (err) {
      setError(err instanceof Error ? err.message : s.loadFailed);
    } finally {
      setBusy("");
    }
  }

  const connector = (
    <div className="flex justify-center" aria-hidden="true">
      <div className="h-5 w-px bg-[rgba(216,180,106,.45)]" />
    </div>
  );

  return (
    <section className={card}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="text-base font-medium text-slate-100">{s.title}</h2>
          <p className="mt-1 max-w-3xl text-sm leading-6 text-slate-400">{s.intro}</p>
          <p className="mt-2 max-w-3xl text-xs leading-5 text-slate-500">{s.safeguards}</p>
        </div>
        <button type="button" className={goldBtn} onClick={openCreate}>{s.newFlow}</button>
      </div>

      {error && <p className="mt-3 text-sm text-red-300">{error}</p>}

      {initialLoading && !data ? (
        <SkeletonRows count={3} className="mt-4" />
      ) : flows.length === 0 ? (
        <p className="mt-4 text-sm text-slate-400">{s.noFlows}</p>
      ) : (
        <div className="mt-4 space-y-3">
          {flows.map((flow) => (
            <div key={flow.id} className="rounded-xl border border-slate-800 bg-[#0b1426] px-4 py-3">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-medium text-slate-100">{flow.name}</span>
                <span className={"rounded-full px-2 py-0.5 text-[11px] font-bold "
                  + (flow.enabled !== false ? "bg-emerald-500/15 text-emerald-300" : "bg-slate-700/40 text-slate-400")}>
                  {flow.enabled !== false ? s.on : s.off}
                </span>
                <span className="text-xs text-slate-500">
                  {channelLabel(flow.channel)} · {s.keywordCol} “{flow.keyword}”
                </span>
                <span className="ml-auto flex flex-wrap gap-2">
                  <button type="button" className={ghostBtn} disabled={!!busy} onClick={() => toggleFlow(flow)}>
                    {flow.enabled !== false ? s.off : s.on}
                  </button>
                  <button type="button" className={ghostBtn} onClick={() => openEdit(flow)}>{s.edit}</button>
                  {deleteId === Number(flow.id) ? (
                    <>
                      <span className="self-center text-xs text-red-300">{s.deleteAsk}</span>
                      <button type="button" className={ghostBtn} disabled={!!busy}
                        onClick={() => deleteFlow(Number(flow.id))}>{s.confirmDelete}</button>
                      <button type="button" className={ghostBtn} onClick={() => setDeleteId(null)}>{s.cancel}</button>
                    </>
                  ) : (
                    <button type="button" className={ghostBtn} onClick={() => setDeleteId(Number(flow.id))}>{s.del}</button>
                  )}
                </span>
              </div>
              <div className="mt-2 flex flex-wrap items-center gap-1.5 text-xs text-slate-400">
                <span className="rounded-full border border-[rgba(216,180,106,.4)] px-2 py-0.5 text-[#f1dba4]">{flow.keyword}</span>
                {(flow.steps || []).map((step: any, i: number) => (
                  <span key={i} className="flex items-center gap-1.5">
                    <span aria-hidden="true" className="text-slate-600">→</span>
                    <span className="rounded-full border border-slate-700 px-2 py-0.5">
                      {stepLabel(step.type)}{step.type === "TAG" && step.tag ? ": " + step.tag : ""}
                    </span>
                  </span>
                ))}
              </div>
            </div>
          ))}
        </div>
      )}

      {form && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm" role="dialog" aria-modal="true"
          aria-label={form.id == null ? s.newFlow : s.editFlow} onClick={() => setForm(null)}>
        <form onSubmit={saveFlow} onClick={(e) => e.stopPropagation()}
          className="max-h-[92dvh] w-full max-w-3xl overflow-y-auto overscroll-contain rounded-2xl border border-[rgba(216,180,106,.3)] bg-[#0b1426] p-4 shadow-2xl sm:p-5">
          <div className="flex items-start justify-between gap-3">
            <h3 className="text-sm font-medium text-slate-100">{form.id == null ? s.newFlow : s.editFlow}</h3>
            <button type="button" aria-label={s.cancel} onClick={() => setForm(null)}
              className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full border border-slate-700 text-slate-300 hover:text-white">✕</button>
          </div>
          <label className="mt-3 block max-w-md">
            <span className={label}>{s.name}</span>
            <input className={input} value={form.name} placeholder={s.nameHint}
              onChange={(e) => setForm({ ...form, name: e.target.value })} />
          </label>

          <div className="mt-4">
            <div className="rounded-xl border border-[rgba(216,180,106,.45)] bg-[#0f1a31] p-4">
              <div className="text-[11px] font-medium uppercase tracking-[0.14em] text-[#f1dba4]">{s.trigger}</div>
              <div className="mt-3 grid gap-3 sm:grid-cols-3">
                <label className="block">
                  <span className={label}>{s.channel}</span>
                  <select className={input} value={form.channel}
                    onChange={(e) => setForm({ ...form, channel: e.target.value })}>
                    <option value="ANY">{s.anyChannel}</option>
                    <option value="WHATSAPP">{s.whatsapp}</option>
                    <option value="FACEBOOK">{s.facebook}</option>
                    <option value="INSTAGRAM">{s.instagram}</option>
                  </select>
                </label>
                <label className="block">
                  <span className={label}>{s.keyword}</span>
                  <input className={input} value={form.keyword} placeholder={s.keywordHint}
                    onChange={(e) => setForm({ ...form, keyword: e.target.value })} />
                </label>
                <label className="block">
                  <span className={label}>{s.matchType}</span>
                  <select className={input} value={form.matchType}
                    onChange={(e) => setForm({ ...form, matchType: e.target.value })}>
                    <option value="CONTAINS">{s.contains}</option>
                    <option value="EXACT">{s.exact}</option>
                    <option value="STARTS_WITH">{s.startsWith}</option>
                  </select>
                </label>
              </div>
            </div>

            <div className="mt-1 text-[11px] font-medium uppercase tracking-[0.14em] text-slate-500">{s.steps}</div>
            {form.steps.map((step, index) => (
              <div key={index}>
                {connector}
                <div className="rounded-xl border border-slate-700 bg-[#0f1a31] p-4">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="flex h-6 w-6 items-center justify-center rounded-full bg-gold-grad text-xs font-bold text-[#1a1206]">
                      {index + 1}
                    </span>
                    <select className={input + " w-auto"} value={step.type} aria-label={s.steps}
                      onChange={(e) => setStep(index, { type: e.target.value })}>
                      {STEP_TYPES.map((type) => (
                        <option key={type} value={type}>{stepLabel(type)}</option>
                      ))}
                    </select>
                    <span className="ml-auto flex gap-1.5">
                      <button type="button" className={ghostBtn} disabled={index === 0}
                        onClick={() => moveStep(index, -1)}>{s.moveUp}</button>
                      <button type="button" className={ghostBtn} disabled={index === form.steps.length - 1}
                        onClick={() => moveStep(index, 1)}>{s.moveDown}</button>
                      <button type="button" className={ghostBtn} disabled={form.steps.length <= 1}
                        onClick={() => setForm({ ...form, steps: form.steps.filter((_, i) => i !== index) })}>
                        {s.removeStep}
                      </button>
                    </span>
                  </div>
                  {step.type === "REPLY" && (
                    <textarea className={input + " mt-3 min-h-[4.5rem] resize-y"} value={step.text}
                      placeholder={s.replyHint}
                      onChange={(e) => setStep(index, { text: e.target.value })} />
                  )}
                  {step.type === "ASK_BOOKING" && (
                    <>
                      <textarea className={input + " mt-3 min-h-[3.5rem] resize-y"} value={step.text}
                        placeholder={s.bookingHint}
                        onChange={(e) => setStep(index, { text: e.target.value })} />
                      <p className="mt-1.5 text-xs text-slate-500">{s.bookingHint}</p>
                    </>
                  )}
                  {step.type === "TAG" && (
                    <input className={input + " mt-3 max-w-xs"} value={step.tag} placeholder={s.tagHint}
                      onChange={(e) => setStep(index, { tag: e.target.value })} />
                  )}
                  {step.type === "HANDOVER" && (
                    <p className="mt-2 text-xs text-slate-400">{s.handoverHint}</p>
                  )}
                  {step.type === "CREATE_LEAD" && (
                    <p className="mt-2 text-xs text-slate-400">{s.leadHint}</p>
                  )}
                </div>
              </div>
            ))}
            {connector}
            <div className="flex justify-center">
              <button type="button" className={ghostBtn} disabled={form.steps.length >= 10}
                onClick={() => setForm({ ...form, steps: [...form.steps, { type: "REPLY", text: "", tag: "" }] })}>
                + {s.addStep}
              </button>
            </div>
          </div>

          <label className="mt-4 flex items-center gap-2 text-sm text-slate-300">
            <input type="checkbox" checked={form.enabled}
              onChange={(e) => setForm({ ...form, enabled: e.target.checked })} />
            {s.startEnabled}
          </label>
          {formError && <p className="mt-3 text-sm text-red-300">{formError}</p>}
          <div className="mt-5 flex flex-wrap justify-end gap-2">
            <button type="button" className={ghostBtn} onClick={() => setForm(null)}>{s.cancel}</button>
            <button type="submit" className={goldBtn}
              disabled={submitDisabled({ busy: busy === "save", dirty: isDirty(formSaved, form), valid: formValid })}>
              {busy === "save" && <BusySpinner onDark />}
              {busy === "save" ? s.saving : s.save}
            </button>
          </div>
        </form>
        </div>
      )}

      <div className="mt-6 rounded-xl border border-slate-800 bg-[#0b1426] p-4">
        <h3 className="text-sm font-medium text-slate-100">{s.preview}</h3>
        <p className="mt-1 text-xs text-slate-500">{s.previewIntro}</p>
        <div className="mt-3 flex flex-wrap gap-2">
          <select className={input + " w-auto"} value={simChannel} aria-label={s.channel}
            onChange={(e) => setSimChannel(e.target.value)}>
            <option value="whatsapp">{s.whatsapp}</option>
            <option value="facebook">{s.facebook}</option>
            <option value="instagram">{s.instagram}</option>
          </select>
          <input className={input + " min-w-[12rem] flex-1"} value={simText} placeholder={s.sampleHint}
            aria-label={s.sampleMsg}
            onChange={(e) => setSimText(e.target.value)} />
          <button type="button" className={goldBtn} disabled={!!busy || !simText.trim()} onClick={simulate}>
            {busy === "simulate" && <BusySpinner onDark />}
            {s.test}
          </button>
        </div>
        {simResult && (
          <div className="mt-3 text-sm">
            <p className={simResult.wouldFire ? "text-emerald-300" : "text-slate-400"}>
              {simResult.wouldFire ? s.wouldFire : s.noFire}
            </p>
            {(simResult.results || []).map((row: any) => (
              <p key={row.flowId} className="mt-1 text-xs text-slate-400">
                {row.flowName}: {!row.enabled ? s.flowOff : row.matched ? s.matched : s.notMatched}
                {row.previewReply && (
                  <span className="mt-1 block whitespace-pre-wrap rounded-lg border border-slate-800 bg-[#0f1a31] px-3 py-2 text-sm text-slate-100">
                    <span className="text-xs text-slate-500">{s.sampleReply}: </span>{row.previewReply}
                  </span>
                )}
              </p>
            ))}
          </div>
        )}
      </div>

      <div className="mt-6">
        <h3 className="text-sm font-medium text-slate-100">{s.history}</h3>
        {runs.length === 0 ? (
          <p className="mt-2 text-sm text-slate-400">{s.historyEmpty}</p>
        ) : (
          <div className="mt-2 space-y-2">
            {runs.map((run) => (
              <div key={run.id} className="rounded-xl border border-slate-800 bg-[#0b1426] px-4 py-2.5 text-sm">
                <span className="font-medium text-slate-100">{run.flowName}</span>
                <span className="ml-2 text-xs text-slate-500">
                  {run.channel || ""} · {s.keywordCol} “{run.matchedKeyword}” · {statusLabel(run.status)}
                  {run.createdAt ? " · " + String(run.createdAt).replace("T", " ").slice(0, 16) : ""}
                </span>
                {run.messageText && (
                  <p className="mt-0.5 truncate text-xs text-slate-400">“{run.messageText}”</p>
                )}
                {run.actionsSummary && (
                  <p className="mt-0.5 text-xs text-slate-500">{run.actionsSummary}</p>
                )}
                {run.errorMessage && <p className="mt-0.5 text-xs text-red-300">{run.errorMessage}</p>}
              </div>
            ))}
          </div>
        )}
      </div>
    </section>
  );
}
