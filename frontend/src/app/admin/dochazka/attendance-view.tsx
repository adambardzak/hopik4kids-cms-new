"use client";

import { useEffect, useState, useTransition } from "react";
import { Check, X, CircleAlert, Save, BarChart3, CalendarClock } from "lucide-react";
import type { AttendanceRow, AttendanceStats, AttendanceStatus, Program } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/select";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import {
  saveAttendance,
  fetchAttendanceRoster,
  fetchAttendanceStats,
} from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";

const WEEKDAYS = ["", "Po", "Út", "St", "Čt", "Pá", "So", "Ne"];

const STATUS_META: Record<AttendanceStatus, { label: string; icon: typeof Check; hover: string; active: string; activeStyle: React.CSSProperties }> = {
  present: {
    label: "Přítomen",
    icon: Check,
    hover: "hover:text-success",
    active: "text-white",
    activeStyle: { background: "var(--success-solid)", borderColor: "var(--success-solid)" },
  },
  excused: {
    label: "Omluven",
    icon: CircleAlert,
    hover: "hover:text-warning",
    active: "text-white",
    activeStyle: { background: "var(--warning-solid)", borderColor: "var(--warning-solid)" },
  },
  absent: {
    label: "Nepřítomen",
    icon: X,
    hover: "hover:text-danger",
    active: "text-white",
    activeStyle: { background: "var(--danger-solid)", borderColor: "var(--danger-solid)" },
  },
};

/** Next date (>= today) matching the program's weekday, as ISO. */
function nextLessonDate(weekday?: number | null): string {
  const today = new Date();
  if (!weekday) return today.toISOString().slice(0, 10);
  const d = new Date(today);
  for (let i = 0; i < 7; i++) {
    if (((d.getDay() + 6) % 7) + 1 === weekday) break; // getDay: Sun=0 -> ISO
    d.setDate(d.getDate() + 1);
  }
  return d.toISOString().slice(0, 10);
}

type Draft = Record<string, { status: AttendanceStatus | null; note: string }>;

