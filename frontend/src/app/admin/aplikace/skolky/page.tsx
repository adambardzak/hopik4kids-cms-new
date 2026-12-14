import { listFamilyClasses, listFamilyKindergartens } from "@/lib/admin-data";
import { PageHeader, EmptyState } from "@/components/page-header";
import { KindergartensManager } from "./kindergartens-manager";

export default async function FamilyKindergartensPage() {
  const { items: kindergartens } = await listFamilyKindergartens();
  // Classes only for kindergartens shown in the app; the rest have nothing to manage yet.
  const classes = Object.fromEntries(
    await Promise.all(
      kindergartens
        .filter((k) => k.inFamilyApp)
        .map(async (k) => [k.id, (await listFamilyClasses(k.id)).items] as const),
    ),
  );

  return (
    <div>
      <PageHeader
        title="Školky a třídy"
        description="Které školky rodiče uvidí v mobilní aplikaci a do jakých tříd mohou zařadit děti."
      />
      {kindergartens.length === 0 ? (
        <EmptyState message="Zatím žádné školky. Přidej je v Nastavení → Místa." />
      ) : (
        <KindergartensManager kindergartens={kindergartens} classes={classes} />
      )}
    </div>
  );
}
