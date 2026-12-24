"use client";

import { useRouter } from "next/navigation";
import { useState, useTransition } from "react";
import { Pencil, Plus, Shirt } from "lucide-react";
import type { WardrobeItem, WardrobeSlot } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Select } from "@/components/ui/select";
import { IconAction } from "@/components/ui/icon-action";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { EmptyState } from "@/components/page-header";
import { useToast } from "@/components/ui/toast";
import { saveWardrobeItem } from "@/lib/actions";
import { WARDROBE_SLOT_LABELS } from "@/lib/family-app";

// Mirrors AdminWardrobeService.
const KEY = /^[a-z0-9]+(-[a-z0-9]+)*$/;
const MAX_LEVEL = 100;

interface FormState {
  id: string | null;
  key: string;
  slot: WardrobeSlot;
  name: string;
  unlockLevel: string;
  active: boolean;
}

export function WardrobeManager({ items }: { items: WardrobeItem[] }) {
  const [form, setForm] = useState<FormState | null>(null);

  return (
    <div className="space-y-4">
      <div className="flex justify-end">
        <Button
          onClick={() => setForm({ id: null, key: "", slot: "hat", name: "", unlockLevel: "", active: true })}
        >
          <Plus className="h-4 w-4" /> Nová položka
        </Button>
      </div>
      {items.length === 0 ? (
        <EmptyState icon={Shirt} message="Šatník je prázdný." />
      ) : (
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Položka</TableHead>
                <TableHead>Klíč</TableHead>
                <TableHead>Místo</TableHead>
                <TableHead className="text-right">Úroveň</TableHead>
                <TableHead>Stav</TableHead>
                <TableHead className="w-0" />
              </TableRow>
            </TableHeader>
            <TableBody>
              {items.map((i) => (
                <TableRow key={i.id}>
                  <TableCell className="font-medium">{i.name}</TableCell>
                  <TableCell className="font-mono text-xs">{i.key}</TableCell>
                  <TableCell className="text-sm">{WARDROBE_SLOT_LABELS[i.slot]}</TableCell>
                  <TableCell className="text-right">{i.unlockLevel}</TableCell>
                  <TableCell>
                    <Badge variant={i.active ? "success" : "default"}>{i.active ? "V aplikaci" : "Skrytá"}</Badge>
                  </TableCell>
                  <TableCell>
                    <IconAction
                      icon={Pencil}
                      label="Upravit"
                      onClick={() =>
                        setForm({
                          id: i.id,
                          key: i.key,
                          slot: i.slot,
                          name: i.name,
                          unlockLevel: String(i.unlockLevel),
                          active: i.active,
                        })
                      }
                    />
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}
      {form && <ItemDialog key={form.id ?? "new"} initial={form} onClose={() => setForm(null)} />}
    </div>
  );
}

function ItemDialog({ initial, onClose }: { initial: FormState; onClose: () => void }) {
  const router = useRouter();
  const toast = useToast();
  const [f, setF] = useState(initial);
  const [error, setError] = useState<string | null>(null);
  const [pending, startTransition] = useTransition();
  const set = <K extends keyof FormState>(k: K, v: FormState[K]) => setF((s) => ({ ...s, [k]: v }));

  function submit() {
    setError(null);
    const level = Number(f.unlockLevel);
    if (!f.id && (!KEY.test(f.key.trim()) || f.key.trim().length > 40)) {
      return setError("Klíč: malá písmena, číslice a pomlčky (max 40), např. cap-blue");
    }
    if (!f.name.trim() || f.name.trim().length > 60) return setError("Název je povinný (max 60 znaků)");
    if (!Number.isInteger(level) || level < 1 || level > MAX_LEVEL) {
      return setError(`Úroveň odemčení musí být 1 až ${MAX_LEVEL}`);
    }
    startTransition(async () => {
      const res = await saveWardrobeItem(f.id, {
        ...(f.id ? {} : { key: f.key.trim() }),
        slot: f.slot,
        name: f.name.trim(),
        unlockLevel: level,
        active: f.active,
      });
      if (!res.ok) {
        setError(res.error ?? "Uložení selhalo");
        return;
      }
      toast.success(f.id ? "Položka uložená" : "Položka přidaná");
      onClose();
      router.refresh();
    });
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{f.id ? "Upravit položku" : "Nová položka šatníku"}</DialogTitle>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="w-key">Klíč</Label>
            <Input
              id="w-key"
              className="font-mono"
              value={f.key}
              disabled={!!f.id}
              placeholder="cap-blue"
              onChange={(e) => set("key", e.target.value)}
            />
            <p className="text-xs text-[var(--muted-foreground)]">
              Podle klíče appka položku kreslí, proto ho po založení nejde změnit.
            </p>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="w-slot">Místo</Label>
              <Select id="w-slot" value={f.slot} onChange={(e) => set("slot", e.target.value as WardrobeSlot)}>
                {(Object.keys(WARDROBE_SLOT_LABELS) as WardrobeSlot[]).map((s) => (
                  <option key={s} value={s}>
                    {WARDROBE_SLOT_LABELS[s]}
                  </option>
                ))}
              </Select>
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="w-level">Odemkne se na úrovni</Label>
              <Input
                id="w-level"
                type="number"
                inputMode="numeric"
                min={1}
                max={MAX_LEVEL}
                value={f.unlockLevel}
                onChange={(e) => set("unlockLevel", e.target.value)}
              />
            </div>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="w-name">Název</Label>
            <Input id="w-name" maxLength={60} value={f.name} onChange={(e) => set("name", e.target.value)} />
          </div>
          <label className="flex items-center gap-2 text-sm">
            <Input type="checkbox" checked={f.active} onChange={(e) => set("active", e.target.checked)} />
            Nabízet v aplikaci
          </label>
          {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={pending}>
              Zrušit
            </Button>
            <Button type="submit" disabled={pending}>
              {pending ? "Ukládám…" : "Uložit"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
