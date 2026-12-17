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
  PROFILE_KIND_LABELS,
  WORKOUT_SOURCE_LABELS,
  WORKOUT_TYPE_LABELS,
  formatDuration,
  metersToKm,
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
  const sub = family.subscription;
  const title = family.parents[0]?.email ?? "Domácnost";
  const children = family.profiles.filter((x) => x.kind !== "adult").length;

  return (
    <div className="space-y-6">
      <div>
        <Link
          href="/admin/aplikace/rodiny"
          className="mb-3 inline-flex items-center gap-1 text-sm text-[var(--muted-foreground)] hover:text-[var(--foreground)]"
        >
          <ArrowLeft className="h-4 w-4" /> Domácnosti
        </Link>
        <PageHeader
          title={title}
          description={`V aplikaci od ${formatDate(family.createdAt)} · ${
            family.leaderboardOptIn
              ? `v žebříčku jako „${family.publicNickname ?? "bez přezdívky"}"`
              : "není v žebříčku"
          }`}
          action={
            <FamilyActions
              familyId={family.id}
              profiles={family.profiles.map((x) => ({ id: x.id, nickname: x.nickname, balance: x.points.balance }))}
              parentEmails={family.parents.map((x) => x.email)}
            />
          }
        />
      </div>

      <div className="grid gap-4 md:grid-cols-3">
        <Section title="Body">
          <p className="text-3xl font-bold">{formatNumber(family.balance)}</p>
          <p className="text-sm text-[var(--muted-foreground)]">zůstatek všech profilů dohromady</p>
          <dl className="mt-3 grid grid-cols-2 gap-y-1 text-sm">
            <dt className="text-[var(--muted-foreground)]">Profily</dt>
            <dd className="text-right">
              {family.profiles.length} ({children} {plural(children, "dítě", "děti", "dětí")})
            </dd>
            <dt className="text-[var(--muted-foreground)]">Tréninky (posledních 50)</dt>
            <dd className="text-right">{family.workouts.length}</dd>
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
      </div>

      <Section title={`Profily (${family.profiles.length})`}>
        {family.profiles.length === 0 ? (
          <Muted>Domácnost zatím nezaložila žádný profil.</Muted>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Profil</TableHead>
                <TableHead>Škola / rodič</TableHead>
                <TableHead className="text-right">Úroveň</TableHead>
                <TableHead className="text-right">XP</TableHead>
                <TableHead className="text-right">Body</TableHead>
                <TableHead className="text-right">Dnes / strop</TableHead>
                <TableHead className="text-right">Tréninky</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {family.profiles.map((x) => (
                <TableRow key={x.id}>
                  <TableCell>
                    <div className="font-medium">{x.nickname}</div>
                    <div className="text-xs text-[var(--muted-foreground)]">{PROFILE_KIND_LABELS[x.kind]}</div>
                  </TableCell>
                  <TableCell className="text-sm">
                    {x.kind === "adult"
                      ? (x.parentEmail ?? "—")
                      : x.schoolName
                        ? [x.schoolName, x.schoolStreet, x.schoolCity].filter(Boolean).join(" · ")
                        : "Bez školy"}
                  </TableCell>
                  <TableCell className="text-right">{x.level}</TableCell>
                  <TableCell className="whitespace-nowrap text-right text-sm">
                    {formatNumber(x.xp)}
                    <div className="text-xs text-[var(--muted-foreground)]">další úroveň od {formatNumber(x.nextLevelXp)}</div>
                  </TableCell>
                  <TableCell className="text-right font-medium">{formatNumber(x.points.balance)}</TableCell>
                  <TableCell className="whitespace-nowrap text-right text-sm">
                    {formatNumber(x.points.earnedToday)} / {formatNumber(x.points.dailyCap)}
                  </TableCell>
                  <TableCell className="text-right">{formatNumber(x.workoutCount)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </Section>

      <Section title="Tréninky">
        {family.workouts.length === 0 ? (
          <Muted>Domácnost zatím nemá žádný trénink.</Muted>
        ) : (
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
              {family.workouts.map((w) => (
                <TableRow key={w.id}>
                  <TableCell className="whitespace-nowrap text-sm">{formatDateTime(w.startedAt)}</TableCell>
                  <TableCell>
                    <Link href={`/admin/aplikace/treninky/${w.id}`} className="font-medium hover:underline">
                      {w.title ?? WORKOUT_TYPE_LABELS[w.type]}
                    </Link>
                    {w.deletedAt && (
                      <Badge variant="danger" className="ml-2 align-middle">
                        Smazaný
                      </Badge>
                    )}
                  </TableCell>
                  <TableCell className="text-sm">{w.participants.join(", ")}</TableCell>
                  <TableCell className="whitespace-nowrap text-right text-sm">{formatDuration(w.durationSec)}</TableCell>
                  <TableCell className="whitespace-nowrap text-right text-sm">
                    {w.distanceM != null ? `${metersToKm(w.distanceM)} km` : "—"}
                  </TableCell>
                  <TableCell className="whitespace-nowrap text-sm">{WORKOUT_SOURCE_LABELS[w.source]}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </Section>

      <Section title={`Party (${family.crews.length})`}>
        {family.crews.length === 0 ? (
          <Muted>Žádný profil domácnosti není v partě.</Muted>
        ) : (
          <ul className="flex flex-wrap gap-2">
            {family.crews.map((c) => (
              <li key={`${c.id}-${c.profileId}`}>
                <Link
                  href={`/admin/aplikace/party/${c.id}`}
                  className="inline-flex items-center gap-2 rounded-md border border-[var(--border)] px-3 py-1.5 text-sm hover:bg-[var(--muted)]"
                >
                  <span className="font-medium">{c.name}</span>
                  <span className="text-[var(--muted-foreground)]">{c.profileNickname}</span>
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
            Předplatné je vypnuté, všechny domácnosti mají plný přístup. Údaje níž se jen evidují.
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
          <Muted>Domácnost se zatím nezapojila do žádné výzvy.</Muted>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Výzva</TableHead>
                <TableHead>Profil</TableHead>
                <TableHead>Stav</TableHead>
                <TableHead>Postup</TableHead>
                <TableHead>Splněno</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {family.progress.map((r) => {
                const badge = PROGRESS_BADGES[r.status];
                return (
                  <TableRow key={`${r.challengeId}-${r.profileId}`}>
                    <TableCell className="font-medium">{r.challengeTitle ?? "Smazaná výzva"}</TableCell>
                    <TableCell className="text-sm">{r.profileNickname ?? "—"}</TableCell>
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
                <TableHead>Profil</TableHead>
                <TableHead className="text-right">Body</TableHead>
                <TableHead>Důvod</TableHead>
                <TableHead>Podrobnosti</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {family.ledger.map((e) => (
                <TableRow key={e.id}>
                  <TableCell className="whitespace-nowrap text-sm">{formatDateTime(e.createdAt)}</TableCell>
                  <TableCell className="text-sm">{e.profileNickname ?? "—"}</TableCell>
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
