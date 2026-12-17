import Link from "next/link";
import { Activity } from "lucide-react";
import { listWorkouts } from "@/lib/admin-data";
import type { WorkoutSource, WorkoutType } from "@/lib/types";
import { EmptyState, PageHeader } from "@/components/page-header";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/select";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import {
  WORKOUT_SOURCE_LABELS,
  WORKOUT_TYPE_LABELS,
  formatDateTime,
  formatDuration,
  formatNumber,
  metersToKm,
  plural,
} from "@/lib/family-app";

const BASE = "/admin/aplikace/treninky";

type Search = { typ?: string; zdroj?: string; od?: string; do?: string; smazane?: string; strana?: string };

/** Admin "Tréninky" (docs/app-v2.md §5): plain GET form, so filters live in the URL. */
export default async function WorkoutsPage({ searchParams }: { searchParams: Promise<Search> }) {
  const sp = await searchParams;
  const page = Math.max(1, Number.parseInt(sp.strana ?? "1", 10) || 1);
  const deleted = sp.smazane === "1";
  const result = await listWorkouts({
    type: sp.typ || undefined,
    source: sp.zdroj || undefined,
    from: sp.od || undefined,
    to: sp.do || undefined,
    deleted,
    page,
  });
  const pageCount = Math.max(1, Math.ceil(result.total / result.pageSize));
  const href = (p: number) => {
    const q = new URLSearchParams();
    for (const [k, v] of Object.entries(sp)) if (v && k !== "strana") q.set(k, v);
    if (p > 1) q.set("strana", String(p));
    const s = q.toString();
    return s ? `${BASE}?${s}` : BASE;
  };

  return (
    <div className="space-y-4">
      <PageHeader
        title="Tréninky"
        description="Tréninky ze Zdraví, Health Connect a nahrané v aplikaci. V detailu je trasa a fotky; smazaný trénink domácnosti zmizí a XP i výzvy se přepočítají."
      />

      <form method="get" className="grid gap-3 rounded-lg border border-[var(--border)] bg-[var(--background)] p-4 sm:grid-cols-6">
        <div className="flex flex-col gap-1.5">
          <Label htmlFor="f-type">Druh</Label>
          <Select id="f-type" name="typ" defaultValue={sp.typ ?? ""}>
            <option value="">Všechny</option>
            {(Object.keys(WORKOUT_TYPE_LABELS) as WorkoutType[]).map((t) => (
              <option key={t} value={t}>
                {WORKOUT_TYPE_LABELS[t]}
              </option>
            ))}
          </Select>
        </div>
        <div className="flex flex-col gap-1.5">
          <Label htmlFor="f-source">Zdroj</Label>
          <Select id="f-source" name="zdroj" defaultValue={sp.zdroj ?? ""}>
            <option value="">Všechny</option>
            {(Object.keys(WORKOUT_SOURCE_LABELS) as WorkoutSource[]).map((s) => (
              <option key={s} value={s}>
                {WORKOUT_SOURCE_LABELS[s]}
              </option>
            ))}
          </Select>
        </div>
        <div className="flex flex-col gap-1.5">
          <Label htmlFor="f-from">Od</Label>
          <Input id="f-from" type="date" name="od" defaultValue={sp.od ?? ""} />
        </div>
        <div className="flex flex-col gap-1.5">
          <Label htmlFor="f-to">Do</Label>
          <Input id="f-to" type="date" name="do" defaultValue={sp.do ?? ""} />
        </div>
        <label className="flex items-center gap-2 self-end pb-2.5 text-sm">
          <input type="checkbox" name="smazane" value="1" defaultChecked={deleted} />
          Jen smazané
        </label>
        <div className="flex items-end gap-2">
          <Button type="submit">Filtrovat</Button>
          <Link href={BASE} className="pb-2.5 text-sm underline">
            Zrušit
          </Link>
        </div>
      </form>

      {result.items.length === 0 ? (
        <EmptyState icon={Activity} message="Žádný trénink neodpovídá filtru." />
      ) : (
        <>
          <p className="text-sm text-[var(--muted-foreground)]">
            {formatNumber(result.total)} {plural(result.total, "trénink", "tréninky", "tréninků")}, nejnovější nahoře.
          </p>
          <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Kdy</TableHead>
                  <TableHead>Trénink</TableHead>
                  <TableHead>Kdo</TableHead>
                  <TableHead className="text-right">Délka</TableHead>
                  <TableHead className="text-right">Vzdálenost</TableHead>
                  <TableHead>Zdroj</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {result.items.map((w) => (
                  <TableRow key={w.id}>
                    <TableCell className="whitespace-nowrap text-sm">{formatDateTime(w.startedAt)}</TableCell>
                    <TableCell>
                      <Link href={`${BASE}/${w.id}`} className="font-medium hover:underline">
                        {w.title ?? WORKOUT_TYPE_LABELS[w.type]}
                      </Link>
                      <div className="text-xs text-[var(--muted-foreground)]">
                        {WORKOUT_TYPE_LABELS[w.type]}
                        {w.hasRoute && " · trasa"}
                        {w.photoCount > 0 && ` · ${w.photoCount} ${plural(w.photoCount, "fotka", "fotky", "fotek")}`}
                      </div>
                    </TableCell>
                    <TableCell className="text-sm">
                      <Link href={`/admin/aplikace/rodiny/${w.familyId}`} className="hover:underline">
                        {w.participants.join(", ") || "—"}
                      </Link>
                    </TableCell>
                    <TableCell className="whitespace-nowrap text-right text-sm">{formatDuration(w.durationSec)}</TableCell>
                    <TableCell className="whitespace-nowrap text-right text-sm">
                      {w.distanceM != null ? `${metersToKm(w.distanceM)} km` : "—"}
                    </TableCell>
                    <TableCell className="whitespace-nowrap text-sm">{WORKOUT_SOURCE_LABELS[w.source]}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
          {pageCount > 1 && (
            <nav className="flex items-center justify-between gap-2" aria-label="Stránkování">
              {page > 1 ? (
                <Link href={href(page - 1)} className="text-sm underline">
                  Předchozí
                </Link>
              ) : (
                <span />
              )}
              <span className="text-sm text-[var(--muted-foreground)]">
                Strana {page} z {pageCount}
              </span>
              {page < pageCount ? (
                <Link href={href(page + 1)} className="text-sm underline">
                  Další
                </Link>
              ) : (
                <span />
              )}
            </nav>
          )}
        </>
      )}
    </div>
  );
}
