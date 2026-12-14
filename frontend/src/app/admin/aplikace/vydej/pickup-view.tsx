"use client";

import { useRouter } from "next/navigation";
import { useRef, useState, useTransition } from "react";
import { AlertTriangle, CheckCircle2, Gift, QrCode, Search, XCircle } from "lucide-react";
import type { PickupRow } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Select } from "@/components/ui/select";
import { EmptyState } from "@/components/page-header";
import { handOverPickup, scanPickup } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { formatDateTime, formatNumber, plural } from "@/lib/family-app";
import { QrScanner } from "./qr-scanner";

const DAY = 86_400_000;
const BASE = "/admin/aplikace/vydej";

// Pickup code: 8 characters from this alphabet (no I, L, O, 0, 1), shown as XXXX-XXXX.
const CODE_ALPHABET = /^[ABCDEFGHJKMNPQRSTUVWXYZ2-9]*$/;
const CODE_LENGTH = 8;

type Stage =
  | { kind: "idle" }
  | { kind: "camera" }
  | { kind: "found"; row: PickupRow }
  | { kind: "handed"; row: PickupRow }
  | { kind: "failed"; title: string; hint: string };

const isOverdue = (r: PickupRow, now: number) => r.pickupDeadline != null && Date.parse(r.pickupDeadline) < now;

/** Uppercase, keep letters/digits, max 8, dash after the 4th: "ab cd23x" → "ABCD-23X". */
function formatCode(raw: string): string {
  const s = raw.toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, CODE_LENGTH);
  return s.length > 4 ? `${s.slice(0, 4)}-${s.slice(4)}` : s;
}

