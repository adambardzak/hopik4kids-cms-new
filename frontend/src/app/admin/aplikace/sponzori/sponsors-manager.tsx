"use client";

import { useRouter } from "next/navigation";
import { useState, useTransition } from "react";
import { Handshake, Pencil, Plus, Trash2 } from "lucide-react";
import type { AdminSponsor } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { IconAction } from "@/components/ui/icon-action";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { EmptyState } from "@/components/page-header";
import { MediaUpload } from "@/components/media-upload";
import { deleteSponsor, saveSponsor } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";

interface FormState {
  id: string | null;
  name: string;
  websiteUrl: string;
  logo: { id: string; url: string } | null;
}

const toForm = (s: AdminSponsor): FormState => ({
  id: s.id,
  name: s.name,
  websiteUrl: s.websiteUrl ?? "",
  logo: s.logoMediaId && s.logoUrl ? { id: s.logoMediaId, url: s.logoUrl } : null,
});

export function SponsorsManager({ sponsors }: { sponsors: AdminSponsor[] }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [form, setForm] = useState<FormState | null>(null);
  const [isPending, startTransition] = useTransition();

  async function remove(s: AdminSponsor) {
    if (!(await confirm({ message: `Smazat sponzora „${s.name}"?`, danger: true, confirmLabel: "Smazat" }))) return;
    startTransition(async () => {
      const res = await deleteSponsor(s.id);
      if (!res.ok) toast.error(res.error ?? "Smazání selhalo");
      else toast.success("Sponzor smazán");
      router.refresh();
    });
  }

  return (
    <div>
      <div className="mb-4 flex justify-end">
        <Button onClick={() => setForm({ id: null, name: "", websiteUrl: "", logo: null })}>
          <Plus className="h-4 w-4" /> Nový sponzor
        </Button>
      </div>

      {sponsors.length === 0 ? (
        <EmptyState icon={Handshake} message="Zatím žádný sponzor. Přidej ho a pak ho vyber u odměny." />
      ) : (
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead className="w-16">Logo</TableHead>
                <TableHead>Název</TableHead>
                <TableHead>Web</TableHead>
                <TableHead></TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {sponsors.map((s) => (
                <TableRow key={s.id}>
                  <TableCell>
                    {s.logoUrl ? (
                      // eslint-disable-next-line @next/next/no-img-element
                      <img
                        src={s.logoUrl}
                        alt=""
                        className="h-10 w-10 rounded border border-[var(--border)] bg-white object-contain p-0.5"
                      />
                    ) : (
                      <div className="h-10 w-10 rounded border border-dashed border-[var(--border)]" />
                    )}
                  </TableCell>
                  <TableCell className="font-medium">{s.name}</TableCell>
                  <TableCell className="max-w-xs truncate text-sm">
                    {s.websiteUrl ? (
                      <a href={s.websiteUrl} target="_blank" rel="noreferrer" className="underline">
                        {s.websiteUrl.replace(/^https?:\/\//, "")}
                      </a>
                    ) : (
                      <span className="text-[var(--muted-foreground)]">—</span>
                    )}
                  </TableCell>
                  <TableCell className="text-right">
                    <div className="flex justify-end gap-1">
                      <IconAction label="Upravit" icon={Pencil} onClick={() => setForm(toForm(s))} />
                      <IconAction
                        label="Smazat"
                        icon={Trash2}
                        onClick={() => remove(s)}
                        className="text-[var(--destructive)]"
                        disabled={isPending}
                      />
                    </div>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}

      {form && (
        <SponsorDialog
          initial={form}
          onClose={() => setForm(null)}
          onSaved={() => {
            setForm(null);
            router.refresh();
          }}
        />
      )}
    </div>
  );
}

function SponsorDialog({
  initial,
  onClose,
  onSaved,
}: {
  initial: FormState;
  onClose: () => void;
  onSaved: () => void;
}) {
  const toast = useToast();
  const [f, setF] = useState(initial);
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();

  function submit() {
    setError(null);
    const name = f.name.trim();
    const web = f.websiteUrl.trim();
    if (!name) return setError("Vyplň název sponzora");
    if (web && !/^https?:\/\/\S+$/.test(web)) return setError("Web musí začínat http:// nebo https://");
    startTransition(async () => {
      const res = await saveSponsor(f.id, { name, websiteUrl: web || null, logoMediaId: f.logo?.id ?? null });
      if (!res.ok) {
        setError(res.error ?? "Uložení selhalo");
        return;
      }
      toast.success(f.id ? "Sponzor uložen" : "Sponzor přidán");
      onSaved();
    });
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{f.id ? "Upravit sponzora" : "Nový sponzor"}</DialogTitle>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="sponsor-name">Název</Label>
            <Input
              id="sponsor-name"
              maxLength={200}
              placeholder="Např. Sportisimo"
              value={f.name}
              onChange={(e) => setF((s) => ({ ...s, name: e.target.value }))}
            />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="sponsor-web">Web</Label>
            <Input
              id="sponsor-web"
              type="url"
              maxLength={500}
              placeholder="https://"
              value={f.websiteUrl}
              onChange={(e) => setF((s) => ({ ...s, websiteUrl: e.target.value }))}
            />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label>Logo</Label>
            <MediaUpload
              url={f.logo?.url ?? null}
              onChange={(logo) => setF((s) => ({ ...s, logo }))}
              label="Nahrát logo"
              disabled={isPending}
              contain
            />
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
