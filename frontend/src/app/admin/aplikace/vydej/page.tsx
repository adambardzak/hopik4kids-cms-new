import { listPendingPickups } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { PickupView } from "./pickup-view";

const STEP = 50;
const MAX = 200; // API pageSize cap

export default async function PickupPage({
  searchParams,
}: {
  searchParams: Promise<{ pocet?: string }>;
}) {
  const sp = await searchParams;
  const limit = Math.min(MAX, Math.max(STEP, Number.parseInt(sp.pocet ?? "", 10) || STEP));

  const pickups = await listPendingPickups({ pageSize: limit });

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
      />
    </div>
  );
}
