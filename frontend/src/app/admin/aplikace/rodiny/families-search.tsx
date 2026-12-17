"use client";

import Link from "next/link";
import { useState } from "react";
import { useRouter } from "next/navigation";
import { House } from "lucide-react";
import type { FamilyRow } from "@/lib/types";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { EmptyState } from "@/components/page-header";
import { formatDate, formatNumber, plural } from "@/lib/family-app";

const BASE = "/admin/aplikace/rodiny";

/** List URL for a query and page (page 1 stays bare). */
const href = (q: string, page: number) => {
  const p = new URLSearchParams();
  if (q) p.set("email", q);
  if (page > 1) p.set("strana", String(page));
  const qs = p.toString();
  return qs ? `${BASE}?${qs}` : BASE;
};

export function FamiliesSearch({
  items,
  q,
  page,
  pageCount,
  total,
}: {
  items: FamilyRow[];
  q: string;
  page: number;
  pageCount: number;
  total: number;
}) {
  const router = useRouter();
  const [search, setSearch] = useState(q);

  return (
    <div className="flex flex-col gap-4">
      <form
        className="flex gap-2"
        role="search"
        onSubmit={(e) => {
          e.preventDefault();
          const v = search.trim();
          router.push(href(v, 1));
        }}
      >
        <Input
          type="search"
          aria-label="E-mail rodiče"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Část e-mailu, např. novak@"
          className="max-w-md"
        />
        <Button type="submit">Hledat</Button>
      </form>

      <p className="text-sm text-[var(--muted-foreground)]">
        {q
          ? `${formatNumber(total)} ${plural(total, "domácnost", "domácnosti", "domácností")}, kde e-mail rodiče obsahuje „${q}".`
          : `Celkem ${formatNumber(total)} ${plural(total, "domácnost", "domácnosti", "domácností")}, nejnovější nahoře.`}
      </p>

      {items.length === 0 ? (
        <EmptyState
          icon={House}
          message={q ? "Žádná domácnost s takovým e-mailem." : "Zatím se v aplikaci nepřihlásila žádná domácnost."}
        />
      ) : (
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Rodiče</TableHead>
                <TableHead className="text-right">Profily (děti)</TableHead>
                <TableHead className="text-right">Body</TableHead>
                <TableHead>V aplikaci od</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {items.map((f) => (
                <TableRow key={f.id} className="cursor-pointer" onClick={() => router.push(`${BASE}/${f.id}`)}>
                  <TableCell>
                    <Link
                      href={`${BASE}/${f.id}`}
                      className="font-medium hover:underline"
                      onClick={(e) => e.stopPropagation()}
                    >
                      {f.parentEmails[0] ?? "Bez rodiče"}
                    </Link>
                    {f.subscriptionSource && (
                      <Badge
                        className="ml-2 align-middle"
                        variant="success"
                        title={f.subscriptionSource === "store" ? "Předplatné z obchodu" : "Přístup zdarma"}
                      >
                        {f.subscriptionSource === "store" ? "Předplatné" : "Zdarma"}
                      </Badge>
                    )}
                    {f.parentEmails.slice(1).map((e) => (
                      <div key={e} className="text-sm text-[var(--muted-foreground)]">
                        {e}
                      </div>
                    ))}
                  </TableCell>
                  <TableCell className="text-right">
                    {f.profileCount} ({f.childCount})
                  </TableCell>
                  <TableCell className="text-right">{formatNumber(f.balance)}</TableCell>
                  <TableCell className="whitespace-nowrap text-sm">{formatDate(f.createdAt)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}

      {pageCount > 1 && (
        <nav className="flex items-center justify-between gap-2" aria-label="Stránkování">
          <Button variant="outline" disabled={page <= 1} onClick={() => router.push(href(q, page - 1))}>
            Předchozí
          </Button>
          <span className="text-sm text-[var(--muted-foreground)]">
            Strana {page} z {pageCount}
          </span>
          <Button variant="outline" disabled={page >= pageCount} onClick={() => router.push(href(q, page + 1))}>
            Další
          </Button>
        </nav>
      )}
    </div>
  );
}
