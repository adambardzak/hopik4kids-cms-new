"use client";

import { useEffect, useState, useTransition } from "react";
import { Star, MessageSquare, ArrowLeft, Save, Trash2 } from "lucide-react";
import type {
  ChildHistory,
  ChildNoteCategory,
  LessonChild,
  LessonDetail,
  LessonProgram,
  LessonSummary,
} from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select } from "@/components/ui/select";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { EmptyState } from "@/components/page-header";
import {
  addChildNote,
  deleteChildNote,
  fetchChildHistory,
  fetchLesson,
  fetchLessons,
  saveLessonLog,
  toggleChildStar,
} from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";

const WEEKDAYS = ["Ne", "Po", "Út", "St", "Čt", "Pá", "So"];

function fmtDate(iso: string) {
  const d = new Date(iso + "T00:00:00");
  return `${WEEKDAYS[d.getDay()]} ${d.getDate()}. ${d.getMonth() + 1}. ${d.getFullYear()}`;
}

const CATEGORY_LABEL: Record<ChildNoteCategory, string> = {
  STRENGTH: "Silná stránka",
  WEAKNESS: "Slabší stránka",
  INTEREST: "Co ho/ji baví",
  BEHAVIOR: "Chování v kolektivu",
  OTHER: "Jiné",
};

/** Ready-made phrases; click inserts the text, which can then be edited or extended freely. */
const PRESETS: Record<Exclude<ChildNoteCategory, "OTHER">, string[]> = {
  STRENGTH: [
    "Je šikovný/á v pohybu",
    "Dobře chytá a hází",
    "Rychle se učí nová cvičení",
    "Ochotně pomáhá ostatním",
    "Dává si záležet",
  ],
  WEAKNESS: [
    "Má slabší koordinaci",
    "Hůř se soustředí",
    "Bojí se nových cvičení",
    "Neumí moc prohrávat",
    "Rychle se unaví",
  ],
  INTEREST: [
    "Nejvíc ho/ji baví míčové hry",
    "Baví ho/ji závody a soutěže",
    "Rád/a tancuje",
    "Baví ho/ji basket",
    "Baví ho/ji fotbal",
  ],
  BEHAVIOR: [
    "V kolektivu se chová hezky",
    "Je spíš stydlivý/á",
    "Potřebuje víc pozornosti",
    "Občas se vzteká",
    "Potřebuje pochvalu a povzbuzení",
  ],
};

