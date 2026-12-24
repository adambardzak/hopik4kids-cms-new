"use client";

import { useRouter } from "next/navigation";
import { useState, useTransition } from "react";
import { Archive, Copy, Eye, Pencil, Plus, Trash2, Trophy } from "lucide-react";
import type {
  AdminChallenge,
  AdminChallengeInput,
  ChallengeGoalKind,
  ChallengeStatus,
  ChallengeType,
  ProfileKind,
  WorkoutType,
} from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Select } from "@/components/ui/select";
import { IconAction } from "@/components/ui/icon-action";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { EmptyState } from "@/components/page-header";
import { archiveChallenge, deleteChallenge, publishChallenge, saveChallenge } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import {
  AUDIENCE_LABELS,
  CHALLENGE_TYPE_LABELS,
  WORKOUT_TYPE_LABELS,
  isWorkoutChallenge,
  addDays,
  dayCount,
  daysLabel,
  defaultGraceLocal,
  formatDay,
  fromPragueLocal,
  goalText,
  pointsLabel,
  pragueToday,
  toPragueLocal,
} from "@/lib/family-app";
import { Textarea } from "@/components/ui/textarea";

// Mirrors AdminChallengeService limits; the backend stays the source of truth.
const MAX_DAYS = 92;
const MAX_POINTS = 10_000;
const MAX_TARGET = 10_000_000;

const AUDIENCES: ProfileKind[] = ["adult", "kindergarten", "school"];
const WORKOUT_TYPES: WorkoutType[] = ["run", "ride", "walk", "hike", "gym", "other"];
const isKm = (t: ChallengeType) => t === "distance" || t === "workout_distance";

const TABS: { status: ChallengeStatus; label: string }[] = [
  { status: "published", label: "Zveřejněné" },
  { status: "draft", label: "Koncepty" },
  { status: "archived", label: "Archiv" },
];

const EMPTY_MESSAGES: Record<ChallengeStatus, string> = {
  published: "Žádná zveřejněná výzva. V aplikaci teď nikdo nemá co plnit.",
  draft: "Žádné koncepty. Novou výzvu připravíš tlačítkem Nová výzva.",
  archived: "Archiv je prázdný.",
};

