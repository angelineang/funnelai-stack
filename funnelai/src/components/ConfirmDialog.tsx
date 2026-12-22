import { useEffect, useRef, useState } from "react";
import { BusySpinner } from "./Busy";
import { hoverSlate } from "../lib/hover";

export type ConfirmKind = "delete" | "deactivate";

export type ConfirmRequest = {
  kind: ConfirmKind;
  title: string;
  message: string;
  confirmLabel: string;
  /** When true, Delete stays disabled until the actor types their password. */
  requirePassword?: boolean;
  passwordLabel?: string;
  passwordPlaceholder?: string;
  run: (password?: string) => Promise<unknown> | unknown;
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

  async function confirm(password?: string) {
    const current = pendingRef.current;
    if (!current || lock.current) return;
    if (current.requirePassword && !(password || "").trim()) return;
    lock.current = true;
    setBusy(true);
    try {
      await current.run(current.requirePassword ? password : undefined);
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
      requirePassword={!!pending.requirePassword}
      passwordLabel={pending.passwordLabel || "Your password"}
      passwordPlaceholder={pending.passwordPlaceholder || "Type your password to delete"}
      onCancel={cancel}
      onConfirm={(password) => { void confirm(password); }}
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
  requirePassword,
  passwordLabel,
  passwordPlaceholder,
  onCancel,
  onConfirm
}: {
  kind: ConfirmKind;
  title: string;
  message: string;
  confirmLabel: string;
  cancelLabel: string;
  busy: boolean;
  requirePassword: boolean;
  passwordLabel: string;
  passwordPlaceholder: string;
  onCancel: () => void;
  onConfirm: (password?: string) => void;
}) {
  const [password, setPassword] = useState("");
  const cancelRef = useRef(onCancel);
  const confirmRef = useRef(onConfirm);
  const busyRef = useRef(busy);
  const passwordRef = useRef(password);
  const requireRef = useRef(requirePassword);
  cancelRef.current = onCancel;
  confirmRef.current = onConfirm;
  busyRef.current = busy;
  passwordRef.current = password;
  requireRef.current = requirePassword;

  const canConfirm = !requirePassword || password.trim() !== "";

  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      if (event.key !== "Enter" && event.key !== "Escape") return;
      event.preventDefault();
      event.stopPropagation();
      if (event.key === "Escape") {
        cancelRef.current();
        return;
      }
      if (busyRef.current) return;
      if (requireRef.current && !passwordRef.current.trim()) return;
      confirmRef.current(requireRef.current ? passwordRef.current : undefined);
    }
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, []);

  const confirmClass = kind === "delete"
    ? "inline-flex items-center gap-2 rounded-full bg-red-500 px-4 py-2 text-sm font-medium text-white transition-colors enabled:hover:bg-red-400 disabled:opacity-70"
    : "inline-flex items-center gap-2 rounded-full bg-gold-grad shadow-gold hover:brightness-105 px-4 py-2 text-sm font-medium font-bold text-[#1a1206] disabled:opacity-70 ";

  return (
    <div
      className="fixed inset-0 z-[70] flex items-start justify-center overflow-y-auto bg-slate-950/70 p-4 sm:p-8"
      onClick={onCancel}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="confirm-action-title"
        className="mt-6 w-full max-w-lg rounded-[20px] border border-[rgba(216,180,106,.25)] bg-card-grad shadow-lift p-5 shadow-2xl"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-3">
          <h2 id="confirm-action-title" className="text-2xl font-medium text-white">{title}</h2>
          <button
            type="button"
            className="shrink-0 rounded p-1 text-slate-400 transition-colors hover:text-white"
            onClick={onCancel}
            aria-label="Close"
          >
            ✕
          </button>
        </div>
        <p className="mt-1 text-sm text-slate-400">{message}</p>
        {requirePassword && (
          <label className="mt-4 block text-sm text-slate-300">
            <span className="mb-1.5 block">{passwordLabel}</span>
            <input
              type="password"
              autoComplete="current-password"
              autoFocus
              className="w-full rounded-xl border border-slate-600 bg-slate-900 px-3 py-2 text-sm text-white outline-none focus:border-teal-400 focus:ring-2 focus:ring-teal-300/40"
              placeholder={passwordPlaceholder}
              value={password}
              onChange={(event) => setPassword(event.target.value)}
            />
          </label>
        )}
        <div className="mt-5 flex flex-wrap gap-2">
          <button
            type="button"
            className={"rounded-full border border-slate-600 px-4 py-2 text-sm text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-300 " + hoverSlate}
            autoFocus={!requirePassword}
            onClick={onCancel}
          >
            {cancelLabel}
          </button>
          <button
            type="button"
            className={confirmClass + " focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-300"}
            disabled={busy || !canConfirm}
            onClick={() => onConfirm(requirePassword ? password : undefined)}
          >
            {busy && <BusySpinner onDark />}
            {confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
}
