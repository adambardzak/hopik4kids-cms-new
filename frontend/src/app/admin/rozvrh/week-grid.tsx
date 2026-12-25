"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { EyeOff, Plus, Users } from "lucide-react";
import type { ScheduleEntry } from "@/lib/types";
import {
  DAYS,
  DAYS_SHORT,
  addDays,
  fmtMinutes,
  localIso,
  packDay,
  toMinutes,
} from "./schedule-utils";

const HOUR_PX = 60;
const SNAP_MIN = 15;

interface Props {
  entries: ScheduleEntry[];
  weekStart: string;
  colorOf: (e: ScheduleEntry) => string;
  onSelect: (e: ScheduleEntry) => void;
  /** Clicking an empty slot; undefined = grid is view-only. */
  onSlotClick?: (date: string, time: string) => void;
}

function isFull(e: ScheduleEntry) {
  return e.capacity != null && e.spotsTaken >= e.capacity;
}

export function WeekGrid({ entries, weekStart, colorOf, onSelect, onSlotClick }: Props) {
  const today = useToday();
  const nowMin = useNowMinutes();
  const bodyRef = useRef<HTMLDivElement>(null);
  const [hover, setHover] = useState<{ day: number; min: number } | null>(null);

  const showWeekend = entries.some((e) => e.weekday >= 6);
  const dayCount = showWeekend ? 7 : 5;

  // A full working day (7–21) is always clickable; it only grows when a lesson falls outside.
  const { startHour, endHour, firstStart } = useMemo(() => {
    let min = 24 * 60;
    let max = 0;
    for (const e of entries) {
      const s = toMinutes(e.startTime);
      min = Math.min(min, s);
      max = Math.max(max, e.endTime ? toMinutes(e.endTime) : s + (e.durationMin ?? 45));
    }
    return {
      startHour: entries.length ? Math.min(7, Math.floor(min / 60)) : 7,
      endHour: entries.length ? Math.min(24, Math.max(21, Math.ceil(max / 60))) : 21,
      firstStart: entries.length ? min : 8 * 60,
    };
  }, [entries]);

  const hours: number[] = [];
  for (let h = startHour; h < endHour; h++) hours.push(h);
  const totalPx = (endHour - startHour) * HOUR_PX;
  const yOf = (min: number) => ((min - startHour * 60) / 60) * HOUR_PX;

  const perDay = useMemo(() => {
    const map: Record<number, ScheduleEntry[]> = {};
    for (const e of entries) (map[e.weekday] ??= []).push(e);
    return Array.from({ length: dayCount }, (_, i) => packDay(map[i + 1] ?? []));
  }, [entries, dayCount]);

  // Open scrolled to the first lesson of the week (or the morning), not the empty early hours.
  useEffect(() => {
    const el = bodyRef.current;
    if (!el) return;
    el.scrollTop = Math.max(0, yOf(Math.max(startHour * 60, firstStart - 60)));
  }, [weekStart, firstStart, startHour]); // eslint-disable-line react-hooks/exhaustive-deps

  function minuteAt(e: React.MouseEvent<HTMLDivElement>): number {
    const rect = e.currentTarget.getBoundingClientRect();
    const raw = startHour * 60 + ((e.clientY - rect.top) / HOUR_PX) * 60;
    return Math.max(startHour * 60, Math.min(endHour * 60 - 30, Math.floor(raw / SNAP_MIN) * SNAP_MIN));
  }

  const nowVisible = nowMin != null && nowMin >= startHour * 60 && nowMin <= endHour * 60;

  return (
    <div className="overflow-hidden rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] shadow-[var(--shadow-card)]">
      {/* Day header */}
      <div
        className="grid border-b border-[var(--border)]"
        style={{ gridTemplateColumns: `3.5rem repeat(${dayCount}, minmax(0, 1fr))` }}
      >
        <div />
        {Array.from({ length: dayCount }, (_, i) => {
          const iso = addDays(weekStart, i);
          const d = new Date(iso + "T00:00:00Z");
          const isToday = iso === today;
          return (
            <div key={iso} className="flex flex-col items-center gap-0.5 border-l border-[var(--border)] py-2.5">
              <span className="text-xs font-medium text-[var(--muted-foreground)]">{DAYS_SHORT[i]}</span>
              <span
                className={`font-display flex h-8 min-w-8 items-center justify-center rounded-full px-1 text-lg leading-none ${
                  isToday ? "bg-[var(--primary)] text-[var(--primary-foreground,#fff)]" : ""
                }`}
              >
                {d.getUTCDate()}
              </span>
            </div>
          );
        })}
      </div>

      {/* Body */}
      <div ref={bodyRef} className="max-h-[calc(100dvh-17rem)] min-h-[24rem] overflow-y-auto">
        <div
          className="grid"
          style={{ gridTemplateColumns: `3.5rem repeat(${dayCount}, minmax(0, 1fr))`, height: totalPx }}
        >
          {/* Time gutter */}
          <div className="relative">
            {hours.map((h, i) => (
              <span
                key={h}
                className="absolute right-2 -translate-y-1/2 text-[11px] tabular-nums text-[var(--muted-foreground)]"
                style={{ top: i * HOUR_PX, display: i === 0 ? "none" : undefined }}
              >
                {h}:00
              </span>
            ))}
          </div>

          {perDay.map((placed, di) => {
            const iso = addDays(weekStart, di);
            const isToday = iso === today;
            return (
              <div
                key={iso}
                className={`relative border-l border-[var(--border)] ${onSlotClick ? "cursor-cell" : ""} ${
                  isToday ? "bg-[var(--primary-soft)]/40" : ""
                }`}
                onMouseMove={onSlotClick ? (e) => {
                  if ((e.target as HTMLElement).closest("button")) return setHover(null);
                  setHover({ day: di, min: minuteAt(e) });
                } : undefined}
                onMouseLeave={() => setHover(null)}
                onClick={onSlotClick ? (e) => {
                  if ((e.target as HTMLElement).closest("button")) return;
                  onSlotClick(iso, fmtMinutes(minuteAt(e)));
                } : undefined}
              >
                {/* hour lines */}
                {hours.map((h, i) => (
                  <div
                    key={h}
                    className="pointer-events-none absolute inset-x-0 border-t border-[var(--border)]"
                    style={{ top: i * HOUR_PX, opacity: i === 0 ? 0 : 1 }}
                  />
                ))}

                {/* hover slot: where a click will add an event */}
                {onSlotClick && hover?.day === di && (
                  <div
                    className="pointer-events-none absolute inset-x-1 z-[1] flex items-start gap-1 rounded-lg border border-dashed border-[var(--primary)]/50 bg-[var(--primary-soft)] px-2 py-1 text-xs font-medium text-[var(--primary)]"
                    style={{ top: yOf(hover.min), height: Math.min(HOUR_PX, (endHour * 60 - hover.min) * (HOUR_PX / 60)) - 2 }}
                  >
                    <Plus className="mt-px h-3.5 w-3.5" /> {fmtMinutes(hover.min)}
                  </div>
                )}

                {/* now line */}
                {isToday && nowVisible && (
                  <div
                    className="pointer-events-none absolute inset-x-0 z-20 h-px bg-red-500"
                    style={{ top: yOf(nowMin!) }}
                  >
                    <span className="absolute -left-1 -top-[3px] h-[7px] w-[7px] rounded-full bg-red-500" />
                  </div>
                )}

                {placed.map(({ entry: e, lane, lanes, start, end }) => {
                  const color = colorOf(e);
                  const height = Math.max(((end - start) / 60) * HOUR_PX - 2, 26);
                  const roomy = height >= 52;
                  const full = isFull(e);
                  const hidden = e.status === "hidden";
                  return (
                    <button
                      key={`${e.programId}-${e.overrideId ?? ""}-${e.startTime}`}
                      type="button"
                      onClick={() => onSelect(e)}
                      title={`${e.programName}${e.locationName ? " · " + e.locationName : ""}`}
                      className="absolute z-10 flex cursor-pointer flex-col overflow-hidden rounded-lg border px-2 py-1 text-left transition-shadow hover:z-30 hover:shadow-md focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--primary)]"
                      style={{
                        top: yOf(start) + 1,
                        height,
                        left: `calc(${(lane / lanes) * 100}% + 3px)`,
                        width: `calc(${100 / lanes}% - 6px)`,
                        background: `color-mix(in srgb, ${color} 14%, var(--background))`,
                        borderColor: `color-mix(in srgb, ${color} 35%, transparent)`,
                      }}
                    >
                      <span className="flex items-center gap-1 text-xs font-semibold leading-tight text-[var(--foreground)]">
                        {hidden && <EyeOff className="h-3 w-3 shrink-0 opacity-60" />}
                        <span className="truncate">{e.programName}</span>
                      </span>
                      <span className="mt-0.5 flex items-center gap-1.5 text-[11px] leading-tight text-[var(--muted-foreground)]">
                        <span className="whitespace-nowrap tabular-nums" style={{ color }}>
                          {e.startTime}
                          {e.endTime ? `–${e.endTime}` : ""}
                        </span>
                        {roomy && e.capacity != null && (
                          <span className={`flex items-center gap-0.5 ${full ? "font-semibold text-red-600" : ""}`}>
                            <Users className="h-3 w-3" />
                            {e.spotsTaken}/{e.capacity}
                          </span>
                        )}
                      </span>
                      {roomy && e.locationName && (
                        <span className="mt-0.5 truncate text-[11px] leading-tight text-[var(--muted-foreground)]">
                          {e.locationName}
                        </span>
                      )}
                    </button>
                  );
                })}
              </div>
            );
          })}
        </div>
      </div>
      <span className="sr-only">{DAYS.join(", ")}</span>
    </div>
  );
}

function useToday() {
  const [today, setToday] = useState("");
  useEffect(() => setToday(localIso()), []);
  return today;
}

function useNowMinutes() {
  const [now, setNow] = useState<number | null>(null);
  useEffect(() => {
    const tick = () => {
      const d = new Date();
      setNow(d.getHours() * 60 + d.getMinutes());
    };
    tick();
    const id = setInterval(tick, 60_000);
    return () => clearInterval(id);
  }, []);
  return now;
}
