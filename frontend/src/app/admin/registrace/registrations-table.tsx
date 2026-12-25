"use client";

import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState, useTransition } from "react";
import { Search, ChevronDown, ChevronRight, Users, Eye, FileSpreadsheet, FileText, Printer, Camera } from "lucide-react";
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
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { cancelRegistration, moveRegistration, setPaymentStatus, updateParentName } from "@/lib/actions";
import { createInvoiceReturningId } from "@/lib/actions";
import { BulkEmailDialog } from "@/components/bulk-email-dialog";
import { WaitlistDialog } from "@/components/waitlist-dialog";
import { EmptyState } from "@/components/page-header";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import { Segmented } from "@/components/ui/segmented";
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

        {/* Toolbar: season + search + filters + export on a single wrapping row */}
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
          <div className="relative min-w-[200px] flex-1 sm:max-w-xs">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--muted-foreground)]" />
            <Input
              className="w-full pl-9"
              placeholder="Hledat dítě, rodiče, e-mail…"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
          </div>
          <div className="w-auto min-w-[160px] max-w-[220px]">
            <Select
              value={filters.program}
              onChange={(e) => pushFilters({ program: e.target.value })}
            >
              <option value="">Všechny programy</option>
              {programs
                .filter((p) => p.id === filters.program || filters.scope === "all" || isEnded(p) === (filters.scope === "past"))
                .map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))}
            </Select>
          </div>
          <div className="w-auto min-w-[150px] max-w-[180px]">
            <Select
              value={filters.paymentStatus}
              onChange={(e) => pushFilters({ paymentStatus: e.target.value })}
            >
              <option value="">Všechny platby</option>
              <option value="unpaid">Nezaplaceno</option>
              <option value="invoice_sent">Faktura odeslána</option>
              <option value="overdue">Po splatnosti</option>
              <option value="paid">Zaplaceno</option>
              <option value="cancelled">Storno</option>
            </Select>
          </div>
          <div className="ml-auto flex gap-2">
            {filters.program && (
              <Button variant="outline" size="sm" asChild>
                <a href={`/api/programs/${filters.program}/attendance`} target="_blank" rel="noreferrer">
                  <Printer className="h-4 w-4" /> Docházka PDF
                </a>
              </Button>
            )}
            <Button size="sm" variant="success" asChild>
              <a href={`/api/registrations/export?format=xlsx&${exportQuery}`}>
                <FileSpreadsheet className="h-4 w-4" /> Excel
              </a>
            </Button>
            <Button variant="outline" size="sm" asChild>
              <a href={`/api/registrations/export?format=csv&${exportQuery}`}>
                <FileText className="h-4 w-4" /> CSV
              </a>
            </Button>
          </div>
        </div>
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

      <DetailDialog
        detail={detail}
        programs={programs}
        onClose={() => setDetail(null)}
        isPending={isPending}
        onPayment={(id, s) =>
          startTransition(async () => {
            await setPaymentStatus(id, s);
            router.refresh();
            setDetail(null);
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

function DetailDialog({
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

  return (
    <Dialog open={detail !== null} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[85vh] overflow-auto">
        {detail && (
          <>
            <DialogHeader>
              <DialogTitle>{detail.childName}</DialogTitle>
            </DialogHeader>

            <div className="space-y-4">
              {/* Dítě */}
              <section>
                <SectionTitle>Dítě</SectionTitle>
                <dl className="grid grid-cols-1 gap-x-4 gap-y-2 text-sm sm:grid-cols-2">
                  <Field label="Datum narození" value={new Date(detail.birthDate).toLocaleDateString("cs-CZ")} />
                  <Field label="Rodné číslo" value={detail.personalId} />
                  <Field label="Adresa" value={detail.childAddress} />
                  <Field label="Pojišťovna" value={detail.healthInsurance} />
                  <Field label="Třída" value={detail.className} />
                  <Field label="Alergie" value={detail.allergies} />
                </dl>
              </section>

              {/* Rodič */}
              <section>
                <SectionTitle>Rodič</SectionTitle>
                <dl className="grid grid-cols-1 gap-x-4 gap-y-2 text-sm sm:grid-cols-2">
                  {editingName ? (
                    <>
                      <dt className="text-[var(--muted-foreground)]">Jméno</dt>
                      <dd className="flex flex-wrap gap-2">
                        <Input value={nameDraft} onChange={(e) => setNameDraft(e.target.value)} className="h-8 basis-full" autoFocus />
                        <Button size="sm" onClick={saveName} disabled={savingName || !nameDraft.trim()}>
                          Uložit
                        </Button>
                        <Button size="sm" variant="ghost" onClick={() => setEditingName(false)} disabled={savingName}>
                          Zrušit
                        </Button>
                      </dd>
                    </>
                  ) : (
                    <>
                      <dt className="text-[var(--muted-foreground)]">Jméno</dt>
                      <dd className="flex items-center gap-2 font-medium break-words">
                        {detail.parentName || "—"}
                        <button
                          type="button"
                          className="text-xs font-normal text-[var(--primary)] hover:underline"
                          onClick={() => {
                            setNameDraft(detail.parentName ?? "");
                            setEditingName(true);
                          }}
                        >
                          Upravit
                        </button>
                      </dd>
                    </>
                  )}
                  <Field label="Telefon" value={detail.parentPhone} href={detail.parentPhone ? `tel:${detail.parentPhone}` : undefined} />
                  <Field label="E-mail" value={detail.parentEmail} href={detail.parentEmail ? `mailto:${detail.parentEmail}` : undefined} />
                  <Field label="Druhý rodič" value={detail.secondParentName} />
                  <Field label="Telefon 2" value={detail.secondParentPhone} href={detail.secondParentPhone ? `tel:${detail.secondParentPhone}` : undefined} />
                </dl>
              </section>

              {/* Přihláška */}
              <section>
                <SectionTitle>Přihláška</SectionTitle>
                <dl className="grid grid-cols-1 gap-x-4 gap-y-2 text-sm sm:grid-cols-2">
                  <Field label="Program" value={[detail.programName, programMeta(detail)].filter(Boolean).join(" — ")} />
                  <Field label="Dres" value={detail.wantsShirt ? detail.shirtSize ?? "ano" : "ne"} />
                  <Field label="Přezdívka" value={detail.nickName} />
                  <Field label="Cena" value={detail.priceSnapshot > 0 ? `${detail.priceSnapshot} Kč` : "Zdarma"} />
                  <Field label="Souhlas s osobními údaji" value={detail.consentPersonalData ? "ano" : "ne"} />
                  <Field label="Souhlas s fotografováním" value={detail.consentMedia ? "ano" : "ne"} />
                  <Field
                    label="Potvrzení o platbě"
                    value={detail.insuranceConfirmationSent ? "odesláno" : "odešle se po zaplacení"}
                  />
                  <Field label="Poznámka" value={detail.note} />
                </dl>
              </section>
            </div>

            <div className="mt-6 rounded-lg border border-[var(--border)] bg-[var(--muted)] p-4">
              <SectionTitle>Akce</SectionTitle>

              {/* Stav platby — segmented picker */}
              {detail.priceSnapshot === 0 ? (
                <div className="flex items-center gap-2">
                  <span className="text-sm text-[var(--muted-foreground)]">Platba:</span>
                  <Badge variant="default">Zdarma</Badge>
                </div>
              ) : (
                <div className="flex flex-col gap-1.5">
                  <span className="text-xs font-medium text-[var(--muted-foreground)]">Stav platby</span>
                  <div className="flex flex-wrap items-center gap-2">
                    <div className="inline-flex rounded-lg border border-[var(--border)] bg-[var(--background)] p-1">
                      {(["unpaid", "invoice_sent", "paid"] as const).map((s) => {
                        const active = detail.paymentStatus === s;
                        return (
                          <button
                            key={s}
                            type="button"
                            disabled={isPending || detail.status === "cancelled"}
                            onClick={() => onPayment(detail.id, s)}
                            className={cn(
                              "whitespace-nowrap rounded-md px-3 py-1.5 text-sm font-medium transition-colors disabled:opacity-50",
                              active
                                ? s === "paid"
                                  ? "bg-[var(--success-solid)] text-white shadow-sm"
                                  : "bg-[var(--primary)] text-[var(--primary-foreground)] shadow-sm"
                                : "text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]",
                            )}
                          >
                            {s === "paid" ? "Zaplaceno" : s === "invoice_sent" ? "Faktura odeslána" : "Nezaplaceno"}
                          </button>
                        );
                      })}
                    </div>
                    {detail.overdue && detail.paymentStatus !== "paid" && (
                      <Badge variant="danger">Po splatnosti</Badge>
                    )}
                  </div>
                </div>
              )}

              {/* Přesun do jiného termínu */}
              {detail.status !== "cancelled" && moveOptions.length > 0 && (
                <div className="mt-4 flex flex-col gap-1.5 border-t border-[var(--border)] pt-4">
                  <span className="text-xs font-medium text-[var(--muted-foreground)]">Přesunout do jiného termínu</span>
                  <div className="flex flex-wrap items-center gap-2">
                    <Select value={moveTarget} onChange={(e) => setMoveTarget(e.target.value)} className="min-w-[220px] flex-1">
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
                    <Button size="sm" disabled={!moveTarget || moving || isPending} onClick={doMove}>
                      Přesunout
                    </Button>
                  </div>
                </div>
              )}

              {/* Faktura + zrušení */}
              <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-[var(--border)] pt-4">
                <InvoiceButton registrationId={detail.id} disabled={detail.status === "cancelled"} />
                {detail.status !== "cancelled" && (
                  <Button
                    size="sm"
                    variant="destructive"
                    className="ml-auto"
                    disabled={isPending}
                    onClick={async () => {
                      if (!(await confirm({ message: "Opravdu zrušit tuto registraci? Uvolní se místo v programu.", danger: true, confirmLabel: "Zrušit registraci" }))) return;
                      onCancel(detail.id);
                    }}
                  >
                    Zrušit registraci
                  </Button>
                )}
              </div>
            </div>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

function SectionTitle({ children }: { children: React.ReactNode }) {
  return (
    <h3 className="mb-1.5 text-xs font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
      {children}
    </h3>
  );
}

function Field({ label, value, href }: { label: string; value?: string | null; href?: string }) {
  return (
    <>
      <dt className="text-[var(--muted-foreground)]">{label}</dt>
      <dd className="font-medium break-words">
        {value ? (
          href ? (
            <a href={href} className="text-[var(--primary)] hover:underline">
              {value}
            </a>
          ) : (
            value
          )
        ) : (
          "—"
        )}
      </dd>
    </>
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
