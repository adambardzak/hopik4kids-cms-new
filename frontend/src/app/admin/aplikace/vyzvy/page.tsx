import { listChallenges } from "@/lib/admin-data";
import { PageHeader } from "@/components/page-header";
import { ChallengesManager } from "./challenges-manager";

export default async function FamilyChallengesPage() {
  const { items: challenges } = await listChallenges();

  return (
    <div>
      <PageHeader
        title="Výzvy"
        description="Výzvy pro rodiny v mobilní aplikaci. Připrav koncept, zveřejni ho a po skončení archivuj."
      />
      <ChallengesManager challenges={challenges} />
    </div>
  );
}
