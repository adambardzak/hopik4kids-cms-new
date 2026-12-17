import type {
  AdminChallenge,
  ChallengeGoalKind,
  ChallengeType,
  PointsReason,
  ProfileKind,
  ReportReason,
  RewardType,
  SubscriptionSource,
  WardrobeSlot,
  WorkoutSource,
  WorkoutType,
} from "./types";

/** Czech plural: 1 / 2–4 / 5+ (and 0). */
export function plural(n: number, one: string, few: string, many: string): string {
  const abs = Math.abs(n);
  return abs === 1 ? one : abs >= 2 && abs <= 4 ? few : many;
}

const nf = new Intl.NumberFormat("cs-CZ");
const kmf = new Intl.NumberFormat("cs-CZ", { maximumFractionDigits: 2 });

export const formatNumber = (n: number) => nf.format(n);
export const metersToKm = (m: number) => kmf.format(m / 1000);

export const CHALLENGE_TYPE_LABELS: Record<ChallengeType, string> = {
  steps: "Kroky",
  distance: "Vzdálenost",
  manual: "Ruční",
  workout_count: "Počet tréninků",
  workout_minutes: "Minuty tréninků",
  workout_distance: "Vzdálenost tréninků",
};

export const isWorkoutChallenge = (t: ChallengeType) =>
  t === "workout_count" || t === "workout_minutes" || t === "workout_distance";

// --- v2: profiles, workouts, wardrobe (docs/app-v2.md) ---

export const PROFILE_KIND_LABELS: Record<ProfileKind, string> = {
  adult: "Dospělý",
  kindergarten: "Školkový",
  school: "Školní",
};

/** Audience of a challenge in the plural ("pro dospělé"). */
export const AUDIENCE_LABELS: Record<ProfileKind, string> = {
  adult: "Dospělí",
  kindergarten: "Školkové děti",
  school: "Školní děti",
};

export const WORKOUT_TYPE_LABELS: Record<WorkoutType, string> = {
  run: "Běh",
  ride: "Kolo",
  walk: "Chůze",
  hike: "Túra",
  gym: "Posilovna",
  other: "Jiný",
};

export const WORKOUT_SOURCE_LABELS: Record<WorkoutSource, string> = {
  healthkit: "Apple Zdraví",
  health_connect: "Health Connect",
  app: "Nahráno v appce",
};

export const REPORT_REASON_LABELS: Record<ReportReason, string> = {
  inappropriate: "Nevhodný obsah",
  spam: "Spam",
  privacy: "Soukromí",
  other: "Jiné",
};

export const WARDROBE_SLOT_LABELS: Record<WardrobeSlot, string> = {
  hat: "Pokrývka hlavy",
  glasses: "Brýle",
  scarf: "Šála",
  shirt: "Tričko a doplňky",
  shoes: "Boty",
  color: "Barva Hopíka",
};

/** Seconds → "1 h 05 min" / "42 min". */
export function formatDuration(sec: number): string {
  const min = Math.round(sec / 60);
  const h = Math.floor(min / 60);
  return h > 0 ? `${h} h ${String(min % 60).padStart(2, "0")} min` : `${min} min`;
}

export const POINTS_REASON_LABELS: Record<PointsReason, string> = {
  challenge_completed: "Splněná výzva",
  redemption: "Výměna odměny",
  redemption_refund: "Vrácené body",
  admin_adjustment: "Úprava od Hopíka",
};

export const pointsLabel = (n: number) => `${formatNumber(n)} ${plural(n, "bod", "body", "bodů")}`;
export const daysLabel = (n: number) => `${n} ${plural(n, "den", "dny", "dní")}`;

/** Amount of the challenge metric in words: "10 000 kroků" / "2,5 km". Distance is in meters. */
export function metricAmount(type: ChallengeType, value: number): string {
  if (type === "distance" || type === "workout_distance") return `${metersToKm(value)} km`;
  if (type === "workout_count") return `${formatNumber(value)} ${plural(value, "trénink", "tréninky", "tréninků")}`;
  if (type === "workout_minutes") return `${formatNumber(value)} min`;
  return `${formatNumber(value)} ${plural(value, "krok", "kroky", "kroků")}`;
}

/** The goal in words, e.g. "10 000 kroků denně, 3 dny" or "celkem 20 km". */
export function goalText(c: {
  type: ChallengeType;
  goalKind: ChallengeGoalKind;
  target: number | null;
  dailyTarget: number | null;
  requiredDays: number | null;
}): string {
  if (c.goalKind === "manual" || c.type === "manual") return "Splnění potvrdí v aplikaci";
  if (c.goalKind === "total") return c.target ? `celkem ${metricAmount(c.type, c.target)}` : "—";
  if (!c.dailyTarget || !c.requiredDays) return "—";
  return `${metricAmount(c.type, c.dailyTarget)} denně, ${daysLabel(c.requiredDays)}`;
}

/** Progress of one profile in words (current/target are steps, meters, days or 0/1 depending on the goal). */
export function progressText(
  c: Pick<AdminChallenge, "type" | "goalKind"> | undefined,
  current: number,
  target: number,
): string {
  if (!c) return `${formatNumber(current)} / ${formatNumber(target)}`;
  if (c.goalKind === "manual") return current >= target ? "Potvrzeno" : "Nepotvrzeno";
  if (c.goalKind === "daily") return `splněné dny ${current} / ${target}`;
  if (c.type === "distance" || c.type === "workout_distance")
    return `${metersToKm(current)} / ${metersToKm(target)} km`;
  if (c.type === "workout_minutes") return `${formatNumber(current)} / ${formatNumber(target)} min`;
  return `${formatNumber(current)} / ${formatNumber(target)}`;
}

