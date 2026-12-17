import type { Media } from "@/lib/types";

/** Vercel rejects request bodies over 4.5 MB before they reach the backend, so big photos are shrunk first. */
const SHRINK_ABOVE_BYTES = 3 * 1024 * 1024;
const MAX_SIDE = 2560;
const SHRINKABLE = new Set(["image/jpeg", "image/png", "image/webp"]);

/** Downscales a large photo in the browser; returns the original when it is small, not shrinkable or on any failure. */
export async function shrinkImage(file: File): Promise<File> {
  if (file.size <= SHRINK_ABOVE_BYTES || !SHRINKABLE.has(file.type)) return file;
  try {
    const bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
    const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    canvas.getContext("2d")?.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    bitmap.close();
    // PNG/WebP may carry transparency (logos) - keep it by encoding WebP; JPEG stays JPEG.
    const type = file.type === "image/jpeg" ? "image/jpeg" : "image/webp";
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, type, 0.85));
    if (!blob || blob.type !== type || blob.size >= file.size) return file;
    const ext = type === "image/jpeg" ? ".jpg" : ".webp";
    return new File([blob], file.name.replace(/\.[^.]+$/, "") + ext, { type });
  } catch {
    return file;
  }
}

export type UploadResult = { ok: true; media: Media } | { ok: false; error: string };

/** Uploads through `/api/media` (shrinking big photos first) and turns every failure into a Czech message. */
export async function uploadMedia(
  file: File,
  fallbackError: string,
  extra?: Record<string, string>,
): Promise<UploadResult> {
  try {
    const fd = new FormData();
    fd.append("file", await shrinkImage(file));
    for (const [k, v] of Object.entries(extra ?? {})) fd.append(k, v);
    const res = await fetch("/api/media", { method: "POST", body: fd });
    const data = await res.json().catch(() => null);
    if (res.ok) return { ok: true, media: data as Media };
    if (res.status === 413) return { ok: false, error: "Soubor je příliš velký (max 4 MB). Zmenši ho a zkus to znovu." };
    return { ok: false, error: data?.error ?? fallbackError };
  } catch {
    return { ok: false, error: fallbackError };
  }
}
