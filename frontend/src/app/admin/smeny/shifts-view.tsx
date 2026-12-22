"use client";

import { useRouter } from "next/navigation";
import { useMemo, useState, useTransition } from "react";
import { CalendarPlus, Check, X, Clock, MapPin, Users2, Video, MessageSquare, Send } from "lucide-react";
import type { ShiftSlot } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import { signupShift, cancelShift, approveShift, rejectShift, addShiftNote, deleteShiftNote } from "@/lib/actions";
import { Input } from "@/components/ui/input";
import { EmptyState } from "@/components/page-header";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";

const WEEKDAYS = ["Ne", "Po", "Út", "St", "Čt", "Pá", "So"];

function fmtDate(iso: string) {
  const d = new Date(iso + "T00:00:00");
  return `${WEEKDAYS[d.getDay()]} ${d.getDate()}. ${d.getMonth() + 1}.`;
}

/** Slot length in hours from "HH:MM" start/end; 1 h when the end is unknown. */
function slotHours(s: ShiftSlot): number {
  const toMin = (t?: string | null) => {
    if (!t) return null;
    const [h, m] = t.split(":").map(Number);
    return h * 60 + m;
  };
  const a = toMin(s.startTime);
  const b = toMin(s.endTime);
  return a != null && b != null && b > a ? (b - a) / 60 : 1;
}

const fmtH = (h: number) => `${Math.round(h * 100) / 100} h`.replace(".", ",");

function statusBadge(status?: string | null) {
  if (status === "APPROVED") return <Badge variant="success">Potvrzeno</Badge>;
  // (PR filming signups are auto-confirmed, so they show "Potvrzeno" too.)
  if (status === "PENDING") return <Badge variant="warning">Čeká na schválení</Badge>;
  return null;
}