/** YYYY-MM-DD → "12. 1. 2027". */
export function formatDay(iso: string): string {
  const [y, m, d] = iso.split("-").map(Number);
  return `${d}. ${m}. ${y}`;
}

export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("cs-CZ", {
    dateStyle: "short",
    timeStyle: "short",
    timeZone: "Europe/Prague",
  });
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return "—";
  return new Date(iso).toLocaleDateString("cs-CZ", { timeZone: "Europe/Prague" });
}

// --- Europe/Prague wall time (challenges are defined in Prague days) ---

const pragueParts = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Europe/Prague",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

/** Instant → "YYYY-MM-DDTHH:mm" in Prague (value for a datetime-local input). */
export function toPragueLocal(instant: string | Date): string {
  const parts = Object.fromEntries(
    pragueParts.formatToParts(new Date(instant)).map((p) => [p.type, p.value]),
  );
  return `${parts.year}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}`;
}

/** "YYYY-MM-DDTHH:mm" as Prague wall time → ISO instant, independent of the browser's zone. */
export function fromPragueLocal(local: string): string {
  const [date, time = "00:00"] = local.split("T");
  const [y, mo, d] = date.split("-").map(Number);
  const [h, mi] = time.split(":").map(Number);
  const asUtc = Date.UTC(y, mo - 1, d, h, mi);
  // Offset of Prague at that moment (1 or 2 h); a second pass handles the DST switch day.
  let guess = asUtc;
  for (let i = 0; i < 2; i++) {
    const wall = toPragueLocal(new Date(guess));
    const [wd, wt] = wall.split("T");
    const [wy, wmo, wdd] = wd.split("-").map(Number);
    const [wh, wmi] = wt.split(":").map(Number);
    guess = asUtc - (Date.UTC(wy, wmo - 1, wdd, wh, wmi) - guess);
  }
  return new Date(guess).toISOString();
}

/** Today in Prague as YYYY-MM-DD. */
export function pragueToday(): string {
  return toPragueLocal(new Date()).slice(0, 10);
}

/** YYYY-MM-DD plus n days. */
export function addDays(day: string, n: number): string {
  const [y, m, d] = day.split("-").map(Number);
  const t = new Date(Date.UTC(y, m - 1, d + n));
  return t.toISOString().slice(0, 10);
}

/** Inclusive length of start..end in days (0 if invalid). */
export function dayCount(start: string, end: string): number {
  if (!start || !end) return 0;
  const a = Date.parse(`${start}T00:00:00Z`);
  const b = Date.parse(`${end}T00:00:00Z`);
  if (Number.isNaN(a) || Number.isNaN(b)) return 0;
  return Math.round((b - a) / 86_400_000) + 1;
}

/** Backend default for syncGraceUntil: noon (Prague) of the day after the end, as datetime-local. */
export const defaultGraceLocal = (endsOn: string) => `${addDays(endsOn, 1)}T12:00`;

// --- rewards ---

export const REWARD_TYPE_LABELS: Record<RewardType, string> = {
  code: "Slevový kód",
  physical: "Věcná odměna",
};

/** availableUntil is exclusive; the date input shows the last day it can still be redeemed (Prague). */
export function lastAvailableDay(availableUntil: string): string {
  return toPragueLocal(new Date(new Date(availableUntil).getTime() - 1)).slice(0, 10);
}

/** Last day (YYYY-MM-DD, inclusive) → exclusive instant: midnight Prague after that day. */
export function availableUntilFromDay(day: string): string {
  return fromPragueLocal(`${addDays(day, 1)}T00:00`);
}

// --- subscriptions (docs/family-app.md §10) ---

export const SUBSCRIPTION_SOURCE_LABELS: Record<SubscriptionSource, string> = {
  store: "Obchod",
  manual: "Ručně",
};

/** RevenueCat event types; unknown ones are shown as they come. */
export const SUBSCRIPTION_EVENT_LABELS: Record<string, string> = {
  INITIAL_PURCHASE: "Nákup",
  RENEWAL: "Obnovení",
  CANCELLATION: "Vypnuté obnovování",
  UNCANCELLATION: "Obnovování zase zapnuté",
  EXPIRATION: "Vypršelo",
  BILLING_ISSUE: "Problém s platbou",
  PRODUCT_CHANGE: "Změna produktu",
  NON_RENEWING_PURCHASE: "Jednorázový nákup",
  SUBSCRIPTION_EXTENDED: "Prodlouženo",
  TEMPORARY_ENTITLEMENT_GRANT: "Dočasný přístup",
  SUBSCRIPTION_PAUSED: "Pozastaveno",
  TRANSFER: "Převod",
  TEST: "Test",
};

export const STORE_LABELS: Record<string, string> = {
  APP_STORE: "App Store",
  MAC_APP_STORE: "App Store",
  PLAY_STORE: "Google Play",
};

// --- routes (Google encoded polyline, precision 5; docs/app-v2.md §2) ---

/** Decodes an encoded polyline into [lat, lng] pairs; an invalid string gives what was read so far. */
export function decodePolyline(encoded: string): [number, number][] {
  const out: [number, number][] = [];
  let index = 0;
  let lat = 0;
  let lng = 0;
  const next = (): number | null => {
    let result = 0;
    let shift = 0;
    let b: number;
    do {
      if (index >= encoded.length) return null;
      b = encoded.charCodeAt(index++) - 63;
      if (b < 0 || b > 63) return null;
      result |= (b & 0x1f) << shift;
      shift += 5;
    } while (b >= 0x20);
    return result & 1 ? ~(result >> 1) : result >> 1;
  };
  while (index < encoded.length) {
    const dLat = next();
    const dLng = next();
    if (dLat == null || dLng == null) break;
    lat += dLat;
    lng += dLng;
    out.push([lat / 1e5, lng / 1e5]);
  }
  return out;
}
