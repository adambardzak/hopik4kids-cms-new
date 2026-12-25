"use client";

import { useRouter } from "next/navigation";
import Link from "next/link";
import { useTransition } from "react";
import { Plus, Pencil, Trash2 } from "lucide-react";
import type { Article } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { IconAction } from "@/components/ui/icon-action";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { deleteArticle } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";

/** List of articles; writing and editing happen on their own page (see article-editor). */
export function ArticlesManager({ articles }: { articles: Article[] }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [, startTransition] = useTransition();

  async function remove(a: Article) {
    if (!(await confirm({ message: `Opravdu smazat článek „${a.title}"?`, danger: true, confirmLabel: "Smazat" }))) return;
    startTransition(async () => {
      const res = await deleteArticle(a.id);
      if (!res.ok) toast.error(res.error ?? "Článek se nepodařilo smazat.");
      router.refresh();
    });
  }

  return (
    <div>
      <div className="mb-4 flex justify-end">
        <Button asChild>
          <Link href="/admin/aktuality/nova">
            <Plus className="h-4 w-4" /> Nová aktualita
          </Link>
        </Button>
      </div>

      {articles.length > 0 && (
        <div className="rounded-[var(--radius-card)] border border-[var(--border)] bg-[var(--background)] shadow-[var(--shadow-card)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Titulek</TableHead>
                <TableHead>Stav</TableHead>
                <TableHead>Publikováno</TableHead>
                <TableHead></TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {articles.map((a) => (
                <TableRow key={a.id}>
                  <TableCell className="font-medium">
                    <Link href={`/admin/aktuality/${a.id}`} className="hover:underline">{a.title}</Link>
                  </TableCell>
                  <TableCell>
                    <Badge variant={a.published ? "success" : "default"}>{a.published ? "Publikováno" : "Koncept"}</Badge>
                  </TableCell>
                  <TableCell className="text-sm text-[var(--muted-foreground)]">
                    {a.publishedAt ? new Date(a.publishedAt).toLocaleDateString("cs-CZ") : "—"}
                  </TableCell>
                  <TableCell className="text-right">
                    <div className="flex justify-end gap-1">
                      <IconAction label="Upravit" icon={Pencil} onClick={() => router.push(`/admin/aktuality/${a.id}`)} />
                      <IconAction label="Smazat" icon={Trash2} onClick={() => remove(a)} className="text-[var(--destructive)]" />
                    </div>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}
    </div>
  );
}
