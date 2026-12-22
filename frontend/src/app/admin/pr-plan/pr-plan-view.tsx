"use client";

import { useCallback, useEffect, useState, useTransition } from "react";
import { ChevronLeft, ChevronRight, Plus, Video, Trash2, Check } from "lucide-react";
import type { PrColor, PrPlanItem, PrPlanShift } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { createPrItem, updatePrItem, deletePrItem, fetchPrPlan } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";

const DAYS = ["Po", "Út", "St", "Čt", "Pá", "So", "Ne"];

/** Pastel card colours with dark text - readable in light and dark theme alike. */
const COLORS: Record<PrColor, { bg: string; label: string }> = {
  blue: { bg: "#bfdbfe", label: "Modrá" },
  yellow: { bg: "#fde68a", label: "Žlutá" },
  red: { bg: "#fecaca", label: "Červená" },
  green: { bg: "#bbf7d0", label: "Zelená" },
  purple: { bg: "#ddd6fe", label: "Fialová" },
  orange: { bg: "#fed7aa", label: "Oranžová" },
  pink: { bg: "#fbcfe8", label: "Růžová" },
  gray: { bg: "#e5e7eb", label: "Šedá" },
};

const iso = (d: Date) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

function mondayOf(d: Date) {
  const m = new Date(d.getFullYear(), d.getMonth(), d.getDate());
  m.setDate(m.getDate() - ((m.getDay() + 6) % 7));
  return m;
}

interface Draft {
  id?: string;
  date: string;
  title: string;
  note: string;
  color: PrColor;
  done: boolean;
}

