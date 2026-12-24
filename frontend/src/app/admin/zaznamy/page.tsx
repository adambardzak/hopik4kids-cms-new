import { listLessonPrograms } from "@/lib/admin-data";
import { getSession } from "@/lib/session";
import { PageHeader, EmptyState } from "@/components/page-header";
import { LessonLogsView } from "./lesson-logs-view";

export default async function ZaznamyPage() {
  const session = await getSession();
  const { items: programs } = await listLessonPrograms();
  const isTrainer = session?.role === "trainer";

  return (
    <div>
      <PageHeader
        title="Záznamy z lekcí"
        description="Co se na hodině dělo, co fungovalo a postřehy k jednotlivým dětem. Ať se informace neztrácí při střídání trenérů."
      />
      {programs.length === 0 ? (
        <EmptyState
          message={
            isTrainer
              ? "Nemáš přiřazené žádné programy. Požádej administrátora, aby tě přiřadil (v Nastavení otevři Programy)."
              : "Zatím žádné programy."
          }
        />
      ) : (
        <LessonLogsView programs={programs} canDeleteAny={session?.role === "owner" || session?.role === "admin"} />
      )}
    </div>
  );
}
