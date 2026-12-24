"use client";

import { useRouter } from "next/navigation";
import { useRef, useState, useTransition } from "react";
import { FileUp, Gift, KeyRound, Pencil, Plus, Trash2 } from "lucide-react";
import type {
  AdminReward,
  AdminRewardInput,
  AdminSponsor,
  CodesImportResult,
  RewardStatus,
  RewardType,
} from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Select } from "@/components/ui/select";
import { IconAction } from "@/components/ui/icon-action";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { EmptyState } from "@/components/page-header";
import { MediaUpload } from "@/components/media-upload";
import { deleteReward, saveReward } from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import {
  REWARD_TYPE_LABELS,
  availableUntilFromDay,
  formatDay,
  formatNumber,
  lastAvailableDay,
  plural,
  pointsLabel,
} from "@/lib/family-app";
import { Textarea } from "@/components/ui/textarea";

// Mirrors AdminRewardService limits; the backend stays the source of truth.
const MAX_PRICE = 1_000_000;
const MAX_STOCK = 1_000_000;
const MAX_PICKUP_DAYS = 365;
const DEFAULT_PICKUP_DAYS = 14; // app.family.pickup-days

const TABS: { status: RewardStatus; label: string }[] = [
  { status: "published", label: "Zveřejněné" },
  { status: "draft", label: "Koncepty" },
  { status: "archived", label: "Archiv" },
];

const STATUS_LABELS: Record<RewardStatus, string> = {
  draft: "Koncept (v aplikaci není)",
  published: "Zveřejněná",
  archived: "Archivovaná (v aplikaci není)",
};

const EMPTY_MESSAGES: Record<RewardStatus, string> = {
  published: "Žádná zveřejněná odměna. Rodiny teď nemají za co body měnit.",
  draft: "Žádné koncepty. Novou odměnu přidáš tlačítkem Nová odměna.",
  archived: "Archiv je prázdný.",
};

