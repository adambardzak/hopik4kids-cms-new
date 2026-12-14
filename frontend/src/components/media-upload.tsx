"use client";

import { useRef, useState } from "react";
import { ImageUp, X } from "lucide-react";
import type { Media } from "@/lib/types";
import { Button } from "@/components/ui/button";

/** Image picker backed by the Media upload (`/api/media`). Reports the uploaded media, or null when removed. */
export function MediaUpload({
  url,
  onChange,
  label,
  disabled,
  contain,
}: {
  url: string | null;
  onChange: (media: { id: string; url: string } | null) => void;
  label: string;
  disabled?: boolean;
  /** Logos: show whole image on a light tile instead of cropping. */
  contain?: boolean;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function upload(file: File) {
    setUploading(true);
    setError(null);
    try {
      const fd = new FormData();
      fd.append("file", file);
      const res = await fetch("/api/media", { method: "POST", body: fd });
      const data = await res.json().catch(() => null);
      if (!res.ok) {
        setError(data?.error ?? "Nahrání obrázku selhalo");
        return;
      }
      const media = data as Media;
      onChange({ id: media.id, url: media.url });
    } catch {
      setError("Nahrání obrázku selhalo");
    } finally {
      setUploading(false);
      if (input.current) input.current.value = "";
    }
  }

  return (
    <div className="flex flex-col gap-2">
      <div className="flex items-center gap-3">
        {url ? (
          // eslint-disable-next-line @next/next/no-img-element
          <img
            src={url}
            alt=""
            className={`h-20 w-20 shrink-0 rounded-md border border-[var(--border)] ${
              contain ? "bg-white object-contain p-1" : "object-cover"
            }`}
          />
        ) : (
          <div className="flex h-20 w-20 shrink-0 items-center justify-center rounded-md border border-dashed border-[var(--border)] text-[var(--muted-foreground)]">
            <ImageUp className="h-6 w-6" />
          </div>
        )}
        <div className="flex flex-wrap gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => input.current?.click()}
            disabled={disabled || uploading}
          >
            {uploading ? "Nahrávám…" : url ? "Vyměnit" : label}
          </Button>
          {url && (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              onClick={() => onChange(null)}
              disabled={disabled || uploading}
            >
              <X className="h-4 w-4" /> Odebrat
            </Button>
          )}
        </div>
      </div>
      <input
        ref={input}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={(e) => e.target.files?.[0] && upload(e.target.files[0])}
      />
      {error && <p className="text-sm text-[var(--destructive)]">{error}</p>}
    </div>
  );
}
