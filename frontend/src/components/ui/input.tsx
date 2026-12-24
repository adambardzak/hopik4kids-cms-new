"use client";

import * as React from "react";
import { cn } from "@/lib/utils";
import { Checkbox } from "@/components/ui/checkbox";
import { DatePicker, DateTimePicker, TimeField } from "@/components/ui/date-picker";

type InputProps = React.InputHTMLAttributes<HTMLInputElement>;

/** Fakes the native change event so existing `onChange={(e) => set(e.target.value)}` handlers keep working. */
function fake(value: string, name?: string, checked?: boolean) {
  return { target: { value, name, checked }, currentTarget: { value, name, checked } } as unknown as React.ChangeEvent<HTMLInputElement>;
}

/**
 * Text-like fields render a plain styled input. Dates, times and checkboxes never use the browser's
 * native widgets: they are swapped for the app's own components (same props, same onChange shape).
 */
const Input = React.forwardRef<HTMLInputElement, InputProps>(({ className, type, onChange, ...props }, ref) => {
  if (type === "date") {
    return (
      <DatePicker
        id={props.id}
        className={className}
        value={props.value as string | undefined}
        min={props.min as string | undefined}
        max={props.max as string | undefined}
        disabled={props.disabled}
        onChange={(v) => onChange?.(fake(v, props.name))}
      />
    );
  }
  if (type === "datetime-local") {
    return (
      <DateTimePicker
        className={className}
        value={props.value as string | undefined}
        disabled={props.disabled}
        onChange={(v) => onChange?.(fake(v, props.name))}
      />
    );
  }
  if (type === "time") {
    return (
      <TimeField
        id={props.id}
        className={className}
        value={props.value as string | undefined}
        disabled={props.disabled}
        onChange={(v) => onChange?.(fake(v, props.name))}
      />
    );
  }
  if (type === "checkbox") {
    return (
      <Checkbox
        id={props.id}
        className={className}
        checked={props.checked}
        defaultChecked={props.defaultChecked}
        disabled={props.disabled}
        name={props.name}
        onCheckedChange={(c) => onChange?.(fake(String(c === true), props.name, c === true))}
      />
    );
  }
  return (
    <input
      type={type}
      className={cn(
        "flex h-10 w-full rounded-[var(--radius-control)] border border-[var(--border)] bg-[var(--background)] px-3 py-2 text-sm shadow-sm placeholder:text-[var(--muted-foreground)] focus-visible:border-[var(--primary)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--primary)]/25 disabled:cursor-not-allowed disabled:opacity-50",
        type === "number" && "[appearance:textfield] [&::-webkit-inner-spin-button]:appearance-none [&::-webkit-outer-spin-button]:appearance-none",
        className,
      )}
      ref={ref}
      onChange={onChange}
      {...props}
    />
  );
});
Input.displayName = "Input";

export { Input };
