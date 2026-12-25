"use client";

import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState, useTransition } from "react";
import { Search, ChevronDown, ChevronRight, Users, Eye, FileSpreadsheet, FileText, Printer, Camera, Layers, CircleDollarSign, Pencil, Check, Clock, X } from "lucide-react";
import type { Program, Registration } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Select } from "@/components/ui/select";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Card } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import { IconAction } from "@/components/ui/icon-action";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { Sheet, SheetContent, SheetTitle, SheetDescription } from "@/components/ui/sheet";
import { cancelRegistration, moveRegistration, setPaymentStatus, updateParentName } from "@/lib/actions";
import { createInvoiceReturningId } from "@/lib/actions";
import { BulkEmailDialog } from "@/components/bulk-email-dialog";
import { WaitlistDialog } from "@/components/waitlist-dialog";
import { EmptyState } from "@/components/page-header";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import { Segmented } from "@/components/ui/segmented";
import { FilterBar, FilterChip, ExportMenu } from "@/components/filter-bar";
import { isEnded, type SeasonScope } from "@/lib/season";

const PAGE_SIZE = 25;

const WEEKDAYS = ["", "Po", "Út", "St", "Čt", "Pá", "So", "Ne"];

/** Human-readable program discriminator: location · weekday time · school part — to tell same-named programs apart. */
function programMeta(r: Registration): string {
  const parts: string[] = [];
  if (r.programLocationName) parts.push(r.programLocationName);
  const day = r.programWeekday ? WEEKDAYS[r.programWeekday] : "";
  const dayTime = [day, r.programTime].filter(Boolean).join(" ");
  if (dayTime) parts.push(dayTime);
  if (r.programSchoolPart) parts.push(r.programSchoolPart === "morning" ? "dopolední" : "odpolední");
  return parts.join(" · ");
}

/** "Út 16:00 · Název · volno 4/16" — to pick the right term when moving a child. */
function programLabel(p: Program): string {
  const dayTime = [p.weekday ? WEEKDAYS[p.weekday] : "", p.time].filter(Boolean).join(" ");
  const free = p.capacity != null ? `volno ${Math.max(0, p.capacity - p.spotsTaken)}/${p.capacity}` : "";
  return [dayTime, p.name, free].filter(Boolean).join(" · ");
}

const PAYMENT_LABELS: Record<string, { label: string; variant: "success" | "warning" | "danger" | "info" | "default" }> = {
  paid: { label: "Zaplaceno", variant: "success" },
  unpaid: { label: "Nezaplaceno", variant: "warning" },
  invoice_sent: { label: "Faktura odeslána", variant: "info" },
  overdue: { label: "Po splatnosti", variant: "danger" },
  cancelled: { label: "Storno", variant: "danger" },
  free: { label: "Zdarma", variant: "default" },
};

/** Effective payment badge key: free (price 0) and overdue take precedence over the stored status. */
function effectivePaymentKey(r: { paymentStatus: string; overdue?: boolean; priceSnapshot?: number }): string {
  if (r.paymentStatus === "cancelled") return "cancelled";
  if (r.priceSnapshot === 0) return "free";
  if (r.overdue && r.paymentStatus !== "paid") {
    return "overdue";
  }
  return r.paymentStatus;
}

