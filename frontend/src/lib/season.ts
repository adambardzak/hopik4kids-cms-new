import type { Program } from "./types";

export type SeasonScope = "current" | "past" | "all";

/** Last day the program runs: end of the term (clubs/schools) or of the camp. */
export function programEnd(p: Pick<Program, "validTo" | "endDate">): string | null {
  return p.validTo ?? p.endDate ?? null;
}

/** Ended = past its last day, or archived by hand. Mirrors the backend `scope` filter. */
export function isEnded(p: Pick<Program, "validTo" | "endDate" | "status">, today = new Date()): boolean {
  if (p.status === "archived") return true;
  const end = programEnd(p);
  if (!end) return false;
  const t = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;
  return end < t;
}

export function parseScope(v?: string): SeasonScope {
  return v === "past" || v === "all" ? v : "current";
}

export const SCOPE_LABELS: Record<SeasonScope, string> = {
  current: "Aktuální sezóna",
  past: "Minulé sezóny",
  all: "Vše",
};
