"use client";

import { useMemo, useState, useTransition } from "react";
import { useRouter } from "next/navigation";
import { Plus } from "lucide-react";
import type { WorkLog } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { cn } from "@/lib/utils";
import { saveWorkLogMonth } from "@/lib/actions";

const DAYS = ["Ne", "Po", "Út", "St", "Čt", "Pá", "So"];

interface Line {
  key: string;
  date: string;
  hours: string;
  note: string;
  programId?: string;
}

let seq = 0;
const newKey = () => `l${++seq}`;

function daysOf(month: string): { date: string; label: string; weekend: boolean }[] {
  const [y, m] = month.split("-").map(Number);
  const last = new Date(Date.UTC(y, m, 0)).getUTCDate();
  return Array.from({ length: last }, (_, i) => {
    const d = i + 1;
    const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
    return {
      date: `${month}-${String(d).padStart(2, "0")}`,
      label: `${DAYS[dow]} ${d}. ${m}.`,
      weekend: dow === 0 || dow === 6,
    };
  });
}

/** Whole-month timesheet as a table: fill hours per day, save everything at once. */
export function MonthGridDialog({
  open,
  onClose,
  month,
  monthTitle,
  myLogs,
}: {
  open: boolean;
  onClose: () => void;
  month: string;
  monthTitle: string;
  /** The caller's existing rows of this month (only manually entered ones are editable here). */
  myLogs: WorkLog[];
}) {
  const router = useRouter();
  const toast = useToast();
  const [saving, startSave] = useTransition();
  const days = useMemo(() => daysOf(month), [month]);
  const shiftRows = myLogs.filter((w) => w.source === "shift");

  const [lines, setLines] = useState<Line[]>(() =>
    myLogs
      .filter((w) => w.source === "manual")
      .map((w) => ({
        key: newKey(),
        date: w.workDate,
        hours: String(w.hours),
        note: w.note ?? "",
        programId: w.programId ?? undefined,
      })),
  );

  function linesOf(date: string): Line[] {
    const own = lines.filter((l) => l.date === date);
    return own.length > 0 ? own : [{ key: `empty-${date}`, date, hours: "", note: "" }];
  }

  function patch(line: Line, change: Partial<Line>) {
    setLines((prev) => {
      const exists = prev.some((l) => l.key === line.key);
      return exists
        ? prev.map((l) => (l.key === line.key ? { ...l, ...change } : l))
        : [...prev, { ...line, ...change }]; // keep the placeholder's key so the input keeps focus
    });
  }

  function addLine(date: string) {
    setLines((prev) => [...prev, { key: newKey(), date, hours: "", note: "" }]);
  }

  const parsed = lines.map((l) => ({ l, h: parseFloat(l.hours.replace(",", ".")) }));
  const total = parsed.reduce((sum, { h }) => sum + (isNaN(h) || h <= 0 ? 0 : h), 0);
  const shiftTotal = shiftRows.reduce((sum, w) => sum + w.hours, 0);

  function save() {
    const bad = parsed.find(({ l, h }) => l.hours.trim() !== "" && (isNaN(h) || h <= 0 || h > 24));
    if (bad) {
      toast.error(`Zkontroluj hodiny u ${bad.l.date.split("-").reverse().join(". ")} (0–24).`);
      return;
    }
    const body = parsed
      .filter(({ h }) => !isNaN(h) && h > 0)
      .map(({ l, h }) => ({ workDate: l.date, hours: h, note: l.note.trim() || undefined, programId: l.programId }));
    startSave(async () => {
      const res = await saveWorkLogMonth(month, body);
      if (res.ok) {
        toast.success(`Výkaz za ${monthTitle} uložen (${body.length} řádků).`);
        onClose();
        router.refresh();
      } else {
        toast.error(res.error ?? "Uložení selhalo");
      }
    });
  }

  return (
    <Dialog open={open} onOpenChange={(o) => !o && !saving && onClose()}>
      <DialogContent className="max-h-[90vh] max-w-3xl overflow-auto">
        <DialogHeader>
          <DialogTitle className="capitalize">Můj výkaz — {monthTitle}</DialogTitle>
        </DialogHeader>
        <p className="text-sm text-[var(--muted-foreground)]">
          Vyplň hodiny ke dnům, kdy jsi pracoval/a, prázdné dny nech být. Uloží se všechno najednou.
          {shiftRows.length > 0 && ` Hodiny ze směn (${shiftTotal.toLocaleString("cs-CZ")} h) zůstávají beze změny.`}
        </p>
        <div className="overflow-auto rounded-lg border border-[var(--border)]">
          <table className="w-full text-sm">
            <thead className="bg-[var(--muted)] text-left text-xs text-[var(--muted-foreground)]">
              <tr>
                <th className="px-3 py-2 font-medium">Den</th>
                <th className="w-28 px-3 py-2 font-medium">Hodiny</th>
                <th className="px-3 py-2 font-medium">Poznámka</th>
                <th className="w-10" />
              </tr>
            </thead>
            <tbody>
              {days.map((d) =>
                linesOf(d.date).map((line, i, arr) => (
                  <tr key={line.key} className={cn("border-t border-[var(--border)]", d.weekend && "bg-[var(--muted)]/40")}>
                    <td className="whitespace-nowrap px-3 py-1.5 font-medium">{i === 0 ? d.label : ""}</td>
                    <td className="px-3 py-1">
                      <Input
                        inputMode="decimal"
                        className="h-8 w-24 tabular-nums"
                        value={line.hours}
                        onChange={(e) => patch(line, { hours: e.target.value })}
                        placeholder="—"
                        aria-label={`Hodiny ${d.label}`}
                      />
                    </td>
                    <td className="px-3 py-1">
                      <Input
                        className="h-8"
                        value={line.note}
                        onChange={(e) => patch(line, { note: e.target.value })}
                        aria-label={`Poznámka ${d.label}`}
                      />
                    </td>
                    <td className="px-1 text-center">
                      {i === arr.length - 1 && (
                        <button
                          type="button"
                          title="Další řádek pro tento den"
                          className="rounded p-1 text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]"
                          onClick={() => addLine(d.date)}
                        >
                          <Plus className="h-4 w-4" />
                        </button>
                      )}
                    </td>
                  </tr>
                )),
              )}
            </tbody>
          </table>
        </div>
        <div className="flex items-center justify-between gap-2">
          <p className="font-semibold tabular-nums">Celkem zapsáno: {total.toLocaleString("cs-CZ")} h</p>
          <div className="flex gap-2">
            <Button variant="outline" onClick={onClose} disabled={saving}>
              Zrušit
            </Button>
            <Button onClick={save} disabled={saving}>
              {saving ? "Ukládám…" : "Uložit výkaz"}
            </Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
