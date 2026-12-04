import type { ReactNode } from "react";

/** A disabled button does not show a native tooltip, so the hint lives on the wrapper. */
export function DisabledHint({ hint, children }: { hint?: string; children: ReactNode }) {
  if (!hint) return <>{children}</>;
  return (
    <span className="group relative inline-flex cursor-not-allowed" title={hint}>
      <span className="inline-flex pointer-events-none">{children}</span>
      <span
        role="tooltip"
        className="pointer-events-none absolute right-0 top-full z-30 mt-1 w-max max-w-[16rem] rounded-md border border-slate-600 bg-slate-900 px-2 py-1 text-left text-xs font-normal leading-snug text-slate-100 opacity-0 shadow-lg transition-opacity group-hover:opacity-100"
      >
        {hint}
      </span>
    </span>
  );
}
