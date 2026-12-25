import * as React from "react";
import { cn } from "@/lib/utils";

/** Status = a small coloured dot plus plain text; colour carries the meaning, the label stays calm. */
const DOT: Record<string, string> = {
  default: "var(--muted-foreground)",
  success: "var(--success-solid)",
  warning: "var(--warning-solid)",
  danger: "var(--danger-solid)",
  info: "var(--info-solid)",
};

export function Badge({
  className,
  variant = "default",
  children,
  ...props
}: React.HTMLAttributes<HTMLSpanElement> & { variant?: keyof typeof DOT }) {
  return (
    <span
      className={cn("inline-flex items-center gap-1.5 whitespace-nowrap text-[13px] font-medium text-[var(--foreground)]", className)}
      {...props}
    >
      <span aria-hidden className="h-1.5 w-1.5 shrink-0 rounded-full" style={{ background: DOT[variant] ?? DOT.default }} />
      {children}
    </span>
  );
}
