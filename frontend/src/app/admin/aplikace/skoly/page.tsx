import { getSchoolsSummary, searchSchools } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { SchoolsView } from "./schools-view";

const PAGE_SIZE = 50;

export default async function SchoolsPage({
  searchParams,
}: {
  searchParams: Promise<{ q?: string; strana?: string }>;
}) {
  const sp = await searchParams;
  const q = sp.q?.trim() ?? "";
  const page = Math.max(1, Number.parseInt(sp.strana ?? "1", 10) || 1);
  const [summary, result] = await Promise.all([
    getSchoolsSummary(),
    searchSchools({ q: q || undefined, page, pageSize: PAGE_SIZE }),
  ]);

  return (
    <div>
      <PageHeader
        title="Školy"
        description="Všechny mateřské a základní školy z rejstříku škol MŠMT. Rodiče v aplikaci vyberou město a školu dítěte, nebo že do školy nechodí."
      />
      <SchoolsView
        summary={summary}
        items={result.items}
        q={q}
        page={result.page}
        pageCount={Math.max(1, Math.ceil(result.total / PAGE_SIZE))}
        total={result.total}
      />
    </div>
  );
}
