"use client";

import { useRouter } from "next/navigation";
import { useState, useTransition } from "react";
import { Eye, EyeOff, Pencil, Plus, Trash2 } from "lucide-react";
import type { FamilyClass, FamilyKindergarten } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { IconAction } from "@/components/ui/icon-action";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { deleteFamilyClass, saveFamilyClass, updateFamilyKindergarten } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";

const childrenLabel = (n: number) => (n === 1 ? "1 dítě" : n >= 2 && n <= 4 ? `${n} děti` : `${n} dětí`);

/** Kindergartens in the app first, then the rest alphabetically (the server already sorts by name). */
const byAppFirst = (a: FamilyKindergarten, b: FamilyKindergarten) =>
  Number(b.inFamilyApp) - Number(a.inFamilyApp);

export function KindergartensManager({
  kindergartens,
  classes,
}: {
  kindergartens: FamilyKindergarten[];
  classes: Record<string, FamilyClass[]>;
}) {
  const [cityFor, setCityFor] = useState<FamilyKindergarten | null>(null);
  const sorted = [...kindergartens].sort(byAppFirst);

  return (
    <div className="space-y-4">
      {sorted.map((k) => (
        <KindergartenCard
          key={k.id}
          kindergarten={k}
          classes={classes[k.id] ?? []}
          onEditCity={() => setCityFor(k)}
        />
      ))}
      <CityDialog key={cityFor?.id ?? "none"} kindergarten={cityFor} onClose={() => setCityFor(null)} />
    </div>
  );
}

function KindergartenCard({
  kindergarten: k,
  classes,
  onEditCity,
}: {
  kindergarten: FamilyKindergarten;
  classes: FamilyClass[];
  onEditCity: () => void;
}) {
  const router = useRouter();
  const toast = useToast();
  const [isPending, startTransition] = useTransition();

  function toggleApp() {
    // The app lists kindergartens as "name, city", so a city is required before showing one.
    if (!k.inFamilyApp && !k.city) {
      onEditCity();
      return;
    }
    startTransition(async () => {
      const res = await updateFamilyKindergarten(k.id, { inFamilyApp: !k.inFamilyApp });
      if (!res.ok) toast.error(res.error ?? "Uložení selhalo");
      else toast.success(k.inFamilyApp ? "Školka skrytá z aplikace" : "Školka je v aplikaci");
      router.refresh();
    });
  }

  return (
    <section className="rounded-lg border border-[var(--border)] bg-[var(--background)] p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="font-semibold">{k.name}</h2>
            {k.inFamilyApp ? <Badge variant="success">V aplikaci</Badge> : <Badge>Skrytá</Badge>}
          </div>
          <p className="mt-0.5 text-sm text-[var(--muted-foreground)]">
            {[k.city, k.address].filter(Boolean).join(" · ") || "Bez adresy"}
            {" "}
            <button type="button" className="underline" onClick={onEditCity}>
              {k.city ? "změnit město" : "doplnit město"}
            </button>
          </p>
        </div>
        <Button variant={k.inFamilyApp ? "outline" : "default"} size="sm" onClick={toggleApp} disabled={isPending}>
          {k.inFamilyApp ? "Skrýt z aplikace" : "Zobrazit v aplikaci"}
        </Button>
      </div>

      {k.inFamilyApp && <ClassList kindergartenId={k.id} classes={classes} />}
    </section>
  );
}

