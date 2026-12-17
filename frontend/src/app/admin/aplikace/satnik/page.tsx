import { listWardrobe } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { WardrobeManager } from "./wardrobe-manager";

/** Admin "Šatník" (docs/app-v2.md §5, §6). */
export default async function WardrobePage() {
  const items = await listWardrobe();
  return (
    <div>
      <PageHeader
        title="Šatník"
        description="Oblečení a doplňky pro Hopíka, které profily odemykají úrovní za XP. Aplikace kreslí podle klíče, neznámý klíč ignoruje, takže nová položka se ukáže až s verzí appky, která ji umí."
      />
      <WardrobeManager items={items} />
    </div>
  );
}
