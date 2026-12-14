import Link from "next/link";
import { notFound } from "next/navigation";
import { ArrowLeft } from "lucide-react";
import { getFamily } from "@/lib/admin-data";
import { ApiRequestError } from "@/lib/api";
import type { FamilyDetail } from "@/lib/types";
import { PageHeader } from "@/components/page-header";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import {
  POINTS_REASON_LABELS,
  formatDate,
  formatDateTime,
  formatNumber,
  metricAmount,
  plural,
  progressText,
} from "@/lib/family-app";
import { FamilyActions } from "./family-actions";

const PROGRESS_BADGES: Record<FamilyDetail["progress"][number]["status"], { label: string; variant: "info" | "success" | "danger" }> = {
  in_progress: { label: "Probíhá", variant: "info" },
  completed: { label: "Splněno", variant: "success" },
  failed: { label: "Nesplněno", variant: "danger" },
};

export default async function FamilyDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  let family: FamilyDetail;
  try {
    family = await getFamily(id);
  } catch (e) {
    if (e instanceof ApiRequestError && e.status === 404) notFound();
    throw e;
  }
  const p = family.points;
  const title = family.parents[0]?.email ?? "Rodina";

  return (
    <div className="space-y-6">
      <div>
        <Link
          href="/admin/aplikace/rodiny"
          className="mb-3 inline-flex items-center gap-1 text-sm text-[var(--muted-foreground)] hover:text-[var(--foreground)]"
        >
          <ArrowLeft className="h-4 w-4" /> Rodiny
        </Link>
        <PageHeader
          title={title}
          description={`V aplikaci od ${formatDate(family.createdAt)} · ${
            family.leaderboardOptIn
              ? `v žebříčku jako „${family.publicNickname ?? "bez přezdívky"}"`
              : "není v žebříčku"
          }`}
          action={<FamilyActions familyId={family.id} balance={p.balance} parentEmails={family.parents.map((x) => x.email)} />}
        />
      </div>

      <div className="grid gap-4 md:grid-cols-3">
        <Section title="Body">
          <p className="text-3xl font-bold">{formatNumber(p.balance)}</p>
          <p className="text-sm text-[var(--muted-foreground)]">zůstatek</p>
          <dl className="mt-3 grid grid-cols-2 gap-y-1 text-sm">
            <dt className="text-[var(--muted-foreground)]">Získáno celkem</dt>
            <dd className="text-right">{formatNumber(p.totalEarned)}</dd>
            <dt className="text-[var(--muted-foreground)]">Dnes</dt>
            <dd className="text-right">
              {formatNumber(p.earnedToday)} z {formatNumber(p.dailyCap)}
            </dd>
          </dl>
        </Section>

        <Section title={`Rodiče (${family.parents.length})`}>
          {family.parents.length === 0 ? (
            <Muted>Žádný rodič.</Muted>
          ) : (
            <ul className="space-y-2">
              {family.parents.map((x) => (
                <li key={x.id}>
                  <div className="break-all text-sm font-medium">{x.email}</div>
                  <div className="text-xs text-[var(--muted-foreground)]">
                    Naposledy v aplikaci {x.lastSeenAt ? formatDateTime(x.lastSeenAt) : "nikdy"}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Section>

        <Section title={`Děti (${family.children.length})`}>
          {family.children.length === 0 ? (
            <Muted>Rodina zatím nepřidala žádné dítě.</Muted>
          ) : (
            <ul className="space-y-2">
              {family.children.map((c) => (
                <li key={c.id}>
                  <div className="text-sm font-medium">{c.nickname}</div>
                  <div className="text-xs text-[var(--muted-foreground)]">
                    {[c.className ?? "Třída nenalezena", c.kindergartenName].filter(Boolean).join(" · ")}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Section>
      </div>

      <Section title="Výzvy">
        {family.progress.length === 0 ? (
          <Muted>Rodina se zatím nezapojila do žádné výzvy.</Muted>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Výzva</TableHead>
                <TableHead>Stav</TableHead>
                <TableHead>Postup</TableHead>
                <TableHead>Splněno</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {family.progress.map((r) => {
                const badge = PROGRESS_BADGES[r.status];
                return (
                  <TableRow key={r.challengeId}>
                    <TableCell className="font-medium">{r.challengeTitle ?? "Smazaná výzva"}</TableCell>
                    <TableCell>
                      <Badge variant={badge.variant}>{badge.label}</Badge>
                    </TableCell>
                    <TableCell className="whitespace-nowrap text-sm">
                      {progressText(
                        r.challengeType && r.goalKind ? { type: r.challengeType, goalKind: r.goalKind } : undefined,
                        r.current,
                        r.target,
                      )}
                      {r.goalKind === "daily" && r.challengeType && r.dailyTarget != null && (
                        <div className="text-xs text-[var(--muted-foreground)]">
                          aspoň {metricAmount(r.challengeType, r.dailyTarget)} denně
                        </div>
                      )}
                    </TableCell>
                    <TableCell className="whitespace-nowrap text-sm">
                      {r.completedAt ? formatDateTime(r.completedAt) : "—"}
                    </TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
        )}
      </Section>

      <Section title={`Kniha bodů (${family.ledger.length} ${plural(family.ledger.length, "záznam", "záznamy", "záznamů")})`}>
        {family.ledger.length === 0 ? (
          <Muted>Zatím žádný pohyb bodů.</Muted>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Kdy</TableHead>
                <TableHead className="text-right">Body</TableHead>
                <TableHead>Důvod</TableHead>
                <TableHead>Podrobnosti</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {family.ledger.map((e) => (
                <TableRow key={e.id}>
                  <TableCell className="whitespace-nowrap text-sm">{formatDateTime(e.createdAt)}</TableCell>
                  <TableCell
                    className={`whitespace-nowrap text-right font-medium ${
                      e.delta < 0 ? "text-[var(--destructive)]" : "text-[var(--success-fg)]"
                    }`}
                  >
                    {e.delta > 0 ? "+" : "−"}
                    {formatNumber(Math.abs(e.delta))}
                  </TableCell>
                  <TableCell className="whitespace-nowrap text-sm">{POINTS_REASON_LABELS[e.reason] ?? e.reason}</TableCell>
                  <TableCell className="text-sm">
                    {e.challengeTitle && <div>{e.challengeTitle}</div>}
                    {e.note && <div className="text-[var(--muted-foreground)]">{e.note}</div>}
                    {e.reason === "admin_adjustment" && e.createdByName && (
                      <div className="text-xs text-[var(--muted-foreground)]">Upravil(a) {e.createdByName}</div>
                    )}
                    {!e.challengeTitle && !e.note && <span className="text-[var(--muted-foreground)]">—</span>}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </Section>
    </div>
  );
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="rounded-lg border border-[var(--border)] bg-[var(--background)] p-4">
      <h2 className="mb-3 font-semibold">{title}</h2>
      {children}
    </section>
  );
}

function Muted({ children }: { children: React.ReactNode }) {
  return <p className="text-sm text-[var(--muted-foreground)]">{children}</p>;
}
