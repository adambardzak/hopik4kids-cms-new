"use client";

import { useRouter } from "next/navigation";
import { useMemo, useState, useTransition } from "react";
import Link from "next/link";
import {
  ChevronLeft,
  ChevronRight,
  Users,
  MapPin,
  Clock,
  CalendarRange,
  Phone,
  Mail,
  User as UserIcon,
  Plus,
  CalendarX,
  CalendarClock,
  Trash2,
  CalendarOff,
} from "lucide-react";
import type { Location, Program, ScheduleEntry } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Select } from "@/components/ui/select";
import { Badge } from "@/components/ui/badge";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { cancelLesson, moveLesson, addOneOffLesson, deleteOverride } from "@/lib/actions";
import { CalendarSubscribeButton } from "@/components/calendar-subscribe-button";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import { MoveDialog, OneOffDialog, Row } from "./schedule-dialogs";
import { WeekGrid } from "./week-grid";
import { WeekAgenda } from "./week-agenda";
import { DAYS, TYPE_LABEL, addDays, formatDate, formatRange, localIso, locationColor } from "./schedule-utils";

export function ScheduleView({
  entries,
  locations,
  programs,
  weekStart,
  currentLocation,
  readOnly = false,
  canSubscribe = true,
}: {
  entries: ScheduleEntry[];
  locations: Location[];
  programs: Program[];
  weekStart: string;
  currentLocation: string;
  /** View-only schedule (PR manager): no cancel/move/add actions, no registrations link. */
  readOnly?: boolean;
  /** Calendar feed button (everyone but the PR manager). */
  canSubscribe?: boolean;
}) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [detail, setDetail] = useState<ScheduleEntry | null>(null);
  const [isPending, startAction] = useTransition();
  const [moveFor, setMoveFor] = useState<ScheduleEntry | null>(null);
  const [oneOffOpen, setOneOffOpen] = useState(false);
  const [slot, setSlot] = useState<{ date: string; time: string } | null>(null);

  function runAction(fn: () => Promise<{ ok: boolean; error?: string }>, onDone?: () => void) {
    startAction(async () => {
      const res = await fn();
      if (!res.ok) {
        toast.error(res.error ?? "Akce selhala");
        return;
      }
      onDone?.();
      setDetail(null);
      router.refresh();
    });
  }

  function go(week: string, location = currentLocation) {
    const q = new URLSearchParams();
    q.set("week", week);
    if (location) q.set("location", location);
    router.push(`/admin/rozvrh?${q.toString()}`);
  }

  // Colour = place. The same school always gets the same colour, whichever week or filter is shown.
  const colorIndex = useMemo(() => {
    const ids = [...locations].sort((a, b) => a.name.localeCompare(b.name, "cs")).map((l) => l.id);
    return new Map(ids.map((id, i) => [id, i]));
  }, [locations]);
  const colorOf = (e: ScheduleEntry) => locationColor(e.locationId ? (colorIndex.get(e.locationId) ?? null) : null);

  const legend = useMemo(() => {
    const seen = new Map<string, string>();
    for (const e of entries) {
      if (e.locationId && e.locationName) seen.set(e.locationId, e.locationName);
    }
    return [...seen.entries()].sort((a, b) => a[1].localeCompare(b[1], "cs"));
  }, [entries]);

  const thisWeek = weekStart === addDays(localMonday(), 0);

  return (
    <div className="flex flex-col gap-4">
      {/* Toolbar */}
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
        <div className="flex items-center gap-1.5">
          <Button variant="outline" size="icon" onClick={() => go(addDays(weekStart, -7))} aria-label="Předchozí týden">
            <ChevronLeft className="h-4 w-4" />
          </Button>
          <Button variant="outline" size="icon" onClick={() => go(addDays(weekStart, 7))} aria-label="Další týden">
            <ChevronRight className="h-4 w-4" />
          </Button>
          <Button variant="outline" size="sm" disabled={thisWeek} onClick={() => go(localIso())}>
            Dnes
          </Button>
        </div>
        <h2 className="font-display text-xl">{formatRange(weekStart)}</h2>

        <div className="ml-auto flex flex-wrap items-center gap-2">
          <Select value={currentLocation} onChange={(e) => go(weekStart, e.target.value)} className="w-48">
            <option value="">Všechna místa</option>
            {locations.map((l) => (
              <option key={l.id} value={l.id}>
                {l.name}
              </option>
            ))}
          </Select>
          {canSubscribe && <CalendarSubscribeButton />}
          {!readOnly && (
            <Button size="sm" onClick={() => { setSlot(null); setOneOffOpen(true); }}>
              <Plus className="h-4 w-4" /> Přidat akci
            </Button>
          )}
        </div>
      </div>

      {/* Legend: colour = place */}
      {legend.length > 0 && (
        <ul className="flex flex-wrap gap-x-4 gap-y-1.5 text-xs text-[var(--muted-foreground)]">
          {legend.map(([id, name]) => (
            <li key={id} className="flex items-center gap-1.5 whitespace-nowrap">
              <span className="h-2.5 w-2.5 shrink-0 rounded-full" style={{ background: locationColor(colorIndex.get(id) ?? null) }} />
              {name}
            </li>
          ))}
        </ul>
      )}

      {entries.length === 0 && (
        <div className="flex items-center gap-2 rounded-[var(--radius-card)] border border-dashed border-[var(--border)] bg-[var(--background)] px-4 py-3 text-sm text-[var(--muted-foreground)]">
          <CalendarOff className="h-4 w-4 shrink-0" />
          V tomto týdnu nejsou žádné lekce.{!readOnly && " Kliknutím do kalendáře přidáš akci."}
        </div>
      )}

      <div className="hidden md:block">
        <WeekGrid
          entries={entries}
          weekStart={weekStart}
          colorOf={colorOf}
          onSelect={setDetail}
          onSlotClick={readOnly ? undefined : (date, time) => { setSlot({ date, time }); setOneOffOpen(true); }}
        />
      </div>
      <div className="md:hidden">
        <WeekAgenda entries={entries} weekStart={weekStart} colorOf={colorOf} onSelect={setDetail} />
      </div>

      {/* Lesson detail */}
      <Dialog open={detail !== null} onOpenChange={(o) => !o && setDetail(null)}>
        <DialogContent>
          {detail && (
            <>
              <DialogHeader>
                <DialogTitle className="flex items-center gap-2">
                  {detail.programName}
                  <Badge variant="info">{TYPE_LABEL[detail.type] ?? "Kroužek"}</Badge>
                  {detail.overrideType === "one_off" && <Badge variant="warning">Jednorázová</Badge>}
                  {detail.overrideType === "moved" && <Badge variant="warning">Přesunuto</Badge>}
                  {detail.status === "hidden" && <Badge variant="info">Skrytý z webu</Badge>}
                </DialogTitle>
              </DialogHeader>

              <div className="grid gap-3 text-sm">
                <Row icon={Clock} label="Čas">
                  {DAYS[detail.weekday - 1]} {detail.startTime}
                  {detail.endTime ? `–${detail.endTime}` : ""}
                  {detail.durationMin ? ` (${detail.durationMin} min)` : ""}
                </Row>
                <Row icon={CalendarRange} label="Období">
                  {formatDate(detail.validFrom)} – {formatDate(detail.validTo)}
                </Row>
                <Row icon={Users} label="Obsazenost">
                  {detail.capacity != null
                    ? `${detail.spotsTaken} / ${detail.capacity} dětí`
                    : `${detail.spotsTaken} dětí (bez limitu)`}
                </Row>
                {detail.locationName && (
                  <Row icon={MapPin} label="Místo">
                    {detail.locationName}
                    {detail.locationAddress ? `, ${detail.locationAddress}` : ""}
                  </Row>
                )}

                {(detail.contactName || detail.contactPhone || detail.contactEmail) && (
                  <div className="rounded-md border border-[var(--border)] p-3">
                    <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-[var(--muted-foreground)]">
                      Kontaktní osoba
                    </p>
                    <div className="grid gap-1.5">
                      {detail.contactName && (
                        <Row icon={UserIcon} label="">
                          {detail.contactName}
                        </Row>
                      )}
                      {detail.contactPhone && (
                        <Row icon={Phone} label="">
                          <a href={`tel:${detail.contactPhone}`} className="hover:underline">
                            {detail.contactPhone}
                          </a>
                        </Row>
                      )}
                      {detail.contactEmail && (
                        <Row icon={Mail} label="">
                          <a href={`mailto:${detail.contactEmail}`} className="hover:underline">
                            {detail.contactEmail}
                          </a>
                        </Row>
                      )}
                    </div>
                  </div>
                )}
              </div>

              {!readOnly && (
              <div className="mt-4 flex flex-wrap justify-end gap-2 border-t border-[var(--border)] pt-4">
                {detail.overrideId ? (
                  // One-off or moved lesson: allow removing the override.
                  <Button
                    variant="outline"
                    size="sm"
                    className="text-[var(--destructive)]"
                    disabled={isPending}
                    onClick={async () => {
                      if (await confirm({ message: "Opravdu odstranit tuto úpravu termínu?", danger: true, confirmLabel: "Odebrat" }))
                        runAction(() => deleteOverride(detail.overrideId!));
                    }}
                  >
                    <Trash2 className="h-4 w-4" /> Odebrat
                  </Button>
                ) : (
                  // Regular recurring occurrence: cancel or move this specific date.
                  <>
                    <Button
                      variant="outline"
                      size="sm"
                      className="text-[var(--destructive)]"
                      disabled={isPending}
                      onClick={async () => {
                        if (await confirm({ message: `Zrušit termín ${formatDate(detail.date)} (${detail.programName})? Např. svátek nebo zavřeno.`, danger: true, confirmLabel: "Zrušit termín" }))
                          runAction(() => cancelLesson(detail.programId, detail.date, "zrušeno"));
                      }}
                    >
                      <CalendarX className="h-4 w-4" /> Zrušit termín
                    </Button>
                    <Button variant="outline" size="sm" disabled={isPending} onClick={() => setMoveFor(detail)}>
                      <CalendarClock className="h-4 w-4" /> Přesunout
                    </Button>
                  </>
                )}
                {detail.programId && (
                  <Button variant="outline" size="sm" asChild>
                    <Link href={`/admin/registrace?program=${detail.programId}`}>Registrace</Link>
                  </Button>
                )}
              </div>
              )}
            </>
          )}
        </DialogContent>
      </Dialog>

      {/* Move a recurring occurrence */}
      <MoveDialog
        entry={moveFor}
        locations={locations}
        onClose={() => setMoveFor(null)}
        onSubmit={(body) => runAction(() => moveLesson(body), () => setMoveFor(null))}
        pending={isPending}
      />

      {/* Add a one-off lesson/event */}
      <OneOffDialog
        open={oneOffOpen}
        programs={programs}
        locations={locations}
        defaultLocation={currentLocation}
        initial={slot}
        onClose={() => setOneOffOpen(false)}
        onSubmit={(body) => runAction(() => addOneOffLesson(body), () => setOneOffOpen(false))}
        pending={isPending}
      />
    </div>
  );
}

/** Monday of the current week in the browser's timezone. */
function localMonday(): string {
  const d = new Date();
  const day = d.getDay() || 7;
  d.setDate(d.getDate() - (day - 1));
  return localIso(d);
}