export function RewardsManager({ rewards, sponsors }: { rewards: AdminReward[]; sponsors: AdminSponsor[] }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [tab, setTab] = useState<RewardStatus>(() =>
    rewards.some((r) => r.status === "published") || !rewards.some((r) => r.status === "draft")
      ? "published"
      : "draft",
  );
  const [form, setForm] = useState<FormState | null>(null);
  const [codesFor, setCodesFor] = useState<AdminReward | null>(null);
  const [isPending, startTransition] = useTransition();
  const sponsorNames = new Map(sponsors.map((s) => [s.id, s.name]));
  const now = Date.now();

  const count = (s: RewardStatus) => rewards.filter((r) => r.status === s).length;
  const rows = rewards.filter((r) => r.status === tab);

  async function remove(r: AdminReward) {
    const ok = await confirm({
      message:
        `Smazat odměnu „${r.title}"?` + (r.type === "code" && r.freeCodes > 0 ? " Smažou se i nahrané kódy." : ""),
      danger: true,
      confirmLabel: "Smazat",
    });
    if (!ok) return;
    startTransition(async () => {
      const res = await deleteReward(r.id);
      if (!res.ok) toast.error(res.error ?? "Smazání selhalo");
      else toast.success("Odměna smazána");
      router.refresh();
    });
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
          <Plus className="h-4 w-4" /> Nová odměna
        </Button>
      </div>

      {rows.length === 0 ? (
        <EmptyState icon={Gift} message={EMPTY_MESSAGES[tab]} />
      ) : (
        <div className="rounded-lg border border-[var(--border)] bg-[var(--background)]">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Odměna</TableHead>
                <TableHead className="text-right">Cena</TableHead>
                <TableHead>Sklad</TableHead>
                <TableHead className="text-right">Vyměněno</TableHead>
                <TableHead>Dostupnost</TableHead>
                <TableHead></TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map((r) => (
                <TableRow key={r.id}>
                  <TableCell>
                    <div className="flex items-center gap-3">
                      {r.imageUrl ? (
                        // eslint-disable-next-line @next/next/no-img-element
                        <img src={r.imageUrl} alt="" className="h-10 w-10 shrink-0 rounded object-cover" />
                      ) : (
                        <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded bg-[var(--muted)]">
                          <Gift className="h-4 w-4 text-[var(--muted-foreground)]" />
                        </div>
                      )}
                      <div>
                        <div className="font-medium">{r.title}</div>
                        <div className="text-xs text-[var(--muted-foreground)]">
                          {[REWARD_TYPE_LABELS[r.type], r.sponsorId && sponsorNames.get(r.sponsorId)]
                            .filter(Boolean)
                            .join(" · ")}
                        </div>
                      </div>
                    </div>
                  </TableCell>
                  <TableCell className="whitespace-nowrap text-right text-sm">{pointsLabel(r.pricePoints)}</TableCell>
                  <TableCell className="whitespace-nowrap text-sm">
                    <div>{r.stockLeft == null ? "Neomezeně" : `${formatNumber(r.stockLeft)} ks`}</div>
                    {r.type === "code" && (
                      <div className="text-xs text-[var(--muted-foreground)]">
                        Kódy: {formatNumber(r.freeCodes)} volných, {formatNumber(r.usedCodes)} vydaných
                      </div>
                    )}
                  </TableCell>
                  <TableCell className="text-right text-sm">{formatNumber(r.redemptions)}</TableCell>
                  <TableCell className="text-sm">
                    <Availability reward={r} now={now} />
                  </TableCell>
                  <TableCell className="text-right">
                    <div className="flex justify-end gap-1">
                      {r.type === "code" && (
                        <IconAction label="Nahrát kódy" icon={KeyRound} onClick={() => setCodesFor(r)} />
                      )}
                      <IconAction label="Upravit" icon={Pencil} onClick={() => setForm(toForm(r))} />
                      {r.redemptions === 0 && (
                        <IconAction
                          label="Smazat"
                          icon={Trash2}
                          onClick={() => remove(r)}
                          className="text-[var(--destructive)]"
                          disabled={isPending}
                        />
                      )}
                    </div>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
      )}

      {form && (
        <RewardDialog
          initial={form}
          sponsors={sponsors}
          onClose={() => setForm(null)}
          onSaved={(status) => {
            setForm(null);
            setTab(status);
            router.refresh();
          }}
        />
      )}
      {codesFor && (
        <CodesDialog
          reward={codesFor}
          onClose={() => {
            setCodesFor(null);
            router.refresh();
          }}
        />
      )}
    </div>
  );
}

/** Whether a family can redeem it right now, and if not, why. */
function Availability({ reward: r, now }: { reward: AdminReward; now: number }) {
  const ended = r.availableUntil != null && now >= Date.parse(r.availableUntil);
  const until = r.availableUntil ? formatDay(lastAvailableDay(r.availableUntil)) : null;
  const problem = ended
    ? `Skončila ${until}`
    : r.stockLeft === 0
      ? "Vyprodáno"
      : r.type === "code" && r.freeCodes === 0
        ? "Došly kódy"
        : null;

  return (
    <div className="flex flex-col items-start gap-1">
      {problem ? (
        <Badge variant={r.status === "published" ? "warning" : "default"}>{problem}</Badge>
      ) : (
        <span className="whitespace-nowrap">{until ? `Do ${until}` : "Bez omezení"}</span>
      )}
      {r.type === "physical" && (
        <span className="whitespace-nowrap text-xs text-[var(--muted-foreground)]">
          Vyzvednout do {r.pickupDays ?? DEFAULT_PICKUP_DAYS} dní
        </span>
      )}
    </div>
  );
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
  /** Type can't change once someone redeemed it. */
  typeLocked: boolean;
  freeCodes: number;
  type: RewardType;
  title: string;
  description: string;
  image: { id: string; url: string } | null;
  price: string;
  sponsorId: string;
  stock: string; // empty = unlimited
  until: string; // last day, YYYY-MM-DD; empty = no limit
  pickupDays: string; // empty = default
  status: RewardStatus;
}

function emptyForm(): FormState {
  return {
    id: null,
    typeLocked: false,
    freeCodes: 0,
    type: "physical",
    title: "",
    description: "",
    image: null,
    price: "",
    sponsorId: "",
    stock: "",
    until: "",
    pickupDays: "",
    status: "draft",
  };
}

function toForm(r: AdminReward): FormState {
  return {
    id: r.id,
    typeLocked: r.redemptions > 0,
    freeCodes: r.freeCodes,
    type: r.type,
    title: r.title,
    description: r.description ?? "",
    image: r.imageMediaId && r.imageUrl ? { id: r.imageMediaId, url: r.imageUrl } : null,
    price: String(r.pricePoints),
    sponsorId: r.sponsorId ?? "",
    stock: r.stockLeft == null ? "" : String(r.stockLeft),
    until: r.availableUntil ? lastAvailableDay(r.availableUntil) : "",
    pickupDays: r.pickupDays == null ? "" : String(r.pickupDays),
    status: r.status,
  };
}

/** Whole number in [min, max], or null. */
function parseInt0(s: string, min: number, max: number): number | null {
  const n = Number(s.trim());
  return s.trim() !== "" && Number.isInteger(n) && n >= min && n <= max ? n : null;
}

function validate(f: FormState): { error: string } | { body: AdminRewardInput } {
  const title = f.title.trim();
  if (!title) return { error: "Vyplň název odměny" };
  if (title.length > 200) return { error: "Název může mít nejvýš 200 znaků" };
  if (f.description.trim().length > 2000) return { error: "Popis může mít nejvýš 2000 znaků" };
  const price = parseInt0(f.price, 1, MAX_PRICE);
  if (price == null) return { error: "Cena musí být 1 až 1 000 000 bodů" };
  let stock: number | null = null;
  if (f.stock.trim()) {
    stock = parseInt0(f.stock, 0, MAX_STOCK);
    if (stock == null) return { error: "Sklad musí být 0 až 1 000 000, nebo prázdný pro neomezeně" };
  }
  let pickupDays: number | null = null;
  if (f.type === "physical" && f.pickupDays.trim()) {
    pickupDays = parseInt0(f.pickupDays, 1, MAX_PICKUP_DAYS);
    if (pickupDays == null) return { error: `Lhůta na vyzvednutí musí být 1 až ${MAX_PICKUP_DAYS} dní` };
  }
  return {
    body: {
      type: f.type,
      title,
      description: f.description.trim(),
      imageMediaId: f.image?.id ?? null,
      pricePoints: price,
      sponsorId: f.sponsorId || null,
      stockLeft: stock,
      availableUntil: f.until ? availableUntilFromDay(f.until) : null,
      pickupDays,
      status: f.status,
    },
  };
}

function RewardDialog({
  initial,
  sponsors,
  onClose,
  onSaved,
}: {
  initial: FormState;
  sponsors: AdminSponsor[];
  onClose: () => void;
  onSaved: (status: RewardStatus) => void;
}) {
  const toast = useToast();
  const [f, setF] = useState(initial);
  const [error, setError] = useState<string | null>(null);
  const [isPending, startTransition] = useTransition();
  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setF((s) => ({ ...s, [key]: value }));

  function submit() {
    setError(null);
    const result = validate(f);
    if ("error" in result) {
      setError(result.error);
      return;
    }
    startTransition(async () => {
      const res = await saveReward(f.id, result.body);
      if (!res.ok) {
        setError(res.error ?? "Uložení selhalo");
        return;
      }
      toast.success(f.id ? "Odměna uložena" : "Odměna přidána");
      onSaved(result.body.status);
    });
  }

  const codeWithoutCodes = f.type === "code" && f.status === "published" && f.freeCodes === 0;

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="max-h-[90vh] max-w-xl overflow-auto">
        <DialogHeader>
          <DialogTitle>{f.id ? "Upravit odměnu" : "Nová odměna"}</DialogTitle>
        </DialogHeader>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <fieldset disabled={isPending} className="grid gap-4">
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="rw-type">Typ</Label>
                <Select
                  id="rw-type"
                  value={f.type}
                  onChange={(e) => set("type", e.target.value as RewardType)}
                  disabled={f.typeLocked}
                >
                  <option value="physical">Věcná odměna (předá se ve školce)</option>
                  <option value="code">Slevový kód (appka ho ukáže hned)</option>
                </Select>
                {f.typeLocked && (
                  <p className="text-xs text-[var(--muted-foreground)]">Už ji někdo vyměnil, typ nejde změnit.</p>
                )}
              </div>
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="rw-status">Stav</Label>
                <Select id="rw-status" value={f.status} onChange={(e) => set("status", e.target.value as RewardStatus)}>
                  {(["draft", "published", "archived"] as const).map((s) => (
                    <option key={s} value={s}>
                      {STATUS_LABELS[s]}
                    </option>
                  ))}
                </Select>
              </div>
            </div>

            <div className="flex flex-col gap-1.5">
              <Label htmlFor="rw-title">Název</Label>
              <Input
                id="rw-title"
                maxLength={200}
                placeholder="Např. Švihadlo Hopík"
                value={f.title}
                onChange={(e) => set("title", e.target.value)}
              />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="rw-desc">Popis</Label>
              <Textarea
                id="rw-desc"
                className="min-h-20 rounded-md border border-[var(--border)] bg-transparent px-3 py-2 text-sm disabled:opacity-50"
                maxLength={2000}
                placeholder={
                  f.type === "code"
                    ? "Na co sleva platí, kde se uplatní a do kdy."
                    : "Co dítě dostane. Předává se ve školce na tréninku."
                }
                value={f.description}
                onChange={(e) => set("description", e.target.value)}
              />
            </div>
            <div className="flex flex-col gap-1.5">
              <Label>Obrázek</Label>
              <MediaUpload
                url={f.image?.url ?? null}
                onChange={(image) => set("image", image)}
                label="Nahrát obrázek"
                disabled={isPending}
              />
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="rw-price">Cena v bodech</Label>
                <Input
                  id="rw-price"
                  type="number"
                  inputMode="numeric"
                  min={1}
                  max={MAX_PRICE}
                  placeholder="Např. 200"
                  value={f.price}
                  onChange={(e) => set("price", e.target.value)}
                />
              </div>
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="rw-sponsor">Sponzor</Label>
                <Select id="rw-sponsor" value={f.sponsorId} onChange={(e) => set("sponsorId", e.target.value)}>
                  <option value="">Bez sponzora</option>
                  {sponsors.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name}
                    </option>
                  ))}
                </Select>
              </div>
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="rw-stock">Sklad (ks)</Label>
                <Input
                  id="rw-stock"
                  type="number"
                  inputMode="numeric"
                  min={0}
                  max={MAX_STOCK}
                  placeholder="Neomezeně"
                  value={f.stock}
                  onChange={(e) => set("stock", e.target.value)}
                />
                <p className="text-xs text-[var(--muted-foreground)]">
                  {f.type === "code"
                    ? "Prázdné = omezí jen počet nahraných kódů."
                    : "Prázdné = neomezeně. Každá výměna ubere 1 ks."}
                </p>
              </div>
              <div className="flex flex-col gap-1.5">
                <Label htmlFor="rw-until">Vyměnit jde do</Label>
                <Input id="rw-until" type="date" value={f.until} onChange={(e) => set("until", e.target.value)} />
                <p className="text-xs text-[var(--muted-foreground)]">
                  Včetně tohoto dne. Prázdné = bez omezení.
                </p>
              </div>
              {f.type === "physical" && (
                <div className="flex flex-col gap-1.5">
                  <Label htmlFor="rw-pickup">Lhůta na vyzvednutí (dny)</Label>
                  <Input
                    id="rw-pickup"
                    type="number"
                    inputMode="numeric"
                    min={1}
                    max={MAX_PICKUP_DAYS}
                    placeholder={String(DEFAULT_PICKUP_DAYS)}
                    value={f.pickupDays}
                    onChange={(e) => set("pickupDays", e.target.value)}
                  />
                  <p className="text-xs text-[var(--muted-foreground)]">
                    Když si ji rodina do té doby nevyzvedne, body se jí vrátí. Prázdné = {DEFAULT_PICKUP_DAYS} dní.
                  </p>
                </div>
              )}
            </div>

            {codeWithoutCodes && (
              <p className="rounded-md bg-[var(--warning-bg)] px-3 py-2 text-sm text-[var(--warning-fg)]">
                {f.id
                  ? "Odměna nemá žádné volné kódy, dokud je nenahraješ, nikdo ji nevymění."
                  : "Kódy nahraješ po uložení (ikona klíče v seznamu). Do té doby ji nikdo nevymění."}
              </p>
            )}
          </fieldset>

          {error && <p className="mt-4 text-sm text-[var(--destructive)]">{error}</p>}
          <div className="mt-4 flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={isPending}>
              Zrušit
            </Button>
            <Button type="submit" disabled={isPending}>
              {isPending ? "Ukládám…" : "Uložit"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}

