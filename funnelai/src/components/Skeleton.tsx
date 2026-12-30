// Shell-first loading placeholders (same pattern as Analytics, dba6b43):
// the page layout renders immediately with pulsing placeholder cards that
// match the final layout, then real data fills in. Never fake zeroes.
export function SkeletonBlock({ className = "" }: { className?: string }) {
  return <div aria-hidden="true" className={"animate-pulse rounded-lg bg-slate-800/70 " + className} />;
}

export function SkeletonCard({ className = "" }: { className?: string }) {
  return (
    <div aria-hidden="true" className={"rounded-2xl border border-slate-800 bg-[#0f1a31] px-4 py-4 " + className}>
      <SkeletonBlock className="h-3 w-24" />
      <SkeletonBlock className="mt-3 h-9 w-20" />
      <SkeletonBlock className="mt-2 h-3 w-32 bg-slate-800/50" />
    </div>
  );
}

export function SkeletonCards({ count, gridClassName }: { count: number; gridClassName: string }) {
  return (
    <div role="status" aria-label="Loading" className={gridClassName}>
      {Array.from({ length: count }, (_, i) => (
        <SkeletonCard key={i} />
      ))}
    </div>
  );
}

export function SkeletonRows({ count = 3, className = "" }: { count?: number; className?: string }) {
  return (
    <div role="status" aria-label="Loading" className={"space-y-2 " + className}>
      {Array.from({ length: count }, (_, i) => (
        <div key={i} aria-hidden="true" className={"h-12 animate-pulse rounded-xl " + (i % 2 === 0 ? "bg-slate-800/70" : "bg-slate-800/50")} />
      ))}
    </div>
  );
}
