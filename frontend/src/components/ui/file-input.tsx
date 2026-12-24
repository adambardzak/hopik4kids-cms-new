"use client";

import * as React from "react";
import { Upload } from "lucide-react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/** File picker without the browser's native widget: a button plus the chosen file name. */
export function FileInput({
  accept,
  onFile,
  fileName,
  label = "Vybrat soubor",
  disabled,
  className,
  inputRef,
}: {
  accept?: string;
  onFile: (file: File | null) => void;
  fileName?: string | null;
  label?: string;
  disabled?: boolean;
  className?: string;
  inputRef?: React.RefObject<HTMLInputElement | null>;
}) {
  const local = React.useRef<HTMLInputElement>(null);
  const ref = inputRef ?? local;
  return (
    <div className={cn("flex min-w-0 items-center gap-3", className)}>
      <Button type="button" variant="outline" size="sm" disabled={disabled} onClick={() => ref.current?.click()}>
        <Upload className="h-4 w-4" /> {label}
      </Button>
      <span className="min-w-0 truncate text-sm text-[var(--muted-foreground)]">{fileName || "Žádný soubor"}</span>
      <input
        ref={ref}
        type="file"
        accept={accept}
        className="hidden"
        onChange={(e) => {
          onFile(e.target.files?.[0] ?? null);
          e.target.value = "";
        }}
      />
    </div>
  );
}
