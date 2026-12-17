"use client";

import { useRouter } from "next/navigation";
import { useTransition } from "react";
import { Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { useConfirm } from "@/components/ui/confirm";
import { useToast } from "@/components/ui/toast";
import { deleteWorkout } from "@/lib/actions";

export function DeleteWorkoutButton({ workoutId }: { workoutId: string }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [pending, startTransition] = useTransition();

  async function onDelete() {
    const ok = await confirm({
      title: "Smazat trénink?",
      message:
        "Zmizí z aplikace domácnosti i z feedu part. Účastníkům se odečte XP a přepočítají se jim rozběhnuté výzvy. Znovu se neimportuje.",
      confirmLabel: "Smazat trénink",
      danger: true,
    });
    if (!ok) return;
    startTransition(async () => {
      const res = await deleteWorkout(workoutId);
      if (!res.ok) {
        toast.error(res.error ?? "Smazání selhalo");
        return;
      }
      toast.success("Trénink smazaný");
      router.refresh();
    });
  }

  return (
    <Button variant="outline" className="text-[var(--destructive)]" onClick={onDelete} disabled={pending}>
      <Trash2 className="h-4 w-4" /> Smazat trénink
    </Button>
  );
}
