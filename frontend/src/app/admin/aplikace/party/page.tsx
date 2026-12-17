import Link from "next/link";
import { UsersRound } from "lucide-react";
import { listCrews } from "@/lib/admin-data";
import { EmptyState, PageHeader } from "@/components/page-header";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { formatDate, formatNumber, plural } from "@/lib/family-app";

export default async function CrewsPage() {
  const { items } = await listCrews();

  return (
    <div>
      <PageHeader
        title="Party"
        description="Skupiny profilů, které se v aplikaci spojily přes zvací kód: vidí navzájem přezdívky, tréninky a svůj žebříček. Profil může být až v 5 partách, parta má nejvýš 30 profilů."
      />
      {items.length === 0 ? (
        <EmptyState icon={UsersRound} message="Zatím si nikdo partu nezaložil." />
      ) : (
        <>
          <p className="mb-3 text-sm text-[var(--muted-foreground)]">
            {formatNumber(items.length)} {plural(items.length, "parta", "party", "part")}, nejnovější nahoře.
          </p>
          <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Parta</TableHead>
                  <TableHead className="text-right">Členové</TableHead>
                  <TableHead>Založena</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {items.map((c) => (
                  <TableRow key={c.id}>
                    <TableCell>
                      <Link href={`/admin/aplikace/party/${c.id}`} className="font-medium hover:underline">
                        {c.name}
                      </Link>
                      <div className="font-mono text-xs text-[var(--muted-foreground)]">{c.inviteCode}</div>
                    </TableCell>
                    <TableCell className="text-right">{c.memberCount}</TableCell>
                    <TableCell className="whitespace-nowrap text-sm">{formatDate(c.createdAt)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        </>
      )}
    </div>
  );
}
