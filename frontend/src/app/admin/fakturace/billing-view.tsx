"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState, useTransition } from "react";
import { Download, Check, Ban, Settings, Search, Mail, FileText } from "lucide-react";
import { SchoolBilling, SentCell } from "./school-billing";
import type {
  CreditNote,
  Invoice,
  Location,
  Program,
  SchoolContract,
  SupplierSettings,
} from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/select";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { IconAction } from "@/components/ui/icon-action";
import { EmptyState } from "@/components/page-header";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { markInvoicePaid, cancelInvoice, saveSupplierSettings, lookupAres, sendInvoiceEmail, setInvoicePaidAmount, createCreditNote, sendCreditNoteEmail, getPendingConfirmations, sendTestConfirmation, sendPendingConfirmations } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import { czk } from "@/lib/format";

const STATUS: Record<string, { label: string; variant: "success" | "warning" | "danger" }> = {
  paid: { label: "Zaplaceno", variant: "success" },
  unpaid: { label: "Nezaplaceno", variant: "warning" },
  cancelled: { label: "Storno", variant: "danger" },
};

export function BillingView({
  invoices,
  supplier,
  filters,
  creditNotes,
  schoolContracts,
  schoolCandidates,
  locations,
}: {
  invoices: Invoice[];
  supplier: SupplierSettings;
  filters: { from?: string; to?: string; status?: string; type?: string };
  creditNotes: CreditNote[];
  schoolContracts: SchoolContract[];
  schoolCandidates: Program[];
  locations: Location[];
}) {
  const [tab, setTab] = useState<"invoices" | "school" | "credit-notes" | "supplier">("invoices");

  // Children's invoices and kindergarten ones live on separate tabs.
  const parentInvoices = invoices.filter((i) => i.payerKind !== "school");
  const schoolInvoices = invoices.filter((i) => i.payerKind === "school");

  return (
    <div>
      <div className="mb-4 inline-flex flex-wrap gap-1 rounded-lg border border-[var(--border)] bg-[var(--background)] p-1">
        <TabButton active={tab === "invoices"} onClick={() => setTab("invoices")}>
          Faktury děti
        </TabButton>
        <TabButton active={tab === "school"} onClick={() => setTab("school")}>
          Faktury školky
        </TabButton>
        <TabButton active={tab === "credit-notes"} onClick={() => setTab("credit-notes")}>
          Dobropisy
        </TabButton>
        <TabButton active={tab === "supplier"} onClick={() => setTab("supplier")}>
          <Settings className="h-4 w-4" /> Nastavení dodavatele
        </TabButton>
      </div>

      {tab === "invoices" && <ConfirmationBackfill />}
      {tab === "invoices" ? (
        <InvoicesTable
          invoices={parentInvoices}
          hasIban={!!supplier.iban}
          filters={filters}
          creditNotes={creditNotes}
        />
      ) : tab === "school" ? (
        <SchoolBilling
          contracts={schoolContracts}
          candidates={schoolCandidates}
          locations={locations}
          invoices={schoolInvoices}
          creditNotes={creditNotes}
        />
      ) : tab === "credit-notes" ? (
        <CreditNotesTable creditNotes={creditNotes} />
      ) : (
        <SupplierForm supplier={supplier} />
      )}
    </div>
  );
}

function TabButton({
  active,
  onClick,
  children,
}: {
  active: boolean;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      onClick={onClick}
      className={`flex items-center gap-1.5 rounded-md px-4 py-2 text-sm font-medium transition-colors ${
        active
          ? ""
          : "text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]"
      }`}
      style={active ? { background: "var(--accent)", color: "var(--accent-fg)" } : undefined}
    >
      {children}
    </button>
  );
}