export function AttendanceView({ programs }: { programs: Program[] }) {
  const toast = useToast();
  const confirm = useConfirm();
  const [programId, setProgramId] = useState(programs[0]?.id ?? "");
  const program = programs.find((p) => p.id === programId);
  const [date, setDate] = useState(() => nextLessonDate(programs[0]?.weekday));
  // Until the user picks a date themselves, follow the schedule (skips cancelled / moved lessons).
  const [autoDate, setAutoDate] = useState(true);
  const [rows, setRows] = useState<AttendanceRow[]>([]);
  const [draft, setDraft] = useState<Draft>({});
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState(false);
  const [dirty, setDirty] = useState(false);
  const [saved, setSaved] = useState(false);
  const [isPending, startTransition] = useTransition();
  const [stats, setStats] = useState<AttendanceStats | null>(null);
  const [showStats, setShowStats] = useState(false);

  // Load roster on program/date change.
  useEffect(() => {
    if (!programId || !date) return;
    setLoading(true);
    setLoadError(false);
    setSaved(false);
    fetchAttendanceRoster(programId, date).then((res) => {
      if (!res.ok) {
        setLoadError(true);
        setRows([]);
        setDraft({});
        setLoading(false);
        return;
      }
      setRows(res.items);
      const d: Draft = {};
      for (const r of res.items) d[r.childId] = { status: r.status, note: r.note ?? "" };
      setDraft(d);
      setDirty(false);
      setLoading(false);
    });
  }, [programId, date]);

  // Per-child totals for the selected program, shown inline in the roster (loaded up-front, not only
  // behind the "Statistiky" button) and refreshed after each save.
  function loadStats() {
    if (!programId) return;
    fetchAttendanceStats(programId).then((res) => {
      setStats(res.stats);
      const next = res.stats?.plan?.nextDate;
      if (autoDate && next) setDate(next);
    });
  }
  useEffect(() => {
    setStats(null);
    loadStats();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [programId]);
  const totalsByChild = new Map((stats?.children ?? []).map((c) => [c.childId, c]));

  function confirmDiscard(): Promise<boolean> {
    if (!dirty) return Promise.resolve(true);
    return confirm({ message: "Máš neuložené změny v docházce. Opravdu je zahodit?", danger: true, confirmLabel: "Zahodit" });
  }

  async function onProgramChange(id: string) {
    if (!(await confirmDiscard())) return;
    setProgramId(id);
    setAutoDate(true);
    const p = programs.find((x) => x.id === id);
    setDate(nextLessonDate(p?.weekday));
    setShowStats(false);
  }

  async function onDateChange(newDate: string) {
    if (!(await confirmDiscard())) return;
    setAutoDate(false);
    setDate(newDate);
  }

  function setStatus(childId: string, status: AttendanceStatus) {
    setDraft((d) => ({
      ...d,
      [childId]: { ...d[childId], status: d[childId]?.status === status ? null : status },
    }));
    setDirty(true);
    setSaved(false);
  }

  function setNote(childId: string, note: string) {
    setDraft((d) => ({ ...d, [childId]: { ...d[childId], note } }));
    setDirty(true);
    setSaved(false);
  }

  function markAllPresent() {
    setDraft((d) => {
      const next = { ...d };
      for (const r of rows) next[r.childId] = { ...next[r.childId], status: "present" };
      return next;
    });
    setDirty(true);
    setSaved(false);
  }

  function save() {
    const entries = rows.map((r) => ({
      childId: r.childId,
      status: draft[r.childId]?.status ?? null,
      note: draft[r.childId]?.note ?? null,
    }));
    startTransition(async () => {
      const res = await saveAttendance(programId, date, entries);
      if (res.ok) {
        setSaved(true);
        setDirty(false);
        loadStats();
      } else {
        toast.error(res.error ?? "Uložení selhalo");
      }
    });
  }

  function openStats() {
    setShowStats(true);
    fetchAttendanceStats(programId).then((res) => setStats(res.stats));
  }

  const recordedCount = Object.values(draft).filter((x) => x.status).length;
  const presentCount = rows.filter((r) => draft[r.childId]?.status === "present").length;

  return (
    <div className="space-y-4">
      {/* Controls */}
      <div className="flex flex-wrap items-end gap-2">
        <div className="flex flex-col gap-1.5">
          <Label className="text-xs">Program</Label>
          <Select value={programId} onChange={(e) => onProgramChange(e.target.value)} className="w-full sm:w-64">
            {programs.map((p) => (
              <option key={p.id} value={p.id}>
                {WEEKDAYS[p.weekday ?? 0]} {p.time ?? ""} · {p.name}
              </option>
            ))}
          </Select>
        </div>
        <div className="flex flex-col gap-1.5">
          <Label className="text-xs">Datum lekce</Label>
          <Input type="date" value={date} onChange={(e) => onDateChange(e.target.value)} className="w-44" />
        </div>
        <div className="ml-auto flex gap-2">
          <Button variant="outline" size="sm" onClick={openStats}>
            <BarChart3 className="h-4 w-4" /> Statistiky
          </Button>
        </div>
      </div>

      <LessonPlanBar plan={stats?.plan ?? null} />

      {showStats ? (
        <StatsPanel stats={stats} onClose={() => setShowStats(false)} programName={program?.name ?? ""} />
      ) : (
        <>
          {loadError && (
            <div className="panel-danger rounded-lg border p-4 text-sm">
              Nepodařilo se načíst docházku. Zkontroluj připojení a zkus to prosím znovu.
            </div>
          )}
          {/* Sticky so the live "present" counter and Save stay visible while scrolling the roster. */}
          <div className="sticky top-0 z-10 -mx-1 flex flex-col gap-2 rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] px-3 py-2 shadow-[var(--shadow-card)] sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-center gap-3">
              <span
                className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-base font-bold tabular-nums text-white"
                style={{ background: "var(--success-solid)" }}
                aria-live="polite"
              >
                <Check className="h-4 w-4" /> Přítomno: {loading ? "…" : `${presentCount} / ${rows.length}`}
              </span>
              <p className="text-sm text-[var(--muted-foreground)]">
                {loading ? "Načítám…" : `zaznamenáno ${recordedCount}`}
              </p>
            </div>
            <div className="flex items-center gap-2">
              <Button variant="outline" size="sm" className="flex-1 sm:flex-none" onClick={markAllPresent} disabled={loading || rows.length === 0}>
                <Check className="h-4 w-4" /> Všichni přítomni
              </Button>
              <Button size="sm" className="flex-1 sm:flex-none" onClick={save} disabled={isPending || loading || rows.length === 0}>
                <Save className="h-4 w-4" /> {saved ? "Uloženo ✓" : isPending ? "Ukládám…" : "Uložit"}
              </Button>
            </div>
          </div>

          {/* Phone: one card per child with big tap targets (trainers mark attendance standing in a gym). */}
          <div className="space-y-2 md:hidden">
            {rows.map((r) => {
              const cur = draft[r.childId]?.status ?? null;
              return (
                <div key={r.childId} className="rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] p-3 shadow-[var(--shadow-card)]">
                  <p className="mb-2 font-semibold">{r.childName}</p>
                  <div className="grid grid-cols-3 gap-2">
                    {(Object.keys(STATUS_META) as AttendanceStatus[]).map((s) => {
                      const meta = STATUS_META[s];
                      const Icon = meta.icon;
                      const isActive = cur === s;
                      return (
                        <button
                          key={s}
                          onClick={() => setStatus(r.childId, s)}
                          aria-pressed={isActive}
                          style={isActive ? meta.activeStyle : undefined}
                          className={`flex h-12 flex-col items-center justify-center gap-0.5 rounded-[var(--radius-control)] border text-[11px] font-semibold transition-colors ${
                            isActive ? meta.active : "border-[var(--border)] text-[var(--muted-foreground)] active:bg-[var(--muted)]"
                          }`}
                        >
                          <Icon className="h-4 w-4" />
                          {meta.label}
                        </button>
                      );
                    })}
                  </div>
                  <Input
                    className="mt-2 h-9"
                    placeholder="Poznámka"
                    value={draft[r.childId]?.note ?? ""}
                    onChange={(e) => setNote(r.childId, e.target.value)}
                  />
                </div>
              );
            })}
          </div>

          <div className="hidden rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] md:block">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Dítě</TableHead>
                  <TableHead className="min-w-[240px]">Stav</TableHead>
                  <TableHead className="hidden whitespace-nowrap md:table-cell">Docházka celkem</TableHead>
                  <TableHead>Poznámka</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {rows.map((r) => {
                  const t = totalsByChild.get(r.childId);
                  const cur = draft[r.childId]?.status ?? null;
                  return (
                    <TableRow key={r.childId}>
                      <TableCell className="font-medium">{r.childName}</TableCell>
                      <TableCell>
                        <div className="inline-flex overflow-hidden rounded-lg border border-[var(--border)]">
                          {(Object.keys(STATUS_META) as AttendanceStatus[]).map((s, i) => {
                            const meta = STATUS_META[s];
                            const Icon = meta.icon;
                            const isActive = cur === s;
                            return (
                              <button
                                key={s}
                                onClick={() => setStatus(r.childId, s)}
                                title={meta.label}
                                aria-label={meta.label}
                                aria-pressed={isActive}
                                style={isActive ? meta.activeStyle : undefined}
                                className={`inline-flex items-center gap-1.5 px-3 py-2 text-xs font-medium transition-colors ${
                                  i > 0 ? "border-l border-[var(--border)]" : ""
                                } ${
                                  isActive
                                    ? meta.active
                                    : `text-[var(--muted-foreground)] hover:bg-[var(--muted)] ${meta.hover}`
                                }`}
                              >
                                <Icon className="h-4 w-4" />
                                <span className="hidden sm:inline">{meta.label}</span>
                              </button>
                            );
                          })}
                        </div>
                      </TableCell>
                      <TableCell className="hidden whitespace-nowrap text-sm md:table-cell">
                        {t ? (
                          <span className="inline-flex gap-3 tabular-nums" title="Přítomen / omluven / nepřítomen">
                            <span className="text-success">{t.present}×</span>
                            <span className="text-warning">{t.excused}×</span>
                            <span className="text-danger">{t.absent}×</span>
                          </span>
                        ) : (
                          <span className="text-[var(--muted-foreground)]">—</span>
                        )}
                      </TableCell>
                      <TableCell>
                        <Input
                          className="h-8"
                          placeholder="—"
                          value={draft[r.childId]?.note ?? ""}
                          onChange={(e) => setNote(r.childId, e.target.value)}
                        />
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </div>
        </>
      )}
    </div>
  );
}

function StatsPanel({
  stats,
  onClose,
  programName,
}: {
  stats: AttendanceStats | null;
  onClose: () => void;
  programName: string;
}) {
  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-semibold">Statistiky docházky — {programName}</h2>
        <Button variant="outline" size="sm" onClick={onClose}>
          Zpět na zápis
        </Button>
      </div>

      {!stats || (stats.children.length === 0 && stats.lessons.length === 0) ? (
        <Card>
          <CardContent className="p-6 text-sm text-[var(--muted-foreground)]">
            Zatím žádná zaznamenaná docházka pro tento program.
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 lg:grid-cols-2">
          <Card>
            <CardHeader>
              <CardTitle className="text-base">Podle dítěte</CardTitle>
            </CardHeader>
            <CardContent className="p-0">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>Dítě</TableHead>
                    <TableHead className="text-center">Přítomen</TableHead>
                    <TableHead className="text-center">Omluven</TableHead>
                    <TableHead className="text-center">Nepřít.</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {stats.children.map((c) => (
                    <TableRow key={c.childId}>
                      <TableCell className="font-medium">{c.childName}</TableCell>
                      <TableCell className="text-center text-success">{c.present}</TableCell>
                      <TableCell className="text-center text-warning">{c.excused}</TableCell>
                      <TableCell className="text-center text-danger">{c.absent}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="text-base">Podle lekce</CardTitle>
            </CardHeader>
            <CardContent className="p-0">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>Datum</TableHead>
                    <TableHead className="text-center">Přítomno</TableHead>
                    <TableHead className="text-center">Omluveno</TableHead>
                    <TableHead className="text-center">Nepřítomno</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {stats.lessons.map((l) => (
                    <TableRow key={l.date}>
                      <TableCell className="font-medium">
                        {new Date(l.date).toLocaleDateString("cs-CZ")}
                      </TableCell>
                      <TableCell className="text-center text-success">{l.present}</TableCell>
                      <TableCell className="text-center text-warning">{l.excused}</TableCell>
                      <TableCell className="text-center text-danger">{l.absent}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  );
}

const fmtDate = (iso: string) => new Date(iso).toLocaleDateString("cs-CZ");

/** Held vs. remaining lessons of the program — from the schedule, so it works without attendance too. */
function LessonPlanBar({ plan }: { plan: AttendanceStats["plan"] }) {
  if (!plan || plan.total === 0) return null;
  const pct = Math.round((plan.done / plan.total) * 100);
  return (
    <div className="rounded-lg border border-[var(--border)] bg-[var(--background)] px-4 py-3">
      <div className="flex flex-wrap items-center gap-x-5 gap-y-1 text-sm">
        <span className="inline-flex items-center gap-2 font-semibold">
          <CalendarClock className="h-4 w-4 text-[var(--accent)]" />
          Zbývá {plan.remaining} {lessonWord(plan.remaining)} z {plan.total}
        </span>
        <span className="text-[var(--muted-foreground)]">odučeno {plan.done}</span>
        {plan.nextDate && <span className="text-[var(--muted-foreground)]">další {fmtDate(plan.nextDate)}</span>}
        <span className="text-[var(--muted-foreground)]">
          {fmtDate(plan.validFrom)} – {fmtDate(plan.validTo)}
        </span>
      </div>
      <div className="mt-2 h-1.5 overflow-hidden rounded-full bg-[var(--muted)]">
        <div className="h-full rounded-full" style={{ width: `${pct}%`, background: "var(--success-solid)" }} />
      </div>
    </div>
  );
}

function lessonWord(n: number): string {
  return n >= 1 && n <= 4 ? "lekce" : "lekcí";
}
