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

const WEEKDAYS_LONG = ["Neděle", "Pondělí", "Úterý", "Středa", "Čtvrtek", "Pátek", "Sobota"];
const longDay = (iso: string) => WEEKDAYS_LONG[new Date(iso + "T00:00:00").getDay()];
const shortDate = (iso: string) => {
  const d = new Date(iso + "T00:00:00");
  return `${d.getDate()}. ${d.getMonth() + 1}.`;
};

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
  const confirm = useConfirm();
  const [text, setText] = useState("");
  const [composing, setComposing] = useState(false);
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
      setComposing(false);
      router.refresh();
    });
  }

  async function remove(id: string) {
    if (!(await confirm({ message: "Smazat tento vzkaz?", danger: true, confirmLabel: "Smazat" }))) return;
    start(async () => {
      const res = await deleteShiftNote(id);
      if (!res.ok) toast.error(res.error ?? "Poznámku se nepodařilo smazat");
      else router.refresh();
    });
  }

  return (
    <div className="mt-3 space-y-2 border-t border-[var(--border)] pt-3">
      {slot.notes.map((n) => (
        <div key={n.id} className="flex items-start justify-between gap-2 rounded-[var(--radius-control)] bg-[var(--muted)] px-3 py-2 text-sm">
          <span className="flex items-start gap-2">
            <MessageSquare className="mt-0.5 h-4 w-4 shrink-0 text-[var(--muted-foreground)]" />
            <span>
              <span className="font-semibold">{n.authorName}:</span> {n.text}
            </span>
          </span>
          {(n.mine || canNote) && (
            <button
              title="Smazat vzkaz"
              aria-label="Smazat vzkaz"
              disabled={pending}
              onClick={() => remove(n.id)}
              className="shrink-0 rounded p-1 text-[var(--muted-foreground)] hover:text-[var(--destructive)]"
            >
              <X className="h-4 w-4" />
            </button>
          )}
        </div>
      ))}
      {canNote &&
        (composing ? (
          <div className="flex gap-2">
            <Input
              autoFocus
              value={text}
              maxLength={1000}
              onChange={(e) => setText(e.target.value)}
              onKeyDown={(e) => e.key === "Enter" && add()}
              placeholder="Např. natočte děti, jak běží proti kameře"
            />
            <Button type="button" onClick={add} disabled={pending || !text.trim()}>
              <Send className="h-4 w-4" /> Odeslat
            </Button>
            <Button type="button" variant="ghost" onClick={() => setComposing(false)} aria-label="Zrušit">
              <X className="h-4 w-4" />
            </Button>
          </div>
        ) : (
          <Button type="button" variant="ghost" size="sm" onClick={() => setComposing(true)}>
            <MessageSquare className="h-4 w-4" /> Vzkaz trenérům
          </Button>
        ))}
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
        <div className="space-y-8">
          {byDate.map(([date, daySlots]) => (
            <section key={date} className="md:grid md:grid-cols-[9rem_1fr] md:gap-6">
              <h3 className="mb-3 md:sticky md:top-0 md:mb-0 md:self-start md:pt-3">
                <span className="block text-sm font-medium text-[var(--muted-foreground)]">{longDay(date)}</span>
                <span className="font-display text-2xl font-bold tabular-nums">{shortDate(date)}</span>
              </h3>
              <div className="space-y-3">
                {daySlots.map((s) => {
                  const key = `${s.programId}|${s.date}`;
                  const full = !filming && s.approvedCount >= s.trainersNeeded;
                  const filmers = s.signups.filter((p) => p.kind === "FILMING" && p.status === "APPROVED");
                  const busy = busyKey === key || (s.mySignupId ? busyKey === s.mySignupId : false);
                  return (
                    <div key={key} className="rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] p-4 shadow-[var(--shadow-card)]">
                      <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between md:gap-6">
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-base font-semibold leading-tight">{s.programName}</p>
                            {statusBadge(s.myStatus)}
                          </div>
                          <div className="mt-1.5 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-[var(--muted-foreground)]">
                            {s.startTime && (
                              <span className="flex items-center gap-1.5 tabular-nums">
                                <Clock className="h-3.5 w-3.5" />
                                {s.startTime}
                                {s.endTime ? `–${s.endTime}` : ""}
                              </span>
                            )}
                            {s.locationName && (
                              <span className="flex items-center gap-1.5">
                                <MapPin className="h-3.5 w-3.5" />
                                {s.locationName}
                              </span>
                            )}
                            <span className="flex items-center gap-1.5">
                              <Users2 className="h-3.5 w-3.5" />
                              {s.approvedCount}/{s.trainersNeeded} trenérů
                              {s.pendingCount > 0 && ` (+${s.pendingCount} čeká)`}
                            </span>
                            {filmers.length > 0 && (
                              <span className="flex items-center gap-1.5 font-medium text-info">
                                <Video className="h-3.5 w-3.5" />
                                Natáčí: {filmers.map((p) => p.trainerName).join(", ")}
                              </span>
                            )}
                          </div>
                        </div>
                        <div className="shrink-0 md:w-48">
                          {s.mySignupId ? (
                            <Button
                              variant="outline"
                              className="w-full"
                              disabled={busy}
                              onClick={async () => {
                                if (!(await confirm({ message: filming ? "Zrušit natáčení této hodiny?" : "Opravdu zrušit přihlášení na tuto hodinu?", danger: true, confirmLabel: "Zrušit přihlášení", cancelLabel: "Ponechat" }))) return;
                                act(s.mySignupId!, () => cancelShift(s.mySignupId!));
                              }}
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

                      {/* Signed-up trainers (admins approve here) */}
                      {canApprove && s.signups.length > 0 && (
                        <div className="mt-3 flex flex-wrap gap-2 border-t border-[var(--border)] pt-3">
                          {s.signups.map((p) => (
                            <div key={p.signupId} className="flex items-center gap-1.5 rounded-full border border-[var(--border)] py-1 pl-3 pr-1.5 text-sm">
                              <span className="flex items-center gap-1.5">
                                {p.trainerName}
                                {p.kind === "FILMING" && <Video className="h-3.5 w-3.5 text-info" aria-label="natáčení" />}
                                {p.status === "PENDING" && <span className="text-xs text-warning">čeká</span>}
                              </span>
                              {p.status === "APPROVED" && (
                                <button
                                  title="Zrušit potvrzení"
                                  aria-label={`Zrušit ${p.trainerName} tuto hodinu`}
                                  disabled={isPending}
                                  onClick={async () => {
                                    if (!(await confirm({ message: `Zrušit ${p.trainerName} tuto hodinu? Odstraní se i z výkazů.`, danger: true, confirmLabel: "Zrušit hodinu" }))) return;
                                    act(p.signupId, () => cancelShift(p.signupId));
                                  }}
                                  className="rounded-full p-1 text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--destructive)]"
                                >
                                  <X className="h-4 w-4" />
                                </button>
                              )}
                              {p.status === "PENDING" && (
                                <span className="flex">
                                  <button
                                    title="Schválit"
                                    aria-label={`Schválit ${p.trainerName}`}
                                    disabled={isPending}
                                    onClick={() => act(p.signupId, () => approveShift(p.signupId))}
                                    className="rounded-full p-1 text-success hover:bg-[var(--muted)]"
                                  >
                                    <Check className="h-4 w-4" />
                                  </button>
                                  <button
                                    title="Zamítnout"
                                    aria-label={`Zamítnout ${p.trainerName}`}
                                    disabled={isPending}
                                    onClick={async () => {
                                      if (!(await confirm({ message: `Zamítnout přihlášení: ${p.trainerName}?`, danger: true, confirmLabel: "Zamítnout" }))) return;
                                      act(p.signupId, () => rejectShift(p.signupId));
                                    }}
                                    className="rounded-full p-1 text-[var(--destructive)] hover:bg-[var(--muted)]"
                                  >
                                    <X className="h-4 w-4" />
                                  </button>
                                </span>
                              )}
                            </div>
                          ))}
                        </div>
                      )}

                      {/* Co-trainers (read-only) so a trainer knows who they work with. */}
                      {!canApprove && s.signups.some((p) => p.kind !== "FILMING") && (
                        <p className="mt-3 flex flex-wrap items-center gap-x-3 gap-y-1 border-t border-[var(--border)] pt-3 text-sm">
                          <span className="text-[var(--muted-foreground)]">{filming ? "Trenéři:" : "Jde s tebou:"}</span>
                          {s.signups.filter((p) => p.kind !== "FILMING").map((p) => (
                            <span key={p.signupId} className="inline-flex items-center gap-1">
                              {p.trainerName}
                              {p.status === "APPROVED" ? (
                                <Check className="h-3.5 w-3.5 text-success" />
                              ) : (
                                <span className="text-xs text-[var(--muted-foreground)]">(čeká na schválení)</span>
                              )}
                            </span>
                          ))}
                        </p>
                      )}

                      <ShiftNotes slot={s} canNote={canNote} />
                    </div>
                  );
                })}
              </div>
            </section>
          ))}
        </div>
      )}
    </div>
  );
}
