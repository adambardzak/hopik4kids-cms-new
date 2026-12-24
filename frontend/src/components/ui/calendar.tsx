"use client";

import * as React from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { DayPicker } from "react-day-picker";
import { cs } from "react-day-picker/locale";
import { cn } from "@/lib/utils";

/** Czech month calendar (Monday first). Thin wrapper over react-day-picker with the app's tokens. */
function Calendar({ className, classNames, ...props }: React.ComponentProps<typeof DayPicker>) {
  return (
    <DayPicker
      locale={cs}
      weekStartsOn={1}
      showOutsideDays
      className={cn("p-1", className)}
      classNames={{
        months: "relative flex flex-col",
        month: "space-y-3",
        month_caption: "flex h-9 items-center justify-center",
        caption_label: "font-display text-sm font-semibold capitalize",
        nav: "absolute inset-x-0 top-0 flex h-9 items-center justify-between",
        button_previous:
          "inline-flex h-8 w-8 items-center justify-center rounded-md text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]",
        button_next:
          "inline-flex h-8 w-8 items-center justify-center rounded-md text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]",
        month_grid: "w-full border-collapse",
        weekdays: "flex",
        weekday: "w-9 pb-1 text-center text-xs font-medium text-[var(--muted-foreground)]",
        week: "mt-1 flex",
        day: "h-9 w-9 p-0 text-center text-sm",
        day_button:
          "inline-flex h-9 w-9 items-center justify-center rounded-md font-normal tabular-nums hover:bg-[var(--muted)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--primary)]",
        selected: "[&>button]:bg-[var(--primary)] [&>button]:font-semibold [&>button]:text-[var(--primary-foreground)] [&>button:hover]:bg-[var(--primary)]",
        today: "[&>button]:ring-1 [&>button]:ring-[var(--border)] [&>button]:font-semibold",
        outside: "text-[var(--muted-foreground)] opacity-50",
        disabled: "opacity-30 [&>button]:pointer-events-none",
        hidden: "invisible",
        ...classNames,
      }}
      components={{
        Chevron: ({ orientation }) =>
          orientation === "left" ? <ChevronLeft className="h-4 w-4" /> : <ChevronRight className="h-4 w-4" />,
      }}
      {...props}
    />
  );
}

export { Calendar };
