import { PageHeader } from "@/components/page-header";
import { PrPlanView } from "./pr-plan-view";

export default function PrPlanPage() {
  return (
    <div>
      <PageHeader
        title="PR plán"
        description="Týdenní plán příspěvků, reelek a stories. Barvy si určíte po svém, natáčení z Směn se ukáže u dne."
      />
      <PrPlanView />
    </div>
  );
}
