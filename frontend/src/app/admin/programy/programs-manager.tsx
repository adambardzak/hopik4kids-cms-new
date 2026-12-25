"use client";

import { useRouter } from "next/navigation";
import { useMemo, useState, useTransition } from "react";
import { Plus, Pencil, Trash2, Rocket, Copy } from "lucide-react";
import type { Location, Program, Trainer } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Select } from "@/components/ui/select";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { IconAction } from "@/components/ui/icon-action";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { confirmProgramOpening, deleteProgram, fetchSkippedDates, saveProgram, saveSkippedDates } from "@/lib/actions";
import { TermPlanner, lessonDates } from "./term-planner";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import { Segmented } from "@/components/ui/segmented";
import { isEnded, type SeasonScope } from "@/lib/season";

const WEEKDAYS = ["", "Pondělí", "Úterý", "Středa", "Čtvrtek", "Pátek", "Sobota", "Neděle"];
const TYPE_LABELS: Record<string, string> = { club: "Kroužek", school: "Škola", camp: "Kemp" };
const STATUS_LABELS: Record<string, { label: string; variant: "success" | "default" | "warning" }> = {
  active: { label: "Aktivní", variant: "success" },
  hidden: { label: "Skrytý", variant: "default" },
  archived: { label: "Archiv", variant: "warning" },
};

type FormState = Partial<Program> & { accessCode?: string };