export function PrPlanView() {
  const toast = useToast();
  const confirm = useConfirm();
  const [monday, setMonday] = useState(() => mondayOf(new Date()));
  const [items, setItems] = useState<PrPlanItem[]>([]);
  const [shifts, setShifts] = useState<PrPlanShift[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [pending, start] = useTransition();

  const days = Array.from({ length: 7 }, (_, i) => {
    const d = new Date(monday);
    d.setDate(d.getDate() + i);
    return d;
  });
  const from = iso(days[0]);
  const to = iso(days[6]);

  const load = useCallback(async () => {
    const res = await fetchPrPlan(from, to);
    setItems(res.items);
    setShifts(res.shifts);
    setLoaded(true);
  }, [from, to]);

  useEffect(() => {
    setLoaded(false);
    load();
  }, [load]);

  function shiftWeek(delta: number) {
    const m = new Date(monday);
    m.setDate(m.getDate() + delta * 7);
    setMonday(m);
  }

  function save() {
    if (!draft) return;
    if (!draft.title.trim()) {
      toast.error("Napiš název.");
      return;
    }
    const body = { date: draft.date, title: draft.title, note: draft.note, color: draft.color, done: draft.done };
    start(async () => {
      const res = draft.id ? await updatePrItem(draft.id, body) : await createPrItem(body);
      if (!res.ok) {
        toast.error(res.error ?? "Uložení se nepovedlo");
        return;
      }
      setDraft(null);
      await load();
    });
  }

  async function remove() {
    if (!draft?.id) return;
    if (!(await confirm({ message: "Smazat tuhle kartu?", danger: true, confirmLabel: "Smazat" }))) return;
    start(async () => {
      const res = await deletePrItem(draft.id!);
      if (!res.ok) {
        toast.error(res.error ?? "Smazání se nepovedlo");
        return;
      }
      setDraft(null);
      await load();
    });
  }

  function toggleDone(item: PrPlanItem) {
    start(async () => {
      const res = await updatePrItem(item.id, { done: !item.done });
      if (!res.ok) toast.error(res.error ?? "Uložení se nepovedlo");
      else await load();
    });
  }

  const today = iso(new Date());
  const rangeLabel = `${days[0].getDate()}. ${days[0].getMonth() + 1}. – ${days[6].getDate()}. ${days[6].getMonth() + 1}. ${days[6].getFullYear()}`;

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <Button variant="outline" size="sm" onClick={() => shiftWeek(-1)} aria-label="Předchozí týden">
          <ChevronLeft className="h-4 w-4" />
        </Button>
        <span className="min-w-[10rem] text-center text-sm font-semibold">{rangeLabel}</span>
        <Button variant="outline" size="sm" onClick={() => shiftWeek(1)} aria-label="Další týden">
          <ChevronRight className="h-4 w-4" />
        </Button>
        <Button variant="ghost" size="sm" onClick={() => setMonday(mondayOf(new Date()))}>
          Tento týden
        </Button>
      </div>

      <div className={`grid gap-3 sm:grid-cols-2 lg:grid-cols-4 xl:grid-cols-7 ${loaded ? "" : "opacity-60"}`}>
        {days.map((d, idx) => {
          const date = iso(d);
          const dayItems = items.filter((i) => i.date === date);
          const dayShifts = shifts.filter((s) => s.date === date);
          return (
            <div
              key={date}
              className={`flex min-h-[10rem] flex-col rounded-lg border bg-[var(--background)] ${
                date === today ? "border-[var(--accent)]" : "border-[var(--border)]"
              }`}
            >
              <div className="flex items-center justify-between border-b border-[var(--border)] px-3 py-2">
                <span className="text-sm font-semibold">
                  {DAYS[idx]} {d.getDate()}. {d.getMonth() + 1}.
                </span>
                <button
                  title="Přidat kartu"
                  onClick={() => setDraft({ date, title: "", note: "", color: "blue", done: false })}
                  className="rounded p-1 text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]"
                >
                  <Plus className="h-4 w-4" />
                </button>
              </div>
              <div className="flex-1 space-y-2 p-2">
                {dayShifts.map((s, i) => (
                  <div key={i} className="rounded-md border border-dashed border-[var(--border)] px-2 py-1.5 text-xs">
                    <p className="flex items-center gap-1 font-medium text-info">
                      <Video className="h-3.5 w-3.5" /> {s.personName} natáčí
                    </p>
                    <p className="text-[var(--muted-foreground)]">
                      {s.programName}
                      {s.startTime ? ` · ${s.startTime}${s.endTime ? `–${s.endTime}` : ""}` : ""}
                    </p>
                  </div>
                ))}
                {dayItems.map((i) => (
                  <div
                    key={i.id}
                    onClick={() =>
                      setDraft({ id: i.id, date: i.date, title: i.title, note: i.note ?? "", color: i.color, done: i.done })
                    }
                    className="cursor-pointer rounded-md px-2.5 py-2 text-sm text-neutral-900 shadow-sm"
                    style={{ background: COLORS[i.color]?.bg ?? COLORS.gray.bg }}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <p className={`font-medium leading-tight ${i.done ? "line-through opacity-60" : ""}`}>{i.title}</p>
                      <button
                        title={i.done ? "Označit jako nehotové" : "Hotovo"}
                        disabled={pending}
                        onClick={(e) => {
                          e.stopPropagation();
                          toggleDone(i);
                        }}
                        className={`flex h-5 w-5 shrink-0 items-center justify-center rounded border border-neutral-700/40 ${
                          i.done ? "bg-neutral-900 text-white" : "bg-white/60"
                        }`}
                      >
                        {i.done && <Check className="h-3.5 w-3.5" />}
                      </button>
                    </div>
                    {i.note && <p className="mt-1 whitespace-pre-line text-xs opacity-80">{i.note}</p>}
                    {i.authorName && <p className="mt-1 text-[11px] opacity-60">{i.authorName}</p>}
                  </div>
                ))}
              </div>
            </div>
          );
        })}
      </div>

      <Dialog open={!!draft} onOpenChange={(o) => !o && setDraft(null)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>{draft?.id ? "Upravit kartu" : "Nová karta"}</DialogTitle>
          </DialogHeader>
          {draft && (
            <div className="grid gap-4">
              <div>
                <Label>Název</Label>
                <Input
                  autoFocus
                  value={draft.title}
                  onChange={(e) => setDraft({ ...draft, title: e.target.value })}
                  placeholder="Např. Reel + nápad, Stories z 33. MŠ, Příspěvek"
                />
              </div>
              <div>
                <Label>Poznámka</Label>
                <textarea
                  value={draft.note}
                  onChange={(e) => setDraft({ ...draft, note: e.target.value })}
                  rows={4}
                  className="w-full rounded-md border border-[var(--border)] bg-[var(--background)] px-3 py-2 text-sm"
                />
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div>
                  <Label>Den</Label>
                  <Input type="date" value={draft.date} onChange={(e) => setDraft({ ...draft, date: e.target.value })} />
                </div>
                <div>
                  <Label>Barva</Label>
                  <div className="mt-1 flex flex-wrap gap-2">
                    {(Object.keys(COLORS) as PrColor[]).map((c) => (
                      <button
                        key={c}
                        type="button"
                        title={COLORS[c].label}
                        onClick={() => setDraft({ ...draft, color: c })}
                        className={`h-7 w-7 rounded-full border-2 ${draft.color === c ? "border-[var(--foreground)]" : "border-transparent"}`}
                        style={{ background: COLORS[c].bg }}
                      />
                    ))}
                  </div>
                </div>
              </div>
              <label className="flex items-center gap-2 text-sm">
                <input type="checkbox" checked={draft.done} onChange={(e) => setDraft({ ...draft, done: e.target.checked })} className="h-4 w-4" />
                Hotovo
              </label>
              <div className="flex justify-between gap-2">
                {draft.id ? (
                  <Button type="button" variant="ghost" onClick={remove} disabled={pending}>
                    <Trash2 className="h-4 w-4" /> Smazat
                  </Button>
                ) : (
                  <span />
                )}
                <div className="flex gap-2">
                  <Button type="button" variant="outline" onClick={() => setDraft(null)}>
                    Zrušit
                  </Button>
                  <Button type="button" onClick={save} disabled={pending}>
                    Uložit
                  </Button>
                </div>
              </div>
            </div>
          )}
        </DialogContent>
      </Dialog>
    </div>
  );
}
