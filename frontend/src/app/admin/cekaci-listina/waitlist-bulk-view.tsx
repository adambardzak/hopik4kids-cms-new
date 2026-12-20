"use client";

import { useRef, useState, useTransition } from "react";
import { useRouter } from "next/navigation";
import { Users, Mail, Trash2, Check, X, Send, RefreshCw } from "lucide-react";
import type { Program, WaitlistEntry } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Select } from "@/components/ui/select";
import { Card, CardContent } from "@/components/ui/card";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import {
  fetchWaitlist,
  setWaitlistStatus,
  deleteWaitlistEntry,
  fetchBulkRecipients,
  sendBulkEmail,
} from "@/lib/actions";
import { useToast } from "@/components/ui/toast";
import { useConfirm } from "@/components/ui/confirm";
import { EmptyState } from "@/components/page-header";

const WAITLIST_STATUS: Record<
  WaitlistEntry["status"],
  { label: string; variant: "success" | "warning" | "danger" | "default" }
> = {
  waiting: { label: "Čeká", variant: "warning" },
  offered: { label: "Nabídnuto", variant: "default" },
  converted: { label: "Zapsáno", variant: "success" },
  cancelled: { label: "Zrušeno", variant: "danger" },
};

export function WaitlistBulkView({ programs }: { programs: Program[] }) {
  const [tab, setTab] = useState<"waitlist" | "bulk">("waitlist");

  return (
    <div>
      <div className="mb-4 inline-flex gap-1 rounded-lg border border-[var(--border)] bg-[var(--background)] p-1">
        <TabButton active={tab === "waitlist"} onClick={() => setTab("waitlist")} icon={Users}>
          Čekací listina
        </TabButton>
        <TabButton active={tab === "bulk"} onClick={() => setTab("bulk")} icon={Mail}>
          Hromadný e-mail
        </TabButton>
      </div>

      {tab === "waitlist" ? (
        <WaitlistPanel programs={programs} />
      ) : (
        <BulkEmailPanel programs={programs} />
      )}
    </div>
  );
}

function TabButton({
  active,
  onClick,
  icon: Icon,
  children,
}: {
  active: boolean;
  onClick: () => void;
  icon: React.ComponentType<{ className?: string }>;
  children: React.ReactNode;
}) {
  return (
    <button
      onClick={onClick}
      className={`flex items-center gap-1.5 rounded-md px-4 py-2 text-sm font-medium transition-colors ${
        active
          ? ""
          : "text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]"
      }`}
      style={active ? { background: "var(--accent)", color: "var(--accent-fg)" } : undefined}
    >
      <Icon className="h-4 w-4" />
      {children}
    </button>
  );
}

function ProgramPicker({
  programs,
  value,
  onChange,
}: {
  programs: Program[];
  value: string;
  onChange: (id: string) => void;
}) {
  return (
    <div className="mb-4 flex flex-col gap-1.5 sm:max-w-xs">
      <Label className="text-xs">Program</Label>
      <Select value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">— vyber program —</option>
        {programs.map((p) => (
          <option key={p.id} value={p.id}>
            {p.name}
          </option>
        ))}
      </Select>
    </div>
  );
}

