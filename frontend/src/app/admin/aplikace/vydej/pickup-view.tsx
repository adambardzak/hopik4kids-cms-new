"use client";

import { useRouter } from "next/navigation";
import { useMemo, useState, useTransition } from "react";
import { AlertTriangle, CheckCircle2, Gift, QrCode, Search, XCircle } from "lucide-react";
import type { PickupRow } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Select } from "@/components/ui/select";
import { EmptyState } from "@/components/page-header";
import { handOverPickup, scanPickup } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import { formatDateTime, formatNumber, plural } from "@/lib/family-app";
import { QrScanner, useQrSupport } from "./qr-scanner";

const DAY = 86_400_000;

type Stage =
  | { kind: "idle" }
  | { kind: "camera" }
  | { kind: "loading" }
  | { kind: "found"; row: PickupRow }
  | { kind: "handed"; row: PickupRow }
  | { kind: "unknown"; message: string };

const isOverdue = (r: PickupRow, now: number) => r.pickupDeadline != null && Date.parse(r.pickupDeadline) < now;

const childrenText = (r: PickupRow) =>
  r.children.length === 0
    ? "Rodina už nemá v aplikaci děti"
    : r.children
        .map((c) => [c.nickname, [c.className, c.kindergartenName].filter(Boolean).join(", ")].filter(Boolean).join(" · "))
        .join("; ");

export function PickupView({ pending }: { pending: PickupRow[] }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const support = useQrSupport();
  const [stage, setStage] = useState<Stage>({ kind: "idle" });
  const [manual, setManual] = useState("");
  const [isPending, startTransition] = useTransition();

  function lookUp(token: string) {
    const t = token.trim();
    if (!t) return;
    setStage({ kind: "loading" });
    startTransition(async () => {
      const res = await scanPickup(t);
      if (res.ok && res.row) {
        setManual("");
        setStage({ kind: "found", row: res.row });
      } else if (res.code === "NOT_FOUND" || res.code === "MISSING_TOKEN") {
        setStage({ kind: "unknown", message: res.error ?? "Tenhle QR kód neznáme" });
      } else {
        toast.error(res.error ?? "Načtení selhalo");
        setStage({ kind: "idle" });
      }
    });
  }

  function handOver(row: PickupRow, fromList = false) {
    startTransition(async () => {
      const res = await handOverPickup(row.redemptionId);
      if (res.ok && res.row) {
        navigator.vibrate?.(100);
        setStage({ kind: "handed", row: res.row });
        router.refresh();
        if (fromList) window.scrollTo({ top: 0, behavior: "smooth" });
      } else {
        toast.error(res.error ?? "Předání selhalo");
        // Show the current state (e.g. someone else handed it over meanwhile).
        if (!fromList) router.refresh();
      }
    });
  }

  async function handOverFromList(row: PickupRow) {
    const ok = await confirm({
      title: "Předat bez QR kódu",
      message: `Předat „${row.rewardTitle ?? "odměnu"}"? ${childrenText(row)}. Zkontroluj, že odměnu dáváš správnému dítěti.`,
      confirmLabel: "Předáno",
    });
    if (ok) handOver(row, true);
  }

  return (
    <div className="flex flex-col gap-6">
      {/* --- scan --- */}
      <section className="flex flex-col gap-3 rounded-lg border border-[var(--border)] bg-[var(--background)] p-4">
        {stage.kind === "camera" ? (
          <QrScanner onToken={lookUp} onClose={() => setStage({ kind: "idle" })} />
        ) : stage.kind === "found" || stage.kind === "handed" ? (
          <ScanResult
            stage={stage}
            pending={isPending}
            onHandOver={() => handOver(stage.row)}
            onNext={() => setStage(support === "yes" ? { kind: "camera" } : { kind: "idle" })}
          />
        ) : stage.kind === "unknown" ? (
          <StateCard tone="danger" icon={XCircle} title={stage.message}>
            QR kód musí být z obrazovky Moje odměny v aplikaci Hopík. Ať rodič obrazovku obnoví a zkus to znovu.
            <NextButton onClick={() => setStage(support === "yes" ? { kind: "camera" } : { kind: "idle" })}>
              Skenovat znovu
            </NextButton>
          </StateCard>
        ) : (
          <>
            {support !== "no" && (
              <Button
                size="lg"
                className="h-14 w-full text-base sm:w-auto"
                onClick={() => setStage({ kind: "camera" })}
                disabled={support === "checking" || stage.kind === "loading"}
              >
                <QrCode className="h-6 w-6" /> {stage.kind === "loading" ? "Načítám…" : "Naskenovat QR"}
              </Button>
            )}
            {support === "no" && (
              <p className="rounded-md bg-[var(--warning-bg)] px-3 py-2 text-sm text-[var(--warning-fg)]">
                Tenhle prohlížeč neumí číst QR kódy (třeba Safari na iPhonu). Otevři stránku v Chromu na Androidu,
                nebo dítě najdi v seznamu níže a předej odměnu odtud.
              </p>
            )}
            <details className="text-sm">
              <summary className="cursor-pointer py-2 text-[var(--muted-foreground)]">Vložit kód ručně</summary>
              <form
                className="mt-2 flex gap-2"
                onSubmit={(e) => {
                  e.preventDefault();
                  lookUp(manual);
                }}
              >
                <Input
                  aria-label="Kód z QR"
                  placeholder="Vlož obsah QR kódu"
                  autoComplete="off"
                  autoCapitalize="off"
                  spellCheck={false}
                  className="h-12 font-mono"
                  value={manual}
                  onChange={(e) => setManual(e.target.value)}
                />
                <Button type="submit" className="h-12" disabled={!manual.trim() || isPending}>
                  Najít
                </Button>
              </form>
            </details>
          </>
        )}
      </section>

      <PendingList pending={pending} busy={isPending} onHandOver={handOverFromList} />
    </div>
  );
}

