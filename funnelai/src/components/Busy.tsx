export function BusySpinner({ onDark }: { onDark?: boolean }) {
  return (
    <span
      className={`h-3.5 w-3.5 shrink-0 animate-spin rounded-full border-2 border-t-transparent ${onDark ? "border-slate-100" : "border-slate-950"}`}
      aria-hidden="true"
    />
  );
}

export function BusyLine({ label }: { label: string }) {
  return (
    <div className="mt-3 flex items-center gap-2 rounded-2xl border border-[rgba(216,180,106,.35)] bg-[rgba(216,180,106,.1)] px-3 py-2 text-sm text-[#f1dba4]" role="status">
      <span className="h-4 w-4 shrink-0 animate-spin rounded-full border-2 border-[#f1dba4] border-t-transparent" aria-hidden="true" />
      <span>{label}<SavingDots /></span>
    </div>
  );
}

export function SavingDots() {
  return (
    <span className="inline-flex w-4" aria-hidden="true">
      <span className="animate-bounce [animation-delay:0ms]">.</span>
      <span className="animate-bounce [animation-delay:150ms]">.</span>
      <span className="animate-bounce [animation-delay:300ms]">.</span>
    </span>
  );
}

/** Bot-side typing bubble (dark speech bubble + bouncing dots) while an answer is pending. */
export function AwaitingBotBubble({ label }: { label?: string }) {
  return (
    <div className="flex items-end justify-end gap-2" role="status" aria-live="polite" aria-label={label || "Bot is typing"}>
      <div
        className="relative inline-flex h-10 min-w-[3.25rem] items-center justify-center rounded-2xl rounded-br-md border border-[rgba(216,180,106,.3)] bg-[#16233f] px-3 shadow-card"
        title={label || "Bot is typing"}
      >
        <span className="flex items-end gap-1.5" aria-hidden="true">
          <span className="h-2 w-2 animate-bounce rounded-full bg-[#d8b46a] [animation-delay:0ms]" />
          <span className="h-2 w-2 animate-bounce rounded-full bg-[#d8b46a] [animation-delay:150ms]" />
          <span className="h-2 w-2 animate-bounce rounded-full bg-[#d8b46a] [animation-delay:300ms]" />
        </span>
      </div>
      <span aria-hidden="true" className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-gold-grad text-[10px] font-bold text-[#1a1206] shadow-gold">A</span>
    </div>
  );
}
