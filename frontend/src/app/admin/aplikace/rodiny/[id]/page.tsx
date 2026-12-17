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
  STORE_LABELS,
  SUBSCRIPTION_EVENT_LABELS,
  SUBSCRIPTION_SOURCE_LABELS,
  formatDate,
  formatDateTime,
  formatNumber,
  metricAmount,
  plural,
  progressText,
} from "@/lib/family-app";
import { FamilyActions } from "./family-actions";
import { SubscriptionActions } from "./subscription-actions";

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
  const sub = family.subscription;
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
                    {c.schoolName
                      ? [c.schoolName, c.schoolStreet, c.schoolCity].filter(Boolean).join(" · ")
                      : "Nechodí do školy ani školky"}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Section>
      </div>

      <Section title={`Party (${family.crews.length})`}>
        {family.crews.length === 0 ? (
          <Muted>Rodina není v žádné partě.</Muted>
        ) : (
          <ul className="flex flex-wrap gap-2">
            {family.crews.map((c) => (
              <li key={c.id}>
                <Link
                  href={`/admin/aplikace/party/${c.id}`}
                  className="inline-flex items-center gap-2 rounded-md border border-[var(--border)] px-3 py-1.5 text-sm hover:bg-[var(--muted)]"
                >
                  <span className="font-medium">{c.name}</span>
                  <span className="text-[var(--muted-foreground)]">
                    {c.memberCount} {plural(c.memberCount, "člen", "členové", "členů")}
                  </span>
                  {c.isOwner && <Badge variant="info">Zakladatel</Badge>}
                </Link>
              </li>
            ))}
          </ul>
        )}
      </Section>

      <Section title="Předplatné">
        {!sub.required && (
          <p className="mb-3 text-sm text-[var(--muted-foreground)]">
            Předplatné je vypnuté, všechny rodiny mají plný přístup. Údaje níž se jen evidují.
          </p>
        )}
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant={sub.source ? "success" : "default"}>{sub.source ? "Aktivní" : "Neaktivní"}</Badge>
              {sub.source && (
                <span className="text-sm text-[var(--muted-foreground)]">
                  {SUBSCRIPTION_SOURCE_LABELS[sub.source]} · do {formatDate(sub.until)}
                </span>
              )}
            </div>
            <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-sm">
              <dt className="text-[var(--muted-foreground)]">Zaplaceno v obchodě do</dt>
              <dd>{formatDate(sub.storeUntil)}</dd>
              <dt className="text-[var(--muted-foreground)]">Zdarma do</dt>
              <dd>{formatDate(sub.manualUntil)}</dd>
              {sub.manualNote && (
                <>
                  <dt className="text-[var(--muted-foreground)]">Poznámka</dt>
                  <dd className="whitespace-pre-line">{sub.manualNote}</dd>
                </>
              )}
            </dl>
          </div>
          <SubscriptionActions familyId={family.id} manualUntil={sub.manualUntil} manualNote={sub.manualNote} />
        </div>

        <h3 className="mb-2 mt-5 text-sm font-medium">Události z obchodu</h3>
        {family.subscriptionEvents.length === 0 ? (
          <Muted>Z obchodu zatím nic nepřišlo.</Muted>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Kdy</TableHead>
                <TableHead>Událost</TableHead>
                <TableHead>Produkt</TableHead>
                <TableHead>Obchod</TableHead>
                <TableHead>Platí do</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {family.subscriptionEvents.map((e) => (
                <TableRow key={e.id}>
                  <TableCell className="whitespace-nowrap text-sm">{formatDateTime(e.receivedAt)}</TableCell>
                  <TableCell className="text-sm">
                    {SUBSCRIPTION_EVENT_LABELS[e.type] ?? e.type}
                    {e.environment === "SANDBOX" && (
                      <Badge className="ml-2" variant="warning">
                        Test
                      </Badge>
                    )}
                  </TableCell>
                  <TableCell className="break-all text-sm">{e.productId ?? "—"}</TableCell>
                  <TableCell className="whitespace-nowrap text-sm">
                    {e.store ? (STORE_LABELS[e.store] ?? e.store) : "—"}
                  </TableCell>
                  <TableCell className="whitespace-nowrap text-sm">{formatDateTime(e.expiresAt)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </Section>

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
