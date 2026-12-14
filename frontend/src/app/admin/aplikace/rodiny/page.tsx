import { searchFamilies } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { FamiliesSearch } from "./families-search";

const PAGE_SIZE = 50;

export default async function FamiliesPage({
  searchParams,
}: {
  searchParams: Promise<{ email?: string; strana?: string }>;
}) {
  const sp = await searchParams;
  const q = sp.email?.trim() ?? "";
  const page = Math.max(1, Number.parseInt(sp.strana ?? "1", 10) || 1);
  const result = await searchFamilies({ email: q || undefined, page, pageSize: PAGE_SIZE });

  return (
    <div>
      <PageHeader
        title="Rodiny"
        description="Rodiny přihlášené v mobilní aplikaci. Hledej podle e-mailu rodiče, v detailu upravíš body nebo rodinu smažeš."
      />
      <FamiliesSearch
        items={result.items}
        q={q}
        page={result.page}
        pageCount={Math.max(1, Math.ceil(result.total / PAGE_SIZE))}
        total={result.total}
      />
    </div>
  );
}
