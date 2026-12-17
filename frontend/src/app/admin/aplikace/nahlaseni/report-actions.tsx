"use client";

import { useRouter } from "next/navigation";
import { useTransition } from "react";
import { Check, EyeOff } from "lucide-react";
import { Button } from "@/components/ui/button";
import { useConfirm } from "@/components/ui/confirm";
import { useToast } from "@/components/ui/toast";
import { dismissReport, removeReportedContent } from "@/lib/actions";

/** "Odstranit" hides the photo (or the whole workout); the author isn't notified. "V pořádku" closes the report. */
export function ReportActions({ reportId, photo }: { reportId: string; photo: boolean }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [pending, startTransition] = useTransition();

  async function remove() {
    const ok = await confirm({
      title: photo ? "Odstranit fotku?" : "Odstranit celý trénink?",
      message: photo
        ? "Fotka zmizí všem v aplikaci. Autor upozornění nedostane."
        : "Trénink zmizí všem v aplikaci, účastníkům se odečte XP. Autor upozornění nedostane.",
      confirmLabel: "Odstranit",
      danger: true,
    });
    if (!ok) return;
    startTransition(async () => {
      const res = await removeReportedContent(reportId);
      if (!res.ok) {
        toast.error(res.error ?? "Odstranění selhalo");
        return;
      }
      toast.success(photo ? "Fotka odstraněná" : "Trénink odstraněný");
      router.refresh();
    });
  }

  function dismiss() {
    startTransition(async () => {
      const res = await dismissReport(reportId);
      if (!res.ok) {
        toast.error(res.error ?? "Uložení selhalo");
        return;
      }
      toast.success("Nahlášení uzavřené, obsah zůstává");
      router.refresh();
    });
  }

  return (
    <div className="flex flex-wrap gap-2">
      <Button variant="outline" className="text-[var(--destructive)]" onClick={remove} disabled={pending}>
        <EyeOff className="h-4 w-4" /> Odstranit
      </Button>
      <Button variant="outline" onClick={dismiss} disabled={pending}>
        <Check className="h-4 w-4" /> V pořádku
      </Button>
    </div>
  );
}