function ScanResult({
  stage,
  pending,
  onHandOver,
  onNext,
}: {
  stage: { kind: "found" | "handed"; row: PickupRow };
  pending: boolean;
  onHandOver: () => void;
  onNext: () => void;
}) {
  const r = stage.row;
  const now = Date.now();
  const card = <RewardCard row={r} />;

  if (stage.kind === "handed") {
    return (
      <StateCard tone="success" icon={CheckCircle2} title="Předáno">
        {card}
        <NextButton onClick={onNext}>Skenovat další</NextButton>
      </StateCard>
    );
  }
  if (r.status === "handed_over") {
    return (
      <StateCard tone="warning" icon={AlertTriangle} title="Tahle odměna už byla předaná">
        {r.handedOverAt && <p>Předáno {formatDateTime(r.handedOverAt)}. Podruhé ji nevydávej.</p>}
        {card}
        <NextButton onClick={onNext}>Skenovat další</NextButton>
      </StateCard>
    );
  }
  if (r.status === "expired" || (r.status === "pending_pickup" && isOverdue(r, now))) {
    return (
      <StateCard tone="danger" icon={XCircle} title="Lhůta na vyzvednutí propadla">
        <p>
          Měla se vyzvednout do {formatDateTime(r.pickupDeadline)}.{" "}
          {r.status === "expired" ? "Body se rodině vrátily." : "Body se rodině vrátí v noci."} Odměnu nevydávej.
        </p>
        {card}
        <NextButton onClick={onNext}>Skenovat další</NextButton>
      </StateCard>
    );
  }
  if (r.status !== "pending_pickup") {
    return (
      <StateCard tone="danger" icon={XCircle} title="Tuhle odměnu nejde vydat">
        <p>{r.rewardType === "code" ? "Je to slevový kód, rodina ho má v aplikaci." : "Výměna byla zrušená."}</p>
        {card}
        <NextButton onClick={onNext}>Skenovat další</NextButton>
      </StateCard>
    );
  }
  return (
    <div className="flex flex-col gap-4">
      {card}
      <Button
        variant="success"
        size="lg"
        className="h-16 w-full text-lg"
        onClick={onHandOver}
        disabled={pending}
      >
        <CheckCircle2 className="h-6 w-6" /> {pending ? "Ukládám…" : "Předáno"}
      </Button>
      <Button variant="outline" size="lg" className="w-full" onClick={onNext} disabled={pending}>
        Zrušit
      </Button>
    </div>
  );
}

function RewardCard({ row: r }: { row: PickupRow }) {
  return (
    <div className="flex gap-3 text-left">
      {r.rewardImageUrl ? (
        // eslint-disable-next-line @next/next/no-img-element
        <img src={r.rewardImageUrl} alt="" className="h-20 w-20 shrink-0 rounded-md object-cover" />
      ) : (
        <div className="flex h-20 w-20 shrink-0 items-center justify-center rounded-md bg-[var(--muted)]">
          <Gift className="h-8 w-8 text-[var(--muted-foreground)]" />
        </div>
      )}
      <div className="min-w-0 flex-1">
        <p className="text-lg font-semibold leading-tight">{r.rewardTitle ?? "Smazaná odměna"}</p>
        <ul className="mt-1 space-y-0.5">
          {r.children.length === 0 ? (
            <li className="text-sm text-[var(--muted-foreground)]">Rodina už nemá v aplikaci děti</li>
          ) : (
            r.children.map((c, i) => (
              <li key={i} className="text-base">
                <span className="font-medium">{c.nickname}</span>
                {(c.className || c.kindergartenName) && (
                  <span className="text-[var(--muted-foreground)]">
                    {" "}
                    · {[c.className, c.kindergartenName].filter(Boolean).join(", ")}
                  </span>
                )}
              </li>
            ))
          )}
        </ul>
        {r.status === "pending_pickup" && r.pickupDeadline && (
          <p className="mt-1 text-sm text-[var(--muted-foreground)]">Vyzvednout do {formatDateTime(r.pickupDeadline)}</p>
        )}
        {r.parentEmails && r.parentEmails.length > 0 && (
          <p className="mt-1 break-all text-sm text-[var(--muted-foreground)]">{r.parentEmails.join(", ")}</p>
        )}
      </div>
    </div>
  );
}