export function RegistrationsTable({
  registrations,
  programs,
  filters,
  exportQuery,
}: {
  registrations: Registration[];
  programs: Program[];
  filters: { program: string; paymentStatus: string; q: string; scope: SeasonScope };
  exportQuery: string;
}) {
  const router = useRouter();
  const [detail, setDetail] = useState<Registration | null>(null);
  const [isPending, startTransition] = useTransition();
  const [search, setSearch] = useState(filters.q);

  // Debounced fulltext search -> URL.
  useEffect(() => {
    const handle = setTimeout(() => {
      if (search === filters.q) return;
      pushFilters({ q: search });
    }, 350);
    return () => clearTimeout(handle);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [search]);

  function pushFilters(next: Partial<typeof filters>) {
    const merged = { ...filters, ...next };
    const q = new URLSearchParams();
    if (merged.program) q.set("program", merged.program);
    // "overdue" is a client-side (derived) filter — keep it in the URL but not sent to the API.
    if (merged.paymentStatus) q.set("paymentStatus", merged.paymentStatus);
    if (merged.q) q.set("q", merged.q);
    if (merged.scope !== "current") q.set("scope", merged.scope);
    router.push(`/admin/registrace${q.toString() ? `?${q}` : ""}`);
  }

  // Apply the client-only "overdue" filter (derived from invoice due dates).
  const visible = useMemo(
    () =>
      filters.paymentStatus === "overdue"
        ? registrations.filter((r) => r.overdue && r.paymentStatus !== "paid" && r.paymentStatus !== "cancelled")
        : registrations,
    [registrations, filters.paymentStatus],
  );

  // Active (non-cancelled) rows drive the summary numbers.
  const active = useMemo(
    () => visible.filter((r) => r.status !== "cancelled"),
    [visible],
  );
  // Free registrations (price 0) aren't "unpaid" — exclude them from the unpaid summary.
  const unpaid = active.filter(
    (r) => r.priceSnapshot > 0 && (r.paymentStatus === "unpaid" || r.paymentStatus === "invoice_sent"),
  );
  const unpaidSum = unpaid.reduce((s, r) => s + r.priceSnapshot, 0);
  const paidSum = active
    .filter((r) => r.paymentStatus === "paid")
    .reduce((s, r) => s + r.priceSnapshot, 0);

  // Group by program unless a single program is already filtered.
  const grouped = useMemo(() => {
    const map = new Map<string, { name: string; meta: string; rows: Registration[] }>();
    for (const r of visible) {
      if (!map.has(r.programId)) map.set(r.programId, { name: r.programName, meta: programMeta(r), rows: [] });
      map.get(r.programId)!.rows.push(r);
    }
    return Array.from(map.entries()).map(([id, v]) => ({ id, ...v }));
  }, [visible]);

  const showGroups = !filters.program && grouped.length > 1;

  return (
    <div>
      {/* Summary + toolbar */}
      <div className="mb-4 space-y-3">
        {/* Compact inline summary (no boxed row) */}
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm">
          <span>
            <span className="font-semibold">{active.length}</span>{" "}
            <span className="text-[var(--muted-foreground)]">aktivních</span>
          </span>
          <span className="text-[var(--border)]">·</span>
          <span className="text-warning">
            <span className="font-semibold">{unpaid.length}×</span> nezaplaceno{" "}
            <span className="text-[var(--muted-foreground)]">
              ({unpaidSum.toLocaleString("cs-CZ")} Kč)
            </span>
          </span>
          <span className="text-[var(--border)]">·</span>
          <span className="text-success">
            <span className="font-semibold">{paidSum.toLocaleString("cs-CZ")} Kč</span> zaplaceno
          </span>
        </div>

        {/* Toolbar: season + search + filter chips; export on the right */}
        <div className="flex flex-wrap items-center gap-2">
          <Segmented
            aria-label="Sezóna"
            value={filters.scope}
            onChange={(scope) => pushFilters({ scope, program: "" })}
            options={[
              { value: "current", label: "Aktuální" },
              { value: "past", label: "Minulé" },
              { value: "all", label: "Vše" },
            ]}
          />
        </div>
        <FilterBar
          search={{ value: search, onChange: setSearch, placeholder: "Hledat dítě, rodiče, e-mail…" }}
          hasActive={!!(filters.program || filters.paymentStatus)}
          onClear={() => pushFilters({ program: "", paymentStatus: "" })}
          actions={
            <>
              {filters.program && (
                <Button variant="outline" size="sm" asChild>
                  <a href={`/api/programs/${filters.program}/attendance`} target="_blank" rel="noreferrer">
                    <Printer className="h-4 w-4" /> Docházka PDF
                  </a>
                </Button>
              )}
              <ExportMenu
                links={[
                  { label: "Excel (.xlsx)", href: `/api/registrations/export?format=xlsx&${exportQuery}` },
                  { label: "CSV", href: `/api/registrations/export?format=csv&${exportQuery}` },
                ]}
              />
            </>
          }
        >
          <FilterChip
            label="Program"
            icon={Layers}
            value={filters.program}
            onChange={(v) => pushFilters({ program: v })}
            allLabel="Všechny programy"
            options={programs
              .filter((p) => p.id === filters.program || filters.scope === "all" || isEnded(p) === (filters.scope === "past"))
              .map((p) => ({ value: p.id, label: p.name }))}
          />
          <FilterChip
            label="Platba"
            icon={CircleDollarSign}
            value={filters.paymentStatus}
            onChange={(v) => pushFilters({ paymentStatus: v })}
            allLabel="Všechny platby"
            options={[
              { value: "unpaid", label: "Nezaplaceno" },
              { value: "invoice_sent", label: "Faktura odeslána" },
              { value: "overdue", label: "Po splatnosti" },
              { value: "paid", label: "Zaplaceno" },
              { value: "cancelled", label: "Storno" },
            ]}
          />
        </FilterBar>
      </div>

      {/* List */}
      <div>
        {registrations.length === 0 ? (
          <EmptyState icon={Search} message="Nic nenalezeno pro zadané filtry." />
        ) : showGroups ? (
          <div className="space-y-3">
            {grouped.map((g, i) => (
              <ProgramGroup
                key={g.id}
                programId={g.id}
                name={g.name}
                meta={g.meta}
                rows={g.rows}
                occupancy={(() => {
                  const p = programs.find((x) => x.id === g.id);
                  return p && p.capacity ? { taken: p.spotsTaken, capacity: p.capacity } : null;
                })()}
                onDetail={setDetail}
              />
            ))}
          </div>
        ) : (
          <Paginated rows={registrations} onDetail={setDetail} />
        )}
      </div>

      <DetailSheet
        detail={detail}
        programs={programs}
        onClose={() => setDetail(null)}
        isPending={isPending}
        onPayment={(id, s) =>
          startTransition(async () => {
            await setPaymentStatus(id, s);
            // Stay in the panel: show the new state right away, the list refreshes behind it.
            setDetail((d) => (d && d.id === id ? { ...d, paymentStatus: s as Registration["paymentStatus"] } : d));
            router.refresh();
          })
        }
        onCancel={(id) =>
          startTransition(async () => {
            await cancelRegistration(id);
            router.refresh();
            setDetail(null);
          })
        }
      />
    </div>
  );
}

function ProgramGroup({
  programId,
  name,
  meta,
  rows,
  occupancy,
  onDetail,
}: {
  occupancy: { taken: number; capacity: number } | null;
  programId: string;
  name: string;
  meta: string;
  rows: Registration[];
  onDetail: (r: Registration) => void;
}) {
  const [open, setOpen] = useState(true);
  const active = rows.filter((r) => r.status !== "cancelled").length;
  // Free registrations (price 0) don't count as unpaid.
  const unpaid = rows.filter(
    (r) => r.status !== "cancelled" && r.priceSnapshot > 0 &&
      (r.paymentStatus === "unpaid" || r.paymentStatus === "invoice_sent"),
  ).length;

  return (
    <div
      className="overflow-hidden rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] shadow-[var(--shadow-card)]"
    >
      <div className="flex flex-wrap items-center gap-3 px-4 py-3">
        <button onClick={() => setOpen((o) => !o)} className="flex w-full flex-1 items-center gap-3 text-left sm:w-auto">
          {open ? <ChevronDown className="h-4 w-4 shrink-0" /> : <ChevronRight className="h-4 w-4 shrink-0" />}
          <span className="flex min-w-0 flex-col">
            <span className="truncate font-semibold leading-tight">{name}</span>
            {meta && <span className="truncate text-xs text-[var(--muted-foreground)]">{meta}</span>}
          </span>
          <span className="flex shrink-0 items-center gap-1 text-sm text-[var(--muted-foreground)]">
            <Users className="h-3.5 w-3.5" /> {occupancy ? `${occupancy.taken}/${occupancy.capacity}` : active}
          </span>
          {unpaid > 0 && (
            <Badge variant="warning" className="ml-1 shrink-0">
              {unpaid}× nezaplaceno
            </Badge>
          )}
        </button>
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" asChild>
            <a
              href={`/api/programs/${programId}/attendance`}
              target="_blank"
              rel="noreferrer"
              title="Docházkový list (PDF)"
            >
              <Printer className="h-4 w-4" /> Docházka
            </a>
          </Button>
          <BulkEmailDialog programId={programId} programName={name} />
          <WaitlistDialog programId={programId} programName={name} />
        </div>
      </div>
      {open && <RegRows rows={rows} onDetail={onDetail} />}
    </div>
  );
}

function Paginated({
  rows,
  onDetail,
}: {
  rows: Registration[];
  onDetail: (r: Registration) => void;
}) {
  const [page, setPage] = useState(1);
  const pages = Math.max(1, Math.ceil(rows.length / PAGE_SIZE));
  const slice = rows.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE);

  return (
    <div className="overflow-hidden rounded-lg border border-[var(--border)] bg-[var(--background)]">
      <RegRows rows={slice} onDetail={onDetail} />
      {pages > 1 && (
        <div className="flex items-center justify-between border-t border-[var(--border)] px-4 py-3 text-sm">
          <span className="text-[var(--muted-foreground)]">
            {(page - 1) * PAGE_SIZE + 1}–{Math.min(page * PAGE_SIZE, rows.length)} z {rows.length}
          </span>
          <div className="flex gap-2">
            <Button variant="outline" size="sm" disabled={page === 1} onClick={() => setPage((p) => p - 1)}>
              Předchozí
            </Button>
            <Button variant="outline" size="sm" disabled={page === pages} onClick={() => setPage((p) => p + 1)}>
              Další
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}

function RegRows({
  rows,
  onDetail,
}: {
  rows: Registration[];
  onDetail: (r: Registration) => void;
}) {
  return (
    <Table className="table-fixed">
      <colgroup>
        <col className="w-[22%]" />
        <col className="w-[24%]" />
        <col className="w-[10%]" />
        <col className="w-[16%]" />
        <col className="w-[10%]" />
        <col className="w-[14%]" />
        <col className="w-[64px]" />
      </colgroup>
      <TableHeader>
        <TableRow>
          <TableHead>Dítě</TableHead>
          <TableHead>Rodič</TableHead>
          <TableHead>Dres</TableHead>
          <TableHead>Platba</TableHead>
          <TableHead>Fotky</TableHead>
          <TableHead>Přihlášeno</TableHead>
          <TableHead></TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {rows.map((r) => {
          const pay = PAYMENT_LABELS[effectivePaymentKey(r)] ?? PAYMENT_LABELS.unpaid;
          return (
            <TableRow key={r.id} className={r.status === "cancelled" ? "opacity-50" : ""}>
              <TableCell className="truncate font-medium">{r.childName}</TableCell>
              <TableCell className="truncate">
                <div className="truncate">{r.parentName}</div>
                <div className="truncate text-xs text-[var(--muted-foreground)]">{r.parentPhone}</div>
              </TableCell>
              <TableCell>{r.wantsShirt ? r.shirtSize ?? "ano" : "—"}</TableCell>
              <TableCell>
                <Badge variant={pay.variant}>{pay.label}</Badge>
              </TableCell>
              <TableCell>
                <ConsentIcon
                  ok={r.consentMedia}
                  icon={Camera}
                  yes="Souhlas s fotografováním"
                  no="BEZ souhlasu s fotografováním"
                />
              </TableCell>
              <TableCell className="text-sm text-[var(--muted-foreground)]">
                {new Date(r.createdAt).toLocaleDateString("cs-CZ")}
              </TableCell>
              <TableCell className="text-right">
                <IconAction label="Detail" icon={Eye} onClick={() => onDetail(r)} />
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}

/** Photo-consent indicator: green icon when granted, red when not. */
function ConsentIcon({
  ok,
  icon: Icon,
  yes,
  no,
}: {
  ok: boolean;
  icon: React.ComponentType<{ className?: string }>;
  yes: string;
  no: string;
}) {
  return (
    <span title={ok ? yes : no} className="inline-flex">
      <Icon className={`h-4 w-4 ${ok ? "text-success" : "text-danger"}`} />
    </span>
  );
}

function DetailSheet({
  detail,
  programs,
  onClose,
  isPending,
  onPayment,
  onCancel,
}: {
  detail: Registration | null;
  programs: Program[];
  onClose: () => void;
  isPending: boolean;
  onPayment: (id: string, status: string) => void;
  onCancel: (id: string) => void;
}) {
  const confirm = useConfirm();
  const toast = useToast();
  const router = useRouter();
  const [editingName, setEditingName] = useState(false);
  const [nameDraft, setNameDraft] = useState("");
  const [savingName, startSaveName] = useTransition();
  const [moveTarget, setMoveTarget] = useState("");
  const [moving, startMove] = useTransition();

  useEffect(() => {
    setEditingName(false);
    setMoveTarget("");
  }, [detail?.id]);

  // Other terms of the same kind (club/school/camp) the child can be moved to.
  const currentProgram = detail ? programs.find((p) => p.id === detail.programId) : undefined;
  const moveOptions = detail
    ? programs.filter(
        (p) => p.id !== detail.programId && p.status !== "archived" && (!currentProgram || p.type === currentProgram.type),
      )
    : [];

  async function doMove() {
    if (!detail || !moveTarget) return;
    const target = programs.find((p) => p.id === moveTarget);
    // Ask first, outside the transition — a dialog opened inside one never gets to render.
    if (!(await confirm({
      message: `Přesunout ${detail.childName} do termínu „${target ? programLabel(target) : ""}"? Platba a faktura zůstávají beze změny.`,
      confirmLabel: "Přesunout",
    }))) return;
    const id = detail.id;
    startMove(async () => {
      const res = await moveRegistration(id, moveTarget);
      if (res.ok) {
        toast.success("Dítě bylo přesunuto do nového termínu.");
        onClose();
        router.refresh();
      } else {
        toast.error(res.error ?? "Přesun selhal");
      }
    });
  }

  function saveName() {
    if (!detail || !nameDraft.trim()) return;
    startSaveName(async () => {
      const res = await updateParentName(detail.id, nameDraft.trim());
      if (res.ok) {
        toast.success("Jméno rodiče opraveno (včetně faktury).");
        setEditingName(false);
        onClose();
        router.refresh();
      } else {
        toast.error(res.error ?? "Uložení selhalo");
      }
    });
  }

  const cancelled = detail?.status === "cancelled";
  const free = detail ? detail.priceSnapshot === 0 : false;
  const payLabel: Record<string, string> = { unpaid: "Nezaplaceno", invoice_sent: "Faktura odeslána", paid: "Zaplaceno" };

  return (
    <Sheet open={detail !== null} onOpenChange={(o) => !o && onClose()}>
      <SheetContent>
        {detail && (
          <>
            {/* Header */}
            <div className="border-b border-[var(--border)] px-6 pb-4 pt-5">
              <SheetTitle className="font-display pr-8 text-2xl font-bold leading-tight">{detail.childName}</SheetTitle>
              <SheetDescription className="mt-1 text-sm text-[var(--muted-foreground)]">
                {[detail.programName, programMeta(detail)].filter(Boolean).join(" · ")}
              </SheetDescription>
              <div className="mt-2 flex flex-wrap items-center gap-3">
                {cancelled ? (
                  <Badge variant="danger">Zrušeno</Badge>
                ) : free ? (
                  <Badge>Zdarma</Badge>
                ) : (
                  <Badge variant={detail.paymentStatus === "paid" ? "success" : detail.paymentStatus === "invoice_sent" ? "info" : "warning"}>
                    {payLabel[detail.paymentStatus] ?? detail.paymentStatus}
                  </Badge>
                )}
                {detail.overdue && detail.paymentStatus !== "paid" && !cancelled && <Badge variant="danger">Po splatnosti</Badge>}
              </div>
            </div>

            {/* Body */}
            <div className="flex-1 space-y-7 overflow-y-auto px-6 py-5">
              {/* Platba */}
              {!cancelled && (
                <section>
                  <SectionTitle>Platba</SectionTitle>
                  <div className="flex items-end justify-between gap-3">
                    <span className="font-display text-3xl font-bold">{free ? "Zdarma" : `${detail.priceSnapshot.toLocaleString("cs-CZ")} Kč`}</span>
                    <InvoiceButton registrationId={detail.id} />
                  </div>
                  {!free && (
                    <Segmented
                      className="mt-3 w-full [&>button]:flex-1"
                      aria-label="Stav platby"
                      value={detail.paymentStatus as "unpaid" | "invoice_sent" | "paid"}
                      onChange={(s) => !isPending && onPayment(detail.id, s)}
                      options={[
                        { value: "unpaid", label: "Nezaplaceno" },
                        { value: "invoice_sent", label: "Faktura odeslána" },
                        { value: "paid", label: "Zaplaceno" },
                      ]}
                    />
                  )}
                </section>
              )}

              <section>
                <SectionTitle>Dítě</SectionTitle>
                <dl className="grid grid-cols-2 gap-x-6 gap-y-4 text-sm">
                  <Field label="Datum narození" value={new Date(detail.birthDate).toLocaleDateString("cs-CZ")} />
                  <Field label="Rodné číslo" value={detail.personalId} />
                  <Field label="Pojišťovna" value={detail.healthInsurance} />
                  <Field label="Třída" value={detail.className} />
                  <Field label="Adresa" value={detail.childAddress} wide />
                  <Field label="Alergie" value={detail.allergies} wide />
                </dl>
              </section>

              <section>
                <div className="mb-3 flex items-center justify-between">
                  <SectionTitle className="mb-0">Rodič</SectionTitle>
                  {!editingName && (
                    <button
                      type="button"
                      className="flex items-center gap-1 text-xs font-medium text-[var(--primary)] hover:underline"
                      onClick={() => {
                        setNameDraft(detail.parentName ?? "");
                        setEditingName(true);
                      }}
                    >
                      <Pencil className="h-3 w-3" /> Opravit jméno
                    </button>
                  )}
                </div>
                {editingName ? (
                  <div className="mb-4 flex flex-wrap gap-2">
                    <Input value={nameDraft} onChange={(e) => setNameDraft(e.target.value)} className="basis-full" autoFocus />
                    <Button size="sm" onClick={saveName} disabled={savingName || !nameDraft.trim()}>Uložit</Button>
                    <Button size="sm" variant="ghost" onClick={() => setEditingName(false)} disabled={savingName}>Zrušit</Button>
                  </div>
                ) : null}
                <dl className="grid grid-cols-2 gap-x-6 gap-y-4 text-sm">
                  {!editingName && <Field label="Jméno" value={detail.parentName} wide />}
                  <Field label="Telefon" value={detail.parentPhone} href={detail.parentPhone ? `tel:${detail.parentPhone}` : undefined} />
                  <Field label="E-mail" value={detail.parentEmail} href={detail.parentEmail ? `mailto:${detail.parentEmail}` : undefined} />
                  {(detail.secondParentName || detail.secondParentPhone) && (
                    <>
                      <Field label="Druhý rodič" value={detail.secondParentName} />
                      <Field label="Telefon" value={detail.secondParentPhone} href={detail.secondParentPhone ? `tel:${detail.secondParentPhone}` : undefined} />
                    </>
                  )}
                </dl>
              </section>

              <section>
                <SectionTitle>Přihláška</SectionTitle>
                <dl className="grid grid-cols-2 gap-x-6 gap-y-4 text-sm">
                  <Field label="Dres" value={detail.wantsShirt ? detail.shirtSize ?? "ano" : "ne"} />
                  <Field label="Přezdívka" value={detail.nickName} />
                  <Field label="Poznámka" value={detail.note} wide />
                </dl>
                <ul className="mt-4 grid gap-2 text-sm">
                  <Consent ok={detail.consentPersonalData} label="Souhlas s osobními údaji" />
                  <Consent ok={detail.consentMedia} label="Souhlas s fotografováním" />
                  <Consent ok={detail.insuranceConfirmationSent} label="Potvrzení o platbě" yes="odesláno" no="odešle se po zaplacení" neutralNo />
                </ul>
              </section>

              {/* Přesun */}
              {!cancelled && moveOptions.length > 0 && (
                <section>
                  <SectionTitle>Přesunout do jiného termínu</SectionTitle>
                  <div className="flex flex-wrap items-center gap-2">
                    <Select value={moveTarget} onChange={(e) => setMoveTarget(e.target.value)} className="min-w-[200px] flex-1">
                      <option value="">Vyber termín…</option>
                      {moveOptions.map((p) => {
                        const full = p.capacity != null && p.spotsTaken >= p.capacity;
                        return (
                          <option key={p.id} value={p.id} disabled={full}>
                            {programLabel(p)}{full ? " — plno" : ""}
                          </option>
                        );
                      })}
                    </Select>
                    <Button size="sm" variant="outline" disabled={!moveTarget || moving || isPending} onClick={doMove}>
                      Přesunout
                    </Button>
                  </div>
                  <p className="mt-2 text-xs text-[var(--muted-foreground)]">Platba a faktura zůstávají beze změny.</p>
                </section>
              )}
            </div>

            {/* Footer: the one destructive action, away from the everyday ones */}
            {!cancelled && (
              <div className="flex items-center justify-between border-t border-[var(--border)] px-6 py-3">
                <span className="text-xs text-[var(--muted-foreground)]">Zrušením se uvolní místo v programu.</span>
                <Button
                  size="sm"
                  variant="outline"
                  className="text-[var(--destructive)]"
                  disabled={isPending}
                  onClick={async () => {
                    if (!(await confirm({ message: "Opravdu zrušit tuto registraci? Uvolní se místo v programu.", danger: true, confirmLabel: "Zrušit registraci" }))) return;
                    onCancel(detail.id);
                  }}
                >
                  Zrušit registraci
                </Button>
              </div>
            )}
          </>
        )}
      </SheetContent>
    </Sheet>
  );
}

function SectionTitle({ children, className }: { children: React.ReactNode; className?: string }) {
  return <h3 className={cn("mb-3 text-sm font-semibold", className)}>{children}</h3>;
}

function Field({ label, value, href, wide }: { label: string; value?: string | null; href?: string; wide?: boolean }) {
  return (
    <div className={cn("min-w-0", wide && "col-span-2")}>
      <dt className="text-xs text-[var(--muted-foreground)]">{label}</dt>
      <dd className="mt-0.5 break-words">
        {value ? (
          href ? (
            <a href={href} className="text-[var(--primary)] hover:underline">{value}</a>
          ) : (
            value
          )
        ) : (
          <span className="text-[var(--muted-foreground)]">—</span>
        )}
      </dd>
    </div>
  );
}

function Consent({ ok, label, yes = "ano", no = "ne", neutralNo }: { ok: boolean; label: string; yes?: string; no?: string; neutralNo?: boolean }) {
  return (
    <li className="flex items-center justify-between gap-3">
      <span className="text-[var(--muted-foreground)]">{label}</span>
      <span className={cn("flex items-center gap-1.5", ok ? "text-success" : neutralNo ? "text-[var(--muted-foreground)]" : "text-danger")}>
        {ok ? <Check className="h-4 w-4" /> : neutralNo ? <Clock className="h-4 w-4" /> : <X className="h-4 w-4" />}
        {ok ? yes : no}
      </span>
    </li>
  );
}

function InvoiceButton({ registrationId, disabled }: { registrationId: string; disabled?: boolean }) {
  const toast = useToast();
  const [pending, start] = useTransition();
  return (
    <Button
      size="sm"
      variant="outline"
      disabled={pending || disabled}
      onClick={() =>
        start(async () => {
          const res = await createInvoiceReturningId(registrationId);
          if (res.ok && res.id) {
            window.open(`/api/billing/invoices/${res.id}/pdf`, "_blank");
          } else {
            toast.error(res.error ?? "Nepodařilo se vystavit fakturu");
          }
        })
      }
    >
      {pending ? "Vystavuji…" : "Vystavit fakturu (PDF)"}
    </Button>
  );
}
