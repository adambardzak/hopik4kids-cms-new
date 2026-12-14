import { listSponsors } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { SponsorsManager } from "./sponsors-manager";

export default async function SponsorsPage() {
  const { items: sponsors } = await listSponsors();

  return (
    <div>
      <PageHeader
        title="Sponzoři"
        description="Firmy, které věnují odměny. V aplikaci se u odměny ukáže logo a odkaz na web."
      />
      <SponsorsManager sponsors={sponsors} />
    </div>
  );
}
