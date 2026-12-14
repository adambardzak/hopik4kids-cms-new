import { listRewards, listSponsors } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { RewardsManager } from "./rewards-manager";

export default async function RewardsPage() {
  const [{ items: rewards }, { items: sponsors }] = await Promise.all([listRewards(), listSponsors()]);

  return (
    <div>
      <PageHeader
        title="Odměny"
        description="Za co rodiny v aplikaci mění body. Slevové kódy appka vydá hned, věcné odměny předáš ve školce."
      />
      <RewardsManager rewards={rewards} sponsors={sponsors} />
    </div>
  );
}
