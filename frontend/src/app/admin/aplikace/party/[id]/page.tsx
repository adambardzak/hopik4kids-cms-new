import Link from "next/link";
import { notFound } from "next/navigation";
import { ArrowLeft } from "lucide-react";
import { getCrew } from "@/lib/admin-data";
import { ApiRequestError } from "@/lib/api";
import type { AdminCrewDetail } from "@/lib/types";
import { PageHeader } from "@/components/page-header";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { formatDate, formatNumber } from "@/lib/family-app";
import { DeleteCrewButton, RemoveMemberButton } from "./crew-actions";

export default async function CrewDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  let crew: AdminCrewDetail;
  try {
    crew = await getCrew(id);
  } catch (e) {
    if (e instanceof ApiRequestError && e.status === 404) notFound();
    throw e;
  }

  return (
    <div className="space-y-6">
      <div>
        <Link
          href="/admin/aplikace/party"
          className="mb-3 inline-flex items-center gap-1 text-sm text-[var(--muted-foreground)] hover:text-[var(--foreground)]"
        >
          <ArrowLeft className="h-4 w-4" /> Party
        </Link>
        <PageHeader
          title={crew.name}
          description={`Založena ${formatDate(crew.createdAt)} · ${crew.members.length} z ${crew.maxMembers} rodin · zvací kód ${crew.inviteCode}`}
          action={<DeleteCrewButton crewId={crew.id} name={crew.name} />}
        />
      </div>

      <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Děti v rodině</TableHead>
              <TableHead className="text-right">Body tento měsíc</TableHead>
              <TableHead>V partě od</TableHead>
              <TableHead className="w-0" />
            </TableRow>
          </TableHeader>
          <TableBody>
            {crew.members.map((m) => (
              <TableRow key={m.familyId}>
                <TableCell>
                  <Link href={`/admin/aplikace/rodiny/${m.familyId}`} className="font-medium hover:underline">
                    {m.children.length > 0 ? m.children.map((c) => c.nickname).join(", ") : "Bez dětí"}
                  </Link>
                  {m.isOwner && (
                    <Badge variant="info" className="ml-2 align-middle">
                      Zakladatel
                    </Badge>
                  )}
                </TableCell>
                <TableCell className="text-right">{formatNumber(m.points)}</TableCell>
                <TableCell className="whitespace-nowrap text-sm">{formatDate(m.joinedAt)}</TableCell>
                <TableCell>
                  <RemoveMemberButton
                    crewId={crew.id}
                    familyId={m.familyId}
                    label={m.children.map((c) => c.nickname).join(", ") || "rodinu bez dětí"}
                    isOwner={m.isOwner}
                    last={crew.members.length === 1}
                  />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </div>
    </div>
  );
}
