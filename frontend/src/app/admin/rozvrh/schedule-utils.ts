import type { ScheduleEntry } from "@/lib/types";

export const DAYS = ["Pondělí", "Úterý", "Středa", "Čtvrtek", "Pátek", "Sobota", "Neděle"];
export const DAYS_SHORT = ["Po", "Út", "St", "Čt", "Pá", "So", "Ne"];

export const TYPE_LABEL: Record<string, string> = { club: "Kroužek", school: "Škola" };

export function toMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(":").map(Number);
  return h * 60 + m;
}

export function fmtMinutes(min: number): string {
  const h = Math.floor(min / 60);
  const m = min % 60;
  return `${String(h).padStart(2, "0")}:${String(m).padStart(2, "0")}`;
}

export function addDays(iso: string, days: number): string {
  const d = new Date(iso + "T00:00:00Z");
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

/** Today in the browser's timezone (toISOString would give the UTC date). */
export function localIso(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

export function formatRange(weekStart: string): string {
  const start = new Date(weekStart + "T00:00:00Z");
  const end = new Date(start);
  end.setUTCDate(end.getUTCDate() + 6);
  const sameMonth = start.getUTCMonth() === end.getUTCMonth();
  const a = sameMonth
    ? `${start.getUTCDate()}.`
    : `${start.getUTCDate()}. ${start.getUTCMonth() + 1}.`;
  return `${a} – ${end.getUTCDate()}. ${end.getUTCMonth() + 1}. ${end.getUTCFullYear()}`;
}

export function formatDate(iso?: string | null): string {
  if (!iso) return "—";
  const d = new Date(iso + "T00:00:00Z");
  return `${d.getUTCDate()}. ${d.getUTCMonth() + 1}. ${d.getUTCFullYear()}`;
}

export function entryEnd(e: ScheduleEntry): number {
  const start = toMinutes(e.startTime);
  return e.endTime ? toMinutes(e.endTime) : start + (e.durationMin ?? 45);
}

/** Calm, distinguishable hues; assigned per location in a stable order. */
const LOCATION_HUES = [222, 160, 28, 292, 190, 346, 84, 250];

/** Colour token for a location; null location gets a neutral grey. */
export function locationColor(index: number | null): string {
  if (index == null || index < 0) return "hsl(220 9% 46%)";
  return `hsl(${LOCATION_HUES[index % LOCATION_HUES.length]} 62% 46%)`;
}

export interface Placed {
  entry: ScheduleEntry;
  lane: number;
  lanes: number; // lanes in this overlap cluster
  start: number;
  end: number;
}

/** Side-by-side packing: overlapping lessons share the column width. */
export function packDay(list: ScheduleEntry[]): Placed[] {
  const sorted = [...list].sort(
    (a, b) => toMinutes(a.startTime) - toMinutes(b.startTime) || entryEnd(b) - entryEnd(a),
  );
  const out: Placed[] = [];
  let cluster: Placed[] = [];
  let clusterEnd = -1;
  let laneEnds: number[] = [];

  const flush = () => {
    for (const p of cluster) p.lanes = Math.max(1, laneEnds.length);
    out.push(...cluster);
    cluster = [];
    laneEnds = [];
  };

  for (const entry of sorted) {
    const start = toMinutes(entry.startTime);
    const end = Math.max(entryEnd(entry), start + 20);
    if (cluster.length && start >= clusterEnd) flush();
    let lane = laneEnds.findIndex((e) => e <= start);
    if (lane === -1) {
      lane = laneEnds.length;
      laneEnds.push(end);
    } else laneEnds[lane] = end;
    clusterEnd = cluster.length ? Math.max(clusterEnd, end) : end;
    cluster.push({ entry, lane, lanes: 1, start, end });
  }
  flush();
  return out;
}
