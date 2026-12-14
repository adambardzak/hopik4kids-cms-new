"use client";

import Link from "next/link";
import { useState } from "react";
import { useRouter } from "next/navigation";
import { House } from "lucide-react";
import type { FamilyRow } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { EmptyState } from "@/components/page-header";
import { formatDate, formatNumber } from "@/lib/family-app";

const BASE = "/admin/aplikace/rodiny";

export function FamiliesSearch({ items, q }: { items: FamilyRow[]; q: string }) {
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
          router.push(v ? `${BASE}?email=${encodeURIComponent(v)}` : BASE);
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
          ? `Rodiny, kde e-mail rodiče obsahuje „${q}" (nejvýš 50).`
          : "Posledních 50 nově přihlášených rodin."}
      </p>

      {items.length === 0 ? (
        <EmptyState
          icon={House}
          message={q ? "Žádná rodina s takovým e-mailem." : "Zatím se v aplikaci nepřihlásila žádná rodina."}
        />
      ) : (
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Rodiče</TableHead>
                <TableHead className="text-right">Děti</TableHead>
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
                    {f.parentEmails.slice(1).map((e) => (
                      <div key={e} className="text-sm text-[var(--muted-foreground)]">
                        {e}
                      </div>
                    ))}
                  </TableCell>
                  <TableCell className="text-right">{f.childCount}</TableCell>
                  <TableCell className="text-right">{formatNumber(f.balance)}</TableCell>
                  <TableCell className="whitespace-nowrap text-sm">{formatDate(f.createdAt)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}
    </div>
  );
}
