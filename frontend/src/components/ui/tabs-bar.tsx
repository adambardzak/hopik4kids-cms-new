"use client";

import { cn } from "@/lib/utils";

/** Page-level tabs: text with an underline under the current one, like most SaaS back offices. */
export function TabsBar<T extends string>({
  value,
  onChange,
  items,
  className,
}: {
  value: T;
  onChange: (v: T) => void;
  items: { value: T; label: React.ReactNode; icon?: React.ComponentType<{ className?: string }>; count?: number }[];
  className?: string;
}) {
  return (
    <div role="tablist" className={cn("flex gap-1 overflow-x-auto shadow-[inset_0_-1px_0_var(--border)]", className)}>
      {items.map((it) => {
        const active = it.value === value;
        const Icon = it.icon;
        return (
          <button
            key={it.value}
            type="button"
            role="tab"
            aria-selected={active}
            onClick={() => onChange(it.value)}
            className={cn(
              "flex shrink-0 items-center gap-1.5 whitespace-nowrap border-b-2 px-3 py-2.5 text-sm font-medium transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--primary)]",
              active
                ? "border-[color:var(--primary)] text-[var(--foreground)]"
                : "border-transparent text-[var(--muted-foreground)] hover:text-[var(--foreground)]",
            )}
          >
            {Icon && <Icon className="h-4 w-4" />}
            {it.label}
            {it.count != null && (
              <span className="rounded-full bg-[var(--muted)] px-1.5 text-xs tabular-nums text-[var(--muted-foreground)]">
                {it.count}
              </span>
            )}
          </button>
        );
      })}
    </div>
  );
}
