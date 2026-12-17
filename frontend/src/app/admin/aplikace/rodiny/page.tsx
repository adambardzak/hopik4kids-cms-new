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
        title="Domácnosti"
        description="Domácnosti přihlášené v aplikaci Hopík. Hledej podle e-mailu rodiče, v detailu jsou profily, tréninky a body; tam body upravíš nebo domácnost smažeš."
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