/** Backfill of payment confirmations that were never e-mailed: test to one address, then send to all. */
function ConfirmationBackfill() {
  const toast = useToast();
  const confirm = useConfirm();
  const [pending, setPending] = useState<number | null>(null);
  const [testTo, setTestTo] = useState("");
  const [busy, startTransition] = useTransition();

  useEffect(() => {
    getPendingConfirmations().then(setPending);
  }, []);

  if (!pending) return null;

  return (
    <div className="mb-4 flex flex-wrap items-center gap-2 rounded-lg border border-[var(--border)] p-3 text-sm">
      <span className="mr-2">
        <strong>{pending}</strong> zaplacených faktur zatím nemá odeslané potvrzení o platbě.
      </span>
      <input
        value={testTo}
        onChange={(e) => setTestTo(e.target.value)}
        placeholder="testovací e-mail"
        className="h-9 rounded-md border border-[var(--border)] bg-transparent px-2"
      />
      <Button
        variant="outline"
        disabled={busy || !testTo.includes("@")}
        onClick={() =>
          startTransition(async () => {
            const r = await sendTestConfirmation(testTo.trim());
            if (r.ok) toast.success("Test odeslán.");
            else toast.error(r.error ?? "Test selhal");
          })
        }
      >
        Poslat test
      </Button>
      <Button
        disabled={busy}
        onClick={async () => {
          if (!(await confirm({ message: `Odeslat potvrzení o platbě ${pending} plátcům?`, confirmLabel: "Odeslat všem" }))) return;
          startTransition(async () => {
            const r = await sendPendingConfirmations();
            if (r.ok) toast.success(`Odesláno ${r.sent}, selhalo ${r.failed}.`);
            else toast.error(r.error ?? "Odeslání selhalo");
            setPending(await getPendingConfirmations());
          });
        }}
      >
        Odeslat všem
      </Button>
    </div>
  );
}

