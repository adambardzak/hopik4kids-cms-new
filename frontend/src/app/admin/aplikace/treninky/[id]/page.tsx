import Link from "next/link";
import { notFound } from "next/navigation";
import { ArrowLeft } from "lucide-react";
import { getWorkout } from "@/lib/admin-data";
import { ApiRequestError } from "@/lib/api";
import type { AdminWorkoutDetail } from "@/lib/types";
import { PageHeader } from "@/components/page-header";
import { RouteSvg } from "@/components/route-svg";
import { Badge } from "@/components/ui/badge";
import {
  PROFILE_KIND_LABELS,
  REPORT_REASON_LABELS,
  WORKOUT_SOURCE_LABELS,
  WORKOUT_TYPE_LABELS,
  formatDateTime,
  formatDuration,
  formatNumber,
  metersToKm,
} from "@/lib/family-app";
import { DeleteWorkoutButton } from "./workout-actions";

export default async function WorkoutDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  let w: AdminWorkoutDetail;
  try {
    w = await getWorkout(id);
  } catch (e) {
    if (e instanceof ApiRequestError && e.status === 404) notFound();
    throw e;
  }
  const stats: [string, string][] = [
    ["Začátek", formatDateTime(w.startedAt)],
    ["Konec", formatDateTime(w.endedAt)],
    ["Délka", formatDuration(w.durationSec)],
    ["V pohybu", w.movingSec != null ? formatDuration(w.movingSec) : "—"],
    ["Vzdálenost", w.distanceM != null ? `${metersToKm(w.distanceM)} km` : "—"],
    ["Převýšení", w.elevationGainM != null ? `${formatNumber(w.elevationGainM)} m` : "—"],
    ["Tep průměr / max", w.avgHeartRate != null ? `${w.avgHeartRate} / ${w.maxHeartRate ?? "—"}` : "—"],
    ["Kalorie", w.calories != null ? formatNumber(w.calories) : "—"],
    ["Zdroj", WORKOUT_SOURCE_LABELS[w.source]],
  ];

  return (
    <div className="space-y-6">
      <div>
        <Link
          href="/admin/aplikace/treninky"
          className="mb-3 inline-flex items-center gap-1 text-sm text-[var(--muted-foreground)] hover:text-[var(--foreground)]"
        >
          <ArrowLeft className="h-4 w-4" /> Tréninky
        </Link>
        <PageHeader
          title={w.title ?? WORKOUT_TYPE_LABELS[w.type]}
          description={`${WORKOUT_TYPE_LABELS[w.type]} · ${formatDateTime(w.startedAt)}${
            w.deletedAt ? ` · smazán ${formatDateTime(w.deletedAt)}` : ""
          }`}
          action={w.deletedAt ? <Badge variant="danger">Smazaný</Badge> : <DeleteWorkoutButton workoutId={w.id} />}
        />
      </div>

      <div className="grid gap-4 md:grid-cols-3">
        <Section title="Údaje" className="md:col-span-1">
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5 text-sm">
            {stats.map(([k, v]) => (
              <div key={k} className="contents">
                <dt className="text-[var(--muted-foreground)]">{k}</dt>
                <dd className="text-right">{v}</dd>
              </div>
            ))}
          </dl>
          <p className="mt-3 text-xs text-[var(--muted-foreground)]">
            Reakce: síla {w.reactions.strong} · oheň {w.reactions.fire} · potlesk {w.reactions.clap}
          </p>
        </Section>

        <Section title="Trasa" className="md:col-span-2">
          {w.route ? (
            <>
              <RouteSvg encoded={w.route} className="h-auto max-h-[420px] w-full" />
              <p className="mt-2 text-xs text-[var(--muted-foreground)]">
                Celá trasa, jak je uložená (zelená začátek, červená konec). Ostatní v partách vidí jen dospělé trasy
                bez prvních a posledních 300 m.
              </p>
            </>
          ) : (
            <p className="text-sm text-[var(--muted-foreground)]">Trénink nemá trasu.</p>
          )}
        </Section>
      </div>

      <Section title={`Účastníci (${w.participants.length})`}>
        <ul className="flex flex-wrap gap-2">
          {w.participants.map((p) => (
            <li
              key={p.profileId}
              className="inline-flex items-center gap-2 rounded-md border border-[var(--border)] px-3 py-1.5 text-sm"
            >
              <span className="font-medium">{p.nickname}</span>
              <span className="text-[var(--muted-foreground)]">{PROFILE_KIND_LABELS[p.kind]}</span>
              <span className="text-[var(--muted-foreground)]">+{p.xp} XP</span>
            </li>
          ))}
        </ul>
        <Link href={`/admin/aplikace/rodiny/${w.familyId}`} className="mt-3 inline-block text-sm underline">
          Detail domácnosti
        </Link>
      </Section>

      <Section title={`Fotky (${w.photos.length})`}>
        {w.photos.length === 0 ? (
          <p className="text-sm text-[var(--muted-foreground)]">Bez fotek.</p>
        ) : (
          <ul className="grid grid-cols-2 gap-3 sm:grid-cols-4">
            {w.photos.map((p) => (
              <li key={p.id} className="space-y-1">
                {p.url && (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img
                    src={p.url}
                    alt="Fotka z tréninku"
                    className={`aspect-square w-full rounded-md object-cover ${p.removedAt ? "opacity-40" : ""}`}
                  />
                )}
                {p.removedAt && <Badge variant="danger">Odstraněná {formatDateTime(p.removedAt)}</Badge>}
              </li>
            ))}
          </ul>
        )}
      </Section>

      {w.reports.length > 0 && (
        <Section title={`Nahlášení (${w.reports.length})`}>
          <ul className="space-y-2 text-sm">
            {w.reports.map((r) => (
              <li key={r.id} className="flex flex-wrap items-center gap-2">
                <span className="whitespace-nowrap">{formatDateTime(r.createdAt)}</span>
                <span className="font-medium">{REPORT_REASON_LABELS[r.reason]}</span>
                <span className="text-[var(--muted-foreground)]">{r.photoId ? "fotka" : "celý trénink"}</span>
                <Badge variant={r.status === "open" ? "warning" : r.status === "removed" ? "danger" : "default"}>
                  {r.status === "open" ? "K vyřízení" : r.status === "removed" ? "Odstraněno" : "V pořádku"}
                </Badge>
                {r.note && <span className="text-[var(--muted-foreground)]">„{r.note}"</span>}
              </li>
            ))}
          </ul>
        </Section>
      )}
    </div>
  );
}

function Section({ title, children, className }: { title: string; children: React.ReactNode; className?: string }) {
  return (
    <section className={`rounded-lg border border-[var(--border)] bg-[var(--background)] p-4 ${className ?? ""}`}>
      <h2 className="mb-3 font-semibold">{title}</h2>
      {children}
    </section>
  );
}