export function ProgramsManager({
  programs,
  locations,
  trainers,
  openCreateOnly,
}: {
  programs: Program[];
  locations: Location[];
  trainers: Trainer[];
  openCreateOnly?: boolean;
}) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState<FormState>({});
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();
  // Lessons of the period that will not take place; only saved once the planner was used.
  const [skipped, setSkipped] = useState<string[]>([]);
  const [planTouched, setPlanTouched] = useState(false);
  const [scope, setScope] = useState<SeasonScope>("current");
  const [copying, setCopying] = useState(false);

  const shown = useMemo(
    () => programs.filter((p) => scope === "all" || isEnded(p) === (scope === "past")),
    [programs, scope],
  );
  const endedCount = useMemo(() => programs.filter((p) => isEnded(p)).length, [programs]);

  const locationName = useMemo(() => {
    const m = new Map(locations.map((l) => [l.id, l.name]));
    return (id?: string | null) => (id ? m.get(id) ?? "—" : "—");
  }, [locations]);

  function openCreate() {
    setCopying(false);
    setForm({ type: "club", status: "active", shirtPolicy: "optional", accessMode: "public", price: 0 });
    setError(null);
    setSkipped([]);
    setPlanTouched(false);
    setOpen(true);
  }

  /** Next season: same programme, dates a year later, no children, hidden until the owner publishes. */
  function openCopy(p: Program) {
    const plusYear = (d?: string | null) => {
      if (!d) return null;
      const x = new Date(d + "T00:00:00Z");
      x.setUTCFullYear(x.getUTCFullYear() + 1);
      return x.toISOString().slice(0, 10);
    };
    setForm({
      ...p,
      id: undefined,
      spotsTaken: 0,
      status: "hidden",
      interestOnly: false,
      validFrom: plusYear(p.validFrom),
      validTo: plusYear(p.validTo),
      startDate: plusYear(p.startDate),
      endDate: plusYear(p.endDate),
      accessCode: undefined,
    });
    setError(null);
    setSkipped([]);
    setPlanTouched(false);
    setCopying(true);
    setOpen(true);
  }

  function openEdit(p: Program) {
    setCopying(false);
    setForm({ ...p });
    setError(null);
    setSkipped([]);
    setPlanTouched(false);
    setOpen(true);
    fetchSkippedDates(p.id).then((r) => r.ok && setSkipped(r.dates));
  }

  function set<K extends keyof FormState>(key: K, value: FormState[K]) {
    setForm((f) => ({ ...f, [key]: value }));
  }

  function submit() {
    setError(null);
    const isCamp = form.type === "camp";
    const body = {
      type: form.type,
      name: form.name,
      price: Number(form.price ?? 0),
      capacity: form.capacity ? Number(form.capacity) : null,
      status: form.status,
      shirtPolicy: form.shirtPolicy,
      interestOnly: !!form.interestOnly,
      accessMode: form.accessMode,
      restrictionNote: form.restrictionNote || null,
      accessCode: form.accessCode || null,
      locationId: form.locationId || null,
      weekday: !isCamp && form.weekday ? Number(form.weekday) : null,
      time: !isCamp ? form.time || null : null,
      schoolPart: form.type === "school" ? form.schoolPart || null : null,
      durationMin: !isCamp && form.durationMin ? Number(form.durationMin) : null,
      trainersNeeded: !isCamp ? Number(form.trainersNeeded ?? 1) : null,
      validFrom: !isCamp ? form.validFrom || null : null,
      validTo: !isCamp ? form.validTo || null : null,
      startDate: isCamp ? form.startDate || null : null,
      endDate: isCamp ? form.endDate || null : null,
      trainerIds: form.trainerIds ?? [],
    };
    startTransition(async () => {
      const res = await saveProgram(form.id ?? null, body);
      if (!res.ok) {
        setError(res.error ?? "Uložení selhalo");
        return;
      }
      if (planTouched && res.id) {
        const valid = new Set(
          form.weekday && form.validFrom && form.validTo
            ? lessonDates(Number(form.weekday), form.validFrom, form.validTo)
            : [],
        );
        const skip = await saveSkippedDates(res.id, skipped.filter((d) => valid.has(d)));
        if (!skip.ok) {
          setError(`Program je uložený, ale termíny se nepodařilo upravit: ${skip.error ?? "chyba"}`);
          router.refresh();
          return;
        }
      }
      setOpen(false);
      router.refresh();
    });
  }

  async function remove(p: Program) {
    if (!(await confirm({ message: `Opravdu smazat program „${p.name}"?`, danger: true, confirmLabel: "Smazat" }))) return;
    startTransition(async () => {
      const res = await deleteProgram(p.id);
      if (!res.ok) toast.error(res.error ?? "Program nelze smazat (může mít registrace).");
      router.refresh();
    });
  }

  async function openProgram(p: Program) {
    if (
      !(await confirm({
        message: `Kroužek „${p.name}" se otevírá? Všem přihlášeným rodičům (${p.spotsTaken}) se teď odešle faktura a podrobné informace. Nejde vzít zpět.`,
        confirmLabel: "Otevřít a odeslat",
      }))
    )
      return;
    startTransition(async () => {
      const res = await confirmProgramOpening(p.id);
      if (!res.ok) toast.error(res.error ?? "Odeslání se nepovedlo");
      else if (res.failed) toast.error(`Odesláno ${res.sent} z ${res.total}, ${res.failed} selhalo. Kliknutím znovu zkusíš jen selhané.`);
      else toast.success(`Hotovo, odesláno ${res.sent} rodičům.`);
      router.refresh();
    });
  }

  const isCamp = form.type === "camp";

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <Segmented
          aria-label="Sezóna"
          value={scope}
          onChange={setScope}
          options={[
            { value: "current", label: "Aktuální" },
            { value: "past", label: endedCount ? `Minulé (${endedCount})` : "Minulé" },
            { value: "all", label: "Vše" },
          ]}
        />
        <Button onClick={openCreate}>
          <Plus className="h-4 w-4" /> Přidat program
        </Button>
      </div>

      {!openCreateOnly && (
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Název</TableHead>
                <TableHead>Místo</TableHead>
                <TableHead>Typ</TableHead>
                <TableHead>Termín</TableHead>
                <TableHead>Cena</TableHead>
                <TableHead>Obsazenost</TableHead>
                <TableHead>Stav</TableHead>
                <TableHead></TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {shown.length === 0 && (
                <TableRow>
                  <TableCell colSpan={8} className="py-8 text-center text-sm text-[var(--muted-foreground)]">
                    {scope === "past" ? "Žádné minulé programy." : "Žádné programy."}
                  </TableCell>
                </TableRow>
              )}
              {shown.map((p) => {
                const st = STATUS_LABELS[p.status] ?? STATUS_LABELS.active;
                const full = p.capacity != null && p.spotsTaken >= p.capacity;
                return (
                  <TableRow key={p.id}>
                    <TableCell className="font-medium">{p.name}</TableCell>
                    <TableCell className="text-sm text-[var(--muted-foreground)]">{locationName(p.locationId)}</TableCell>
                    <TableCell>{TYPE_LABELS[p.type]}</TableCell>
                    <TableCell className="text-sm">
                      {p.type === "camp"
                        ? `${p.startDate ?? "?"} – ${p.endDate ?? "?"}`
                        : `${WEEKDAYS[p.weekday ?? 0] || ""} ${p.time ?? ""}`.trim() || "—"}
                    </TableCell>
                    <TableCell>{p.price} Kč</TableCell>
                    <TableCell>
                      <span className={full ? "font-semibold text-[var(--destructive)]" : ""}>
                        {p.spotsTaken}
                        {p.capacity != null ? ` / ${p.capacity}` : ""}
                      </span>
                    </TableCell>
                    <TableCell>
                      {isEnded(p) && p.status !== "archived" ? (
                        <Badge>Ukončený</Badge>
                      ) : (
                        <Badge variant={st.variant}>{st.label}</Badge>
                      )}
                      {p.interestOnly && (
                        <Badge variant="info" className="ml-1">Zjišťujeme zájem</Badge>
                      )}
                    </TableCell>
                    <TableCell className="text-right">
                      <div className="flex justify-end gap-1">
                        {p.interestOnly && (
                          <Button size="sm" variant="outline" onClick={() => openProgram(p)} disabled={isPending}>
                            <Rocket className="h-3.5 w-3.5" /> Otevřít kroužek
                          </Button>
                        )}
                        <IconAction label="Zkopírovat do nové sezóny" icon={Copy} onClick={() => openCopy(p)} />
                        <IconAction label="Upravit" icon={Pencil} onClick={() => openEdit(p)} />
                        <IconAction
                          label="Smazat"
                          icon={Trash2}
                          onClick={() => remove(p)}
                          className="text-[var(--destructive)]"
                        />
                      </div>
                    </TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
        </div>
      )}

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-h-[85vh] overflow-auto">
          <DialogHeader>
            <DialogTitle>{form.id ? "Upravit program" : copying ? "Nová sezóna: kopie programu" : "Nový program"}</DialogTitle>
          </DialogHeader>
          <div className="grid gap-4">
            {copying && (
              <p className="rounded-[var(--radius-control)] bg-[var(--primary-soft)] px-3 py-2 text-sm">
                Termíny jsou posunuté o rok a program je skrytý, dokud ho nezveřejníš. Děti a registrace se nekopírují.
              </p>
            )}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <Field label="Typ">
                <Select
                  className="w-full"
                  value={form.type ?? "club"}
                  onChange={(e) => set("type", e.target.value as Program["type"])}
                >
                  <option value="club">Kroužek</option>
                  <option value="school">Cvičení ve škole</option>
                  <option value="camp">Kemp</option>
                </Select>
              </Field>
              <Field label="Stav">
                <Select
                  className="w-full"
                  value={form.status ?? "active"}
                  onChange={(e) => set("status", e.target.value as Program["status"])}
                >
                  <option value="active">Aktivní</option>
                  <option value="hidden">Skrytý</option>
                  <option value="archived">Archivovaný</option>
                </Select>
              </Field>
            </div>

            <Field label="Název">
              <Input value={form.name ?? ""} onChange={(e) => set("name", e.target.value)} />
            </Field>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <Field label="Cena (Kč)">
                <Input
                  type="number"
                  value={form.price ?? 0}
                  onChange={(e) => set("price", Number(e.target.value))}
                />
              </Field>
              <Field label="Kapacita (prázdné = neomezeno)">
                <Input
                  type="number"
                  value={form.capacity ?? ""}
                  onChange={(e) => set("capacity", e.target.value ? Number(e.target.value) : null)}
                />
              </Field>
            </div>

            <Field label="Místo">
              <Select
                className="w-full"
                value={form.locationId ?? ""}
                onChange={(e) => set("locationId", e.target.value || null)}
              >
                <option value="">— žádné —</option>
                {locations.map((l) => (
                  <option key={l.id} value={l.id}>
                    {l.name}
                  </option>
                ))}
              </Select>
            </Field>

            {!isCamp ? (
              <>
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                  <Field label="Den v týdnu">
                    <Select
                      className="w-full"
                      value={form.weekday ?? ""}
                      onChange={(e) => set("weekday", e.target.value ? Number(e.target.value) : null)}
                    >
                      <option value="">—</option>
                      {WEEKDAYS.slice(1).map((d, i) => (
                        <option key={i + 1} value={i + 1}>
                          {d}
                        </option>
                      ))}
                    </Select>
                  </Field>
                  <Field label="Čas (HH:MM)">
                    <Input value={form.time ?? ""} placeholder="16:00" onChange={(e) => set("time", e.target.value)} />
                  </Field>
                  <Field label="Délka (min)">
                    <Input
                      type="number"
                      value={form.durationMin ?? ""}
                      onChange={(e) => set("durationMin", e.target.value ? Number(e.target.value) : null)}
                    />
                  </Field>
                  <Field label="Počet trenérů na hodinu">
                    <Input
                      type="number"
                      min={1}
                      value={form.trainersNeeded ?? 1}
                      onChange={(e) => set("trainersNeeded", e.target.value ? Number(e.target.value) : 1)}
                    />
                  </Field>
                </div>
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  <Field label="Období od (první lekce)">
                    <Input
                      type="date"
                      value={form.validFrom ?? ""}
                      onChange={(e) => set("validFrom", e.target.value)}
                    />
                  </Field>
                  <Field label="Období do (poslední lekce)">
                    <Input
                      type="date"
                      value={form.validTo ?? ""}
                      onChange={(e) => set("validTo", e.target.value)}
                    />
                  </Field>
                </div>
                <p className="-mt-2 text-xs text-[var(--muted-foreground)]">
                  Kroužek se v rozvrhu zobrazuje jen v tomto období. Prázdné = bez omezení.
                </p>
                <TermPlanner
                  weekday={form.weekday}
                  from={form.validFrom}
                  to={form.validTo}
                  skipped={skipped}
                  onChange={(next) => {
                    setSkipped(next);
                    setPlanTouched(true);
                  }}
                />
              </>
            ) : (
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                <Field label="Od">
                  <Input type="date" value={form.startDate ?? ""} onChange={(e) => set("startDate", e.target.value)} />
                </Field>
                <Field label="Do">
                  <Input type="date" value={form.endDate ?? ""} onChange={(e) => set("endDate", e.target.value)} />
                </Field>
              </div>
            )}

            {form.type === "school" && (
              <Field label="Část dne">
                <Select
                  className="w-full"
                  value={form.schoolPart ?? ""}
                  onChange={(e) => set("schoolPart", (e.target.value || null) as Program["schoolPart"])}
                >
                  <option value="">—</option>
                  <option value="morning">Dopoledne</option>
                  <option value="afternoon">Odpoledne</option>
                </Select>
              </Field>
            )}

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <Field label="Dres">
                <Select
                  className="w-full"
                  value={form.shirtPolicy ?? "none"}
                  onChange={(e) => set("shirtPolicy", e.target.value as Program["shirtPolicy"])}
                >
                  <option value="none">Bez dresu</option>
                  <option value="optional">Volitelný (+500 Kč)</option>
                  <option value="required">Povinný</option>
                </Select>
              </Field>
              <Field label="Zájem o kroužek">
                <label className="flex items-center gap-2 text-sm">
                  <Input
                    type="checkbox"
                    checked={!!form.interestOnly}
                    onChange={(e) => set("interestOnly", e.target.checked)}
                  />
                  Jen zjišťujeme zájem (bez faktury a platby)
                </label>
              </Field>
              <Field label="Přístup">
                <Select
                  className="w-full"
                  value={form.accessMode ?? "public"}
                  onChange={(e) => set("accessMode", e.target.value as Program["accessMode"])}
                >
                  <option value="public">Veřejný</option>
                  <option value="notice_only">Jen upozornění</option>
                  <option value="code">Přístupový kód</option>
                  <option value="unlisted">Nelistovaný</option>
                </Select>
              </Field>
            </div>

            {(form.accessMode === "notice_only" || form.accessMode === "code") && (
              <Field label="Text pro rodiče (upozornění)">
                <Input
                  value={form.restrictionNote ?? ""}
                  placeholder="Pouze pro děti z MŠ Chudenice"
                  onChange={(e) => set("restrictionNote", e.target.value)}
                />
              </Field>
            )}
            {form.accessMode === "code" && (
              <Field label={form.hasAccessCode ? "Nový přístupový kód (prázdné = beze změny)" : "Přístupový kód"}>
                <Input value={form.accessCode ?? ""} onChange={(e) => set("accessCode", e.target.value)} />
              </Field>
            )}

            {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}

            {/* Trainer assignment — trainers see only their assigned programs (rozvrh/docházka). */}
            <Field label="Trenéři">
              {trainers.length === 0 ? (
                <p className="text-xs text-[var(--muted-foreground)]">
                  Zatím žádní trenéři. Pozvi je v sekci Tým (role Trenér).
                </p>
              ) : (
                <div className="grid grid-cols-2 gap-2">
                  {trainers.map((t) => {
                    const checked = (form.trainerIds ?? []).includes(t.id);
                    return (
                      <label key={t.id} className="flex items-center gap-2 text-sm">
                        <Input
                          type="checkbox"
                          checked={checked}
                          onChange={(e) => {
                            const cur = new Set(form.trainerIds ?? []);
                            if (e.target.checked) cur.add(t.id);
                            else cur.delete(t.id);
                            set("trainerIds", Array.from(cur));
                          }}
                        />
                        {t.name}
                      </label>
                    );
                  })}
                </div>
              )}
            </Field>

            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => setOpen(false)} disabled={isPending}>
                Zrušit
              </Button>
              <Button onClick={submit} disabled={isPending}>
                {isPending ? "Ukládám…" : "Uložit"}
              </Button>
            </div>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-1.5">
      <Label>{label}</Label>
      {children}
    </div>
  );
}