function InvoicesTable({
  invoices,
  hasIban,
  filters,
  creditNotes,
}: {
  invoices: Invoice[];
  hasIban: boolean;
  filters: { from?: string; to?: string; status?: string; type?: string };
  creditNotes: CreditNote[];
}) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [isPending, startTransition] = useTransition();

  const [from, setFrom] = useState(filters.from ?? "");
  const [to, setTo] = useState(filters.to ?? "");
  const [status, setStatus] = useState(filters.status ?? "");
  const [type, setType] = useState(filters.type ?? "");
  const [search, setSearch] = useState("");

  // Client-side quick search over the loaded invoices (payer name or invoice number).
  const q = search.trim().toLowerCase();
  const visibleInvoices = q
    ? invoices.filter(
        (i) =>
          i.payerName.toLowerCase().includes(q) ||
          i.invoiceNumber.toLowerCase().includes(q),
      )
    : invoices;

  function applyFilters() {
    const q = new URLSearchParams();
    if (from) q.set("from", from);
    if (to) q.set("to", to);
    if (status) q.set("status", status);
    if (type) q.set("type", type);
    const qs = q.toString();
    router.push(`/admin/fakturace${qs ? `?${qs}` : ""}`);
  }

  function resetFilters() {
    setFrom("");
    setTo("");
    setStatus("");
    setType("");
    router.push("/admin/fakturace");
  }

  const exportQuery = (() => {
    const q = new URLSearchParams();
    if (from) q.set("from", from);
    if (to) q.set("to", to);
    if (status) q.set("status", status);
    if (type) q.set("type", type);
    q.set("payerKind", "parent");
    return q.toString();
  })();

  const unpaidSum = invoices.filter((i) => i.status === "unpaid").reduce((s, i) => s + i.totalAmount, 0);
  const paidSum = invoices.filter((i) => i.status === "paid").reduce((s, i) => s + i.totalAmount, 0);

  if (invoices.length === 0) {
    return (
      <EmptyState
        icon={FileText}
        message="Zatím žádné faktury. Faktury vytvoříš u registrace (detail registrace, tlačítko Vystavit fakturu)."
      />
    );
  }

  return (
    <div>
      {!hasIban && (
        <div className="panel-warning mb-4 rounded-lg border p-3 text-sm">
          Nastav IBAN v „Nastavení dodavatele", aby faktury obsahovaly QR platbu.
        </div>
      )}
      {/* Inline summary */}
      <div className="mb-4 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm">
        <span className="text-warning">
          <span className="font-semibold">{czk(unpaidSum)}</span> nezaplaceno
        </span>
        <span className="text-[var(--border)]">·</span>
        <span className="text-success">
          <span className="font-semibold">{czk(paidSum)}</span> zaplaceno
        </span>
      </div>

      {/* Filters + export on a single row */}
      <div className="mb-4 flex flex-wrap items-end gap-2">
        <div>
          <Label className="text-xs">Od</Label>
          <Input type="date" value={from} onChange={(e) => setFrom(e.target.value)} className="h-9" />
        </div>
        <div>
          <Label className="text-xs">Do</Label>
          <Input type="date" value={to} onChange={(e) => setTo(e.target.value)} className="h-9" />
        </div>
        <div className="min-w-[180px] flex-1 max-w-[260px]">
          <Label className="text-xs">Hledat</Label>
          <div className="relative">
            <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--muted-foreground)]" />
            <Input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Plátce nebo číslo faktury"
              className="h-9 pl-8"
            />
          </div>
        </div>
        <div className="w-auto min-w-[140px] max-w-[170px]">
          <Label className="text-xs">Stav</Label>
          <Select value={status} onChange={(e) => setStatus(e.target.value)} className="h-9">
            <option value="">Vše</option>
            <option value="unpaid">Nezaplaceno</option>
            <option value="paid">Zaplaceno</option>
            <option value="cancelled">Storno</option>
          </Select>
        </div>
        <div className="w-auto min-w-[130px] max-w-[160px]">
          <Label className="text-xs">Typ</Label>
          <Select value={type} onChange={(e) => setType(e.target.value)} className="h-9">
            <option value="">Vše</option>
            <option value="club">Kroužek</option>
            <option value="school">Škola</option>
            <option value="camp">Kemp</option>
          </Select>
        </div>
        <Button size="sm" onClick={applyFilters} disabled={isPending}>
          <Search className="h-4 w-4" /> Filtrovat
        </Button>
        <Button variant="ghost" size="sm" onClick={resetFilters} disabled={isPending}>
          Zrušit
        </Button>
        <div className="ml-auto flex gap-2">
          <Button variant="outline" size="sm" asChild>
            <a href={`/api/billing/invoices/export?format=xlsx${exportQuery ? `&${exportQuery}` : ""}`}>
              <Download className="h-4 w-4" /> Excel
            </a>
          </Button>
          <Button variant="outline" size="sm" asChild>
            <a href={`/api/billing/invoices/export?format=csv${exportQuery ? `&${exportQuery}` : ""}`}>
              <Download className="h-4 w-4" /> CSV
            </a>
          </Button>
        </div>
      </div>

      <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Číslo</TableHead>
              <TableHead>Plátce</TableHead>
              <TableHead>Vystaveno</TableHead>
              <TableHead>Splatnost</TableHead>
              <TableHead>Částka</TableHead>
              <TableHead>Kroužek</TableHead>
              <TableHead>Dres</TableHead>
              <TableHead>Zaplaceno</TableHead>
              <TableHead>Posláno</TableHead>
              <TableHead>Stav</TableHead>
              <TableHead></TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {visibleInvoices.map((inv) => {
              const st = STATUS[inv.status] ?? STATUS.unpaid;
              const creditNote = creditNotes.find((c) => c.invoiceId === inv.id);
              const hasCreditNote = !!creditNote;
              return (
                <TableRow key={inv.id}>
                  <TableCell className="font-medium">{inv.invoiceNumber}</TableCell>
                  <TableCell>{inv.payerName}</TableCell>
                  <TableCell className="text-sm text-[var(--muted-foreground)]">
                    {new Date(inv.issueDate).toLocaleDateString("cs-CZ")}
                  </TableCell>
                  <TableCell className="text-sm text-[var(--muted-foreground)]">
                    {new Date(inv.dueDate).toLocaleDateString("cs-CZ")}
                  </TableCell>
                  <TableCell>{czk(inv.totalAmount)}</TableCell>
                  <TableCell className="text-sm text-[var(--muted-foreground)]">{czk(inv.programAmount)}</TableCell>
                  <TableCell className="text-sm text-[var(--muted-foreground)]">
                    {inv.shirtAmount > 0 ? czk(inv.shirtAmount) : "—"}
                  </TableCell>
                  <TableCell>
                    <PaidAmountCell invoice={inv} disabled={isPending} onSaved={() => router.refresh()} />
                  </TableCell>
                  <TableCell>
                    <SentCell invoice={inv} />
                  </TableCell>
                  <TableCell>
                    <Badge variant={st.variant}>{st.label}</Badge>
                  </TableCell>
                  <TableCell className="text-right">
                    <div className="flex justify-end gap-1">
                      <IconAction
                        label="Stáhnout PDF"
                        icon={Download}
                        href={`/api/billing/invoices/${inv.id}/pdf`}
                      />
                      {inv.status !== "cancelled" && inv.payerEmail && (
                        <IconAction
                          label={`Odeslat na ${inv.payerEmail}`}
                          icon={Mail}
                          disabled={isPending}
                          onClick={() =>
                            startTransition(async () => {
                              const res = await sendInvoiceEmail(inv.id);
                              if (res.ok) toast.success("Faktura odeslána e-mailem.");
                              else toast.error(res.error ?? "Odeslání selhalo");
                              router.refresh();
                            })
                          }
                        />
                      )}
                      {inv.status === "unpaid" && (
                        <>
                          <IconAction
                            label="Označit jako zaplaceno"
                            icon={Check}
                            className="text-[var(--success-fg)]"
                            disabled={isPending}
                            onClick={() =>
                              startTransition(async () => {
                                await markInvoicePaid(inv.id);
                                router.refresh();
                              })
                            }
                          />
                          <IconAction
                            label="Stornovat fakturu"
                            icon={Ban}
                            className="text-[var(--destructive)]"
                            disabled={isPending}
                            onClick={async () => {
                              if (!(await confirm({ message: `Stornovat fakturu ${inv.invoiceNumber}?`, danger: true, confirmLabel: "Stornovat" }))) return;
                              startTransition(async () => {
                                await cancelInvoice(inv.id);
                                router.refresh();
                              });
                            }}
                          />
                        </>
                      )}
                      {creditNote && (
                        <>
                          <IconAction
                            label={`Stáhnout dobropis ${creditNote.number}`}
                            icon={FileText}
                            className="text-[var(--destructive)]"
                            href={`/api/billing/credit-notes/${creditNote.id}/pdf`}
                          />
                          {creditNote.payerEmail && (
                            <IconAction
                              label={`Odeslat dobropis na ${creditNote.payerEmail}`}
                              icon={Mail}
                              className="text-[var(--destructive)]"
                              disabled={isPending}
                              onClick={() =>
                                startTransition(async () => {
                                  const res = await sendCreditNoteEmail(creditNote.id);
                                  if (res.ok) toast.success("Dobropis odeslán e-mailem.");
                                  else toast.error(res.error ?? "Odeslání selhalo");
                                })
                              }
                            />
                          )}
                        </>
                      )}
                      {!hasCreditNote && inv.status !== "cancelled" && (
                        <IconAction
                          label="Vystavit dobropis"
                          icon={FileText}
                          disabled={isPending}
                          onClick={async () => {
                            if (
                              !(await confirm({
                                message: `Vystavit dobropis k faktuře ${inv.invoiceNumber}? Faktura bude stornována.`,
                                confirmLabel: "Vystavit dobropis",
                              }))
                            )
                              return;
                            startTransition(async () => {
                              const res = await createCreditNote(inv.id);
                              if (res.ok) toast.success("Dobropis vystaven.");
                              else toast.error(res.error ?? "Vystavení dobropisu selhalo");
                              router.refresh();
                            });
                          }}
                        />
                      )}
                    </div>
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
        {visibleInvoices.length === 0 && (
          <p className="p-4 text-center text-sm text-[var(--muted-foreground)]">
            Žádná faktura neodpovídá hledání „{search}".
          </p>
        )}
      </div>
    </div>
  );
}

function CreditNotesTable({ creditNotes }: { creditNotes: CreditNote[] }) {
  const toast = useToast();
  const [isPending, startTransition] = useTransition();

  if (creditNotes.length === 0) {
    return <EmptyState message="Zatím žádné dobropisy. Vystav je tlačítkem u faktury." />;
  }
  return (
    <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>Číslo</TableHead>
            <TableHead>K faktuře</TableHead>
            <TableHead>Plátce</TableHead>
            <TableHead>Vystaveno</TableHead>
            <TableHead>Částka</TableHead>
            <TableHead>Důvod</TableHead>
            <TableHead></TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {creditNotes.map((cn) => (
            <TableRow key={cn.id}>
              <TableCell className="font-medium">{cn.number}</TableCell>
              <TableCell>{cn.invoiceNumber}</TableCell>
              <TableCell>{cn.payerName}</TableCell>
              <TableCell className="text-sm text-[var(--muted-foreground)]">
                {new Date(cn.issueDate).toLocaleDateString("cs-CZ")}
              </TableCell>
              <TableCell className="text-[var(--destructive)]">−{czk(cn.totalAmount)}</TableCell>
              <TableCell className="text-sm text-[var(--muted-foreground)]">{cn.reason ?? "—"}</TableCell>
              <TableCell className="text-right">
                <div className="flex justify-end gap-1">
                  <IconAction
                    label="Stáhnout PDF"
                    icon={Download}
                    href={`/api/billing/credit-notes/${cn.id}/pdf`}
                  />
                  {cn.payerEmail && (
                    <IconAction
                      label={`Odeslat na ${cn.payerEmail}`}
                      icon={Mail}
                      disabled={isPending}
                      onClick={() =>
                        startTransition(async () => {
                          const res = await sendCreditNoteEmail(cn.id);
                          if (res.ok) toast.success("Dobropis odeslán e-mailem.");
                          else toast.error(res.error ?? "Odeslání selhalo");
                        })
                      }
                    />
                  )}
                </div>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </div>
  );
}

function SupplierForm({ supplier }: { supplier: SupplierSettings }) {
  const router = useRouter();
  const toast = useToast();
  const [form, setForm] = useState<SupplierSettings>(supplier);
  const [saved, setSaved] = useState(false);
  const [isPending, startTransition] = useTransition();
  const [aresPending, startAres] = useTransition();
  const [aresError, setAresError] = useState<string | null>(null);

  function set<K extends keyof SupplierSettings>(key: K, value: SupplierSettings[K]) {
    setForm((f) => ({ ...f, [key]: value }));
    setSaved(false);
  }

  function loadFromAres() {
    setAresError(null);
    startAres(async () => {
      const res = await lookupAres(form.ico ?? "");
      if (!res.ok || !res.data) {
        setAresError(res.error ?? "Nepodařilo se načíst z ARESu");
        return;
      }
      setForm((f) => ({
        ...f,
        name: res.data!.name ?? f.name,
        address: res.data!.address ?? f.address,
        dic: res.data!.dic ?? f.dic,
      }));
      setSaved(false);
    });
  }

  function submit() {
    startTransition(async () => {
      const res = await saveSupplierSettings({ ...form, defaultDueDays: Number(form.defaultDueDays) || 14 });
      if (res.ok) {
        setSaved(true);
        router.refresh();
      } else {
        toast.error(res.error ?? "Uložení selhalo");
      }
    });
  }

  return (
    <Card className="max-w-2xl">
      <CardContent className="grid gap-4 p-6">
        <Field label="Název">
          <Input value={form.name ?? ""} onChange={(e) => set("name", e.target.value)} />
        </Field>
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Field label="IČO">
            <div className="flex gap-2">
              <Input value={form.ico ?? ""} onChange={(e) => set("ico", e.target.value)} />
              <Button
                type="button"
                variant="outline"
                onClick={loadFromAres}
                disabled={aresPending || !form.ico}
                title="Načíst název, adresu a DIČ z ARESu"
              >
                <Search className="h-4 w-4" />
                {aresPending ? "…" : "ARES"}
              </Button>
            </div>
            {aresError && <p className="mt-1 text-xs text-[var(--destructive)]">{aresError}</p>}
          </Field>
          <Field label="DIČ (jen pokud plátce DPH)">
            <Input value={form.dic ?? ""} onChange={(e) => set("dic", e.target.value)} />
          </Field>
        </div>
        <Field label="Adresa">
          <Input value={form.address ?? ""} onChange={(e) => set("address", e.target.value)} />
        </Field>
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Field label="IBAN (pro QR platbu)">
            <Input
              value={form.iban ?? ""}
              placeholder="CZ65 0800 ..."
              onChange={(e) => set("iban", e.target.value)}
            />
          </Field>
          <Field label="Číslo účtu (na faktuře)">
            <Input value={form.accountNumber ?? ""} onChange={(e) => set("accountNumber", e.target.value)} />
          </Field>
        </div>
        <Field label="Splatnost (dní)">
          <Input
            type="number"
            className="w-32"
            value={form.defaultDueDays ?? 14}
            onChange={(e) => set("defaultDueDays", Number(e.target.value))}
          />
        </Field>
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Field label="Web">
            <Input value={form.web ?? ""} placeholder="www.hopik4kids.cz" onChange={(e) => set("web", e.target.value)} />
          </Field>
          <Field label="E-mail">
            <Input value={form.email ?? ""} placeholder="info@hopik4kids.cz" onChange={(e) => set("email", e.target.value)} />
          </Field>
        </div>
        <Field label="Text v patičce faktury">
          <Input value={form.footerText ?? ""} onChange={(e) => set("footerText", e.target.value)} />
        </Field>

        <div className="flex items-center gap-3">
          <Button onClick={submit} disabled={isPending || !form.name}>
            {isPending ? "Ukládám…" : saved ? "Uloženo ✓" : "Uložit"}
          </Button>
          {!form.dic && (
            <span className="text-xs text-[var(--muted-foreground)]">
              Bez DIČ = na faktuře „Dodavatel není plátcem DPH".
            </span>
          )}
        </div>
      </CardContent>
    </Card>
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

/**
 * Inline-editable "actually paid" amount. Defaults to the invoiced total once paid; the admin can
 * override it (e.g. parent paid extra for a shirt). This value is what the accountant exports.
 */
function PaidAmountCell({
  invoice,
  disabled,
  onSaved,
}: {
  invoice: Invoice;
  disabled: boolean;
  onSaved: () => void;
}) {
  const [editing, setEditing] = useState(false);
  const [value, setValue] = useState(
    invoice.paidAmount != null ? String(invoice.paidAmount) : "",
  );
  const [pending, startTransition] = useTransition();
  const toast = useToast();

  if (invoice.status === "cancelled") {
    return <span className="text-sm text-[var(--muted-foreground)]">—</span>;
  }

  // Editing the actually-paid amount only makes sense once the invoice is paid.
  if (invoice.status !== "paid") {
    return <span className="text-sm text-[var(--muted-foreground)]">—</span>;
  }

  const effective = invoice.paidAmount != null ? invoice.paidAmount : invoice.totalAmount;

  function save() {
    const trimmed = value.trim();
    const amount = trimmed === "" ? null : Number(trimmed);
    if (amount != null && (Number.isNaN(amount) || amount < 0)) {
      toast.error("Neplatná částka");
      return;
    }
    startTransition(async () => {
      const res = await setInvoicePaidAmount(invoice.id, amount);
      if (res.ok) {
        toast.success("Zaplacená částka uložena.");
        setEditing(false);
        onSaved();
      } else {
        toast.error(res.error ?? "Uložení selhalo");
      }
    });
  }

  if (!editing) {
    return (
      <button
        type="button"
        className="text-sm underline decoration-dotted underline-offset-2 hover:text-[var(--foreground)]"
        onClick={() => setEditing(true)}
        title="Upravit skutečně zaplacenou částku"
      >
        {czk(effective)}
      </button>
    );
  }

  return (
    <div className="flex items-center gap-1">
      <Input
        type="number"
        min={0}
        value={value}
        autoFocus
        className="h-8 w-24"
        placeholder={String(invoice.totalAmount)}
        onChange={(e) => setValue(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Enter") save();
          if (e.key === "Escape") setEditing(false);
        }}
      />
      <IconAction
        label="Uložit"
        icon={Check}
        disabled={disabled || pending}
        onClick={save}
      />
    </div>
  );
}
