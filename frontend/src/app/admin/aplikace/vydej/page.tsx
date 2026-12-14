import { listLocations, listPendingPickups } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { PickupView } from "./pickup-view";

const STEP = 50;
const MAX = 200; // API pageSize cap

export default async function PickupPage({
  searchParams,
}: {
  searchParams: Promise<{ skolka?: string; pocet?: string }>;
}) {
  const sp = await searchParams;
  const kindergartenId = sp.skolka || undefined;
  const limit = Math.min(MAX, Math.max(STEP, Number.parseInt(sp.pocet ?? "", 10) || STEP));

  const [pickups, locations] = await Promise.all([
    listPendingPickups({ kindergartenId, pageSize: limit }),
    // Trainers can read locations (not the family-app kindergarten list); venues never have app classes.
    listLocations()
      .then((r) => r.items.filter((l) => l.kind !== "venue"))
      .catch(() => []),
  ]);
  const kindergartens = locations
    .map((l) => ({ id: l.id, name: l.name }))
    .sort((a, b) => a.name.localeCompare(b.name, "cs"));

  return (
    <div>
      <PageHeader
        title="Výdej odměn"
        description="Naskenuj QR kód z aplikace rodiče, nebo opiš kód pod ním, a předej odměnu dítěti."
      />
      <PickupView
        pending={pickups.items}
        total={pickups.total}
        limit={limit}
        maxLimit={MAX}
        step={STEP}
        kindergartenId={kindergartenId ?? ""}
        kindergartens={kindergartens}
      />
    </div>
  );
}
