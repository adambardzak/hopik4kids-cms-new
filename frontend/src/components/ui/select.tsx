"use client";

import * as React from "react";
import * as SelectPrimitive from "@radix-ui/react-select";
import { Check, ChevronDown } from "lucide-react";
import { cn } from "@/lib/utils";

/** Radix forbids an empty-string item value, so "" travels as this sentinel. */
const EMPTY = "__empty__";

interface Option {
  value: string;
  label: React.ReactNode;
  disabled?: boolean;
}

/** Flattens `<option>` children (also inside fragments and arrays) into plain data. */
function collect(children: React.ReactNode, out: Option[] = []): Option[] {
  React.Children.forEach(children, (child) => {
    if (!React.isValidElement(child)) return;
    const el = child as React.ReactElement<{ value?: string | number; disabled?: boolean; children?: React.ReactNode }>;
    if (el.type === React.Fragment) {
      collect(el.props.children, out);
    } else if (el.type === "option") {
      const label = el.props.children;
      out.push({
        value: String(el.props.value ?? (typeof label === "string" ? label : "")),
        label,
        disabled: el.props.disabled,
      });
    }
  });
  return out;
}

type NativeSelectProps = Omit<React.SelectHTMLAttributes<HTMLSelectElement>, "onChange" | "value" | "defaultValue"> & {
  value?: string | number;
  defaultValue?: string | number;
  onChange?: (e: React.ChangeEvent<HTMLSelectElement>) => void;
};

/**
 * Drop-in replacement for a native `<select>`: same props and `<option>` children, but rendered with
 * Radix (styled list, keyboard + screen-reader support, same look on every device).
 */
const Select = React.forwardRef<HTMLButtonElement, NativeSelectProps>(
  ({ className, children, value, defaultValue, onChange, disabled, name, id, required }, ref) => {
    const options = collect(children);
    const enc = (v: string | number | undefined) => (v === undefined ? undefined : String(v) === "" ? EMPTY : String(v));
    const hasEmpty = options.some((o) => o.value === "");

    return (
      <SelectPrimitive.Root
        value={enc(value)}
        defaultValue={enc(defaultValue)}
        disabled={disabled}
        name={name}
        required={required}
        onValueChange={(v) => {
          const real = v === EMPTY ? "" : v;
          onChange?.({ target: { value: real, name }, currentTarget: { value: real, name } } as React.ChangeEvent<HTMLSelectElement>);
        }}
      >
        <SelectPrimitive.Trigger
          ref={ref}
          id={id}
          className={cn(
            "group flex h-10 w-full items-center justify-between gap-2 rounded-[var(--radius-control)] border border-[var(--border)] bg-[var(--background)] px-3 text-left text-sm shadow-sm transition-colors",
            "hover:bg-[var(--muted)]/50 focus-visible:border-[var(--primary)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--primary)]/25",
            "disabled:cursor-not-allowed disabled:opacity-50 data-[placeholder]:text-[var(--muted-foreground)]",
            className,
          )}
        >
          <span className="min-w-0 flex-1 truncate">
            <SelectPrimitive.Value />
          </span>
          <SelectPrimitive.Icon>
            <ChevronDown className="h-4 w-4 shrink-0 text-[var(--muted-foreground)] transition-transform group-data-[state=open]:rotate-180" />
          </SelectPrimitive.Icon>
        </SelectPrimitive.Trigger>
        <SelectPrimitive.Portal>
          <SelectPrimitive.Content
            position="popper"
            sideOffset={6}
            className="z-[60] max-h-[min(22rem,var(--radix-select-content-available-height))] min-w-[var(--radix-select-trigger-width)] overflow-hidden rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] text-[var(--foreground)] shadow-xl"
          >
            <SelectPrimitive.Viewport className="max-h-[inherit] overflow-y-auto p-1.5">
              {options.map((o) => {
                const v = o.value === "" ? EMPTY : o.value;
                const isPlaceholder = o.value === "" && hasEmpty;
                return (
                  <SelectPrimitive.Item
                    key={v}
                    value={v}
                    disabled={o.disabled}
                    className={cn(
                      "relative flex cursor-pointer select-none items-center rounded-md py-2 pl-8 pr-3 text-sm outline-none",
                      "data-[highlighted]:bg-[var(--muted)] data-[state=checked]:font-semibold data-[disabled]:pointer-events-none data-[disabled]:opacity-40",
                      isPlaceholder && "text-[var(--muted-foreground)]",
                    )}
                  >
                    <span className="absolute left-2 flex h-4 w-4 items-center justify-center">
                      <SelectPrimitive.ItemIndicator>
                        <Check className="h-4 w-4 text-[var(--primary)]" />
                      </SelectPrimitive.ItemIndicator>
                    </span>
                    <SelectPrimitive.ItemText>{o.label}</SelectPrimitive.ItemText>
                  </SelectPrimitive.Item>
                );
              })}
            </SelectPrimitive.Viewport>
          </SelectPrimitive.Content>
        </SelectPrimitive.Portal>
      </SelectPrimitive.Root>
    );
  },
);
Select.displayName = "Select";

export { Select };
