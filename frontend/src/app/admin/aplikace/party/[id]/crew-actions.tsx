"use client";

import { useRouter } from "next/navigation";
import { useTransition } from "react";
import { Trash2, UserMinus } from "lucide-react";
import { Button } from "@/components/ui/button";
import { IconAction } from "@/components/ui/icon-action";
import { useConfirm } from "@/components/ui/confirm";
import { useToast } from "@/components/ui/toast";
import { deleteCrew, removeCrewMember } from "@/lib/actions";

export function DeleteCrewButton({ crewId, name }: { crewId: string; name: string }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [pending, startTransition] = useTransition();

  async function onDelete() {
    const ok = await confirm({
      title: `Smazat partu ${name}?`,
      message: "Členové z ní vypadnou a přestanou vidět své tréninky. Body a XP jim zůstanou.",
      confirmLabel: "Smazat partu",
      danger: true,
    });
    if (!ok) return;
    startTransition(async () => {
      const res = await deleteCrew(crewId);
      if (!res.ok) {
        toast.error(res.error ?? "Smazání selhalo");
        return;
      }
      toast.success("Parta smazaná");
      router.push("/admin/aplikace/party");
    });
  }

  return (
    <Button variant="outline" onClick={onDelete} disabled={pending}>
      <Trash2 className="h-4 w-4" /> Smazat partu
    </Button>
  );
}

export function RemoveMemberButton({
  crewId,
  profileId,
  label,
  isOwner,
  last,
}: {
  crewId: string;
  profileId: string;
  label: string;
  isOwner: boolean;
  last: boolean;
}) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [pending, startTransition] = useTransition();

  async function onRemove() {
    const ok = await confirm({
      title: `Odebrat ${label} z party?`,
      message: last
        ? "Je to poslední člen, parta se tím smaže."
        : isOwner
          ? "Zakládal ji tenhle profil, správa party přejde na člena, který je v ní nejdéle."
          : "Profil z party vypadne. Může se vrátit, když dostane zvací kód.",
      confirmLabel: "Odebrat",
      danger: true,
    });
    if (!ok) return;
    startTransition(async () => {
      const res = await removeCrewMember(crewId, profileId);
      if (!res.ok) {
        toast.error(res.error ?? "Odebrání selhalo");
        return;
      }
      toast.success("Člen odebraný z party");
      if (last) router.push("/admin/aplikace/party");
      else router.refresh();
    });
  }

  return <IconAction icon={UserMinus} label="Odebrat z party" onClick={onRemove} disabled={pending} />;
}