const TONES = {
  success: "border-[var(--success-border)] bg-[var(--success-bg)] text-[var(--success-fg)]",
  warning: "border-[var(--warning-border)] bg-[var(--warning-bg)] text-[var(--warning-fg)]",
  danger: "border-[var(--destructive)] text-[var(--destructive)]",
} as const;

function StateCard({
  tone,
  icon: Icon,
  title,
  children,
}: {
  tone: keyof typeof TONES;
  icon: React.ComponentType<{ className?: string }>;
  title: string;
  children: React.ReactNode;
}) {
  return (
    <div className="flex flex-col gap-3" role="status">
      <div className={`flex items-center gap-2 rounded-md border px-3 py-3 text-base font-semibold ${TONES[tone]}`}>
        <Icon className="h-6 w-6 shrink-0" />
        {title}
      </div>
      <div className="flex flex-col gap-3 text-sm">{children}</div>
    </div>
  );
}

function NextButton({ onClick, children }: { onClick: () => void; children: React.ReactNode }) {
  return (
    <Button size="lg" className="h-14 w-full text-base sm:w-auto" onClick={onClick}>
      <QrCode className="h-5 w-5" /> {children}
    </Button>
  );
}

// --- pending list ---

function PendingList({
  pending,
  busy,
  onHandOver,
}: {
  pending: PickupRow[];
  busy: boolean;
  onHandOver: (row: PickupRow) => void;
}) {
  const [kindergarten, setKindergarten] = useState("");
  const [q, setQ] = useState("");
  const now = Date.now();

  // The API row has kindergarten names only; filter on them (trainers can't list kindergartens).
  const kindergartens = useMemo(
    () =>
      [...new Set(pending.flatMap((r) => r.children.map((c) => c.kindergartenName).filter((n): n is string => !!n)))].sort(
        (a, b) => a.localeCompare(b, "cs"),
      ),
    [pending],
  );
  const needle = q.trim().toLocaleLowerCase("cs");
  const rows = pending
    .filter((r) => !kindergarten || r.children.some((c) => c.kindergartenName === kindergarten))
    .filter(
      (r) =>
        !needle ||
        r.children.some((c) => c.nickname.toLocaleLowerCase("cs").includes(needle)) ||
        (r.rewardTitle ?? "").toLocaleLowerCase("cs").includes(needle),
    )
    // Soonest deadline first: that's who needs the reward now.
    .sort((a, b) => (a.pickupDeadline ?? "").localeCompare(b.pickupDeadline ?? ""));

  return (
    <section className="flex flex-col gap-3">
      <h2 className="text-lg font-semibold">
        Čeká na vyzvednutí{" "}
        <span className="text-sm font-normal text-[var(--muted-foreground)]">
          {formatNumber(pending.length)} {plural(pending.length, "odměna", "odměny", "odměn")}
        </span>
      </h2>
      {pending.length > 0 && (
        <div className="flex flex-col gap-2 sm:flex-row">
          {kindergartens.length > 1 && (
            <div className="sm:w-64">
              <Select
                aria-label="Školka"
                className="h-12 sm:h-10"
                value={kindergarten}
                onChange={(e) => setKindergarten(e.target.value)}
              >
                <option value="">Všechny školky</option>
                {kindergartens.map((k) => (
                  <option key={k} value={k}>
                    {k}
                  </option>
                ))}
              </Select>
            </div>
          )}
          <div className="relative sm:w-64">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--muted-foreground)]" />
            <Input
              type="search"
              aria-label="Hledat dítě nebo odměnu"
              placeholder="Přezdívka dítěte nebo odměna"
              className="h-12 pl-9 sm:h-10"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
        </div>
      )}

      {rows.length === 0 ? (
        <EmptyState
          icon={Gift}
          message={pending.length === 0 ? "Nikdo teď na odměnu nečeká." : "Nic neodpovídá filtru."}
        />
      ) : (
        <ul className="flex flex-col gap-2">
          {rows.map((r) => {
            const overdue = isOverdue(r, now);
            const soon = !overdue && r.pickupDeadline != null && Date.parse(r.pickupDeadline) - now < 2 * DAY;
            return (
              <li
                key={r.redemptionId}
                className={`flex flex-col gap-3 rounded-lg border bg-[var(--background)] p-3 sm:flex-row sm:items-center ${
                  overdue ? "border-[var(--destructive)]" : "border-[var(--border)]"
                }`}
              >
                <div className="min-w-0 flex-1">
                  <RewardCard row={{ ...r, pickupDeadline: null }} />
                </div>
                <div className="flex items-center justify-between gap-3 sm:flex-col sm:items-end">
                  {overdue ? (
                    <Badge variant="danger">Propadlo {formatDateTime(r.pickupDeadline)}</Badge>
                  ) : r.pickupDeadline ? (
                    <Badge variant={soon ? "warning" : "default"}>Do {formatDateTime(r.pickupDeadline)}</Badge>
                  ) : (
                    <span />
                  )}
                  {!overdue && (
                    <Button
                      variant="outline"
                      className="h-11 px-5"
                      onClick={() => onHandOver(r)}
                      disabled={busy}
                    >
                      Předat
                    </Button>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