function WaitlistPanel({ programs }: { programs: Program[] }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();
  const [program, setProgram] = useState("");
  const [items, setItems] = useState<WaitlistEntry[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [pending, start] = useTransition();

  function load(id: string) {
    setProgram(id);
    setLoaded(false);
    if (!id) {
      setItems([]);
      return;
    }
    start(async () => {
      const res = await fetchWaitlist(id);
      setItems(res.items);
      setLoaded(true);
    });
  }

  function changeStatus(entry: WaitlistEntry, status: string) {
    start(async () => {
      const res = await setWaitlistStatus(entry.id, status);
      if (res.ok) load(program);
      else toast.error(res.error ?? "Změna se nezdařila");
    });
  }

  async function remove(entry: WaitlistEntry) {
    if (!(await confirm({ message: `Odstranit ${entry.childName} z čekací listiny?`, danger: true, confirmLabel: "Odstranit" }))) return;
    start(async () => {
      const res = await deleteWaitlistEntry(entry.id);
      if (res.ok) load(program);
      else toast.error(res.error ?? "Smazání se nezdařilo");
    });
  }

  const waiting = items.filter((i) => i.status === "waiting").length;

  return (
    <div>
      <ProgramPicker programs={programs} value={program} onChange={load} />

      {!program ? (
        <p className="text-sm text-[var(--muted-foreground)]">
          Vyber program pro zobrazení zájemců na čekací listině.
        </p>
      ) : pending && !loaded ? (
        <p className="text-sm text-[var(--muted-foreground)]">Načítám…</p>
      ) : items.length === 0 ? (
        <EmptyState icon={Users} message="Na čekací listině tohoto programu nikdo není." />
      ) : (
        <Card>
          <CardContent className="p-0">
            <div className="flex items-center justify-between border-b border-[var(--border)] p-3 text-sm">
              <span className="font-medium">
                {items.length} zájemců · {waiting} čeká
              </span>
              <Button variant="ghost" size="sm" onClick={() => load(program)} disabled={pending}>
                <RefreshCw className="h-4 w-4" /> Obnovit
              </Button>
            </div>
            <div className="overflow-auto">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>Dítě</TableHead>
                    <TableHead>Rodič</TableHead>
                    <TableHead>Stav</TableHead>
                    <TableHead className="text-right">Akce</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {items.map((e) => {
                    const st = WAITLIST_STATUS[e.status];
                    return (
                      <TableRow key={e.id}>
                        <TableCell className="font-medium">
                          {e.childName}
                          {e.note && (
                            <div className="text-xs font-normal text-[var(--muted-foreground)]">
                              {e.note}
                            </div>
                          )}
                        </TableCell>
                        <TableCell className="text-sm">
                          <div>{e.parentName}</div>
                          <div className="text-xs text-[var(--muted-foreground)]">
                            <a href={`tel:${e.parentPhone}`} className="hover:underline">
                              {e.parentPhone}
                            </a>{" "}
                            ·{" "}
                            <a href={`mailto:${e.parentEmail}`} className="hover:underline">
                              {e.parentEmail}
                            </a>
                          </div>
                        </TableCell>
                        <TableCell>
                          <Badge variant={st.variant}>{st.label}</Badge>
                        </TableCell>
                        <TableCell className="text-right">
                          <div className="flex justify-end gap-1">
                            {e.status !== "offered" && e.status !== "converted" && (
                              <Button
                                variant="ghost"
                                size="sm"
                                title="Označit jako nabídnuto"
                                onClick={() => changeStatus(e, "offered")}
                                disabled={pending}
                              >
                                <Mail className="h-4 w-4" />
                              </Button>
                            )}
                            {e.status !== "converted" && (
                              <Button
                                variant="ghost"
                                size="sm"
                                title="Označit jako zapsáno"
                                onClick={() => changeStatus(e, "converted")}
                                disabled={pending}
                              >
                                <Check className="h-4 w-4 text-success" />
                              </Button>
                            )}
                            {e.status !== "cancelled" && (
                              <Button
                                variant="ghost"
                                size="sm"
                                title="Zrušit"
                                onClick={() => changeStatus(e, "cancelled")}
                                disabled={pending}
                              >
                                <X className="h-4 w-4" />
                              </Button>
                            )}
                            <Button
                              variant="ghost"
                              size="sm"
                              title="Smazat"
                              onClick={() => remove(e)}
                              disabled={pending}
                            >
                              <Trash2 className="h-4 w-4 text-[var(--destructive)]" />
                            </Button>
                          </div>
                        </TableCell>
                      </TableRow>
                    );
                  })}
                </TableBody>
              </Table>
            </div>
          </CardContent>
        </Card>
      )}
    </div>
  );
}

const PROGRAM_GROUPS: { type: Program["type"]; label: string }[] = [
  { type: "school", label: "Školky a školy" },
  { type: "club", label: "Kroužky" },
  { type: "camp", label: "Tábory" },
];

function BulkEmailPanel({ programs }: { programs: Program[] }) {
  const toast = useToast();
  const confirm = useConfirm();
  const [everyone, setEveryone] = useState(false);
  const [selected, setSelected] = useState<string[]>([]);
  const [recipients, setRecipients] = useState<string[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [subject, setSubject] = useState("");
  const [body, setBody] = useState("");
  const [testTo, setTestTo] = useState("");
  const [pending, start] = useTransition();
  const latest = useRef(0);
  const target = everyone ? [] : selected;
  const hasTarget = everyone || selected.length > 0;
  const schools = programs.filter((p) => p.type === "school");

  function choose(nextEveryone: boolean, nextSelected: string[]) {
    setEveryone(nextEveryone);
    setSelected(nextSelected);
    setRecipients([]);
    setLoaded(false);
    if (!nextEveryone && nextSelected.length === 0) return;
    const ticket = ++latest.current;
    fetchBulkRecipients(nextEveryone ? [] : nextSelected).then((res) => {
      if (ticket !== latest.current) return; // a newer click superseded this one
      setRecipients(res.emails);
      setLoaded(true);
    });
  }

  function toggle(id: string) {
    choose(false, selected.includes(id) ? selected.filter((x) => x !== id) : [...selected, id]);
  }

  async function sendTest() {
    if (!subject.trim() || !body.trim()) {
      toast.error("Vyplň předmět i text zprávy.");
      return;
    }
    if (!testTo.trim()) {
      toast.error("Zadej e-mail, kam poslat zkoušku.");
      return;
    }
    start(async () => {
      const res = await sendBulkEmail(target, subject, body, testTo.trim());
      if (res.ok && res.result?.sent) toast.success(`Zkouška odeslána na ${testTo.trim()}`);
      else toast.error(res.error ?? "Zkoušku se nepodařilo odeslat");
    });
  }

  async function send() {
    if (!subject.trim() || !body.trim()) {
      toast.error("Vyplň předmět i text zprávy.");
      return;
    }
    const who = everyone
      ? "VŠEM rodičům"
      : selected.length === 1
        ? "rodičům tohoto programu"
        : `rodičům ${selected.length} vybraných programů`;
    if (!(await confirm({ message: `Odeslat e-mail ${recipients.length} příjemcům (${who})? Nejde vzít zpět.`, confirmLabel: "Odeslat" }))) return;
    start(async () => {
      const res = await sendBulkEmail(target, subject, body);
      if (res.ok && res.result) {
        toast.success(
          `Odesílání ${res.result.total} e-mailů spuštěno. Průběh uvidíš v Odeslané e-maily.`,
        );
        setSubject("");
        setBody("");
      } else {
        toast.error(res.error ?? "Odeslání selhalo");
      }
    });
  }

  return (
    <div className="max-w-2xl">
      <Card className="mb-4">
        <CardContent className="space-y-4 p-5">
          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              size="sm"
              variant={everyone ? "default" : "outline"}
              onClick={() => choose(!everyone, [])}
            >
              Všichni rodiče
            </Button>
            {schools.length > 0 && (
              <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={everyone}
                onClick={() => choose(false, schools.map((p) => p.id))}
              >
                Všechny školky
              </Button>
            )}
            {selected.length > 0 && (
              <Button type="button" size="sm" variant="ghost" onClick={() => choose(false, [])}>
                Zrušit výběr
              </Button>
            )}
          </div>

          <div className={everyone ? "pointer-events-none space-y-3 opacity-50" : "space-y-3"}>
            {PROGRAM_GROUPS.map(({ type, label }) => {
              const group = programs.filter((p) => p.type === type);
              if (group.length === 0) return null;
              return (
                <fieldset key={type}>
                  <legend className="mb-1 text-xs font-medium text-[var(--muted-foreground)]">{label}</legend>
                  <div className="grid gap-1 sm:grid-cols-2">
                    {group.map((p) => (
                      <label key={p.id} className="flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 text-sm hover:bg-[var(--muted)]">
                        <input
                          type="checkbox"
                          checked={selected.includes(p.id)}
                          onChange={() => toggle(p.id)}
                          className="h-4 w-4"
                        />
                        {p.name}
                      </label>
                    ))}
                  </div>
                </fieldset>
              );
            })}
          </div>
        </CardContent>
      </Card>

      {!hasTarget ? (
        <p className="text-sm text-[var(--muted-foreground)]">
          Zaškrtni jednu nebo víc školek či programů, nebo zvol „Všichni rodiče“. E-mail dostanou rodiče aktivních účastníků (každý adresát zvlášť a jen jednou).
        </p>
      ) : (
        <Card>
          <CardContent className="space-y-4 p-5">
            <p className="text-sm text-[var(--muted-foreground)]">
              {loaded
                ? `${recipients.length} příjemců (rodičů aktivních dětí).`
                : "Načítám příjemce…"}
            </p>

            <div>
              <Label>Předmět</Label>
              <Input
                value={subject}
                onChange={(e) => setSubject(e.target.value)}
                placeholder="Např. Důležitá informace k tréninku"
              />
            </div>

            <div>
              <Label>Text zprávy</Label>
              <textarea
                value={body}
                onChange={(e) => setBody(e.target.value)}
                rows={8}
                placeholder="Dobrý den, …"
                className="w-full rounded-md border border-[var(--border)] bg-[var(--background)] px-3 py-2 text-sm"
              />
            </div>

            <div className="flex flex-wrap items-end gap-2 rounded-md border border-dashed border-[var(--border)] p-3">
              <div className="min-w-[14rem] flex-1">
                <Label className="text-xs">Nejdřív zkouška na tvůj e-mail</Label>
                <Input
                  type="email"
                  value={testTo}
                  onChange={(e) => setTestTo(e.target.value)}
                  placeholder="tvuj@email.cz"
                />
              </div>
              <Button variant="outline" onClick={sendTest} disabled={pending}>
                Poslat zkoušku
              </Button>
            </div>

            <Button onClick={send} disabled={pending || !loaded || recipients.length === 0}>
              <Send className="h-4 w-4" />
              {pending ? "Odesílám…" : `Odeslat ${recipients.length} příjemcům`}
            </Button>
          </CardContent>
        </Card>
      )}
    </div>
  );
}
