"use client";

import * as React from "react";
import { CalendarDays, Clock } from "lucide-react";
import { format, isValid, parse } from "date-fns";
import { cs } from "date-fns/locale";
import { Calendar } from "@/components/ui/calendar";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { cn } from "@/lib/utils";

const ISO = "yyyy-MM-dd";
const TRIGGER =
  "flex h-10 w-full items-center gap-2 rounded-[var(--radius-control)] border border-[var(--border)] bg-[var(--background)] px-3 text-left text-sm shadow-sm transition-colors hover:bg-[var(--muted)]/50 focus-visible:border-[var(--primary)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--primary)]/25 disabled:cursor-not-allowed disabled:opacity-50";

/** Date as "YYYY-MM-DD" (the same string a native date input used), shown as "29. 12. 2026". */
export function DatePicker({
  value,
  onChange,
  min,
  max,
  disabled,
  placeholder = "Vyber datum",
  className,
  id,
}: {
  value?: string;
  onChange?: (value: string) => void;
  min?: string;
  max?: string;
  disabled?: boolean;
  placeholder?: string;
  className?: string;
  id?: string;
}) {
  const [open, setOpen] = React.useState(false);
  const selected = value ? parse(value, ISO, new Date()) : undefined;
  const valid = selected && isValid(selected) ? selected : undefined;
  const lower = min ? parse(min, ISO, new Date()) : undefined;
  const upper = max ? parse(max, ISO, new Date()) : undefined;

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <button type="button" id={id} disabled={disabled} className={cn(TRIGGER, className)}>
          <CalendarDays className="h-4 w-4 shrink-0 text-[var(--muted-foreground)]" />
          <span className={cn("flex-1 truncate tabular-nums", !valid && "text-[var(--muted-foreground)]")}>
            {valid ? format(valid, "d. M. yyyy", { locale: cs }) : placeholder}
          </span>
        </button>
      </PopoverTrigger>
      <PopoverContent className="w-auto">
        <Calendar
          mode="single"
          selected={valid}
          defaultMonth={valid}
          onSelect={(d) => {
            if (!d) return;
            onChange?.(format(d, ISO));
            setOpen(false);
          }}
          disabled={[...(lower ? [{ before: lower }] : []), ...(upper ? [{ after: upper }] : [])]}
        />
      </PopoverContent>
    </Popover>
  );
}

/** "HH:MM" typed as digits; the colon is added automatically and the value is normalised on blur. */
export function TimeField({
  value,
  onChange,
  disabled,
  className,
  id,
}: {
  value?: string;
  onChange?: (value: string) => void;
  disabled?: boolean;
  className?: string;
  id?: string;
}) {
  const [text, setText] = React.useState(value ?? "");
  React.useEffect(() => setText(value ?? ""), [value]);

  function commit(raw: string) {
    const digits = raw.replace(/\D/g, "").slice(0, 4);
    if (!digits) {
      onChange?.("");
      return;
    }
    const padded = digits.length <= 2 ? digits.padStart(2, "0") + "00" : digits.padStart(4, "0");
    const h = Math.min(23, Number(padded.slice(0, 2)));
    const m = Math.min(59, Number(padded.slice(2)));
    const out = `${String(h).padStart(2, "0")}:${String(m).padStart(2, "0")}`;
    setText(out);
    onChange?.(out);
  }

  return (
    <div className={cn(TRIGGER, "cursor-text", className)}>
      <Clock className="h-4 w-4 shrink-0 text-[var(--muted-foreground)]" />
      <input
        id={id}
        inputMode="numeric"
        autoComplete="off"
        placeholder="HH:MM"
        disabled={disabled}
        value={text}
        onChange={(e) => {
          const d = e.target.value.replace(/\D/g, "").slice(0, 4);
          setText(d.length > 2 ? `${d.slice(0, 2)}:${d.slice(2)}` : d);
        }}
        onBlur={(e) => commit(e.target.value)}
        onKeyDown={(e) => e.key === "Enter" && commit((e.target as HTMLInputElement).value)}
        className="w-full min-w-0 bg-transparent tabular-nums outline-none placeholder:text-[var(--muted-foreground)]"
      />
    </div>
  );
}

/** Date + time in one value "YYYY-MM-DDTHH:mm" (replaces datetime-local). */
export function DateTimePicker({
  value,
  onChange,
  disabled,
  className,
}: {
  value?: string;
  onChange?: (value: string) => void;
  disabled?: boolean;
  className?: string;
}) {
  const [d, t] = (value ?? "").split("T");
  return (
    <div className={cn("flex gap-2", className)}>
      <DatePicker value={d} disabled={disabled} onChange={(nd) => onChange?.(`${nd}T${t || "00:00"}`)} />
      <TimeField
        value={t}
        disabled={disabled}
        className="w-32 shrink-0"
        onChange={(nt) => d && onChange?.(`${d}T${nt || "00:00"}`)}
      />
    </div>
  );
}
