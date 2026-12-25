"use client";

import { useState } from "react";
import { CalendarRange, Check, ChevronDown, Download, Search, X } from "lucide-react";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { DatePicker } from "@/components/ui/date-picker";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { cn } from "@/lib/utils";

type Icon = React.ComponentType<{ className?: string }>;

const CHIP =
  "inline-flex h-9 items-center gap-1.5 whitespace-nowrap rounded-[var(--radius-control)] border px-3 text-sm transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--primary)]";

function chipClass(active: boolean) {
  return cn(
    CHIP,
    active
      ? "border-[var(--primary)]/30 bg-[var(--primary-soft)] text-[var(--foreground)]"
      : "border-dashed border-[var(--border)] bg-[var(--background)] text-[var(--muted-foreground)] hover:border-solid hover:text-[var(--foreground)]",
  );
}

/** Row: search on the left, filter chips, actions pushed right. Filters apply immediately. */
export function FilterBar({
  search,
  children,
  actions,
  onClear,
  hasActive,
}: {
  search?: { value: string; onChange: (v: string) => void; placeholder: string };
  children?: React.ReactNode;
  actions?: React.ReactNode;
  onClear?: () => void;
  hasActive?: boolean;
}) {
  return (
    <div className="mb-4 flex flex-wrap items-center gap-2">
      {search && (
        <div className="relative min-w-[200px] flex-1 sm:max-w-xs">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--muted-foreground)]" />
          <Input
            className="h-9 w-full pl-9"
            placeholder={search.placeholder}
            value={search.value}
            onChange={(e) => search.onChange(e.target.value)}
          />
        </div>
      )}
      {children}
      {hasActive && onClear && (
        <Button variant="ghost" size="sm" onClick={onClear}>
          <X className="h-4 w-4" /> Vymazat filtry
        </Button>
      )}
      {actions && <div className="ml-auto flex items-center gap-2">{actions}</div>}
    </div>
  );
}

/** One single-choice filter. Shows "Label: value" when set, with a clear button. */
export function FilterChip({
  label,
  icon: Icon,
  value,
  options,
  onChange,
  allLabel = "Vše",
}: {
  label: string;
  icon?: Icon;
  value: string;
  options: { value: string; label: string }[];
  onChange: (v: string) => void;
  allLabel?: string;
}) {
  const [open, setOpen] = useState(false);
  const current = options.find((o) => o.value === value);
  const active = !!value && !!current;
  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <button type="button" className={chipClass(active)}>
          {Icon && <Icon className="h-4 w-4" />}
          <span>{label}</span>
          {active ? (
            <>
              <span className="font-medium">{current!.label}</span>
              <span
                role="button"
                aria-label={`Zrušit filtr ${label}`}
                className="-mr-1 rounded p-0.5 hover:bg-[var(--background)]"
                onClick={(e) => {
                  e.stopPropagation();
                  onChange("");
                }}
              >
                <X className="h-3.5 w-3.5" />
              </span>
            </>
          ) : (
            <ChevronDown className="h-3.5 w-3.5" />
          )}
        </button>
      </PopoverTrigger>
      <PopoverContent className="w-56 p-1" align="start">
        <ul className="max-h-72 overflow-auto">
          {[{ value: "", label: allLabel }, ...options].map((o) => (
            <li key={o.value || "__all"}>
              <button
                type="button"
                onClick={() => {
                  onChange(o.value);
                  setOpen(false);
                }}
                className="flex w-full items-center justify-between gap-2 rounded-[8px] px-2.5 py-2 text-left text-sm hover:bg-[var(--muted)]"
              >
                <span className="truncate">{o.label}</span>
                {o.value === value && <Check className="h-4 w-4 shrink-0 text-[var(--primary)]" />}
              </button>
            </li>
          ))}
        </ul>
      </PopoverContent>
    </Popover>
  );
}

function fmt(iso: string) {
  const [y, m, d] = iso.split("-");
  return `${Number(d)}. ${Number(m)}. ${y}`;
}

/** Date range as one chip: opens two date pickers. */
export function DateRangeChip({
  label = "Období",
  from,
  to,
  onChange,
}: {
  label?: string;
  from: string;
  to: string;
  onChange: (from: string, to: string) => void;
}) {
  const active = !!from || !!to;
  const text = active ? `${from ? fmt(from) : "…"} – ${to ? fmt(to) : "…"}` : "";
  return (
    <Popover>
      <PopoverTrigger asChild>
        <button type="button" className={chipClass(active)}>
          <CalendarRange className="h-4 w-4" />
          <span>{label}</span>
          {active ? (
            <>
              <span className="font-medium">{text}</span>
              <span
                role="button"
                aria-label={`Zrušit filtr ${label}`}
                className="-mr-1 rounded p-0.5 hover:bg-[var(--background)]"
                onClick={(e) => {
                  e.stopPropagation();
                  onChange("", "");
                }}
              >
                <X className="h-3.5 w-3.5" />
              </span>
            </>
          ) : (
            <ChevronDown className="h-3.5 w-3.5" />
          )}
        </button>
      </PopoverTrigger>
      <PopoverContent className="grid w-72 gap-3" align="start">
        <div className="grid gap-1.5">
          <span className="text-xs text-[var(--muted-foreground)]">Od</span>
          <DatePicker value={from} onChange={(v) => onChange(v, to)} />
        </div>
        <div className="grid gap-1.5">
          <span className="text-xs text-[var(--muted-foreground)]">Do</span>
          <DatePicker value={to} onChange={(v) => onChange(from, v)} />
        </div>
      </PopoverContent>
    </Popover>
  );
}

/** One "Export" button with the formats inside, instead of a row of download buttons. */
export function ExportMenu({ links }: { links: { label: string; href: string }[] }) {
  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button variant="outline" size="sm">
          <Download className="h-4 w-4" /> Export <ChevronDown className="h-3.5 w-3.5" />
        </Button>
      </PopoverTrigger>
      <PopoverContent className="w-44 p-1" align="end">
        {links.map((l) => (
          <a
            key={l.label}
            href={l.href}
            className="flex items-center rounded-[8px] px-2.5 py-2 text-sm hover:bg-[var(--muted)]"
          >
            {l.label}
          </a>
        ))}
      </PopoverContent>
    </Popover>
  );
}
