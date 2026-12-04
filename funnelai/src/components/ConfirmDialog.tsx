import { useEffect, useRef, useState } from "react";
import { BusySpinner } from "./Busy";
import { hoverSlate, hoverTeal } from "../lib/hover";

export type ConfirmKind = "delete" | "deactivate";

export type ConfirmRequest = {
  kind: ConfirmKind;
  title: string;
  message: string;
  confirmLabel: string;
  run: () => Promise<unknown> | unknown;
};

/** Company deactivate also turns off that company's users. Other tabs keep the row copy. */
export function companyDeactivateMessage(t: Record<string, string>, count: number) {
  if (count > 1) {
    return (t.confirmDeactivateCompanyMany || "This will deactivate {n} companies and every user in those companies.").replace("{n}", String(count));
  }
  return t.confirmDeactivateCompanyOne || "This will deactivate this company and every user in it.";
}

export function confirmCopy(t: Record<string, string>, kind: ConfirmKind, count: number) {
  const many = count > 1;
  if (kind === "delete") {
    return {
      kind,
      title: t.confirmDeleteTitle || "Delete?",
      message: many
        ? (t.confirmDeleteMany || "This will delete {n} rows.").replace("{n}", String(count))
        : (t.confirmDeleteOne || "This will delete this row."),
      confirmLabel: t.usersDelete || "Delete"
    };
  }
  return {
    kind,
    title: t.confirmDeactivateTitle || "Deactivate?",
    message: many
      ? (t.confirmDeactivateMany || "This will deactivate {n} rows.").replace("{n}", String(count))
      : (t.confirmDeactivateOne || "This will deactivate this row."),
    confirmLabel: t.deactivate || "Deactivate"
  };
}

export function useConfirm(cancelLabel: string) {
  const [pending, setPending] = useState<ConfirmRequest | null>(null);
  const [busy, setBusy] = useState(false);
  const lock = useRef(false);
  const pendingRef = useRef<ConfirmRequest | null>(null);

  function ask(next: ConfirmRequest) {
    if (lock.current || pendingRef.current) return;
    pendingRef.current = next;
    setPending(next);
  }

  function cancel() {
    pendingRef.current = null;
    setPending(null);
  }

  async function confirm() {
    const current = pendingRef.current;
    if (!current || lock.current) return;
    lock.current = true;
    setBusy(true);
    try {
      await current.run();
    } finally {
      lock.current = false;
      setBusy(false);
      pendingRef.current = null;
      setPending(null);
    }
  }

  const dialog = pending ? (
    <ConfirmDialog
      kind={pending.kind}
      title={pending.title}
      message={pending.message}
      confirmLabel={pending.confirmLabel}
      cancelLabel={cancelLabel}
      busy={busy}
      onCancel={cancel}
      onConfirm={() => { void confirm(); }}
    />
  ) : null;

  return { ask, dialog, busy };
}

function ConfirmDialog({
  kind,
  title,
  message,
  confirmLabel,
  cancelLabel,
  busy,
  onCancel,
  onConfirm
}: {
  kind: ConfirmKind;
  title: string;
  message: string;
  confirmLabel: string;
  cancelLabel: string;
  busy: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const cancelRef = useRef(onCancel);
  const confirmRef = useRef(onConfirm);
  const busyRef = useRef(busy);
  cancelRef.current = onCancel;
  confirmRef.current = onConfirm;
  busyRef.current = busy;

  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      if (event.key !== "Enter" && event.key !== "Escape") return;
      event.preventDefault();
      event.stopPropagation();
      if (event.key === "Escape") {
        cancelRef.current();
        return;
      }
      if (!busyRef.current) confirmRef.current();
    }
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, []);

  const confirmClass = kind === "delete"
    ? "inline-flex items-center gap-2 rounded-full bg-red-500 px-4 py-2 text-sm font-medium text-white transition-colors enabled:hover:bg-red-400 disabled:opacity-70"
    : "inline-flex items-center gap-2 rounded-full bg-teal-600 px-4 py-2 text-sm font-medium text-white disabled:opacity-70 " + hoverTeal;

  return (
    <div
      className="fixed inset-0 z-[70] flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
      onClick={onCancel}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="confirm-action-title"
        className="mt-6 w-full max-w-lg rounded-2xl border border-slate-700 bg-[#0c1220] p-5 shadow-2xl"
        onClick={(event) => event.stopPropagation()}
      >
        <h2 id="confirm-action-title" className="text-2xl font-medium text-white">{title}</h2>
        <p className="mt-1 text-sm text-slate-400">{message}</p>
        <div className="mt-5 flex flex-wrap gap-2">
          <button
            type="button"
            className={"rounded-full border border-slate-600 px-4 py-2 text-sm text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-300 " + hoverSlate}
            autoFocus
            onClick={onCancel}
          >
            {cancelLabel}
          </button>
          <button
            type="button"
            className={confirmClass + " focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-300"}
            disabled={busy}
            onClick={onConfirm}
          >
            {busy && <BusySpinner onDark />}
            {confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
}