export function PickupView({
  pending,
  total,
  limit,
  maxLimit,
  step,
  kindergartenId,
  kindergartens,
}: {
  pending: PickupRow[];
  total: number;
  limit: number;
  maxLimit: number;
  step: number;
  kindergartenId: string;
  kindergartens: { id: string; name: string }[];
}) {
  const router = useRouter();
  const toast = useToast();
  const [stage, setStage] = useState<Stage>({ kind: "idle" });
  const [code, setCode] = useState("");
  const lastLookup = useRef("");
  const codeInput = useRef<HTMLInputElement>(null);
  const [isPending, startTransition] = useTransition();

  const rawCode = code.replace("-", "");
  const badChars = !CODE_ALPHABET.test(rawCode);

  function lookUp(input: { token: string } | { code: string }) {
    startTransition(async () => {
      const res = await scanPickup(input);
      if (res.ok && res.row) {
        setCode("");
        lastLookup.current = "";
        setStage({ kind: "found", row: res.row });
      } else if (res.code === "NOT_FOUND" || res.code === "MISSING_TOKEN") {
        setStage({
          kind: "failed",
          title: "token" in input ? "Tenhle QR kód neznáme" : "Tenhle kód neznáme",
          hint:
            "token" in input
              ? "QR kód musí být z obrazovky Moje odměny v aplikaci Hopík. Ať rodič obrazovku obnoví a zkus to znovu."
              : "Zkontroluj ho s rodičem, kód je v aplikaci pod QR kódem na obrazovce Moje odměny.",
        });
      } else if (res.code === "RATE_LIMITED") {
        setStage({ kind: "failed", title: "Moc pokusů za sebou", hint: res.error ?? "Zkus to prosím za minutu." });
      } else {
        toast.error(res.error ?? "Načtení selhalo");
      }
    });
  }

  function onCodeChange(value: string) {
    const next = formatCode(value);
    setCode(next);
    const raw = next.replace("-", "");
    // Submit on the 8th character, once per distinct code.
    if (raw.length === CODE_LENGTH && CODE_ALPHABET.test(raw) && raw !== lastLookup.current) {
      lastLookup.current = raw;
      codeInput.current?.blur();
      lookUp({ code: next });
    }
    if (raw.length < CODE_LENGTH) lastLookup.current = "";
  }

  function handOver(row: PickupRow) {
    startTransition(async () => {
      const res = await handOverPickup(row.redemptionId);
      if (res.ok && res.row) {
        navigator.vibrate?.(100);
        setStage({ kind: "handed", row: res.row });
      } else {
        toast.error(res.error ?? "Předání selhalo");
      }
      router.refresh();
    });
  }

  const reset = () => setStage({ kind: "idle" });

  return (
    <div className="flex flex-col gap-6">
      {/* --- scan / code --- */}
      <section className="flex flex-col gap-4 rounded-lg border border-[var(--border)] bg-[var(--background)] p-4">
        {stage.kind === "camera" ? (
          <QrScanner onToken={(token) => lookUp({ token: token })} onClose={reset} />
        ) : stage.kind === "found" || stage.kind === "handed" ? (
          <ScanResult stage={stage} pending={isPending} onHandOver={() => handOver(stage.row)} onNext={reset} />
        ) : stage.kind === "failed" ? (
          <StateCard tone="danger" icon={XCircle} title={stage.title}>
            <p>{stage.hint}</p>
            <NextButton onClick={reset}>Zkusit znovu</NextButton>
          </StateCard>
        ) : (
          <>
            <Button
              size="lg"
              className="h-14 w-full text-base sm:w-auto"
              onClick={() => setStage({ kind: "camera" })}
              disabled={isPending}
            >
              <QrCode className="h-6 w-6" /> Naskenovat QR
            </Button>
            <form
              className="flex flex-col gap-1.5"
              onSubmit={(e) => {
                e.preventDefault();
                if (rawCode.length === CODE_LENGTH && !badChars) lookUp({ code });
              }}
            >
              <Label htmlFor="pickup-code">nebo opiš kód pod QR kódem</Label>
              <div className="flex gap-2">
                <Input
                  ref={codeInput}
                  id="pickup-code"
                  value={code}
                  onChange={(e) => onCodeChange(e.target.value)}
                  placeholder="XXXX-XXXX"
                  inputMode="text"
                  autoCapitalize="characters"
                  autoCorrect="off"
                  autoComplete="off"
                  spellCheck={false}
                  enterKeyHint="search"
                  maxLength={CODE_LENGTH + 1}
                  aria-invalid={badChars}
                  className="h-16 text-center font-mono text-2xl tracking-[0.2em] sm:max-w-xs"
                  disabled={isPending}
                />
                <Button
                  type="submit"
                  className="h-16 px-5"
                  disabled={isPending || rawCode.length !== CODE_LENGTH || badChars}
                >
                  {isPending ? "Hledám…" : "Najít"}
                </Button>
              </div>
              {badChars ? (
                <p className="text-sm text-[var(--destructive)]">
                  V kódu nejsou písmena I, L, O ani číslice 0 a 1. Zkontroluj ho s rodičem.
                </p>
              ) : (
                <p className="text-xs text-[var(--muted-foreground)]">8 znaků, pomlčku doplním sám.</p>
              )}
            </form>
          </>
        )}
      </section>

      <PendingList
        pending={pending}
        total={total}
        limit={limit}
        maxLimit={maxLimit}
        step={step}
        kindergartenId={kindergartenId}
        kindergartens={kindergartens}
      />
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
  const card = <RewardCard row={r} />;

  if (stage.kind === "handed") {
    return (
      <StateCard tone="success" icon={CheckCircle2} title="Předáno">
        {card}
        <NextButton onClick={onNext}>Další odměna</NextButton>
      </StateCard>
    );
  }
  if (r.status === "handed_over") {
    return (
      <StateCard tone="warning" icon={AlertTriangle} title="Tahle odměna už byla předaná">
        {r.handedOverAt && <p>Předáno {formatDateTime(r.handedOverAt)}. Podruhé ji nevydávej.</p>}
        {card}
        <NextButton onClick={onNext}>Další odměna</NextButton>
      </StateCard>
    );
  }
  if (r.status === "expired" || (r.status === "pending_pickup" && isOverdue(r, Date.now()))) {
    return (
      <StateCard tone="danger" icon={XCircle} title="Lhůta na vyzvednutí propadla">
        <p>
          Měla se vyzvednout do {formatDateTime(r.pickupDeadline)}.{" "}
          {r.status === "expired" ? "Body se rodině vrátily." : "Body se rodině vrátí v noci."} Odměnu nevydávej.
        </p>
        {card}
        <NextButton onClick={onNext}>Další odměna</NextButton>
      </StateCard>
    );
  }
  if (r.status !== "pending_pickup") {
    return (
      <StateCard tone="danger" icon={XCircle} title="Tuhle odměnu nejde vydat">
        <p>{r.rewardType === "code" ? "Je to slevový kód, rodina ho má v aplikaci." : "Výměna byla zrušená."}</p>
        {card}
        <NextButton onClick={onNext}>Další odměna</NextButton>
      </StateCard>
    );
  }
  return (
    <div className="flex flex-col gap-4">
      {card}
      <Button variant="success" size="lg" className="h-16 w-full text-lg" onClick={onHandOver} disabled={pending}>
        <CheckCircle2 className="h-6 w-6" /> {pending ? "Ukládám…" : "Předáno"}
      </Button>
      <Button variant="outline" size="lg" className="w-full" onClick={onNext} disabled={pending}>
        Zrušit
      </Button>
    </div>
  );
}

function RewardCard({ row: r, showDeadline = true }: { row: PickupRow; showDeadline?: boolean }) {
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
        {showDeadline && r.status === "pending_pickup" && r.pickupDeadline && (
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
      {children}
    </Button>
  );
}

// --- pending list ---

function PendingList({
  pending,
  total,
  limit,
  maxLimit,
  step,
  kindergartenId,
  kindergartens,
}: {
  pending: PickupRow[];
  total: number;
  limit: number;
  maxLimit: number;
  step: number;
  kindergartenId: string;
  kindergartens: { id: string; name: string }[];
}) {
  const router = useRouter();
  const [q, setQ] = useState("");
  const [loading, startTransition] = useTransition();
  const now = Date.now();

  const go = (params: { skolka?: string; pocet?: number }) => {
    const p = new URLSearchParams();
    if (params.skolka) p.set("skolka", params.skolka);
    if (params.pocet && params.pocet > step) p.set("pocet", String(params.pocet));
    const qs = p.toString();
    startTransition(() => router.replace(qs ? `${BASE}?${qs}` : BASE, { scroll: false }));
  };

  const needle = q.trim().toLocaleLowerCase("cs");
  const rows = pending
    .filter(
      (r) =>
        !needle ||
        r.children.some((c) => c.nickname.toLocaleLowerCase("cs").includes(needle)) ||
        (r.rewardTitle ?? "").toLocaleLowerCase("cs").includes(needle),
    )
    // Soonest deadline first: that's who needs the reward now.
    .sort((a, b) => (a.pickupDeadline ?? "").localeCompare(b.pickupDeadline ?? ""));
  const canLoadMore = pending.length < total && limit < maxLimit;

  return (
    <section className="flex flex-col gap-3">
      <h2 className="text-lg font-semibold">
        Čeká na vyzvednutí{" "}
        <span className="text-sm font-normal text-[var(--muted-foreground)]">
          {formatNumber(total)} {plural(total, "odměna", "odměny", "odměn")}
        </span>
      </h2>
      <div className="flex flex-col gap-2 sm:flex-row">
        {kindergartens.length > 0 && (
          <div className="sm:w-64">
            <Select
              aria-label="Školka"
              className="h-12 sm:h-10"
              value={kindergartenId}
              onChange={(e) => go({ skolka: e.target.value })}
              disabled={loading}
            >
              <option value="">Všechny školky</option>
              {kindergartens.map((k) => (
                <option key={k.id} value={k.id}>
                  {k.name}
                </option>
              ))}
            </Select>
          </div>
        )}
        {pending.length > 0 && (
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
        )}
      </div>

      {rows.length === 0 ? (
        <EmptyState
          icon={Gift}
          message={
            pending.length > 0
              ? "Nic neodpovídá hledání."
              : kindergartenId
                ? "V téhle školce nikdo na odměnu nečeká."
                : "Nikdo teď na odměnu nečeká."
          }
        />
      ) : (
        <ul className="flex flex-col gap-2">
          {rows.map((r) => {
            const overdue = isOverdue(r, now);
            const soon = !overdue && r.pickupDeadline != null && Date.parse(r.pickupDeadline) - now < 2 * DAY;
            return (
              <li
                key={r.redemptionId}
                className={`flex flex-col gap-2 rounded-lg border bg-[var(--background)] p-3 sm:flex-row sm:items-center ${
                  overdue ? "border-[var(--destructive)]" : "border-[var(--border)]"
                }`}
              >
                <div className="min-w-0 flex-1">
                  <RewardCard row={r} showDeadline={false} />
                </div>
                {overdue ? (
                  <Badge variant="danger" className="self-start sm:self-center">
                    Propadlo {formatDateTime(r.pickupDeadline)}
                  </Badge>
                ) : r.pickupDeadline ? (
                  <Badge variant={soon ? "warning" : "default"} className="self-start sm:self-center">
                    Do {formatDateTime(r.pickupDeadline)}
                  </Badge>
                ) : null}
              </li>
            );
          })}
        </ul>
      )}

      {needle && pending.length < total && (
        <p className="text-xs text-[var(--muted-foreground)]">Hledám jen v načtených odměnách.</p>
      )}
      {canLoadMore ? (
        <Button
          variant="outline"
          size="lg"
          className="w-full sm:w-auto"
          onClick={() => go({ skolka: kindergartenId, pocet: Math.min(maxLimit, limit + step) })}
          disabled={loading}
        >
          {loading ? "Načítám…" : `Načíst další (zobrazeno ${pending.length} z ${total})`}
        </Button>
      ) : (
        pending.length < total && (
          <p className="text-sm text-[var(--muted-foreground)]">
            Zobrazeno prvních {pending.length} z {total}. Zbytek najdeš po výběru školky.
          </p>
        )
      )}
    </section>
  );
}