export function ChallengesManager({ challenges }: { challenges: AdminChallenge[] }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [tab, setTab] = useState<ChallengeStatus>(() =>
    challenges.some((c) => c.status === "published") || !challenges.some((c) => c.status === "draft")
      ? "published"
      : "draft",
  );
  const [form, setForm] = useState<FormState | null>(null);
  const [isPending, startTransition] = useTransition();
  const today = pragueToday();

  const count = (s: ChallengeStatus) => challenges.filter((c) => c.status === s).length;
  const rows = challenges.filter((c) => c.status === tab);

  function act(fn: () => Promise<{ ok: boolean; error?: string }>, success: string, after?: () => void) {
    startTransition(async () => {
      const res = await fn();
      if (!res.ok) {
        toast.error(res.error ?? "Akce selhala");
        return;
      }
      toast.success(success);
      after?.();
      router.refresh();
    });
  }

  async function publish(c: AdminChallenge) {
    if (c.endsOn < today) {
      toast.error("Výzva už skončila, uprav nejdřív termín");
      return;
    }
    const ok = await confirm({
      title: "Zveřejnit výzvu",
      message:
        `Profily z publika uvidí „${c.title}" v aplikaci od ${formatDay(c.startsOn)}. ` +
        "Zveřejněnou výzvu už nepůjde upravit ani smazat, jen archivovat.",
      confirmLabel: "Zveřejnit",
    });
    if (ok) act(() => publishChallenge(c.id), "Výzva je zveřejněná", () => setTab("published"));
  }

  async function archive(c: AdminChallenge) {
    const ok = await confirm({
      title: "Archivovat výzvu",
      message:
        `„${c.title}" zmizí z aplikace a přestane se vyhodnocovat. ` +
        "Body, které už profily za výzvu dostaly, jim zůstanou.",
      confirmLabel: "Archivovat",
      danger: c.status === "published" && c.endsOn >= today,
    });
    if (ok) act(() => archiveChallenge(c.id), "Výzva je v archivu");
  }

  async function remove(c: AdminChallenge) {
    const ok = await confirm({ message: `Smazat koncept „${c.title}"?`, danger: true, confirmLabel: "Smazat" });
    if (ok) act(() => deleteChallenge(c.id), "Koncept smazán");
  }

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="inline-flex flex-wrap gap-1 rounded-lg border border-[var(--border)] bg-[var(--background)] p-1">
          {TABS.map((t) => (
            <TabButton key={t.status} active={tab === t.status} onClick={() => setTab(t.status)}>
              {t.label}
              <span className="text-xs opacity-70">{count(t.status)}</span>
            </TabButton>
          ))}
        </div>
        <Button onClick={() => setForm(emptyForm())}>
          <Plus className="h-4 w-4" /> Nová výzva
        </Button>
      </div>

      {rows.length === 0 ? (
        <EmptyState icon={Trophy} message={EMPTY_MESSAGES[tab]} />
      ) : (
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Výzva</TableHead>
                <TableHead>Cíl</TableHead>
                <TableHead>Termín</TableHead>
                <TableHead className="text-right">Body</TableHead>
                <TableHead>Profily</TableHead>
                <TableHead></TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map((c) => (
                <TableRow key={c.id}>
                  <TableCell>
                    <div className="font-medium">{c.title}</div>
                    <div className="text-xs text-[var(--muted-foreground)]">
                      {CHALLENGE_TYPE_LABELS[c.type]}
                      {c.workoutTypes && ` (${c.workoutTypes.map((t) => WORKOUT_TYPE_LABELS[t]).join(", ")})`}
                      {" · "}
                      {c.audiences.length === AUDIENCES.length
                        ? "pro všechny"
                        : c.audiences.map((a) => AUDIENCE_LABELS[a]).join(", ")}
                    </div>
                  </TableCell>
                  <TableCell className="text-sm">{goalText(c)}</TableCell>
                  <TableCell className="whitespace-nowrap text-sm">
                    {formatDay(c.startsOn)} – {formatDay(c.endsOn)}
                    <div className="mt-0.5">
                      <PhaseBadge challenge={c} today={today} />
                    </div>
                  </TableCell>
                  <TableCell className="whitespace-nowrap text-right text-sm">{c.points}</TableCell>
                  <TableCell className="whitespace-nowrap text-sm">
                    {c.status === "draft" ? (
                      <span className="text-[var(--muted-foreground)]">—</span>
                    ) : (
                      <>
                        <div>Zapojeno {c.joinedFamilies}</div>
                        <div className="text-[var(--muted-foreground)]">Splnilo {c.completedFamilies}</div>
                      </>
                    )}
                  </TableCell>
                  <TableCell className="text-right">
                    <div className="flex items-center justify-end gap-1">
                      {c.status === "draft" ? (
                        <>
                          <Button size="sm" onClick={() => publish(c)} disabled={isPending}>
                            Zveřejnit
                          </Button>
                          <IconAction label="Upravit" icon={Pencil} onClick={() => setForm(toForm(c))} />
                          <IconAction
                            label="Smazat koncept"
                            icon={Trash2}
                            onClick={() => remove(c)}
                            className="text-[var(--destructive)]"
                            disabled={isPending}
                          />
                        </>
                      ) : (
                        <>
                          <IconAction
                            label="Zobrazit"
                            icon={Eye}
                            onClick={() => setForm({ ...toForm(c), readOnly: true })}
                          />
                          <IconAction
                            label="Kopírovat jako nový koncept"
                            icon={Copy}
                            onClick={() => setForm(copyForm(c))}
                          />
                          {c.status === "published" && (
                            <IconAction
                              label="Archivovat"
                              icon={Archive}
                              onClick={() => archive(c)}
                              disabled={isPending}
                            />
                          )}
                        </>
                      )}
                    </div>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}

      <ChallengeDialog
        key={form ? `${form.id ?? "new"}-${form.readOnly ? "ro" : "rw"}` : "closed"}
        initial={form}
        onClose={() => setForm(null)}
        onSaved={() => {
          setForm(null);
          setTab("draft");
          router.refresh();
        }}
      />
    </div>
  );
}

function PhaseBadge({ challenge: c, today }: { challenge: AdminChallenge; today: string }) {
  if (c.status === "draft") return <Badge>Koncept</Badge>;
  if (c.status === "archived") return <Badge>Archivovaná</Badge>;
  if (today < c.startsOn) return <Badge variant="info">Začne {formatDay(c.startsOn)}</Badge>;
  if (today <= c.endsOn) return <Badge variant="success">Běží</Badge>;
  return <Badge variant="warning">Skončila</Badge>;
}

function TabButton({
  active,
  onClick,
  children,
}: {
  active: boolean;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={`flex items-center gap-1.5 rounded-md px-4 py-2 text-sm font-medium transition-colors ${
        active ? "" : "text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]"
      }`}
      style={active ? { background: "var(--accent)", color: "var(--accent-fg)" } : undefined}
    >
      {children}
    </button>
  );
}

// --- form ---

interface FormState {
  id: string | null;
  readOnly?: boolean;
  type: ChallengeType;
  goalKind: ChallengeGoalKind;
  title: string;
  description: string;
  /** Targets in display units: steps, or km for distance. */
  target: string;
  dailyTarget: string;
  requiredDays: string;
  startsOn: string;
  endsOn: string;
  points: string;
  customGrace: boolean;
  /** datetime-local value, Prague wall time. */
  grace: string;
  audiences: ProfileKind[];
  /** workout_* only; empty = every type. */
  workoutTypes: WorkoutType[];
}

function emptyForm(): FormState {
  return {
    id: null,
    type: "steps",
    goalKind: "daily",
    title: "",
    description: "",
    target: "",
    dailyTarget: "",
    requiredDays: "",
    startsOn: "",
    endsOn: "",
    points: "",
    customGrace: false,
    grace: "",
    audiences: [...AUDIENCES],
    workoutTypes: [],
  };
}

const toDisplay = (type: ChallengeType, v: number | null) =>
  v == null ? "" : isKm(type) ? String(v / 1000) : String(v);

function toForm(c: AdminChallenge): FormState {
  const grace = toPragueLocal(c.syncGraceUntil);
  return {
    id: c.id,
    type: c.type,
    goalKind: c.goalKind,
    title: c.title,
    description: c.description ?? "",
    target: toDisplay(c.type, c.target),
    dailyTarget: toDisplay(c.type, c.dailyTarget),
    requiredDays: c.requiredDays == null ? "" : String(c.requiredDays),
    startsOn: c.startsOn,
    endsOn: c.endsOn,
    points: String(c.points),
    customGrace: grace !== defaultGraceLocal(c.endsOn),
    grace,
    audiences: c.audiences?.length ? c.audiences : [...AUDIENCES],
    workoutTypes: c.workoutTypes ?? [],
  };
}

/** A published/archived challenge as a new draft: same goal and texts, new dates. */
function copyForm(c: AdminChallenge): FormState {
  return { ...toForm(c), id: null, startsOn: "", endsOn: "", customGrace: false, grace: "" };
}

/** Positive whole number, or null. */
function parseCount(s: string): number | null {
  const n = Number(s.trim());
  return s.trim() && Number.isInteger(n) && n > 0 ? n : null;
}

/** Target in API units (meters for distances), or null when missing/invalid. */
function parseTarget(type: ChallengeType, s: string): number | null {
  if (!isKm(type)) return parseCount(s);
  const km = Number(s.trim().replace(",", "."));
  if (!s.trim() || !Number.isFinite(km) || km <= 0) return null;
  return Math.round(km * 1000);
}

/** Client-side mirror of the cheap backend checks. Returns the first problem, or the request body. */
function validate(f: FormState): { error: string } | { body: AdminChallengeInput } {
  const title = f.title.trim();
  if (!title) return { error: "Vyplň název výzvy" };
  if (title.length > 200) return { error: "Název může mít nejvýš 200 znaků" };
  if (f.description.trim().length > 2000) return { error: "Popis může mít nejvýš 2000 znaků" };
  if (!f.startsOn || !f.endsOn) return { error: "Vyplň začátek i konec výzvy" };
  if (f.startsOn > f.endsOn) return { error: "Začátek musí být před koncem výzvy" };
  const days = dayCount(f.startsOn, f.endsOn);
  if (days > MAX_DAYS) return { error: `Výzva může trvat nejvýš ${MAX_DAYS} dní` };
  const points = parseCount(f.points);
  if (points == null || points > MAX_POINTS) return { error: `Body musí být mezi 1 a ${MAX_POINTS}` };
  if (f.audiences.length === 0) return { error: "Vyber, pro koho výzva je" };

  let target: number | null = null;
  let dailyTarget: number | null = null;
  let requiredDays: number | null = null;
  if (f.goalKind === "total") {
    target = parseTarget(f.type, f.target);
    if (target == null || target > MAX_TARGET) return { error: "Vyplň cíl výzvy" };
  } else if (f.goalKind === "daily") {
    dailyTarget = parseTarget(f.type, f.dailyTarget);
    if (dailyTarget == null || dailyTarget > MAX_TARGET) return { error: "Vyplň denní cíl" };
    requiredDays = parseCount(f.requiredDays);
    if (requiredDays == null || requiredDays > days) {
      return { error: `Počet dní musí být 1 až ${days} (délka výzvy)` };
    }
  }

  let syncGraceUntil: string | null = null;
  if (f.customGrace) {
    if (!f.grace) return { error: "Vyplň lhůtu na synchronizaci, nebo nech výchozí" };
    if (f.grace < `${addDays(f.endsOn, 1)}T00:00`) {
      return { error: "Lhůta na synchronizaci musí skončit až po posledním dni výzvy" };
    }
    syncGraceUntil = fromPragueLocal(f.grace);
  }

  return {
    body: {
      type: f.type,
      goalKind: f.goalKind,
      title,
      description: f.description.trim(),
      target,
      dailyTarget,
      requiredDays,
      startsOn: f.startsOn,
      endsOn: f.endsOn,
      syncGraceUntil,
      points,
      audiences: f.audiences,
      workoutTypes: isWorkoutChallenge(f.type) && f.workoutTypes.length > 0 ? f.workoutTypes : null,
    },
  };
}

function ChallengeDialog({
  initial,
  onClose,
  onSaved,
}: {
  initial: FormState | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const toast = useToast();
  // Remounted per opened challenge (key), so the state starts from `initial`.
  const [f, setF] = useState<FormState>(initial ?? emptyForm());
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();
  const readOnly = !!f.readOnly;

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setF((s) => ({ ...s, [key]: value }));

  function setType(type: ChallengeType) {
    setF((s) => ({
      ...s,
      type,
      // Manual type ⇄ manual goal; steps/distance keep total or daily.
      goalKind: type === "manual" ? "manual" : s.goalKind === "manual" ? "daily" : s.goalKind,
      // Steps, minutes and kilometres don't convert; start the targets over.
      ...(type !== s.type ? { target: "", dailyTarget: "" } : {}),
      workoutTypes: isWorkoutChallenge(type) ? s.workoutTypes : [],
    }));
  }

  function submit() {
    setError(null);
    const result = validate(f);
    if ("error" in result) {
      setError(result.error);
      return;
    }
    startTransition(async () => {
      const res = await saveChallenge(f.id, result.body);
      if (!res.ok) {
        setError(res.error ?? "Uložení selhalo");
        return;
      }
      toast.success(f.id ? "Koncept uložen" : "Koncept vytvořen");
      onSaved();
    });
  }

  const days = dayCount(f.startsOn, f.endsOn);
  const UNITS: Record<ChallengeType, { total: string; daily: string; placeholder: string; dailyPlaceholder: string }> = {
    steps: { total: "kroků", daily: "Kroků denně", placeholder: "Např. 100000", dailyPlaceholder: "Např. 10000" },
    distance: { total: "km", daily: "Km denně", placeholder: "Např. 20", dailyPlaceholder: "Např. 2" },
    manual: { total: "", daily: "", placeholder: "", dailyPlaceholder: "" },
    workout_count: { total: "tréninků", daily: "Tréninků denně", placeholder: "Např. 5", dailyPlaceholder: "Např. 1" },
    workout_minutes: { total: "minut", daily: "Minut denně", placeholder: "Např. 300", dailyPlaceholder: "Např. 30" },
    workout_distance: { total: "km", daily: "Km denně", placeholder: "Např. 100", dailyPlaceholder: "Např. 5" },
  };
  const u = UNITS[f.type];
  const late =
    f.type === "manual"
      ? "Potvrzení v aplikaci"
      : isWorkoutChallenge(f.type)
        ? "Trénink nahraný"
        : "Pohyb nahraný z telefonu";

  function toggle<T>(list: T[], value: T): T[] {
    return list.includes(value) ? list.filter((x) => x !== value) : [...list, value];
  }
  const previewGoal = goalText({
    type: f.type,
    goalKind: f.goalKind,
    target: parseTarget(f.type, f.target),
    dailyTarget: parseTarget(f.type, f.dailyTarget),
    requiredDays: parseCount(f.requiredDays),
  });
  const previewPoints = parseCount(f.points);

  return (
    <Dialog open={initial !== null} onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="max-h-[90vh] max-w-xl overflow-auto">
        <DialogHeader>
          <DialogTitle>{readOnly ? f.title : f.id ? "Upravit koncept" : "Nová výzva"}</DialogTitle>
          {readOnly && (
            <p className="text-sm text-[var(--muted-foreground)]">
              Tuhle výzvu už nejde upravit. Pro podobnou použij Kopírovat jako nový koncept.
            </p>
          )}
        </DialogHeader>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <fieldset disabled={readOnly || isPending} className="grid gap-4">
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="ch-type">Typ</Label>
                <Select id="ch-type" value={f.type} onChange={(e) => setType(e.target.value as ChallengeType)}>
                  <option value="steps">Kroky (z telefonu dospělého)</option>
                  <option value="distance">Vzdálenost (z telefonu dospělého)</option>
                  <option value="workout_count">Počet tréninků</option>
                  <option value="workout_minutes">Minuty tréninků</option>
                  <option value="workout_distance">Vzdálenost tréninků</option>
                  <option value="manual">Ruční (potvrdí se v aplikaci)</option>
                </Select>
              </div>
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="ch-goal">Cíl</Label>
                <Select
                  id="ch-goal"
                  value={f.goalKind}
                  onChange={(e) => set("goalKind", e.target.value as ChallengeGoalKind)}
                  disabled={f.type === "manual"}
                >
                  {f.type === "manual" ? (
                    <option value="manual">Bez čísla, splnění se potvrdí v aplikaci</option>
                  ) : (
                    <>
                      <option value="daily">Každý den aspoň…</option>
                      <option value="total">Celkem za celou výzvu</option>
                    </>
                  )}
                </Select>
              </div>
            </div>

            <div className="flex flex-col gap-1.5">
              <span className="text-sm font-medium">Pro koho</span>
              <div className="flex flex-wrap gap-x-5 gap-y-2">
                {AUDIENCES.map((a) => (
                  <label key={a} className="flex items-center gap-2 text-sm">
                    <Input
                      type="checkbox"
                      checked={f.audiences.includes(a)}
                      onChange={() => set("audiences", toggle(f.audiences, a))}
                    />
                    {AUDIENCE_LABELS[a]}
                  </label>
                ))}
              </div>
              {(f.type === "steps" || f.type === "distance") && !f.audiences.includes("adult") && (
                <p className="text-xs text-[var(--muted-foreground)]">
                  Kroky a vzdálenost posílá telefon dospělého, dětem se nezapočítají. Pro děti použij tréninky nebo
                  ruční výzvu.
                </p>
              )}
            </div>

            {isWorkoutChallenge(f.type) && (
              <div className="flex flex-col gap-1.5">
                <span className="text-sm font-medium">Které tréninky se počítají</span>
                <div className="flex flex-wrap gap-x-5 gap-y-2">
                  {WORKOUT_TYPES.map((t) => (
                    <label key={t} className="flex items-center gap-2 text-sm">
                      <Input
                        type="checkbox"
                        checked={f.workoutTypes.includes(t)}
                        onChange={() => set("workoutTypes", toggle(f.workoutTypes, t))}
                      />
                      {WORKOUT_TYPE_LABELS[t]}
                    </label>
                  ))}
                </div>
                <p className="text-xs text-[var(--muted-foreground)]">
                  {f.workoutTypes.length === 0 ? "Nic nevybráno = všechny tréninky." : "Jen vybrané druhy."}
                </p>
              </div>
            )}

            {f.goalKind === "total" && (
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="ch-target">Celkem {u.total}</Label>
                <Input
                  id="ch-target"
                  type="number"
                  inputMode={isKm(f.type) ? "decimal" : "numeric"}
                  min={isKm(f.type) ? 0.1 : 1}
                  step={isKm(f.type) ? 0.1 : 1}
                  placeholder={u.placeholder}
                  value={f.target}
                  onChange={(e) => set("target", e.target.value)}
                />
              </div>
            )}
            {f.goalKind === "daily" && (
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5">
                  <Label htmlFor="ch-daily">{u.daily}</Label>
                  <Input
                    id="ch-daily"
                    type="number"
                    inputMode={isKm(f.type) ? "decimal" : "numeric"}
                    min={isKm(f.type) ? 0.1 : 1}
                    step={isKm(f.type) ? 0.1 : 1}
                    placeholder={u.dailyPlaceholder}
                    value={f.dailyTarget}
                    onChange={(e) => set("dailyTarget", e.target.value)}
                  />
                </div>
                <div className="flex flex-col gap-1.5">
                  <Label htmlFor="ch-days">Kolik dní</Label>
                  <Input
                    id="ch-days"
                    type="number"
                    inputMode="numeric"
                    min={1}
                    max={days || undefined}
                    placeholder="Např. 3"
                    value={f.requiredDays}
                    onChange={(e) => set("requiredDays", e.target.value)}
                  />
                  {days > 0 && (
                    <p className="text-xs text-[var(--muted-foreground)]">
                      Výzva má {daysLabel(days)}, dny nemusí jít po sobě.
                    </p>
                  )}
                </div>
              </div>
            )}

            <div className="grid gap-4 sm:grid-cols-3">
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="ch-start">Začátek</Label>
                <Input
                  id="ch-start"
                  type="date"
                  value={f.startsOn}
                  onChange={(e) => set("startsOn", e.target.value)}
                />
              </div>
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="ch-end">Konec</Label>
                <Input
                  id="ch-end"
                  type="date"
                  min={f.startsOn || undefined}
                  value={f.endsOn}
                  onChange={(e) => set("endsOn", e.target.value)}
                />
              </div>
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="ch-points">Body</Label>
                <Input
                  id="ch-points"
                  type="number"
                  inputMode="numeric"
                  min={1}
                  max={MAX_POINTS}
                  placeholder="Např. 50"
                  value={f.points}
                  onChange={(e) => set("points", e.target.value)}
                />
              </div>
            </div>
            {days > 0 && (
              <p className="-mt-2 text-xs text-[var(--muted-foreground)]">
                Výzva trvá {daysLabel(days)} (nejvýš {MAX_DAYS}). Dny se počítají
                podle českého času.
              </p>
            )}

            <div className="flex flex-col gap-1.5">
              <Label htmlFor="ch-title">Název</Label>
              <Input
                id="ch-title"
                maxLength={200}
                placeholder="Např. Týden deseti tisíc kroků"
                value={f.title}
                onChange={(e) => set("title", e.target.value)}
              />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="ch-desc">Popis</Label>
              <Textarea
                id="ch-desc"
                className="min-h-24 rounded-md border border-[var(--border)] bg-transparent px-3 py-2 text-sm disabled:opacity-50"
                maxLength={2000}
                placeholder="Co je potřeba udělat a proč. Zobrazí se v aplikaci u výzvy."
                value={f.description}
                onChange={(e) => set("description", e.target.value)}
              />
              <p className="text-right text-xs text-[var(--muted-foreground)]">{f.description.length} / 2000</p>
            </div>

            <div className="flex flex-col gap-1.5">
                <label className="flex items-center gap-2 text-sm font-medium">
                  <Input
                    type="checkbox"
                    checked={f.customGrace}
                    onChange={(e) =>
                      setF((s) => ({
                        ...s,
                        customGrace: e.target.checked,
                        grace: s.grace || (s.endsOn ? defaultGraceLocal(s.endsOn) : ""),
                      }))
                    }
                  />
                  Vlastní lhůta na synchronizaci
                </label>
                {f.customGrace ? (
                  <>
                    <Input
                      type="datetime-local"
                      aria-label="Lhůta na synchronizaci"
                      className="sm:w-64"
                      value={f.grace}
                      onChange={(e) => set("grace", e.target.value)}
                    />
                    <p className="text-xs text-[var(--muted-foreground)]">
                      Český čas. {late} po tomto okamžiku se do výzvy nezapočítá.
                    </p>
                  </>
                ) : (
                  <p className="text-xs text-[var(--muted-foreground)]">
                    Výchozí: {late.toLowerCase()} do{" "}
                    {f.endsOn ? `${formatDay(addDays(f.endsOn, 1))} 12:00` : "poledne dne po konci výzvy"} se ještě
                    započítá.
                  </p>
                )}
              </div>

            {previewGoal !== "—" && (
              <p className="rounded-md bg-[var(--muted)] px-3 py-2 text-sm">
                V aplikaci: <strong>{previewGoal}</strong>
                {previewPoints != null && ` · ${pointsLabel(previewPoints)}`}
              </p>
            )}
          </fieldset>

          {error && <p className="mt-4 text-sm text-[var(--destructive)]">{error}</p>}
          <div className="mt-4 flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={isPending}>
              {readOnly ? "Zavřít" : "Zrušit"}
            </Button>
            {!readOnly && (
              <Button type="submit" disabled={isPending}>
                {isPending ? "Ukládám…" : "Uložit koncept"}
              </Button>
            )}
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
