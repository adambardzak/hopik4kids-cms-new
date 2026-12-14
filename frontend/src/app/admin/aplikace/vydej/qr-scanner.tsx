"use client";

import { useEffect, useRef, useState } from "react";
import { Camera, ImageUp, X } from "lucide-react";
import { Button } from "@/components/ui/button";

// Native BarcodeDetector (Chrome on Android, Chrome/Edge on macOS); not in TS's DOM lib yet.
interface DetectedBarcode {
  rawValue: string;
}
interface BarcodeDetectorLike {
  detect(source: HTMLVideoElement | ImageBitmap): Promise<DetectedBarcode[]>;
}
interface BarcodeDetectorCtor {
  new (options?: { formats?: string[] }): BarcodeDetectorLike;
  getSupportedFormats?: () => Promise<string[]>;
}

async function createDetector(): Promise<BarcodeDetectorLike | null> {
  if (typeof window === "undefined" || !("BarcodeDetector" in window)) return null;
  const Ctor = (window as unknown as { BarcodeDetector: BarcodeDetectorCtor }).BarcodeDetector;
  try {
    const formats = (await Ctor.getSupportedFormats?.()) ?? ["qr_code"];
    return formats.includes("qr_code") ? new Ctor({ formats: ["qr_code"] }) : null;
  } catch {
    return null;
  }
}

/** "checking" until mounted; then whether this browser can read QR codes at all. */
export function useQrSupport(): "checking" | "yes" | "no" {
  const [state, setState] = useState<"checking" | "yes" | "no">("checking");
  useEffect(() => {
    createDetector().then((d) => setState(d ? "yes" : "no"));
  }, []);
  return state;
}

/**
 * Live camera QR reader. Calls onToken once with the first QR found, then stops the camera.
 * Falls back to a photo (also decoded with BarcodeDetector) when the camera isn't available.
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
      const detector = await createDetector();
      if (!detector) return;
      if (!navigator.mediaDevices?.getUserMedia) {
        setError("Kamera tu není dostupná. Vyfoť QR kód tlačítkem níže.");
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
            ? "Prohlížeč nemá povolený přístup ke kameře. Povol ho v nastavení stránky, nebo QR kód vyfoť."
            : "Kameru se nepodařilo zapnout. Zkus QR kód vyfotit.",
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
            const codes = await detector.detect(v);
            const value = codes.find((c) => c.rawValue.trim())?.rawValue.trim();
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
    const detector = await createDetector();
    if (!detector) return;
    try {
      const bitmap = await createImageBitmap(file);
      const codes = await detector.detect(bitmap);
      bitmap.close();
      const value = codes.find((c) => c.rawValue.trim())?.rawValue.trim();
      if (value) {
        found.current = true;
        onTokenRef.current(value);
      } else {
        setError("Na fotce jsem QR kód nenašel. Vyfoť ho zblízka a ostře.");
      }
    } catch {
      setError("Fotku se nepodařilo přečíst.");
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
