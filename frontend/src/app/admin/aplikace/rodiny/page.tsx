import { searchFamilies } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { FamiliesSearch } from "./families-search";

export default async function FamiliesPage({ searchParams }: { searchParams: Promise<{ email?: string }> }) {
  const { email } = await searchParams;
  const q = email?.trim() ?? "";
  const { items } = await searchFamilies(q || undefined);

  return (
    <div>
      <PageHeader
        title="Rodiny"
        description="Rodiny přihlášené v mobilní aplikaci. Hledej podle e-mailu rodiče, v detailu upravíš body nebo rodinu smažeš."
      />
      <FamiliesSearch items={items} q={q} />
    </div>
  );
}
