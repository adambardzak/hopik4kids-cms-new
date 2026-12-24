"use client";

import { useRouter } from "next/navigation";
import { useState, useTransition } from "react";
import { Coins, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/select";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { adjustFamilyPoints, deleteFamily } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { formatNumber, pointsLabel } from "@/lib/family-app";
import { Textarea } from "@/components/ui/textarea";

// Mirrors AdminFamilyService limits.
const MAX_ADJUST = 100_000;
const MAX_NOTE = 500;

/** A profile whose points can be adjusted (points belong to profiles, docs/app-v2.md §1). */
export interface PointsProfile {
  id: string;
  nickname: string;
  balance: number;
}

export function FamilyActions({
  familyId,
  profiles,
  parentEmails,
}: {
  familyId: string;
  profiles: PointsProfile[];
  parentEmails: string[];
}) {
  const [dialog, setDialog] = useState<"points" | "delete" | null>(null);

  return (
    <div className="flex flex-wrap gap-2">
      <Button variant="outline" onClick={() => setDialog("points")} disabled={profiles.length === 0}>
        <Coins className="h-4 w-4" /> Upravit body
      </Button>
      <Button variant="outline" className="text-[var(--destructive)]" onClick={() => setDialog("delete")}>
        <Trash2 className="h-4 w-4" /> Smazat domácnost
      </Button>
      {dialog === "points" && (
        <PointsDialog familyId={familyId} profiles={profiles} onClose={() => setDialog(null)} />
      )}
      {dialog === "delete" && (
        <DeleteDialog familyId={familyId} parentEmails={parentEmails} onClose={() => setDialog(null)} />
      )}
    </div>
  );
}

function PointsDialog({
  familyId,
  profiles,
  onClose,
}: {
  familyId: string;
  profiles: PointsProfile[];
  onClose: () => void;
}) {
  const router = useRouter();
  const toast = useToast();
  const [profileId, setProfileId] = useState(profiles[0]?.id ?? "");
  const balance = profiles.find((x) => x.id === profileId)?.balance ?? 0;
  const [sign, setSign] = useState<1 | -1>(1);
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();

  const n = Number(amount);
  const valid = amount.trim() !== "" && Number.isInteger(n) && n > 0;
  const delta = valid ? sign * n : 0;

  function submit() {
    setError(null);
    if (!valid || n > MAX_ADJUST) return setError(`Zadej počet bodů (celé číslo 1 až ${formatNumber(MAX_ADJUST)})`);
    if (balance + delta < 0) return setError(`Zůstatek by klesl pod nulu, profil má ${pointsLabel(balance)}`);
    if (!note.trim()) return setError("Napiš důvod úpravy");
    startTransition(async () => {
      const res = await adjustFamilyPoints(familyId, profileId, delta, note.trim());
      if (!res.ok) {
        setError(res.error ?? "Úprava bodů selhala");
        return;
      }
      toast.success(delta > 0 ? `Přidáno ${pointsLabel(delta)}` : `Odebráno ${pointsLabel(-delta)}`);
      onClose();
      router.refresh();
    });
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Upravit body</DialogTitle>
          <DialogDescription>
            Úprava se zapíše do knihy bodů vybraného profilu jako „Úprava od Hopíka" i s důvodem. Domácnost ji
            uvidí v aplikaci.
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
            <Label htmlFor="adjust-profile">Profil</Label>
            <Select id="adjust-profile" value={profileId} onChange={(e) => setProfileId(e.target.value)}>
              {profiles.map((x) => (
                <option key={x.id} value={x.id}>
                  {x.nickname} ({pointsLabel(x.balance)})
                </option>
              ))}
            </Select>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="adjust-amount">Počet bodů</Label>
            <div className="flex gap-2">
              <div className="inline-flex rounded-md border border-[var(--border)] p-0.5" role="group" aria-label="Směr">
                {([1, -1] as const).map((s) => (
                  <button
                    key={s}
                    type="button"
                    aria-pressed={sign === s}
                    onClick={() => setSign(s)}
                    className={`rounded px-3 text-sm font-medium ${
                      sign === s ? "bg-[var(--muted)]" : "text-[var(--muted-foreground)]"
                    }`}
                  >
                    {s === 1 ? "Přidat" : "Odebrat"}
                  </button>
                ))}
              </div>
              <Input
                id="adjust-amount"
                type="number"
                inputMode="numeric"
                min={1}
                max={MAX_ADJUST}
                placeholder="Např. 20"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                className="w-32"
                autoFocus
              />
            </div>
            <p className="text-xs text-[var(--muted-foreground)]">
              Teď {pointsLabel(balance)}
              {valid && `, po úpravě ${pointsLabel(balance + delta)}`}.
            </p>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="adjust-note">Důvod</Label>
            <Textarea
              id="adjust-note"
              className="min-h-20 rounded-md border border-[var(--border)] bg-transparent px-3 py-2 text-sm"
              maxLength={MAX_NOTE}
              placeholder="Např. Body za výzvu, kterou appka nezapočítala kvůli chybě synchronizace"
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
          </div>
          {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={isPending}>
              Zrušit
            </Button>
            <Button type="submit" disabled={isPending}>
              {isPending ? "Ukládám…" : sign === 1 ? "Přidat body" : "Odebrat body"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}

function DeleteDialog({
  familyId,
  parentEmails,
  onClose,
}: {
  familyId: string;
  parentEmails: string[];
  onClose: () => void;
}) {
  const router = useRouter();
  const toast = useToast();
  const [typed, setTyped] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();
  // Typing the parent's e-mail proves the admin is deleting the family they mean.
  const expected = parentEmails[0] ?? "smazat";
  const matches = typed.trim().toLowerCase() === expected.toLowerCase();

  function submit() {
    if (!matches) return;
    setError(null);
    startTransition(async () => {
      const res = await deleteFamily(familyId);
      if (!res.ok) {
        setError(res.error ?? "Smazání selhalo");
        return;
      }
      toast.success("Domácnost smazána");
      router.push("/admin/aplikace/rodiny");
      router.refresh();
    });
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Smazat domácnost</DialogTitle>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <div className="space-y-2 text-sm">
            <p>Smaže se natrvalo a nejde to vrátit:</p>
            <ul className="list-disc space-y-0.5 pl-5 text-[var(--muted-foreground)]">
              <li>
                {parentEmails.length === 1 ? "účet rodiče" : "účty rodičů"}
                {parentEmails.length > 0 && ` (${parentEmails.join(", ")})`} a jejich přihlášení na telefonech,
              </li>
              <li>profily, nahraný pohyb, tréninky s trasami a fotkami, reakce a postup ve výzvách,</li>
              <li>knihy bodů všech profilů včetně zůstatků.</li>
            </ul>
            <p className="text-[var(--muted-foreground)]">
              Rodiče se pak můžou znovu přihlásit, ale začnou od nuly.
            </p>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="delete-confirm">
              Pro potvrzení napiš <span className="font-mono">{expected}</span>
            </Label>
            <Input
              id="delete-confirm"
              autoComplete="off"
              value={typed}
              onChange={(e) => setTyped(e.target.value)}
              autoFocus
            />
          </div>
          {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={isPending}>
              Zrušit
            </Button>
            <Button type="submit" variant="destructive" disabled={!matches || isPending}>
              {isPending ? "Mažu…" : "Smazat domácnost"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
