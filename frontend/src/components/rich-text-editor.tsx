"use client";

import { useEffect, useRef, useState } from "react";
import { useEditor, EditorContent, type Editor } from "@tiptap/react";
import StarterKit from "@tiptap/starter-kit";
import Link from "@tiptap/extension-link";
import Image from "@tiptap/extension-image";
import Placeholder from "@tiptap/extension-placeholder";
import CharacterCount from "@tiptap/extension-character-count";
import {
  Bold,
  Italic,
  Strikethrough,
  Heading2,
  Heading3,
  List,
  ListOrdered,
  Quote,
  Link as LinkIcon,
  Image as ImageIcon,
  Minus,
  Undo,
  Redo,
  Loader2,
} from "lucide-react";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/**
 * Document-style editor (TipTap): the text sits on the page like the published article, the
 * toolbar stays pinned while scrolling. Emits HTML (the backend sanitizes it before storage).
 * Images: toolbar button, paste or drag & drop, all uploaded through `onUploadImage`.
 */
export function RichTextEditor({
  value,
  onChange,
  onUploadImage,
  onWords,
  stickyTop = 0,
}: {
  value: string;
  onChange: (html: string) => void;
  /** Uploads a picture and returns its URL (null = failed; the caller shows the error). */
  onUploadImage?: (file: File) => Promise<string | null>;
  onWords?: (words: number) => void;
  /** Offset (px) of the pinned toolbar below the page's own sticky bar. */
  stickyTop?: number;
}) {
  const [uploading, setUploading] = useState(false);
  const uploadRef = useRef(onUploadImage);
  uploadRef.current = onUploadImage;

  async function insertFiles(editor: Editor, files: File[]) {
    const upload = uploadRef.current;
    if (!upload) return;
    setUploading(true);
    for (const f of files) {
      const url = await upload(f);
      if (url) editor.chain().focus().setImage({ src: url }).run();
    }
    setUploading(false);
  }

  const editor = useEditor({
    immediatelyRender: false,
    extensions: [
      StarterKit.configure({ heading: { levels: [2, 3] } }),
      Link.configure({ openOnClick: false, autolink: true }),
      Image,
      Placeholder.configure({ placeholder: "Začni psát článek…" }),
      CharacterCount,
    ],
    content: value || "",
    editorProps: {
      attributes: { class: "article-prose min-h-[420px] pb-24 outline-none" },
      handlePaste(view, event) {
        const files = Array.from(event.clipboardData?.files ?? []).filter((f) => f.type.startsWith("image/"));
        if (!files.length || !uploadRef.current) return false;
        event.preventDefault();
        insertFiles(editorRef.current!, files);
        return true;
      },
      handleDrop(view, event) {
        const files = Array.from(event.dataTransfer?.files ?? []).filter((f) => f.type.startsWith("image/"));
        if (!files.length || !uploadRef.current) return false;
        event.preventDefault();
        insertFiles(editorRef.current!, files);
        return true;
      },
    },
    onUpdate: ({ editor }) => {
      onChange(editor.getHTML());
      onWords?.(editor.storage.characterCount.words());
    },
  });
  const editorRef = useRef<Editor | null>(null);
  editorRef.current = editor;

  // Keep editor content in sync when a different article is opened.
  useEffect(() => {
    if (editor && value !== editor.getHTML()) {
      editor.commands.setContent(value || "", { emitUpdate: false });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value, editor]);

  useEffect(() => {
    if (editor) onWords?.(editor.storage.characterCount.words());
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [editor]);

  if (!editor) return <div className="min-h-[420px]" />;

  return (
    <div>
      <Toolbar editor={editor} stickyTop={stickyTop} uploading={uploading} canUpload={!!onUploadImage} onFiles={(f) => insertFiles(editor, f)} />
      <div className="mt-6">
        <EditorContent editor={editor} />
      </div>
    </div>
  );
}

function Toolbar({
  editor,
  stickyTop,
  uploading,
  canUpload,
  onFiles,
}: {
  editor: Editor;
  stickyTop: number;
  uploading: boolean;
  canUpload: boolean;
  onFiles: (files: File[]) => void;
}) {
  const fileRef = useRef<HTMLInputElement>(null);
  return (
    <div
      className="sticky z-20 -mx-1 flex flex-wrap items-center gap-0.5 rounded-[var(--radius-control)] border border-[var(--border)] bg-[var(--background)]/95 p-1 shadow-[var(--shadow-card)] backdrop-blur"
      style={{ top: stickyTop }}
    >
      <Btn onClick={() => editor.chain().focus().toggleBold().run()} active={editor.isActive("bold")} title="Tučně">
        <Bold className="h-4 w-4" />
      </Btn>
      <Btn onClick={() => editor.chain().focus().toggleItalic().run()} active={editor.isActive("italic")} title="Kurzíva">
        <Italic className="h-4 w-4" />
      </Btn>
      <Btn onClick={() => editor.chain().focus().toggleStrike().run()} active={editor.isActive("strike")} title="Přeškrtnuté">
        <Strikethrough className="h-4 w-4" />
      </Btn>
      <Divider />
      <Btn onClick={() => editor.chain().focus().toggleHeading({ level: 2 }).run()} active={editor.isActive("heading", { level: 2 })} title="Nadpis">
        <Heading2 className="h-4 w-4" />
      </Btn>
      <Btn onClick={() => editor.chain().focus().toggleHeading({ level: 3 }).run()} active={editor.isActive("heading", { level: 3 })} title="Podnadpis">
        <Heading3 className="h-4 w-4" />
      </Btn>
      <Divider />
      <Btn onClick={() => editor.chain().focus().toggleBulletList().run()} active={editor.isActive("bulletList")} title="Odrážky">
        <List className="h-4 w-4" />
      </Btn>
      <Btn onClick={() => editor.chain().focus().toggleOrderedList().run()} active={editor.isActive("orderedList")} title="Číslovaný seznam">
        <ListOrdered className="h-4 w-4" />
      </Btn>
      <Btn onClick={() => editor.chain().focus().toggleBlockquote().run()} active={editor.isActive("blockquote")} title="Citace">
        <Quote className="h-4 w-4" />
      </Btn>
      <Btn onClick={() => editor.chain().focus().setHorizontalRule().run()} title="Oddělovač">
        <Minus className="h-4 w-4" />
      </Btn>
      <Divider />
      <LinkButton editor={editor} />
      {canUpload && (
        <>
          <Btn onClick={() => fileRef.current?.click()} title="Vložit obrázek (nebo ho přetáhni do textu)" disabled={uploading}>
            {uploading ? <Loader2 className="h-4 w-4 animate-spin" /> : <ImageIcon className="h-4 w-4" />}
          </Btn>
          <input
            ref={fileRef}
            type="file"
            accept="image/*"
            multiple
            hidden
            onChange={(e) => {
              const files = Array.from(e.target.files ?? []);
              e.target.value = "";
              if (files.length) onFiles(files);
            }}
          />
        </>
      )}
      <Divider />
      <Btn onClick={() => editor.chain().focus().undo().run()} title="Zpět" disabled={!editor.can().undo()}>
        <Undo className="h-4 w-4" />
      </Btn>
      <Btn onClick={() => editor.chain().focus().redo().run()} title="Vpřed" disabled={!editor.can().redo()}>
        <Redo className="h-4 w-4" />
      </Btn>
    </div>
  );
}

function LinkButton({ editor }: { editor: Editor }) {
  const [open, setOpen] = useState(false);
  const [url, setUrl] = useState("");

  function onOpenChange(next: boolean) {
    if (next) setUrl((editor.getAttributes("link").href as string | undefined) ?? "https://");
    setOpen(next);
  }
  function apply() {
    const chain = editor.chain().focus().extendMarkRange("link");
    if (!url.trim() || url.trim() === "https://") chain.unsetLink().run();
    else chain.setLink({ href: url.trim() }).run();
    setOpen(false);
  }

  return (
    <Popover open={open} onOpenChange={onOpenChange}>
      <PopoverTrigger asChild>
        <button
          type="button"
          title="Odkaz"
          className={cn(BTN, editor.isActive("link") && BTN_ACTIVE)}
        >
          <LinkIcon className="h-4 w-4" />
        </button>
      </PopoverTrigger>
      <PopoverContent className="w-80">
        <form
          className="grid gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            apply();
          }}
        >
          <Input autoFocus value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://…" />
          <div className="flex justify-end gap-2">
            {editor.isActive("link") && (
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => {
                  setUrl("");
                  editor.chain().focus().extendMarkRange("link").unsetLink().run();
                  setOpen(false);
                }}
              >
                Odebrat odkaz
              </Button>
            )}
            <Button type="submit" size="sm">Použít</Button>
          </div>
        </form>
      </PopoverContent>
    </Popover>
  );
}

const BTN =
  "rounded-[8px] p-2 text-[var(--foreground)] transition-colors hover:bg-[var(--muted)] disabled:opacity-40 disabled:hover:bg-transparent";
const BTN_ACTIVE = "bg-[var(--primary-soft)] text-[var(--primary)]";

function Btn({
  onClick,
  active,
  title,
  disabled,
  children,
}: {
  onClick: () => void;
  active?: boolean;
  title: string;
  disabled?: boolean;
  children: React.ReactNode;
}) {
  return (
    <button type="button" onClick={onClick} title={title} aria-label={title} disabled={disabled} className={cn(BTN, active && BTN_ACTIVE)}>
      {children}
    </button>
  );
}

function Divider() {
  return <span className="mx-1 h-5 w-px bg-[var(--border)]" />;
}
