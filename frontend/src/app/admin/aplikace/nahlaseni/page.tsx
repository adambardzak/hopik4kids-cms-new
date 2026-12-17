import Link from "next/link";
import { Flag } from "lucide-react";
import { listReports } from "@/lib/admin-data";
import { EmptyState, PageHeader } from "@/components/page-header";
import { Badge } from "@/components/ui/badge";
import { REPORT_REASON_LABELS, WORKOUT_TYPE_LABELS, formatDateTime, formatNumber, plural } from "@/lib/family-app";
import { ReportActions } from "./report-actions";

const TABS = [
  { status: "open", label: "K vyřízení" },
  { status: "removed", label: "Odstraněné" },
  { status: "dismissed", label: "V pořádku" },
] as const;

type Status = (typeof TABS)[number]["status"];

/** Admin "Nahlášený obsah" (docs/app-v2.md §5): open reports oldest first, with a preview. */
export default async function ReportsPage({ searchParams }: { searchParams: Promise<{ stav?: string }> }) {
  const sp = await searchParams;
  const status: Status = TABS.some((t) => t.status === sp.stav) ? (sp.stav as Status) : "open";
  const { items } = await listReports(status);

  return (
    <div className="space-y-4">
      <PageHeader
        title="Nahlášený obsah"
        description="Tréninky a fotky, které někdo z part nahlásil. Odstranit = zmizí všem (autor upozornění nedostane), V pořádku = obsah zůstává."
      />
      <nav className="flex gap-2" aria-label="Stav">
        {TABS.map((t) => (
          <Link
            key={t.status}
            href={t.status === "open" ? "/admin/aplikace/nahlaseni" : `/admin/aplikace/nahlaseni?stav=${t.status}`}
            className={`rounded-md px-3 py-1.5 text-sm font-medium ${
              status === t.status ? "bg-[var(--muted)]" : "text-[var(--muted-foreground)] hover:bg-[var(--muted)]"
            }`}
          >
            {t.label}
          </Link>
        ))}
      </nav>

      {items.length === 0 ? (
        <EmptyState
          icon={Flag}
          message={status === "open" ? "Nic k vyřízení. Nikdo nic nenahlásil." : "Tady zatím nic není."}
        />
      ) : (
        <>
          <p className="text-sm text-[var(--muted-foreground)]">
            {formatNumber(items.length)} {plural(items.length, "nahlášení", "nahlášení", "nahlášení")}
            {status === "open" ? ", nejstarší nahoře." : "."}
          </p>
          <ul className="space-y-3">
            {items.map((r) => (
              <li
                key={r.id}
                className="flex flex-col gap-4 rounded-lg border border-[var(--border)] bg-[var(--background)] p-4 sm:flex-row"
              >
                {r.photoUrl && (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img
                    src={r.photoUrl}
                    alt="Nahlášená fotka"
                    className="h-40 w-40 shrink-0 rounded-md object-cover"
                  />
                )}
                <div className="min-w-0 flex-1 space-y-1.5">
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge variant="warning">{REPORT_REASON_LABELS[r.reason]}</Badge>
                    <span className="text-sm text-[var(--muted-foreground)]">
                      {r.photoId ? "Fotka" : "Celý trénink"} · nahlášeno {formatDateTime(r.createdAt)}
                    </span>
                  </div>
                  {r.note && <p className="whitespace-pre-line text-sm">„{r.note}"</p>}
                  <p className="text-sm">
                    <Link href={`/admin/aplikace/treninky/${r.workoutId}`} className="font-medium hover:underline">
                      {r.workoutTitle ?? (r.workoutType ? WORKOUT_TYPE_LABELS[r.workoutType] : "Trénink")}
                    </Link>
                    {r.workoutStartedAt && (
                      <span className="text-[var(--muted-foreground)]"> · {formatDateTime(r.workoutStartedAt)}</span>
                    )}
                    {r.participants.length > 0 && (
                      <span className="text-[var(--muted-foreground)]"> · {r.participants.join(", ")}</span>
                    )}
                  </p>
                  {r.status !== "open" && (
                    <p className="text-xs text-[var(--muted-foreground)]">
                      Vyřízeno {formatDateTime(r.resolvedAt)}
                      {r.resolvedByName && ` (${r.resolvedByName})`}
                    </p>
                  )}
                </div>
                {r.status === "open" && <ReportActions reportId={r.id} photo={!!r.photoId} />}
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}
