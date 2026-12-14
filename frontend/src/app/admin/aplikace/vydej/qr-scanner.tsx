"use client";

import { useEffect, useRef, useState } from "react";
import { Camera, ImageUp, X } from "lucide-react";
import { Button } from "@/components/ui/button";

// Native BarcodeDetector (Chrome on Android, Chrome/Edge on macOS); not in TS's DOM lib yet.
interface BarcodeDetectorLike {
  detect(source: HTMLVideoElement | ImageBitmap): Promise<{ rawValue: string }[]>;
}
interface BarcodeDetectorCtor {
  new (options?: { formats?: string[] }): BarcodeDetectorLike;
  getSupportedFormats?: () => Promise<string[]>;
}

type Source = HTMLVideoElement | ImageBitmap;

/** Reads a QR from a video frame or a photo; null when none is visible. */
type Decoder = (source: Source, thorough?: boolean) => Promise<string | null>;

async function nativeDecoder(): Promise<Decoder | null> {
  if (!("BarcodeDetector" in window)) return null;
  const Ctor = (window as unknown as { BarcodeDetector: BarcodeDetectorCtor }).BarcodeDetector;
  try {
    const formats = (await Ctor.getSupportedFormats?.()) ?? ["qr_code"];
    if (!formats.includes("qr_code")) return null;
    const detector = new Ctor({ formats: ["qr_code"] });
    return async (source) => {
      const codes = await detector.detect(source);
      return codes.find((c) => c.rawValue.trim())?.rawValue.trim() ?? null;
    };
  } catch {
    return null;
  }
}

/** Fallback for browsers without BarcodeDetector (iPhone Safari): jsQR, loaded only here and only when needed. */
async function jsQrDecoder(): Promise<Decoder | null> {
  try {
    const { default: jsQR } = await import("jsqr");
    const canvas = document.createElement("canvas");
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    if (!ctx) return null;
    return async (source, thorough = false) => {
      const w = source instanceof HTMLVideoElement ? source.videoWidth : source.width;
      const h = source instanceof HTMLVideoElement ? source.videoHeight : source.height;
      if (!w || !h) return null;
      // Live frames are downscaled to keep each pass fast on a phone; photos get more pixels.
      const scale = Math.min(1, (thorough ? 1280 : 640) / Math.max(w, h));
      canvas.width = Math.round(w * scale);
      canvas.height = Math.round(h * scale);
      ctx.drawImage(source, 0, 0, canvas.width, canvas.height);
      const img = ctx.getImageData(0, 0, canvas.width, canvas.height);
      const found = jsQR(img.data, img.width, img.height, {
        inversionAttempts: thorough ? "attemptBoth" : "dontInvert",
      });
      return found?.data.trim() || null;
    };
  } catch {
    return null;
  }
}

let decoderPromise: Promise<Decoder | null> | null = null;
function getDecoder(): Promise<Decoder | null> {
  decoderPromise ??= nativeDecoder().then((d) => d ?? jsQrDecoder());
  return decoderPromise;
}

/**
 * Live camera QR reader. Calls onToken once with the first QR found, then stops the camera.
 * Falls back to a photo when the camera isn't available or allowed.
 */
export function QrScanner({ onToken, onClose }: { onToken: (token: string) => void; onClose: () => void }) {
  const video = useRef<HTMLVideoElement>(null);
  const photoInput = useRef<HTMLInputElement>(null);
  const [error, setError] = useState<string | null>(null);
  const [cameraOn, setCameraOn] = useState(false);
  const found = useRef(false);
  const onTokenRef = useRef(onToken);
  useEffect(() => {
    onTokenRef.current = onToken;
  });

  useEffect(() => {
    let stream: MediaStream | null = null;
    let timer: ReturnType<typeof setTimeout> | null = null;
    let cancelled = false;

    (async () => {
      const decode = await getDecoder();
      if (!decode) {
        setError("QR kód se tu nepodařilo načíst. Opiš kód pod QR kódem.");
        return;
      }
      if (!navigator.mediaDevices?.getUserMedia) {
        setError("Kamera tu není dostupná. Vyfoť QR kód, nebo opiš kód pod ním.");
        return;
      }
      try {
        stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: "environment" } },
          audio: false,
        });
      } catch (e) {
        const name = e instanceof DOMException ? e.name : "";
        setError(
          name === "NotAllowedError"
            ? "Prohlížeč nemá povolenou kameru. Povol ji v nastavení stránky, nebo QR kód vyfoť."
            : "Kameru se nepodařilo zapnout. Vyfoť QR kód, nebo opiš kód pod ním.",
        );
        return;
      }
      if (cancelled || !video.current) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }
      video.current.srcObject = stream;
      await video.current.play().catch(() => undefined);
      setCameraOn(true);

      const tick = async () => {
        if (cancelled || found.current) return;
        const v = video.current;
        if (v && v.readyState >= 2) {
          try {
            const value = await decode(v);
            if (value && !found.current && !cancelled) {
              found.current = true;
              navigator.vibrate?.(60);
              onTokenRef.current(value);
              return;
            }
          } catch {
            /* frame not ready; try the next one */
          }
        }
        timer = setTimeout(tick, 200);
      };
      tick();
    })();

    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
      stream?.getTracks().forEach((t) => t.stop());
    };
  }, []);

  async function decodePhoto(file: File) {
    setError(null);
    try {
      const decode = await getDecoder();
      if (!decode) throw new Error("no decoder");
      const bitmap = await createImageBitmap(file);
      const value = await decode(bitmap, true);
      bitmap.close();
      if (value) {
        found.current = true;
        onTokenRef.current(value);
      } else {
        setError("Na fotce jsem QR kód nenašel. Vyfoť ho zblízka a ostře, nebo opiš kód pod ním.");
      }
    } catch {
      setError("Fotku se nepodařilo přečíst. Opiš kód pod QR kódem.");
    } finally {
      if (photoInput.current) photoInput.current.value = "";
    }
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="relative aspect-square w-full overflow-hidden rounded-lg bg-black sm:max-w-sm">
        <video ref={video} className="h-full w-full object-cover" playsInline muted />
        {cameraOn ? (
          <div className="pointer-events-none absolute inset-[15%] rounded-lg border-4 border-white/80" />
        ) : (
          <div className="absolute inset-0 flex items-center justify-center p-6 text-center text-sm text-white/80">
            {error ?? (
              <span className="flex items-center gap-2">
                <Camera className="h-5 w-5" /> Zapínám kameru…
              </span>
            )}
          </div>
        )}
        <button
          type="button"
          onClick={onClose}
          aria-label="Zavřít kameru"
          className="absolute right-2 top-2 flex h-11 w-11 items-center justify-center rounded-full bg-black/60 text-white"
        >
          <X className="h-5 w-5" />
        </button>
      </div>
      {cameraOn && <p className="text-sm text-[var(--muted-foreground)]">Namiř kameru na QR kód v telefonu rodiče.</p>}
      {cameraOn && error && <p className="text-sm text-[var(--destructive)]">{error}</p>}

      <Button
        type="button"
        variant="outline"
        size="lg"
        className="w-full sm:w-auto"
        onClick={() => photoInput.current?.click()}
      >
        <ImageUp className="h-5 w-5" /> Vyfotit QR kód
      </Button>
      <input
        ref={photoInput}
        type="file"
        accept="image/*"
        capture="environment"
        className="hidden"
        onChange={(e) => e.target.files?.[0] && decodePhoto(e.target.files[0])}
      />
    </div>
  );
}
