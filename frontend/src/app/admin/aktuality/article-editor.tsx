"use client";

import { useRouter } from "next/navigation";
import Link from "next/link";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { ArrowLeft, ExternalLink, ImagePlus, Loader2, Check, CircleAlert, X, Settings2 } from "lucide-react";
import type { Article } from "@/lib/types";
import { uploadMedia } from "@/lib/upload-media";
import { saveArticleDraft } from "@/lib/actions";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { Badge } from "@/components/ui/badge";
import { Segmented } from "@/components/ui/segmented";
import { FileInput } from "@/components/ui/file-input";
import { RichTextEditor } from "@/components/rich-text-editor";
import { useConfirm } from "@/components/ui/confirm";
import { useToast } from "@/components/ui/toast";

const WEB_BASE = "hopik4kids.cz/aktuality/";
const AUTOSAVE_MS = 2500;

function slugify(s: string): string {
  return s
    .toLowerCase()
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
}

function todayISODate(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

function instantToISODate(instant?: string | null): string | null {
  if (!instant) return null;
  const d = new Date(instant);
  if (Number.isNaN(d.getTime())) return null;
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

/** YYYY-MM-DD (local) -> ISO instant at local noon (avoids a day shift across time zones). */
function dateToInstant(date?: string): string {
  const day = date && /^\d{4}-\d{2}-\d{2}$/.test(date) ? date : todayISODate();
  return new Date(`${day}T12:00:00`).toISOString();
}

interface Draft {
  title: string;
  slug: string;
  excerpt: string;
  content: string;
  coverId: string | null;
  coverUrl: string | null;
  publishDate: string;
}

type SaveState = { kind: "idle" } | { kind: "dirty" } | { kind: "saving" } | { kind: "saved"; at: Date } | { kind: "error"; message: string };

export function ArticleEditor({ article }: { article?: Article }) {
  const router = useRouter();
  const toast = useToast();
  const confirm = useConfirm();

  const [id, setId] = useState<string | null>(article?.id ?? null);
  const [published, setPublished] = useState(article?.published ?? false);
  const [slugTouched, setSlugTouched] = useState(!!article);
  const [draft, setDraft] = useState<Draft>({
    title: article?.title ?? "",
    slug: article?.slug ?? "",
    excerpt: article?.excerpt ?? "",
    content: article?.content ?? "",
    coverId: article?.coverId ?? null,
    coverUrl: article?.coverUrl ?? null,
    publishDate: instantToISODate(article?.publishedAt) ?? todayISODate(),
  });
  const [save, setSave] = useState<SaveState>({ kind: "idle" });
  const [mode, setMode] = useState<"edit" | "preview">("edit");
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [coverBusy, setCoverBusy] = useState(false);
  const [words, setWords] = useState(0);

  const draftRef = useRef(draft);
  draftRef.current = draft;
  const idRef = useRef(id);
  idRef.current = id;
  const inFlight = useRef(false);
  const titleRef = useRef<HTMLTextAreaElement>(null);

  // Title grows with its text (also for an existing article on first render).
  useEffect(() => {
    const el = titleRef.current;
    if (el) {
      el.style.height = "auto";
      el.style.height = `${el.scrollHeight}px`;
    }
  }, [draft.title]);

  function patch(p: Partial<Draft>) {
    setDraft((d) => ({ ...d, ...p }));
    setSave({ kind: "dirty" });
  }

  function setTitle(title: string) {
    setDraft((d) => ({ ...d, title, slug: slugTouched ? d.slug : slugify(title) }));
    setSave({ kind: "dirty" });
  }

  /** Persists the current text. `publish`: true = go live, false = back to draft, undefined = keep state. */
  const persist = useCallback(
    async (publish?: boolean): Promise<boolean> => {
      const d = draftRef.current;
      if (!d.title.trim() || !d.slug.trim()) return false;
      if (inFlight.current) return false;
      inFlight.current = true;
      setSave({ kind: "saving" });
      const goLive = publish ?? published;
      const res = await saveArticleDraft(idRef.current, {
        title: d.title.trim(),
        slug: d.slug.trim(),
        excerpt: d.excerpt || null,
        content: d.content || null,
        coverId: d.coverId || null,
        publishedAt: goLive ? dateToInstant(d.publishDate) : null,
      });
      inFlight.current = false;
      if (!res.ok) {
        setSave({ kind: "error", message: res.error ?? "Uložení selhalo" });
        return false;
      }
      if (res.id && res.id !== idRef.current) {
        setId(res.id);
        idRef.current = res.id;
        // First save of a new article: move to its own address without reloading the editor.
        window.history.replaceState(null, "", `/admin/aktuality/${res.id}`);
      }
      setPublished(goLive);
      setSave({ kind: "saved", at: new Date() });
      return true;
    },
    [published],
  );

  // Drafts save themselves; a published article only changes on an explicit "Uložit změny".
  useEffect(() => {
    if (save.kind !== "dirty" || published) return;
    if (!draft.title.trim() || !draft.slug.trim()) return;
    const t = setTimeout(() => persist(), AUTOSAVE_MS);
    return () => clearTimeout(t);
  }, [draft, save.kind, published, persist]);

  // Browser warning when leaving with unsaved text.
  useEffect(() => {
    const warn = (e: BeforeUnloadEvent) => {
      if (save.kind === "dirty" || save.kind === "saving") e.preventDefault();
    };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [save.kind]);

  async function uploadCover(file: File) {
    setCoverBusy(true);
    const r = await uploadMedia(file, "Nahrání obrázku selhalo");
    if (r.ok) patch({ coverId: r.media.id, coverUrl: r.media.url });
    else toast.error(r.error);
    setCoverBusy(false);
  }

  async function uploadInline(file: File): Promise<string | null> {
    const r = await uploadMedia(file, "Nahrání obrázku selhalo");
    if (r.ok) return r.media.url;
    toast.error(r.error);
    return null;
  }

  async function publish() {
    if (!draft.title.trim()) return toast.error("Doplň titulek.");
    if (!(await confirm({ message: "Zveřejnit aktualitu na webu?", confirmLabel: "Zveřejnit" }))) return;
    if (await persist(true)) toast.success("Aktualita je zveřejněná.");
  }

  async function unpublish() {
    if (!(await confirm({ message: "Stáhnout aktualitu z webu? Zůstane uložená jako koncept.", confirmLabel: "Stáhnout z webu", danger: true }))) return;
    if (await persist(false)) toast.success("Aktualita je zase koncept.");
  }

  async function back() {
    if (save.kind === "dirty" && !published && draft.title.trim()) await persist();
    else if ((save.kind === "dirty" || save.kind === "error") && !(await confirm({ message: "Máš neuložené změny. Opravdu odejít?", confirmLabel: "Odejít bez uložení", danger: true }))) return;
    router.push("/admin/aktuality");
    router.refresh();
  }

  const status = useMemo(() => {
    switch (save.kind) {
      case "saving":
        return <span className="flex items-center gap-1.5 text-[var(--muted-foreground)]"><Loader2 className="h-3.5 w-3.5 animate-spin" /> Ukládám…</span>;
      case "saved":
        return <span className="flex items-center gap-1.5 text-success"><Check className="h-3.5 w-3.5" /> Uloženo {save.at.toLocaleTimeString("cs-CZ", { hour: "2-digit", minute: "2-digit" })}</span>;
      case "dirty":
        return <span className="text-[var(--muted-foreground)]">{published ? "Neuložené změny" : "Změny se uloží samy…"}</span>;
      case "error":
        return <span className="flex items-center gap-1.5 text-[var(--destructive)]"><CircleAlert className="h-3.5 w-3.5" /> {save.message}</span>;
      default:
        return <span className="text-[var(--muted-foreground)]">{id ? "Beze změn" : "Nový koncept"}</span>;
    }
  }, [save, published, id]);

  const canSave = !!draft.title.trim() && !!draft.slug.trim();
  const readMin = Math.max(1, Math.round(words / 200));

  return (
    <div className="-m-4 md:-m-8">
      {/* Top bar */}
      <div className="sticky top-0 z-30 flex items-center gap-3 border-b border-[var(--border)] bg-[var(--background)]/95 px-4 py-2.5 backdrop-blur md:px-8">
        <Button variant="ghost" size="icon" onClick={back} aria-label="Zpět na aktuality">
          <ArrowLeft className="h-4 w-4" />
        </Button>
        <Badge variant={published ? "success" : "default"}>{published ? "Zveřejněno" : "Koncept"}</Badge>
        <span className="hidden truncate text-sm sm:block">{status}</span>

        <div className="ml-auto flex items-center gap-2">
          <Segmented
            aria-label="Zobrazení"
            value={mode}
            onChange={setMode}
            options={[
              { value: "edit", label: "Úpravy" },
              { value: "preview", label: "Náhled" },
            ]}
          />
          <Button variant="outline" size="icon" className="lg:hidden" onClick={() => setSettingsOpen((o) => !o)} aria-label="Nastavení článku">
            <Settings2 className="h-4 w-4" />
          </Button>
          {published ? (
            <>
              <Button variant="outline" size="sm" onClick={unpublish} disabled={save.kind === "saving"}>Stáhnout z webu</Button>
              <Button size="sm" onClick={() => persist()} disabled={!canSave || save.kind === "saving" || save.kind === "idle" || save.kind === "saved"}>Uložit změny</Button>
            </>
          ) : (
            <>
              <Button variant="outline" size="sm" onClick={() => persist()} disabled={!canSave || save.kind === "saving"}>Uložit koncept</Button>
              <Button size="sm" onClick={publish} disabled={!canSave || save.kind === "saving"}>Zveřejnit</Button>
            </>
          )}
        </div>
      </div>
      <p className="px-4 pt-2 text-sm sm:hidden md:px-8">{status}</p>

      <div className="mx-auto grid max-w-[1180px] gap-10 px-4 py-8 md:px-8 lg:grid-cols-[minmax(0,1fr)_300px]">
        {/* Page */}
        <div className="mx-auto w-full max-w-[720px]">
          {mode === "edit" ? (
            <>
              {draft.coverUrl ? (
                <div className="group relative mb-8">
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img src={draft.coverUrl} alt="" className="aspect-[16/9] w-full rounded-[var(--radius-card)] object-cover" />
                  <Button variant="outline" size="sm" className="absolute right-3 top-3 bg-[var(--background)]" onClick={() => patch({ coverId: null, coverUrl: null })}>
                    <X className="h-4 w-4" /> Odebrat obrázek
                  </Button>
                </div>
              ) : (
                <div className="mb-6">
                  <FileInput accept="image/*" label="Přidat úvodní obrázek" fileName={null} disabled={coverBusy} onFile={(f) => f && uploadCover(f)} />
                </div>
              )}
              <Textarea
                ref={titleRef}
                rows={1}
                value={draft.title}
                onChange={(e) => setTitle(e.target.value.replace(/\n/g, " "))}
                placeholder="Titulek"
                className="font-display min-h-0 resize-none border-0 bg-transparent px-0 py-0 text-4xl font-bold leading-tight shadow-none placeholder:text-[var(--muted-foreground)]/50 focus-visible:ring-0"
              />
              <Textarea
                rows={2}
                value={draft.excerpt}
                onChange={(e) => patch({ excerpt: e.target.value })}
                placeholder="Perex – krátké shrnutí, které se ukáže ve výpisu aktualit"
                className="mb-8 mt-3 min-h-0 resize-none border-0 bg-transparent px-0 py-0 text-lg text-[var(--muted-foreground)] shadow-none focus-visible:ring-0"
              />
              <RichTextEditor
                value={draft.content}
                onChange={(html) => patch({ content: html })}
                onUploadImage={uploadInline}
                onWords={setWords}
                stickyTop={64}
              />
              <p className="mt-2 text-xs text-[var(--muted-foreground)]">{words} slov · cca {readMin} min čtení</p>
            </>
          ) : (
            <article>
              {draft.coverUrl && (
                // eslint-disable-next-line @next/next/no-img-element
                <img src={draft.coverUrl} alt="" className="mb-8 aspect-[16/9] w-full rounded-[var(--radius-card)] object-cover" />
              )}
              <h1 className="font-display text-4xl font-bold leading-tight">{draft.title || "Bez titulku"}</h1>
              <p className="mt-2 text-sm text-[var(--muted-foreground)]">
                {new Date(draft.publishDate + "T12:00:00").toLocaleDateString("cs-CZ", { day: "numeric", month: "long", year: "numeric" })}
              </p>
              {draft.excerpt && <p className="mt-4 text-lg text-[var(--muted-foreground)]">{draft.excerpt}</p>}
              <div className="article-prose mt-8" dangerouslySetInnerHTML={{ __html: draft.content }} />
              <p className="mt-10 rounded-[var(--radius-control)] bg-[var(--muted)] px-3 py-2 text-xs text-[var(--muted-foreground)]">
                Přibližný náhled. Písmo a šířka na webu se můžou lehce lišit.
              </p>
            </article>
          )}
        </div>

        {/* Settings */}
        <aside className={`${settingsOpen ? "block" : "hidden"} lg:block`}>
          <div className="grid gap-5 lg:sticky lg:top-24">
            <div className="grid gap-1.5">
              <Label>Datum publikace</Label>
              <Input type="date" value={draft.publishDate} onChange={(e) => patch({ publishDate: e.target.value })} />
              <p className="text-xs text-[var(--muted-foreground)]">Pro zpětné přidání zvol dřívější datum.</p>
            </div>
            <div className="grid gap-1.5">
              <Label>Adresa na webu</Label>
              <Input
                value={draft.slug}
                onChange={(e) => {
                  setSlugTouched(true);
                  patch({ slug: slugify(e.target.value) || e.target.value });
                }}
              />
              {draft.slug && <p className="break-all text-xs text-[var(--muted-foreground)]">{WEB_BASE}{draft.slug}</p>}
            </div>
            <div className="grid gap-1.5">
              <Label>Úvodní obrázek</Label>
              {draft.coverUrl ? (
                <>
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img src={draft.coverUrl} alt="" className="aspect-[16/9] w-full rounded-[var(--radius-control)] object-cover" />
                  <FileInput accept="image/*" label="Vyměnit obrázek" fileName={null} disabled={coverBusy} onFile={(f) => f && uploadCover(f)} />
                </>
              ) : (
                <FileInput accept="image/*" label="Nahrát obrázek" fileName={null} disabled={coverBusy} onFile={(f) => f && uploadCover(f)} />
              )}
              {coverBusy && <p className="flex items-center gap-1.5 text-xs text-[var(--muted-foreground)]"><ImagePlus className="h-3.5 w-3.5" /> Nahrávám…</p>}
            </div>
            <div className="grid gap-1.5">
              <Label>Perex</Label>
              <p className={`text-xs ${draft.excerpt.length > 200 ? "text-warning" : "text-[var(--muted-foreground)]"}`}>
                {draft.excerpt.length} znaků. Ve výpisu se hodí do 200.
              </p>
            </div>
            {published && draft.slug && (
              <Button variant="outline" size="sm" asChild>
                <a href={`https://${WEB_BASE}${draft.slug}`} target="_blank" rel="noreferrer">
                  <ExternalLink className="h-4 w-4" /> Otevřít na webu
                </a>
              </Button>
            )}
            <Link href="/admin/aktuality" className="text-sm text-[var(--muted-foreground)] hover:text-[var(--foreground)] lg:hidden">Zpět na seznam</Link>
          </div>
        </aside>
      </div>
    </div>
  );
}
