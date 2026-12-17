import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { getFamilyAppStats } from "@/lib/admin-data";
import type { RedemptionStatus } from "@/lib/types";
import { PageHeader } from "@/components/page-header";
import { formatDay, formatNumber } from "@/lib/family-app";

const REDEMPTION_LABELS: Record<RedemptionStatus, string> = {
  pending_pickup: "Čeká na vyzvednutí",
  handed_over: "Předáno",
  code_issued: "Slevový kód vydán",
  code_used: "Slevový kód použit",
  expired: "Propadlo, body vráceny",
  cancelled: "Zrušeno",
};

export default async function FamilyAppOverviewPage() {
  const s = await getFamilyAppStats();
  const redemptions = (Object.keys(REDEMPTION_LABELS) as RedemptionStatus[]).map((k) => ({
    key: k,
    label: REDEMPTION_LABELS[k],
    count: s.redemptionsMonth[k] ?? 0,
  }));
  const redemptionsTotal = redemptions.reduce((sum, r) => sum + r.count, 0);

  return (
    <div className="space-y-4">
      <PageHeader
        title="Aplikace"
        description={`Jak domácnosti používají aplikaci Hopík. Týden počítám od pondělí ${formatDay(s.weekStart)}, měsíc od ${formatDay(s.monthStart)}.`}
      />

      <div className="grid gap-4 md:grid-cols-2">
        <Section title="Domácnosti">
          <dl className="grid grid-cols-3 gap-3">
            <Stat label="Celkem" value={s.familiesTotal} />
            <Stat label="Aktivní tento týden" value={s.activeFamiliesWeek} />
            <Stat label="Aktivní tento měsíc" value={s.activeFamiliesMonth} />
          </dl>
          <p className="mt-3 text-xs text-[var(--muted-foreground)]">
            Aktivní = nahrála pohyb, trénink nebo splnila výzvu.
          </p>
        </Section>

        <Section title="Profily">
          <table className="w-full text-sm">
            <thead>
              <tr className="text-left text-[var(--muted-foreground)]">
                <th className="pb-2 font-medium"></th>
                <th className="pb-2 text-right font-medium">Celkem</th>
                <th className="pb-2 text-right font-medium">Aktivní tento týden</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-t border-[var(--border)]">
                <td className="py-2">Dospělí</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.adultProfiles)}</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.activeAdultProfilesWeek)}</td>
              </tr>
              <tr className="border-t border-[var(--border)]">
                <td className="py-2">Děti</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.childProfiles)}</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.activeChildProfilesWeek)}</td>
              </tr>
            </tbody>
          </table>
          <p className="mt-3 text-xs text-[var(--muted-foreground)]">
            Aktivní = trénoval nebo splnil výzvu.
          </p>
        </Section>

        <Section title="Tréninky a nahlášený obsah">
          <dl className="grid grid-cols-2 gap-3">
            <Stat label="Tréninků tento týden" value={s.workoutsWeek} />
            <Stat label="Nahlášení k vyřízení" value={s.openReports} />
          </dl>
          <div className="mt-3 flex flex-wrap gap-4">
            <Link href="/admin/aplikace/treninky" className="inline-flex items-center gap-1 text-sm font-medium underline">
              Tréninky <ArrowRight className="h-4 w-4" />
            </Link>
            <Link href="/admin/aplikace/nahlaseni" className="inline-flex items-center gap-1 text-sm font-medium underline">
              Nahlášený obsah <ArrowRight className="h-4 w-4" />
            </Link>
          </div>
        </Section>

        <Section title="Čeká na vyzvednutí">
          <p className="text-3xl font-bold">{formatNumber(s.pendingPickups)}</p>
          <p className="text-sm text-[var(--muted-foreground)]">věcných odměn, které si ještě nikdo nevzal</p>
          <Link
            href="/admin/aplikace/vydej"
            className="mt-3 inline-flex items-center gap-1 text-sm font-medium underline"
          >
            Otevřít výdej odměn <ArrowRight className="h-4 w-4" />
          </Link>
        </Section>

        <Section title="Výzvy a body">
          <table className="w-full text-sm">
            <thead>
              <tr className="text-left text-[var(--muted-foreground)]">
                <th className="pb-2 font-medium"></th>
                <th className="pb-2 text-right font-medium">Tento týden</th>
                <th className="pb-2 text-right font-medium">Tento měsíc</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-t border-[var(--border)]">
                <td className="py-2">Splněné výzvy</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.challengesCompletedWeek)}</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.challengesCompletedMonth)}</td>
              </tr>
              <tr className="border-t border-[var(--border)]">
                <td className="py-2">Body rozdané za výzvy</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.pointsAwardedWeek)}</td>
                <td className="py-2 text-right text-base font-semibold">{formatNumber(s.pointsAwardedMonth)}</td>
              </tr>
            </tbody>
          </table>
        </Section>

        <Section title="Výměny odměn tento měsíc">
          {redemptionsTotal === 0 ? (
            <p className="text-sm text-[var(--muted-foreground)]">Tento měsíc zatím nikdo body za odměnu nevyměnil.</p>
          ) : (
            <dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1.5 text-sm">
              {redemptions.map((r) => (
                <div key={r.key} className="contents">
                  <dt className={r.count === 0 ? "text-[var(--muted-foreground)]" : ""}>{r.label}</dt>
                  <dd className={`text-right ${r.count === 0 ? "text-[var(--muted-foreground)]" : "font-semibold"}`}>
                    {formatNumber(r.count)}
                  </dd>
                </div>
              ))}
              <dt className="border-t border-[var(--border)] pt-1.5 font-medium">Celkem</dt>
              <dd className="border-t border-[var(--border)] pt-1.5 text-right font-semibold">
                {formatNumber(redemptionsTotal)}
              </dd>
            </dl>
          )}
        </Section>

        <Section title="Party">
          <dl className="grid grid-cols-2 gap-3">
            <Stat label="Part" value={s.crewsTotal} />
            <Stat label="Profilů v partě" value={s.profilesInCrews} />
          </dl>
          <Link
            href="/admin/aplikace/party"
            className="mt-3 inline-flex items-center gap-1 text-sm font-medium underline"
          >
            Otevřít party <ArrowRight className="h-4 w-4" />
          </Link>
        </Section>

        <Section title="Předplatné">
          <dl className="grid grid-cols-2 gap-3">
            <Stat label="Zaplaceno v obchodě" value={s.storeSubscriptionsActive} />
            <Stat label="Přístup zdarma" value={s.manualGrantsActive} />
          </dl>
          <p className="mt-3 text-xs text-[var(--muted-foreground)]">
            {s.subscriptionsRequired
              ? "Rodiny s platným předplatným nebo přístupem zdarma právě teď."
              : "Předplatné je vypnuté, všechny rodiny mají plný přístup."}
          </p>
        </Section>
      </div>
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

function Stat({ label, value }: { label: string; value: number }) {
  return (
    <div className="flex flex-col-reverse">
      <dt className="text-xs text-[var(--muted-foreground)]">{label}</dt>
      <dd className="text-2xl font-bold">{formatNumber(value)}</dd>
    </div>
  );
}
