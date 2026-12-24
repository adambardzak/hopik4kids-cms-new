"use client";

import { useEffect, useState } from "react";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Select } from "@/components/ui/select";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { Location, Program, ScheduleEntry } from "@/lib/types";
import { formatDate } from "./schedule-utils";

export function Row({
  icon: Icon,
  label,
  children,
}: {
  icon: React.ComponentType<{ className?: string }>;
  label: string;
  children: React.ReactNode;
}) {
  return (
    <div className="flex items-start gap-2">
      <Icon className="mt-0.5 h-4 w-4 shrink-0 text-[var(--muted-foreground)]" />
      <div>
        {label && <span className="text-[var(--muted-foreground)]">{label}: </span>}
        <span className="font-medium">{children}</span>
      </div>
    </div>
  );
}

export function MoveDialog({
  entry,
  locations,
  onClose,
  onSubmit,
  pending,
}: {
  entry: ScheduleEntry | null;
  locations: Location[];
  onClose: () => void;
  onSubmit: (body: {
    programId: string;
    originalDate: string;
    newDate: string;
    newTime: string;
    durationMin?: number | null;
    locationId?: string | null;
  }) => void;
  pending: boolean;
}) {
  const [newDate, setNewDate] = useState("");
  const [newTime, setNewTime] = useState("");
  const [locationId, setLocationId] = useState("");

  useEffect(() => {
    if (entry) {
      setNewDate(entry.date);
      setNewTime(entry.startTime ?? "");
      setLocationId(entry.locationId ?? "");
    }
  }, [entry]);

  return (
    <Dialog open={entry !== null} onOpenChange={(o) => !o && onClose()}>
      <DialogContent>
        {entry && (
          <>
            <DialogHeader>
              <DialogTitle>Přesunout termín</DialogTitle>
            </DialogHeader>
            <p className="mb-3 text-sm text-[var(--muted-foreground)]">
              {entry.programName} — původně {formatDate(entry.date)} {entry.startTime}
            </p>
            <div className="grid gap-3">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5">
                  <Label>Nové datum</Label>
                  <Input type="date" value={newDate} onChange={(e) => setNewDate(e.target.value)} />
                </div>
                <div className="flex flex-col gap-1.5">
                  <Label>Nový čas</Label>
                  <Input type="time" value={newTime} onChange={(e) => setNewTime(e.target.value)} />
                </div>
              </div>
              <div className="flex flex-col gap-1.5">
                <Label>Místo (nepovinné)</Label>
                <Select value={locationId} onChange={(e) => setLocationId(e.target.value)}>
                  <option value="">Beze změny</option>
                  {locations.map((l) => (
                    <option key={l.id} value={l.id}>
                      {l.name}
                    </option>
                  ))}
                </Select>
              </div>
              <div className="mt-2 flex justify-end gap-2">
                <Button variant="outline" onClick={onClose} disabled={pending}>
                  Zrušit
                </Button>
                <Button
                  disabled={pending || !newDate || !newTime}
                  onClick={() =>
                    onSubmit({
                      programId: entry.programId,
                      originalDate: entry.date,
                      newDate,
                      newTime,
                      durationMin: entry.durationMin ?? null,
                      locationId: locationId || null,
                    })
                  }
                >
                  Přesunout
                </Button>
              </div>
            </div>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

export function OneOffDialog({
  open,
  programs,
  locations,
  defaultLocation,
  initial,
  onClose,
  onSubmit,
  pending,
}: {
  open: boolean;
  programs: Program[];
  locations: Location[];
  defaultLocation: string;
  /** Prefill when opened by clicking an empty slot in the grid. */
  initial?: { date: string; time: string } | null;
  onClose: () => void;
  onSubmit: (body: {
    programId?: string | null;
    title?: string | null;
    date: string;
    time: string;
    durationMin?: number | null;
    locationId?: string | null;
    trainersNeeded?: number | null;
    adminOnly?: boolean;
  }) => void;
  pending: boolean;
}) {
  const [programId, setProgramId] = useState("");
  const [title, setTitle] = useState("");
  const [date, setDate] = useState("");
  const [time, setTime] = useState("");
  const [duration, setDuration] = useState("");
  const [locationId, setLocationId] = useState(defaultLocation);
  const [trainersNeeded, setTrainersNeeded] = useState("");
  const [adminOnly, setAdminOnly] = useState(false);

  useEffect(() => {
    if (open) {
      setProgramId("");
      setTitle("");
      setDate(initial?.date ?? "");
      setTime(initial?.time ?? "");
      setDuration("");
      setLocationId(defaultLocation);
      setTrainersNeeded("");
      setAdminOnly(false);
    }
  }, [open, defaultLocation, initial]);

  const recurring = programs.filter((p) => p.weekday && p.time);

  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Přidat jednorázovou akci</DialogTitle>
        </DialogHeader>
        <div className="grid gap-3">
          <div className="flex flex-col gap-1.5">
            <Label>Program (náhradní lekce) — nebo nech prázdné pro vlastní akci</Label>
            <Select value={programId} onChange={(e) => setProgramId(e.target.value)}>
              <option value="">— vlastní akce (název níže) —</option>
              {recurring.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name}
                </option>
              ))}
            </Select>
          </div>
          {!programId && (
            <div className="flex flex-col gap-1.5">
              <Label>Název akce</Label>
              <Input
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder="Ukázková hodina pro rodiče"
              />
            </div>
          )}
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            <div className="flex flex-col gap-1.5">
              <Label>Datum</Label>
              <Input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label>Čas</Label>
              <Input type="time" value={time} onChange={(e) => setTime(e.target.value)} />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label>Délka (min)</Label>
              <Input type="number" value={duration} onChange={(e) => setDuration(e.target.value)} placeholder="60" />
            </div>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label>Místo (nepovinné)</Label>
            <Select value={locationId} onChange={(e) => setLocationId(e.target.value)}>
              <option value="">Bez místa</option>
              {locations.map((l) => (
                <option key={l.id} value={l.id}>
                  {l.name}
                </option>
              ))}
            </Select>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label>Počet trenérů (nepovinné)</Label>
            <Input
              type="number"
              min={1}
              value={trainersNeeded}
              onChange={(e) => setTrainersNeeded(e.target.value)}
              placeholder="1"
            />
          </div>
          <label className="flex items-center gap-2 text-sm">
            <Input
              type="checkbox"
              checked={adminOnly}
              onChange={(e) => setAdminOnly(e.target.checked)}
            />
            Vidí jen vedení (nezobrazovat trenérům/brigádníkům)
          </label>
          <div className="mt-2 flex justify-end gap-2">
            <Button variant="outline" onClick={onClose} disabled={pending}>
              Zrušit
            </Button>
            <Button
              disabled={pending || !date || !time || (!programId && !title.trim())}
              onClick={() =>
                onSubmit({
                  programId: programId || null,
                  title: programId ? null : title,
                  date,
                  time,
                  durationMin: duration ? Number(duration) : null,
                  locationId: locationId || null,
                  trainersNeeded: trainersNeeded ? Number(trainersNeeded) : null,
                  adminOnly,
                })
              }
            >
              Přidat
            </Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