// --- code import ---

function CodesDialog({ reward, onClose }: { reward: AdminReward; onClose: () => void }) {
  const [mode, setMode] = useState<"file" | "paste">("file");
  const [file, setFile] = useState<File | null>(null);
  const [text, setText] = useState("");
  const [result, setResult] = useState<CodesImportResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);

  const ready = mode === "file" ? file !== null : text.trim() !== "";

  async function submit() {
    setError(null);
    setResult(null);
    const fd = new FormData();
    // Pasted codes go through the same CSV parsing on the server.
    fd.append("file", mode === "file" && file ? file : new File([text], "kody.csv", { type: "text/csv" }));
    setUploading(true);
    try {
      const res = await fetch(`/api/family-app/rewards/${reward.id}/codes`, { method: "POST", body: fd });
      const data = await res.json().catch(() => null);
      if (!res.ok) {
        setError(data?.error ?? "Nahrání kódů selhalo");
        return;
      }
      setResult(data as CodesImportResult);
      setFile(null);
      setText("");
      if (fileInput.current) fileInput.current.value = "";
    } catch {
      setError("Nahrání kódů selhalo");
    } finally {
      setUploading(false);
    }
  }

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Kódy: {reward.title}</DialogTitle>
          <DialogDescription>
            Teď {formatNumber(result?.freeCodes ?? reward.freeCodes)} volných, {formatNumber(reward.usedCodes)}{" "}
            vydaných. Každá výměna v aplikaci vydá jeden volný kód.
          </DialogDescription>
        </DialogHeader>
        <form
          className="grid gap-4"
          onSubmit={(e) => {
            e.preventDefault();
            if (ready) submit();
          }}
        >
          <div className="inline-flex w-fit rounded-md border border-[var(--border)] p-0.5" role="group">
            {(["file", "paste"] as const).map((m) => (
              <button
                key={m}
                type="button"
                aria-pressed={mode === m}
                onClick={() => setMode(m)}
                className={`rounded px-3 py-1.5 text-sm font-medium ${
                  mode === m ? "bg-[var(--muted)]" : "text-[var(--muted-foreground)]"
                }`}
              >
                {m === "file" ? "Soubor CSV" : "Vložit text"}
              </button>
            ))}
          </div>

          {mode === "file" ? (
            <div className="flex flex-col gap-1.5">
              <div className="flex items-center gap-3">
                <Button type="button" variant="outline" onClick={() => fileInput.current?.click()}>
                  <FileUp className="h-4 w-4" /> Vybrat soubor
                </Button>
                <span className="truncate text-sm text-[var(--muted-foreground)]">
                  {file ? file.name : "Nic nevybráno"}
                </span>
              </div>
              <input
                ref={fileInput}
                type="file"
                accept=".csv,.txt,text/csv,text/plain"
                className="hidden"
                onChange={(e) => setFile(e.target.files?.[0] ?? null)}
              />
            </div>
          ) : (
            <Textarea
              aria-label="Kódy"
              className="min-h-40 rounded-md border border-[var(--border)] bg-transparent px-3 py-2 font-mono text-sm"
              placeholder={"HOPIK-A1B2\nHOPIK-C3D4\n…"}
              value={text}
              onChange={(e) => setText(e.target.value)}
            />
          )}
          <p className="text-xs text-[var(--muted-foreground)]">
            Jeden kód na řádek, nebo oddělené čárkou či středníkem. Hlavičku „kód" vynechám, duplicitní a už nahrané
            kódy přeskočím. Nejvýš 20 000 kódů a 2 MB najednou.
          </p>

          {result && (
            <div className="rounded-md border border-[var(--success-border)] bg-[var(--success-bg)] px-3 py-2 text-sm text-[var(--success-fg)]">
              <p className="font-medium">
                Nahráno {formatNumber(result.imported)} {plural(result.imported, "kód", "kódy", "kódů")}.
              </p>
              <p>
                Přeskočeno {formatNumber(result.skipped)} (duplicitní nebo už nahrané), neplatných{" "}
                {formatNumber(result.invalid)}. Volných kódů teď: {formatNumber(result.freeCodes)}.
              </p>
            </div>
          )}
          {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}

          <div className="flex justify-end gap-2">
            <Button type="button" variant="outline" onClick={onClose} disabled={uploading}>
              {result ? "Hotovo" : "Zrušit"}
            </Button>
            <Button type="submit" disabled={!ready || uploading}>
              {uploading ? "Nahrávám…" : "Nahrát kódy"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