function ClassList({ kindergartenId, classes }: { kindergartenId: string; classes: FamilyClass[] }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [name, setName] = useState("");
  const [renaming, setRenaming] = useState<FamilyClass | null>(null);
  const [isPending, startTransition] = useTransition();

  function save(id: string | null, body: { name?: string; active?: boolean }, done?: () => void) {
    startTransition(async () => {
      const res = await saveFamilyClass(kindergartenId, id, body);
      if (!res.ok) {
        toast.error(res.error ?? "Uložení selhalo");
        return;
      }
      done?.();
      router.refresh();
    });
  }

  async function remove(c: FamilyClass) {
    if (!(await confirm({ message: `Smazat třídu „${c.name}"?`, danger: true, confirmLabel: "Smazat" }))) return;
    startTransition(async () => {
      const res = await deleteFamilyClass(c.id);
      if (!res.ok) toast.error(res.error ?? "Smazání selhalo");
      router.refresh();
    });
  }

  return (
    <div className="mt-4 border-t border-[var(--border)] pt-4">
      <p className="mb-2 text-sm font-medium">Třídy</p>
      {classes.length === 0 ? (
        <p className="mb-3 text-sm text-[var(--muted-foreground)]">
          Zatím žádné třídy. Bez nich rodiče dítě do školky nezařadí.
        </p>
      ) : (
        <ul className="mb-3 divide-y divide-[var(--border)]">
          {classes.map((c) => (
            <li key={c.id} className="flex items-center justify-between gap-2 py-1.5">
              <div className="flex items-center gap-2">
                <span className={c.active ? "" : "text-[var(--muted-foreground)] line-through"}>{c.name}</span>
                <span className="text-sm text-[var(--muted-foreground)]">{childrenLabel(c.childCount)}</span>
                {!c.active && <Badge>Skrytá</Badge>}
              </div>
              <div className="flex gap-1">
                <IconAction label="Přejmenovat" icon={Pencil} onClick={() => setRenaming(c)} />
                <IconAction
                  label={c.active ? "Skrýt (rodiče ji nevyberou)" : "Znovu nabízet"}
                  icon={c.active ? EyeOff : Eye}
                  onClick={() => save(c.id, { active: !c.active })}
                  disabled={isPending}
                />
                {c.childCount === 0 && (
                  <IconAction
                    label="Smazat"
                    icon={Trash2}
                    onClick={() => remove(c)}
                    className="text-[var(--destructive)]"
                    disabled={isPending}
                  />
                )}
              </div>
            </li>
          ))}
        </ul>
      )}

      <form
        className="flex gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          if (name.trim()) save(null, { name: name.trim() }, () => setName(""));
        }}
      >
        <Input
          aria-label="Název nové třídy"
          placeholder="Např. Berušky"
          value={name}
          maxLength={100}
          onChange={(e) => setName(e.target.value)}
        />
        <Button type="submit" variant="outline" disabled={isPending || !name.trim()}>
          <Plus className="h-4 w-4" /> Přidat třídu
        </Button>
      </form>

      <RenameDialog
        key={renaming?.id ?? "none"}
        cls={renaming}
        onClose={() => setRenaming(null)}
        onSave={(newName) => save(renaming!.id, { name: newName }, () => setRenaming(null))}
        pending={isPending}
      />
    </div>
  );
}

function RenameDialog({
  cls,
  onClose,
  onSave,
  pending,
}: {
  cls: FamilyClass | null;
  onClose: () => void;
  onSave: (name: string) => void;
  pending: boolean;
}) {
  // Remounted per class (key), so the field starts from the current name.
  const [name, setName] = useState(cls?.name ?? "");

  return (
    <Dialog open={cls !== null} onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Přejmenovat třídu</DialogTitle>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            if (name.trim()) onSave(name.trim());
          }}
        >
          <Input
            aria-label="Název třídy"
            value={name}
            maxLength={100}
            onChange={(e) => setName(e.target.value)}
          />
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={pending}>
              Zrušit
            </Button>
            <Button type="submit" disabled={pending}>
              Uložit
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}

function CityDialog({ kindergarten, onClose }: { kindergarten: FamilyKindergarten | null; onClose: () => void }) {
  const router = useRouter();
  const toast = useToast();
  // Remounted per kindergarten (key), so the field starts from the saved city.
  const [value, setCity] = useState(kindergarten?.city ?? "");
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();

  function submit(showInApp: boolean) {
    if (!kindergarten) return;
    setError(null);
    startTransition(async () => {
      const res = await updateFamilyKindergarten(kindergarten.id, {
        city: value.trim() || null,
        ...(showInApp ? { inFamilyApp: true } : {}),
      });
      if (!res.ok) {
        setError(res.error ?? "Uložení selhalo");
        return;
      }
      if (showInApp) toast.success("Školka je v aplikaci");
      onClose();
      router.refresh();
    });
  }

  // Opened from "Zobrazit v aplikaci" on a kindergarten without a city: save and show in one step.
  const showAfter = kindergarten !== null && !kindergarten.inFamilyApp && !kindergarten.city;

  return (
    <Dialog open={kindergarten !== null} onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Město školky</DialogTitle>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            submit(showAfter);
          }}
        >
          <p className="text-sm text-[var(--muted-foreground)]">
            Rodiče v aplikaci vybírají školku podle názvu a města: {kindergarten?.name}.
          </p>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="kindergarten-city">Město</Label>
            <Input
              id="kindergarten-city"
              placeholder="Např. Plzeň"
              value={value}
              onChange={(e) => setCity(e.target.value)}
            />
          </div>
          {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={isPending}>
              Zrušit
            </Button>
            <Button type="submit" disabled={isPending || !value.trim()}>
              {showAfter ? "Uložit a zobrazit v aplikaci" : "Uložit"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
