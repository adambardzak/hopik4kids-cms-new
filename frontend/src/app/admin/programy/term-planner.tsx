"use client";

import { useMemo, useState } from "react";
import { CalendarPlus, Undo2, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

const DAYS = ["Ne", "Po", "Út", "St", "Čt", "Pá", "So"];

/** Every date between from and to (inclusive, ISO) that falls on the given ISO weekday (1=Mon..7=Sun). */
export function lessonDates(weekday: number, from: string, to: string): string[] {
  const out: string[] = [];
  const start = new Date(`${from}T00:00:00Z`);
  const end = new Date(`${to}T00:00:00Z`);
  if (isNaN(start.getTime()) || isNaN(end.getTime()) || end < start) return out;
  for (let d = start; d <= end; d = new Date(d.getTime() + 86_400_000)) {
    const iso = ((d.getUTCDay() + 6) % 7) + 1;
    if (iso === weekday) out.push(d.toISOString().slice(0, 10));
  }
  return out;
}

function label(iso: string) {
  const [y, m, d] = iso.split("-").map(Number);
  return `${DAYS[new Date(Date.UTC(y, m - 1, d)).getUTCDay()]} ${d}. ${m}. ${y}`;
}

/** "Plan the terms": lists every lesson of the period so dates a kindergarten cannot make can be dropped. */
export function TermPlanner({
  weekday,
  from,
  to,
  skipped,
  onChange,
}: {
  weekday?: number | null;
  from?: string | null;
  to?: string | null;
  skipped: string[];
  onChange: (skipped: string[]) => void;
}) {
  const [shown, setShown] = useState(false);
  const dates = useMemo(
    () => (weekday && from && to ? lessonDates(weekday, from, to) : []),
    [weekday, from, to],
  );
  const skippedSet = new Set(skipped);
  const kept = dates.filter((d) => !skippedSet.has(d)).length;

  function toggle(d: string) {
    onChange(skippedSet.has(d) ? skipped.filter((x) => x !== d) : [...skipped, d]);
  }

  const ready = dates.length > 0;
  return (
    <div className="space-y-2">
      <Button
        type="button"
        variant="outline"
        size="sm"
        disabled={!ready}
        onClick={() => setShown((v) => !v)}
        title={ready ? undefined : "Nejdřív vyber den v týdnu a období od–do"}
      >
        <CalendarPlus className="h-4 w-4" /> {shown ? "Skrýt termíny" : "Naplánovat termíny"}
      </Button>
      {shown && ready && (
        <div className="rounded-lg border border-[var(--border)] p-3">
          <p className="mb-2 text-sm">
            <span className="font-semibold">{kept} lekcí</span>
            {dates.length - kept > 0 && (
              <span className="text-[var(--muted-foreground)]"> · {dates.length - kept} vynechaných</span>
            )}
            <span className="text-[var(--muted-foreground)]"> — klikni na ✕ u termínu, kdy se nekoná (třeba školka nemůže).</span>
          </p>
          <ul className="grid max-h-64 grid-cols-1 gap-1.5 overflow-auto sm:grid-cols-2">
            {dates.map((d) => {
              const off = skippedSet.has(d);
              return (
                <li
                  key={d}
                  className={cn(
                    "flex items-center justify-between rounded-md border px-2.5 py-1.5 text-sm",
                    off
                      ? "border-dashed border-[var(--border)] text-[var(--muted-foreground)] line-through"
                      : "border-[var(--border)]",
                  )}
                >
                  <span className="tabular-nums">{label(d)}</span>
                  <button
                    type="button"
                    onClick={() => toggle(d)}
                    title={off ? "Vrátit termín" : "Termín se nekoná"}
                    className="rounded p-1 text-[var(--muted-foreground)] no-underline hover:bg-[var(--muted)] hover:text-[var(--foreground)]"
                  >
                    {off ? <Undo2 className="h-3.5 w-3.5" /> : <X className="h-3.5 w-3.5" />}
                  </button>
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </div>
  );
}
