"use client";

import { useEffect, useState } from "react";
import { CalendarOff, EyeOff, Users } from "lucide-react";
import type { ScheduleEntry } from "@/lib/types";
import { DAYS, addDays, localIso } from "./schedule-utils";

/** Mobile view: one list per day, grouped, no horizontal scrolling. */
export function WeekAgenda({
  entries,
  weekStart,
  colorOf,
  onSelect,
}: {
  entries: ScheduleEntry[];
  weekStart: string;
  colorOf: (e: ScheduleEntry) => string;
  onSelect: (e: ScheduleEntry) => void;
}) {
  const [today, setToday] = useState("");
  useEffect(() => setToday(localIso()), []);

  const days = Array.from({ length: 7 }, (_, i) => {
    const iso = addDays(weekStart, i);
    const list = entries
      .filter((e) => e.weekday === i + 1)
      .sort((a, b) => a.startTime.localeCompare(b.startTime));
    return { iso, i, list };
  }).filter((d) => d.list.length > 0);

  if (days.length === 0) {
    return (
      <div className="flex flex-col items-center gap-2 rounded-[var(--radius-card)] border border-dashed border-[var(--border)] bg-[var(--background)] p-8 text-center text-sm text-[var(--muted-foreground)]">
        <CalendarOff className="h-6 w-6" />
        V tomto týdnu nejsou žádné lekce.
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-5">
      {days.map(({ iso, i, list }) => {
        const d = new Date(iso + "T00:00:00Z");
        const isToday = iso === today;
        return (
          <section key={iso}>
            <h3 className="mb-2 flex items-baseline gap-2 px-1">
              <span className={`font-display text-lg ${isToday ? "text-[var(--primary)]" : ""}`}>{DAYS[i]}</span>
              <span className="text-sm text-[var(--muted-foreground)]">
                {d.getUTCDate()}. {d.getUTCMonth() + 1}.
              </span>
              {isToday && <span className="text-xs font-medium text-[var(--primary)]">dnes</span>}
            </h3>
            <ul className="flex flex-col gap-2">
              {list.map((e) => {
                const full = e.capacity != null && e.spotsTaken >= e.capacity;
                return (
                  <li key={`${e.programId}-${e.overrideId ?? ""}-${e.startTime}`}>
                    <button
                      type="button"
                      onClick={() => onSelect(e)}
                      className="flex w-full items-stretch gap-3 rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] p-3 text-left shadow-[var(--shadow-card)] active:bg-[var(--muted)]"
                    >
                      <span className="flex w-12 shrink-0 flex-col text-sm tabular-nums">
                        <span className="font-semibold">{e.startTime}</span>
                        {e.endTime && <span className="text-[var(--muted-foreground)]">{e.endTime}</span>}
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="flex items-center gap-1.5 font-semibold">
                          {e.status === "hidden" && <EyeOff className="h-3.5 w-3.5 shrink-0 text-[var(--muted-foreground)]" />}
                          <span className="truncate">{e.programName}</span>
                        </span>
                        <span className="mt-1 flex items-center gap-2 text-sm text-[var(--muted-foreground)]">
                          <span className="h-2.5 w-2.5 shrink-0 rounded-full" style={{ background: colorOf(e) }} />
                          <span className="truncate">{e.locationName ?? "Bez místa"}</span>
                          {e.capacity != null && (
                            <span className={`ml-auto flex shrink-0 items-center gap-1 ${full ? "font-semibold text-red-600" : ""}`}>
                              <Users className="h-3.5 w-3.5" />
                              {e.spotsTaken}/{e.capacity}
                            </span>
                          )}
                        </span>
                      </span>
                    </button>
                  </li>
                );
              })}
            </ul>
          </section>
        );
      })}
    </div>
  );
}