/** PR → trainers notes of one lesson. Everyone on the shift reads them; PR/owner/admin write. */
function ShiftNotes({ slot, canNote }: { slot: ShiftSlot; canNote: boolean }) {
  const router = useRouter();
  const toast = useToast();
  const [text, setText] = useState("");
  const [pending, start] = useTransition();

  if (slot.notes.length === 0 && !canNote) return null;

  function add() {
    if (!text.trim()) return;
    start(async () => {
      const res = await addShiftNote(slot.programId, slot.date, text.trim());
      if (!res.ok) {
        toast.error(res.error ?? "Poznámku se nepodařilo uložit");
        return;
      }
      setText("");
      router.refresh();
    });
  }

  function remove(id: string) {
    start(async () => {
      const res = await deleteShiftNote(id);
      if (!res.ok) toast.error(res.error ?? "Poznámku se nepodařilo smazat");
      else router.refresh();
    });
  }

  return (
    <div className="mt-3 space-y-1.5 border-t border-[var(--border)] pt-3">
      {slot.notes.length > 0 && (
        <p className="flex items-center gap-1.5 text-xs font-medium text-[var(--muted-foreground)]">
          <MessageSquare className="h-3.5 w-3.5" /> Vzkazy pro trenéry
        </p>
      )}
      {slot.notes.map((n) => (
        <div key={n.id} className="flex items-start justify-between gap-2 rounded-md bg-[var(--muted)] px-2.5 py-1.5 text-sm">
          <span>
            <span className="font-medium">{n.authorName}:</span> {n.text}
          </span>
          {(n.mine || canNote) && (
            <button
              title="Smazat vzkaz"
              disabled={pending}
              onClick={() => remove(n.id)}
              className="shrink-0 rounded p-0.5 text-[var(--muted-foreground)] hover:text-[var(--destructive)]"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      ))}
      {canNote && (
        <div className="flex gap-1.5">
          <Input
            value={text}
            maxLength={1000}
            onChange={(e) => setText(e.target.value)}
            onKeyDown={(e) => e.key === "Enter" && add()}
            placeholder="Vzkaz trenérům, např. natočte děti, jak běží proti kameře"
            className="h-8 text-sm"
          />
          <Button type="button" size="sm" variant="outline" disabled={pending || !text.trim()} onClick={add} title="Přidat vzkaz">
            <Send className="h-4 w-4" />
          </Button>
        </div>
      )}
    </div>
  );
}

export function ShiftsView({
  open,
  mine,
  canApprove,
  filming = false,
  canNote = false,
}: {
  open: ShiftSlot[];
  mine: ShiftSlot[];
  canApprove: boolean;
  /** Current user is the PR manager: signs up to film lessons (no trainer slot, no approval). */
  filming?: boolean;
  /** May write notes for the trainers (PR, owner, admin). */
  canNote?: boolean;
}) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [tab, setTab] = useState<"open" | "mine">("open");
  const [isPending, start] = useTransition();
  const [busyKey, setBusyKey] = useState<string | null>(null);

  const slots = tab === "open" ? open : mine;

  const byDate = useMemo(() => {
    const map = new Map<string, ShiftSlot[]>();
    for (const s of slots) {
      (map.get(s.date) ?? map.set(s.date, []).get(s.date)!).push(s);
    }
    return [...map.entries()].sort(([a], [b]) => a.localeCompare(b));
  }, [slots]);

  // Per-person totals over the listed period (admins): confirmed vs. waiting for approval.
  const totals = useMemo(() => {
    const map = new Map<string, { name: string; approved: number; pending: number; shifts: number }>();
    for (const s of open) {
      const h = slotHours(s);
      for (const p of s.signups) {
        if (p.status !== "APPROVED" && p.status !== "PENDING") continue;
        const t = map.get(p.trainerId) ?? { name: p.trainerName, approved: 0, pending: 0, shifts: 0 };
        if (p.status === "APPROVED") t.approved += h;
        else t.pending += h;
        t.shifts += 1;
        map.set(p.trainerId, t);
      }
    }
    return [...map.values()].sort((a, b) => a.name.localeCompare(b.name, "cs"));
  }, [open]);

  function act(key: string, fn: () => Promise<{ ok: boolean; error?: string }>) {
    setBusyKey(key);
    start(async () => {
      const res = await fn();
      setBusyKey(null);
      if (!res.ok) {
        toast.error(res.error ?? "Akce selhala");
        return;
      }
      router.refresh();
    });
  }

  return (
    <div>
      <div className="mb-4 inline-flex rounded-lg border border-[var(--border)] bg-[var(--background)] p-1">
        <button
          onClick={() => setTab("open")}
          className={cn(
            "rounded-md px-4 py-1.5 text-sm font-medium transition-colors",
            tab === "open" ? "" : "text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]",
          )}
          style={tab === "open" ? { background: "var(--accent)", color: "var(--accent-fg)" } : undefined}
        >
          Volné hodiny
        </button>
        <button
          onClick={() => setTab("mine")}
          className={cn(
            "rounded-md px-4 py-1.5 text-sm font-medium transition-colors",
            tab === "mine" ? "" : "text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]",
          )}
          style={tab === "mine" ? { background: "var(--accent)", color: "var(--accent-fg)" } : undefined}
        >
          Moje hodiny {mine.length > 0 && <span className="ml-1 opacity-70">({mine.length})</span>}
        </button>
      </div>

      {canApprove && tab === "open" && totals.length > 0 && (
        <div className="mb-6 rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <div className="border-b border-[var(--border)] px-4 py-2.5 text-sm font-semibold">
            Hodiny brigádníků v zobrazeném období
          </div>
          <table className="w-full text-sm">
            <thead>
              <tr className="text-left text-[var(--muted-foreground)]">
                <th className="px-4 py-2 font-medium">Brigádník</th>
                <th className="px-4 py-2 text-right font-medium">Potvrzeno</th>
                <th className="px-4 py-2 text-right font-medium">Čeká na schválení</th>
                <th className="px-4 py-2 text-right font-medium">Celkem</th>
              </tr>
            </thead>
            <tbody>
              {totals.map((t) => (
                <tr key={t.name} className="border-t border-[var(--border)]">
                  <td className="px-4 py-2 font-medium">{t.name}</td>
                  <td className="px-4 py-2 text-right tabular-nums text-success">{fmtH(t.approved)}</td>
                  <td className="px-4 py-2 text-right tabular-nums text-warning">{fmtH(t.pending)}</td>
                  <td className="px-4 py-2 text-right tabular-nums">{fmtH(t.approved + t.pending)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {byDate.length === 0 ? (
        <EmptyState
          icon={CalendarPlus}
          message={tab === "open" ? "Žádné hodiny v příštích 6 týdnech." : "Zatím nejsi přihlášený/á na žádnou hodinu."}
        />
      ) : (
        <div className="space-y-6">
          {byDate.map(([date, daySlots]) => (
            <div key={date}>
              <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-[var(--muted-foreground)]">
                {fmtDate(date)}
              </h3>
              <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {daySlots.map((s) => {
                  const key = `${s.programId}|${s.date}`;
                  const full = !filming && s.approvedCount >= s.trainersNeeded;
                  const filmers = s.signups.filter((p) => p.kind === "FILMING" && p.status === "APPROVED");
                  const busy = busyKey === key || (s.mySignupId ? busyKey === s.mySignupId : false);
                  return (
                    <div key={key} className="rounded-lg border border-[var(--border)] bg-[var(--background)] p-4">
                      <div className="mb-1 flex items-start justify-between gap-2">
                        <p className="font-medium leading-tight">{s.programName}</p>
                        {statusBadge(s.myStatus)}
                      </div>
                      <div className="space-y-1 text-sm text-[var(--muted-foreground)]">
                        {s.startTime && (
                          <p className="flex items-center gap-1.5">
                            <Clock className="h-3.5 w-3.5" />
                            {s.startTime}
                            {s.endTime ? `–${s.endTime}` : ""}
                          </p>
                        )}
                        {s.locationName && (
                          <p className="flex items-center gap-1.5">
                            <MapPin className="h-3.5 w-3.5" />
                            {s.locationName}
                          </p>
                        )}
                        <p className="flex items-center gap-1.5">
                          <Users2 className="h-3.5 w-3.5" />
                          {s.approvedCount}/{s.trainersNeeded} trenérů
                          {s.pendingCount > 0 && ` (+${s.pendingCount} čeká)`}
                        </p>
                        {filmers.length > 0 && (
                          <p className="flex items-center gap-1.5 font-medium text-info">
                            <Video className="h-3.5 w-3.5" />
                            Natáčí: {filmers.map((p) => p.trainerName).join(", ")}
                          </p>
                        )}
                      </div>

                      {/* Signed-up trainers (visible to admins for approval) */}
                      {canApprove && s.signups.length > 0 && (
                        <div className="mt-3 space-y-1.5 border-t border-[var(--border)] pt-3">
                          {s.signups.map((p) => (
                            <div key={p.signupId} className="flex items-center justify-between gap-2 text-sm">
                              <span className="flex items-center gap-1.5">
                                {p.trainerName}
                                {p.kind === "FILMING" && <Video className="h-3.5 w-3.5 text-info" aria-label="natáčení" />}
                                {p.status === "APPROVED" && <Check className="h-3.5 w-3.5 text-[var(--success,green)]" />}
                              </span>
                              {p.status === "APPROVED" && (
                                <button
                                  title="Zrušit potvrzení"
                                  disabled={isPending}
                                  onClick={async () => {
                                    if (!(await confirm({ message: `Zrušit ${p.trainerName} tuto hodinu? Odstraní se i z výkazů.`, danger: true, confirmLabel: "Zrušit hodinu" }))) return;
                                    act(p.signupId, () => cancelShift(p.signupId));
                                  }}
                                  className="rounded p-1 text-[var(--destructive)] hover:bg-[var(--muted)]"
                                >
                                  <X className="h-4 w-4" />
                                </button>
                              )}
                              {p.status === "PENDING" && (
                                <span className="flex gap-1">
                                  <button
                                    title="Schválit"
                                    disabled={isPending}
                                    onClick={() => act(p.signupId, () => approveShift(p.signupId))}
                                    className="rounded p-1 text-[var(--success,green)] hover:bg-[var(--muted)]"
                                  >
                                    <Check className="h-4 w-4" />
                                  </button>
                                  <button
                                    title="Zamítnout"
                                    disabled={isPending}
                                    onClick={() => act(p.signupId, () => rejectShift(p.signupId))}
                                    className="rounded p-1 text-[var(--destructive)] hover:bg-[var(--muted)]"
                                  >
                                    <X className="h-4 w-4" />
                                  </button>
                                </span>
                              )}
                            </div>
                          ))}
                        </div>
                      )}

                      {/* Co-trainers on this shift (read-only, visible to trainers so they know
                          who they're working with — not just the count). */}
                      {!canApprove && s.signups.some((p) => p.kind !== "FILMING") && (
                        <div className="mt-3 space-y-1 border-t border-[var(--border)] pt-3">
                          <p className="text-xs font-medium text-[var(--muted-foreground)]">
                            {filming ? "Trenéři:" : "Jde s tebou:"}
                          </p>
                          {s.signups.filter((p) => p.kind !== "FILMING").map((p) => (
                            <div key={p.signupId} className="flex items-center gap-1.5 text-sm">
                              {p.trainerName}
                              {p.status === "APPROVED" ? (
                                <Check className="h-3.5 w-3.5 text-[var(--success,green)]" />
                              ) : (
                                <span className="text-xs text-[var(--muted-foreground)]">(čeká na schválení)</span>
                              )}
                            </div>
                          ))}
                        </div>
                      )}

                      <ShiftNotes slot={s} canNote={canNote} />

                      <div className="mt-3">
                        {s.mySignupId ? (
                          <Button
                            variant="outline"
                            className="w-full"
                            disabled={busy}
                            onClick={() => act(s.mySignupId!, () => cancelShift(s.mySignupId!))}
                          >
                            {filming ? "Zrušit natáčení" : "Zrušit přihlášení"}
                          </Button>
                        ) : (
                          <Button
                            className="w-full"
                            disabled={busy || full}
                            onClick={() => act(key, () => signupShift(s.programId, s.date))}
                          >
                            {filming ? <Video className="h-4 w-4" /> : <CalendarPlus className="h-4 w-4" />}
                            {filming ? "Přijdu natáčet" : full ? "Obsazeno" : "Přihlásit se"}
                          </Button>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