export function LessonLogsView({ programs, canDeleteAny }: { programs: LessonProgram[]; canDeleteAny: boolean }) {
  const toast = useToast();
  const [program, setProgram] = useState(programs.length === 1 ? programs[0].id : "");
  const [lessons, setLessons] = useState<LessonSummary[] | null>(null);
  const [lesson, setLesson] = useState<LessonDetail | null>(null);
  const [pending, start] = useTransition();

  function loadLessons(id: string) {
    setProgram(id);
    setLesson(null);
    setLessons(null);
    if (!id) return;
    start(async () => {
      const res = await fetchLessons(id);
      if (!res.ok) toast.error("Lekce se nepodařilo načíst.");
      setLessons(res.items);
    });
  }

  function openLesson(date: string) {
    start(async () => {
      const res = await fetchLesson(program, date);
      if (!res.ok || !res.lesson) {
        toast.error("Lekci se nepodařilo otevřít.");
        return;
      }
      setLesson(res.lesson);
    });
  }

  function back() {
    setLesson(null);
    if (program) loadLessons(program);
  }

  // With a single program there is nothing to pick: show its lessons right away.
  useEffect(() => {
    if (programs.length === 1) loadLessons(programs[0].id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return (
    <div className="max-w-3xl">
      {!lesson && (
        <div className="mb-4 flex flex-col gap-1.5 sm:max-w-xs">
          <Label className="text-xs">Program / školka</Label>
          <Select value={program} onChange={(e) => loadLessons(e.target.value)}>
            <option value="">— vyber —</option>
            {programs.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </Select>
        </div>
      )}

      {lesson ? (
        <LessonEditor lesson={lesson} onBack={back} onChange={setLesson} canDeleteAny={canDeleteAny} />
      ) : !program ? (
        <p className="text-sm text-[var(--muted-foreground)]">Vyber program a uvidíš proběhlé lekce.</p>
      ) : lessons === null ? (
        <p className="text-sm text-[var(--muted-foreground)]">Načítám lekce…</p>
      ) : lessons.length === 0 ? (
        <EmptyState message="Zatím tu nejsou žádné proběhlé lekce." />
      ) : (
        <div className="space-y-2">
          {lessons.map((l) => (
            <button
              key={l.date}
              disabled={pending}
              onClick={() => openLesson(l.date)}
              className="flex w-full items-center justify-between gap-3 rounded-lg border border-[var(--border)] bg-[var(--background)] p-3 text-left hover:bg-[var(--muted)]"
            >
              <span>
                <span className="font-medium">{fmtDate(l.date)}</span>
                {l.topic && <span className="ml-2 text-sm text-[var(--muted-foreground)]">– {l.topic}</span>}
              </span>
              <span className="flex shrink-0 items-center gap-2 text-sm">
                {l.stars > 0 && (
                  <span className="flex items-center gap-1 text-warning">
                    <Star className="h-3.5 w-3.5 fill-current" /> {l.stars}
                  </span>
                )}
                {l.notes > 0 && (
                  <span className="flex items-center gap-1 text-[var(--muted-foreground)]">
                    <MessageSquare className="h-3.5 w-3.5" /> {l.notes}
                  </span>
                )}
                {l.hasLog ? <Badge variant="success">Záznam</Badge> : <Badge variant="warning">Bez záznamu</Badge>}
              </span>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

function LessonEditor({
  lesson,
  onBack,
  onChange,
  canDeleteAny,
}: {
  lesson: LessonDetail;
  onBack: () => void;
  onChange: (l: LessonDetail) => void;
  canDeleteAny: boolean;
}) {
  const toast = useToast();
  const [topic, setTopic] = useState(lesson.topic ?? "");
  const [summary, setSummary] = useState(lesson.summary ?? "");
  const [worked, setWorked] = useState(lesson.worked ?? "");
  const [notWorked, setNotWorked] = useState(lesson.notWorked ?? "");
  const [childOpen, setChildOpen] = useState<LessonChild | null>(null);
  const [pending, start] = useTransition();

  function save() {
    start(async () => {
      const res = await saveLessonLog(lesson.programId, lesson.date, { topic, summary, worked, notWorked });
      if (res.ok) toast.success("Záznam uložen.");
      else toast.error(res.error ?? "Uložení se nepovedlo");
    });
  }

  function star(c: LessonChild) {
    start(async () => {
      const res = await toggleChildStar(c.childId, lesson.programId, lesson.date);
      if (!res.ok) {
        toast.error(("error" in res && res.error) || "Hvězdičku se nepodařilo uložit");
        return;
      }
      onChange({
        ...lesson,
        children: lesson.children.map((x) =>
          x.childId === c.childId ? { ...x, star: res.star, starTotal: x.starTotal + (res.star ? 1 : -1) } : x,
        ),
      });
    });
  }

  return (
    <div className="space-y-5">
      <div>
        <Button variant="ghost" size="sm" onClick={onBack}>
          <ArrowLeft className="h-4 w-4" /> Zpět na lekce
        </Button>
        <h2 className="mt-1 text-lg font-semibold">
          {lesson.programName} · {fmtDate(lesson.date)}
        </h2>
        {lesson.authorName && (
          <p className="text-xs text-[var(--muted-foreground)]">Naposledy upravil/a {lesson.authorName}</p>
        )}
      </div>

      <Card>
        <CardContent className="space-y-4 p-5">
          <div>
            <Label>Téma hodiny</Label>
            <Input value={topic} onChange={(e) => setTopic(e.target.value)} placeholder="Např. auta, opičí dráha" maxLength={200} />
          </div>
          <div>
            <Label>Co se v hodině dělo</Label>
            <Area value={summary} onChange={setSummary} rows={4} />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <Label>Co fungovalo</Label>
              <Area value={worked} onChange={setWorked} rows={4} />
            </div>
            <div>
              <Label>Co nefungovalo</Label>
              <Area value={notWorked} onChange={setNotWorked} rows={4} />
            </div>
          </div>
          <Button onClick={save} disabled={pending}>
            <Save className="h-4 w-4" /> Uložit záznam
          </Button>
        </CardContent>
      </Card>

      <div>
        <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-[var(--muted-foreground)]">
          Děti ({lesson.children.length})
        </h3>
        {lesson.children.length === 0 ? (
          <EmptyState message="V programu nejsou žádné aktivní děti." />
        ) : (
          <div className="divide-y divide-[var(--border)] rounded-lg border border-[var(--border)] bg-[var(--background)]">
            {lesson.children.map((c) => (
              <div key={c.childId} className="flex items-center justify-between gap-2 px-3 py-2">
                <span className="font-medium">{c.name}</span>
                <span className="flex items-center gap-1">
                  <button
                    title={c.star ? "Odebrat hvězdičku" : "Pochvala – hvězdička za tuhle lekci"}
                    disabled={pending}
                    onClick={() => star(c)}
                    className={`flex items-center gap-1 rounded-md px-2 py-1 text-sm hover:bg-[var(--muted)] ${
                      c.star ? "text-warning" : "text-[var(--muted-foreground)]"
                    }`}
                  >
                    <Star className={`h-4 w-4 ${c.star ? "fill-current" : ""}`} />
                    {c.starTotal > 0 && <span className="tabular-nums">{c.starTotal}</span>}
                  </button>
                  <Button variant="outline" size="sm" onClick={() => setChildOpen(c)}>
                    <MessageSquare className="h-4 w-4" />
                    Poznatky{c.noteCount > 0 ? ` (${c.noteCount})` : ""}
                  </Button>
                </span>
              </div>
            ))}
          </div>
        )}
      </div>

      <ChildDialog
        child={childOpen}
        programId={lesson.programId}
        date={lesson.date}
        canDeleteAny={canDeleteAny}
        onClose={() => setChildOpen(null)}
        onCount={(childId, delta) =>
          onChange({
            ...lesson,
            children: lesson.children.map((x) => (x.childId === childId ? { ...x, noteCount: x.noteCount + delta } : x)),
          })
        }
      />
    </div>
  );
}

function Area({ value, onChange, rows }: { value: string; onChange: (v: string) => void; rows: number }) {
  return (
    <textarea
      value={value}
      onChange={(e) => onChange(e.target.value)}
      rows={rows}
      maxLength={4000}
      className="w-full rounded-md border border-[var(--border)] bg-[var(--background)] px-3 py-2 text-sm"
    />
  );
}

function ChildDialog({
  child,
  programId,
  date,
  canDeleteAny,
  onClose,
  onCount,
}: {
  child: LessonChild | null;
  programId: string;
  date: string;
  canDeleteAny: boolean;
  onClose: () => void;
  onCount: (childId: string, delta: number) => void;
}) {
  const toast = useToast();
  const confirm = useConfirm();
  const [history, setHistory] = useState<ChildHistory | null>(null);
  const [category, setCategory] = useState<ChildNoteCategory>("STRENGTH");
  const [text, setText] = useState("");
  const [pending, start] = useTransition();

  // Fetch the history whenever a different child is opened.
  const childId = child?.childId ?? null;
  useEffect(() => {
    setHistory(null);
    setText("");
    if (!childId) return;
    let stale = false;
    fetchChildHistory(childId).then((r) => !stale && setHistory(r.history));
    return () => {
      stale = true;
    };
  }, [childId]);

  function addPreset(phrase: string) {
    setText((t) => (t.trim() ? `${t.trim()}. ${phrase}` : phrase));
  }

  function add() {
    if (!child || !text.trim()) return;
    start(async () => {
      const res = await addChildNote({ childId: child.childId, programId, date, category, text: text.trim() });
      if (!res.ok) {
        toast.error(res.error ?? "Poznámku se nepodařilo uložit");
        return;
      }
      setText("");
      onCount(child.childId, 1);
      const r = await fetchChildHistory(child.childId);
      setHistory(r.history);
    });
  }

  async function remove(id: string) {
    if (!child) return;
    if (!(await confirm({ message: "Smazat tuhle poznámku?", danger: true, confirmLabel: "Smazat" }))) return;
    start(async () => {
      const res = await deleteChildNote(id);
      if (!res.ok) {
        toast.error(res.error ?? "Smazání se nepovedlo");
        return;
      }
      onCount(child.childId, -1);
      const r = await fetchChildHistory(child.childId);
      setHistory(r.history);
    });
  }

  const presets = category === "OTHER" ? [] : PRESETS[category];

  return (
    <Dialog open={!!child} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-w-xl">
        <DialogHeader>
          <DialogTitle>{child?.name}</DialogTitle>
        </DialogHeader>
        <div className="grid gap-4">
          <div className="space-y-2 rounded-md border border-dashed border-[var(--border)] p-3">
            <Label className="text-xs">Nový poznatek</Label>
            <div className="flex flex-wrap gap-1.5">
              {(Object.keys(CATEGORY_LABEL) as ChildNoteCategory[]).map((c) => (
                <button
                  key={c}
                  type="button"
                  onClick={() => setCategory(c)}
                  className={`rounded-full border px-2.5 py-1 text-xs ${
                    category === c
                      ? "border-transparent text-[var(--accent-fg)]"
                      : "border-[var(--border)] text-[var(--muted-foreground)] hover:bg-[var(--muted)]"
                  }`}
                  style={category === c ? { background: "var(--accent)" } : undefined}
                >
                  {CATEGORY_LABEL[c]}
                </button>
              ))}
            </div>
            {presets.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {presets.map((ph) => (
                  <button
                    key={ph}
                    type="button"
                    onClick={() => addPreset(ph)}
                    className="rounded-md bg-[var(--muted)] px-2 py-1 text-xs hover:opacity-80"
                  >
                    + {ph}
                  </button>
                ))}
              </div>
            )}
            <Area value={text} onChange={setText} rows={3} />
            <Button size="sm" onClick={add} disabled={pending || !text.trim()}>
              Přidat poznatek
            </Button>
          </div>

          <div>
            <p className="mb-2 text-xs font-medium text-[var(--muted-foreground)]">
              Dosavadní poznatky{history ? ` · ⭐ ${history.starTotal}` : ""}
            </p>
            {history === null ? (
              <p className="text-sm text-[var(--muted-foreground)]">Načítám…</p>
            ) : history.notes.length === 0 ? (
              <p className="text-sm text-[var(--muted-foreground)]">Zatím nic.</p>
            ) : (
              <div className="max-h-72 space-y-2 overflow-y-auto pr-1">
                {history.notes.map((n) => (
                  <div key={n.id} className="rounded-md bg-[var(--muted)] px-3 py-2 text-sm">
                    <div className="mb-0.5 flex items-center justify-between gap-2 text-xs text-[var(--muted-foreground)]">
                      <span>
                        {n.category ? CATEGORY_LABEL[n.category] : "Poznámka"}
                        {n.programName ? ` · ${n.programName}` : ""}
                        {n.lessonDate ? ` · ${fmtDate(n.lessonDate)}` : ""}
                        {n.authorName ? ` · ${n.authorName}` : ""}
                      </span>
                      {(n.mine || canDeleteAny) && (
                        <button
                          title="Smazat"
                          onClick={() => remove(n.id)}
                          className="rounded p-0.5 hover:text-[var(--destructive)]"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                    <p className="whitespace-pre-line">{n.text}</p>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
