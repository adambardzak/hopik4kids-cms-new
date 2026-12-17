"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, useTransition } from "react";
import { FileUp, RefreshCw, School } from "lucide-react";
import type { AdminSchoolRow, SchoolImport, SchoolKind, SchoolsSummary } from "@/lib/types";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/select";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { EmptyState } from "@/components/page-header";
import { useToast } from "@/components/ui/toast";
import { startSchoolImport } from "@/lib/actions";
import { formatDateTime, formatNumber, plural } from "@/lib/family-app";

const BASE = "/admin/aplikace/skoly";
const REGISTER_URL = "https://isv.gov.cz/rssz/";

const KIND_LABELS: Record<SchoolKind, string> = { kindergarten: "MŠ", primary: "ZŠ" };

const href = (q: string, page: number) => {
  const p = new URLSearchParams();
  if (q) p.set("q", q);
  if (page > 1) p.set("strana", String(page));
  const qs = p.toString();
  return qs ? `${BASE}?${qs}` : BASE;
};

const childrenLabel = (n: number) => `${formatNumber(n)} ${plural(n, "dítě", "děti", "dětí")}`;

export function SchoolsView({
  summary,
  items,
  q,
  page,
  pageCount,
  total,
}: {
  summary: SchoolsSummary;
  items: AdminSchoolRow[];
  q: string;
  page: number;
  pageCount: number;
  total: number;
}) {
  const router = useRouter();
  const toast = useToast();
  const [search, setSearch] = useState(q);
  const [uploadOpen, setUploadOpen] = useState(false);
  const [starting, startTransition] = useTransition();

  // While the register download runs in the background, refresh until it finishes.
  useEffect(() => {
    if (!summary.running) return;
    const t = setInterval(() => router.refresh(), 4000);
    return () => clearInterval(t);
  }, [summary.running, router]);

  function runImport() {
    startTransition(async () => {
      const res = await startSchoolImport();
      if (!res.ok) toast.error(res.error ?? "Import nejde spustit");
      else toast.success("Stahuju rejstřík, potrvá to asi minutu");
      router.refresh();
    });
  }

  return (
    <div className="flex flex-col gap-6">
      <section className="grid gap-4 md:grid-cols-[2fr_3fr]">
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)] p-4">
          <h2 className="mb-3 font-semibold">V aplikaci</h2>
          <dl className="grid grid-cols-3 gap-3">
            <Stat label="Mateřské školy" value={summary.kindergartens} />
            <Stat label="Základní školy" value={summary.primarySchools} />
            <Stat label="Dětí se školou" value={summary.childrenWithSchool} />
          </dl>
          {summary.inactive > 0 && (
            <p className="mt-3 text-xs text-[var(--muted-foreground)]">
              {formatNumber(summary.inactive)} {plural(summary.inactive, "místo", "místa", "míst")} z rejstříku
              zmizelo. V aplikaci se už nenabízí, děti, které ho mají, si ho nechají.
            </p>
          )}
        </div>

        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)] p-4">
          <div className="mb-3 flex flex-wrap items-start justify-between gap-3">
            <h2 className="font-semibold">Rejstřík škol</h2>
            <div className="flex flex-wrap gap-2">
              <Button variant="outline" onClick={() => setUploadOpen(true)} disabled={summary.running}>
                <FileUp className="h-4 w-4" /> Nahrát CSV
              </Button>
              <Button onClick={runImport} disabled={summary.running || starting}>
                <RefreshCw className={`h-4 w-4 ${summary.running ? "animate-spin" : ""}`} />
                {summary.running ? "Aktualizuju…" : "Aktualizovat z rejstříku"}
              </Button>
            </div>
          </div>
          <ImportStatus last={summary.lastImport} lastSuccess={summary.lastSuccess} />
          <p className="mt-3 text-xs text-[var(--muted-foreground)]">
            Aktualizuje se samo 1. den v měsíci. Školy, které v rejstříku chybí, se jen skryjí, nemažou se.
          </p>
        </div>
      </section>

      <section className="flex flex-col gap-3">
        <form
          className="flex gap-2"
          role="search"
          onSubmit={(e) => {
            e.preventDefault();
            router.push(href(search.trim(), 1));
          }}
        >
          <Input
            type="search"
            aria-label="Název, ulice nebo město"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Název, ulice nebo město, např. plzen lazaretni"
            className="max-w-md"
          />
          <Button type="submit">Hledat</Button>
        </form>
        <p className="text-sm text-[var(--muted-foreground)]">
          {q
            ? `${formatNumber(total)} ${plural(total, "škola", "školy", "škol")} odpovídá „${q}". Nahoře ty s nejvíc dětmi.`
            : `Celkem ${formatNumber(total)} ${plural(total, "škola", "školy", "škol")}, nahoře ty s nejvíc dětmi v aplikaci.`}
        </p>

        {items.length === 0 ? (
          <EmptyState
            icon={School}
            message={q ? "Žádná škola neodpovídá hledání." : "Školy zatím nejsou naimportované. Spusť aktualizaci z rejstříku."}
          />
        ) : (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Škola</TableHead>
                  <TableHead>Město</TableHead>
                  <TableHead className="text-right">Děti v aplikaci</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {items.map((s) => (
                  <TableRow key={s.id}>
                    <TableCell>
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge variant={s.kind === "kindergarten" ? "info" : "default"}>{KIND_LABELS[s.kind]}</Badge>
                        <span className="font-medium">{s.name}</span>
                        {!s.active && <Badge variant="warning">Není v rejstříku</Badge>}
                      </div>
                      {s.street && <div className="text-sm text-[var(--muted-foreground)]">{s.street}</div>}
                    </TableCell>
                    <TableCell>
                      <div>{s.city}</div>
                      <div className="text-xs text-[var(--muted-foreground)]">okres {s.district}</div>
                    </TableCell>
                    <TableCell className="text-right">
                      {s.childCount > 0 ? childrenLabel(s.childCount) : <span className="text-[var(--muted-foreground)]">–</span>}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        )}

        {pageCount > 1 && (
          <div className="flex items-center justify-between gap-2">
            <Button variant="outline" disabled={page <= 1} onClick={() => router.push(href(q, page - 1))}>
              Předchozí
            </Button>
            <span className="text-sm text-[var(--muted-foreground)]">
              Strana {page} z {pageCount}
            </span>
            <Button variant="outline" disabled={page >= pageCount} onClick={() => router.push(href(q, page + 1))}>
              Další
            </Button>
          </div>
        )}
      </section>

      {uploadOpen && <UploadDialog onClose={() => setUploadOpen(false)} />}
    </div>
  );
}

function ImportStatus({ last, lastSuccess }: { last: SchoolImport | null; lastSuccess: SchoolImport | null }) {
  if (!last) {
    return <p className="text-sm text-[var(--muted-foreground)]">Ještě neproběhl žádný import.</p>;
  }
  const source = last.source === "register" ? "z rejstříku" : "z nahraného CSV";
  return (
    <div className="space-y-1.5 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        {last.status === "running" && <Badge variant="info">Běží</Badge>}
        {last.status === "succeeded" && <Badge variant="success">Hotovo</Badge>}
        {last.status === "failed" && <Badge variant="danger">Selhalo</Badge>}
        <span>
          Poslední import {source} {formatDateTime(last.finishedAt ?? last.startedAt)}
        </span>
      </div>
      {last.status === "succeeded" && <ImportCounts run={last} />}
      {last.status === "failed" && (
        <>
          <p className="text-[var(--destructive)]">{last.message ?? "Neznámá chyba"}</p>
          {lastSuccess ? (
            <p className="text-[var(--muted-foreground)]">
              Školy zůstávají z posledního úspěšného importu {formatDateTime(lastSuccess.finishedAt)}.
            </p>
          ) : (
            <p className="text-[var(--muted-foreground)]">
              Když rejstřík nejde stáhnout, vyexportuj místa výuky ručně na{" "}
              <a href={REGISTER_URL} target="_blank" rel="noreferrer" className="underline">
                isv.gov.cz/rssz
              </a>{" "}
              a nahraj je přes Nahrát CSV.
            </p>
          )}
        </>
      )}
    </div>
  );
}

function ImportCounts({ run }: { run: SchoolImport }) {
  const parts = [
    run.kindergartens != null && `${formatNumber(run.kindergartens)} MŠ`,
    run.primarySchools != null && `${formatNumber(run.primarySchools)} ZŠ`,
    `${formatNumber(run.inserted ?? 0)} nových`,
    `${formatNumber(run.deactivated ?? 0)} skrytých`,
  ].filter(Boolean);
  return <p className="text-[var(--muted-foreground)]">{parts.join(" · ")}</p>;
}

function UploadDialog({ onClose }: { onClose: () => void }) {
  const router = useRouter();
  const toast = useToast();
  const [kind, setKind] = useState<SchoolKind>("kindergarten");
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);

  async function submit() {
    if (!file) return;
    setError(null);
    const fd = new FormData();
    fd.append("file", file);
    fd.append("kind", kind);
    setUploading(true);
    try {
      const res = await fetch("/api/family-app/schools/import", { method: "POST", body: fd });
      const data = await res.json().catch(() => null);
      if (!res.ok) {
        setError(data?.error ?? "Import selhal");
        return;
      }
      const run = data as SchoolImport;
      const count = kind === "kindergarten" ? run.kindergartens : run.primarySchools;
      toast.success(`Naimportováno ${formatNumber(count ?? 0)} ${kind === "kindergarten" ? "MŠ" : "ZŠ"}`);
      router.refresh();
      onClose();
    } catch {
      setError("Import selhal");
    } finally {
      setUploading(false);
    }
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Nahrát CSV z rejstříku</DialogTitle>
          <DialogDescription>
            Na{" "}
            <a href={REGISTER_URL} target="_blank" rel="noreferrer" className="underline">
              isv.gov.cz/rssz
            </a>{" "}
            vyfiltruj druh školy (mateřská, nebo základní), zobraz platné a exportuj místa výuky jako CSV. Každý druh
            nahraj zvlášť.
          </DialogDescription>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <div className="grid gap-1.5">
            <Label htmlFor="school-kind">Druh školy v souboru</Label>
            <Select id="school-kind" value={kind} onChange={(e) => setKind(e.target.value as SchoolKind)}>
              <option value="kindergarten">Mateřské školy</option>
              <option value="primary">Základní školy</option>
            </Select>
          </div>
          <div className="flex items-center gap-3">
            <Button type="button" variant="outline" onClick={() => fileInput.current?.click()}>
              <FileUp className="h-4 w-4" /> Vybrat soubor
            </Button>
            <span className="min-w-0 truncate text-sm text-[var(--muted-foreground)]">
              {file ? file.name : "Žádný soubor"}
            </span>
            <input
              ref={fileInput}
              type="file"
              accept=".csv,text/csv"
              className="hidden"
              onChange={(e) => setFile(e.target.files?.[0] ?? null)}
            />
          </div>
          {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose}>
              Zrušit
            </Button>
            <Button type="submit" disabled={!file || uploading}>
              {uploading ? "Nahrávám…" : "Importovat"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}

function Stat({ label, value }: { label: string; value: number }) {
  return (
    <div className="flex flex-col-reverse">
      <dt className="text-xs text-[var(--muted-foreground)]">{label}</dt>
      <dd className="text-2xl font-bold">{formatNumber(value)}</dd>
    </div>
  );
}
