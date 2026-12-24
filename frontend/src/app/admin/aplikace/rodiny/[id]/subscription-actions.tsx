"use client";

import { useRouter } from "next/navigation";
import { useState, useTransition } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { setFamilyPremium } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { addDays, formatDate, pragueToday } from "@/lib/family-app";
import { Textarea } from "@/components/ui/textarea";

// Mirrors AdminFamilyService limits.
const MAX_NOTE = 500;
const MAX_YEARS = 5;

/** Grant free access until a date, or revoke it. Store subscriptions are not touched. */
export function SubscriptionActions({
  familyId,
  manualUntil,
  manualNote,
}: {
  familyId: string;
  manualUntil: string | null;
  manualNote: string | null;
}) {
  const [dialog, setDialog] = useState<"grant" | "revoke" | null>(null);
  const hasGrant = manualUntil != null && new Date(manualUntil).getTime() > Date.now();

  return (
    <div className="flex flex-wrap gap-2">
      <Button variant="outline" size="sm" onClick={() => setDialog("grant")}>
        {hasGrant ? "Změnit přístup zdarma" : "Dát přístup zdarma"}
      </Button>
      {manualUntil != null && (
        <Button
          variant="outline"
          size="sm"
          className="text-[var(--destructive)]"
          onClick={() => setDialog("revoke")}
        >
          Zrušit přístup zdarma
        </Button>
      )}
      {dialog === "grant" && (
        <GrantDialog
          familyId={familyId}
          manualUntil={hasGrant ? manualUntil : null}
          manualNote={manualNote}
          onClose={() => setDialog(null)}
        />
      )}
      {dialog === "revoke" && <RevokeDialog familyId={familyId} onClose={() => setDialog(null)} />}
    </div>
  );
}

function GrantDialog({
  familyId,
  manualUntil,
  manualNote,
  onClose,
}: {
  familyId: string;
  manualUntil: string | null;
  manualNote: string | null;
  onClose: () => void;
}) {
  const router = useRouter();
  const toast = useToast();
  const today = pragueToday();
  const max = addDays(today, MAX_YEARS * 365);
  // manualUntil is 23:59:59 Prague of the picked day, so its Prague date is that day.
  const [until, setUntil] = useState(
    manualUntil
      ? new Date(manualUntil).toLocaleDateString("sv-SE", { timeZone: "Europe/Prague" })
      : addDays(today, 30),
  );
  const [note, setNote] = useState(manualNote ?? "");
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();

  function submit() {
    setError(null);
    if (!until || until < today || until > max) return setError(`Vyber datum od dneška do ${MAX_YEARS} let dopředu`);
    startTransition(async () => {
      const res = await setFamilyPremium(familyId, until, note.trim() || null);
      if (!res.ok) {
        setError(res.error ?? "Uložení selhalo");
        return;
      }
      toast.success(`Přístup zdarma do ${formatDate(`${until}T12:00:00Z`)}`);
      onClose();
      router.refresh();
    });
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Přístup zdarma</DialogTitle>
          <DialogDescription>
            Rodina bude mít plný přístup do konce vybraného dne, i když nemá předplatné v obchodě.
          </DialogDescription>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="premium-until">Zdarma do (včetně)</Label>
            <Input
              id="premium-until"
              type="date"
              min={today}
              max={max}
              value={until}
              onChange={(e) => setUntil(e.target.value)}
              className="w-44"
              autoFocus
            />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="premium-note">Poznámka</Label>
            <Textarea
              id="premium-note"
              className="min-h-20 rounded-md border border-[var(--border)] bg-transparent px-3 py-2 text-sm"
              maxLength={MAX_NOTE}
              placeholder="Např. Školka platí za celou třídu"
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
            <p className="text-xs text-[var(--muted-foreground)]">Jen pro admin, rodina ji neuvidí.</p>
          </div>
          {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={isPending}>
              Zrušit
            </Button>
            <Button type="submit" disabled={isPending}>
              {isPending ? "Ukládám…" : "Uložit"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}

function RevokeDialog({ familyId, onClose }: { familyId: string; onClose: () => void }) {
  const router = useRouter();
  const toast = useToast();
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();

  function submit() {
    setError(null);
    startTransition(async () => {
      const res = await setFamilyPremium(familyId, null, null);
      if (!res.ok) {
        setError(res.error ?? "Zrušení selhalo");
        return;
      }
      toast.success("Přístup zdarma zrušen");
      onClose();
      router.refresh();
    });
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Zrušit přístup zdarma</DialogTitle>
          <DialogDescription>
            Přístup zdarma i poznámka se smažou hned. Předplatné zaplacené v obchodě platí dál.
          </DialogDescription>
        </DialogHeader>
        {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
        <div className="flex justify-end gap-2">
          <Button type="button" variant="outline" onClick={onClose} disabled={isPending}>
            Zpět
          </Button>
          <Button type="button" variant="destructive" onClick={submit} disabled={isPending}>
            {isPending ? "Ruším…" : "Zrušit přístup"}
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  );
}
