import { listPendingPickups } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { PickupView } from "./pickup-view";

export default async function PickupPage() {
  const { items } = await listPendingPickups();

  return (
    <div>
      <PageHeader
        title="Výdej odměn"
        description="Naskenuj QR kód z aplikace rodiče a předej odměnu dítěti."
      />
      <PickupView pending={items} />
    </div>
  );
}
