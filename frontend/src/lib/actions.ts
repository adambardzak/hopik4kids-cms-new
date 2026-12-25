"use server";

import { revalidatePath } from "next/cache";
import { api, ApiRequestError } from "@/lib/api";
import type {
  AdminChallengeInput,
  AdminRewardInput,
  AdminSponsorInput,
  ChildHistory,
  LessonDetail,
  LessonSummary,
  PickupRow,
  PrPlanItem,
  PrPlanShift,
  SchoolContractInput,
  WardrobeItemInput,
  WaitlistEntry,
} from "@/lib/types";

export interface ActionResult {
  ok: boolean;
  error?: string;
}

/** Next's redirect() throws a special error whose digest starts with NEXT_REDIRECT — must re-throw. */
function isRedirect(e: unknown): boolean {
  return (
    typeof e === "object" &&
    e !== null &&
    "digest" in e &&
    typeof (e as { digest: unknown }).digest === "string" &&
    (e as { digest: string }).digest.startsWith("NEXT_REDIRECT")
  );
}

async function run(fn: () => Promise<unknown>, revalidate?: string): Promise<ActionResult> {
  try {
    await fn();
    if (revalidate) revalidatePath(revalidate);
    return { ok: true };
  } catch (e) {
    if (isRedirect(e)) throw e; // let session-expiry redirect propagate
    if (e instanceof ApiRequestError) return { ok: false, error: e.message };
    return { ok: false, error: "Neočekávaná chyba" };
  }
}

// --- registrations ---
export async function cancelRegistration(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/registrations/${id}/cancel`, { method: "POST" }), "/admin/registrace");
}

export async function moveRegistration(id: string, programId: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/registrations/${id}/move?program=${encodeURIComponent(programId)}`, { method: "POST" }),
    "/admin/registrace",
  );
}

export async function confirmProgramOpening(
  programId: string,
): Promise<{ ok: boolean; total?: number; sent?: number; failed?: number; error?: string }> {
  try {
    const r = await api<{ total: number; sent: number; failed: number }>(
      `/admin/api/registrations/confirm-opening?program=${encodeURIComponent(programId)}`,
      { method: "POST" },
    );
    revalidatePath("/admin/programy");
    revalidatePath("/admin/registrace");
    return { ok: true, ...r };
  } catch (e) {
    if (isRedirect(e)) throw e;
    if (e instanceof ApiRequestError) return { ok: false, error: e.message };
    return { ok: false, error: "Neočekávaná chyba" };
  }
}

export async function updateParentName(id: string, parentName: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/registrations/${id}/parent-name`, { method: "POST", body: { parentName } }),
    "/admin/registrace",
  );
}

export async function setPaymentStatus(id: string, status: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/registrations/${id}/payment-status?status=${status}`, { method: "POST" }),
    "/admin/registrace",
  );
}

// --- programs ---
export async function saveProgram(id: string | null, body: unknown): Promise<ActionResult & { id?: string }> {
  let savedId: string | undefined = id ?? undefined;
  const res = await run(async () => {
    const saved = await (id
      ? api<{ id: string }>(`/admin/api/programs/${id}`, { method: "PUT", body })
      : api<{ id: string }>(`/admin/api/programs`, { method: "POST", body }));
    savedId = saved?.id ?? savedId;
  }, "/admin/programy");
  return { ...res, id: savedId };
}

/** Dates of a program's lessons that are cancelled (e.g. a kindergarten cannot that day). */
export async function fetchSkippedDates(program: string): Promise<{ ok: boolean; dates: string[] }> {
  try {
    const dates = await api<string[]>(`/admin/api/schedule/overrides/skipped-dates?program=${encodeURIComponent(program)}`);
    return { ok: true, dates };
  } catch {
    return { ok: false, dates: [] };
  }
}

/** Makes the cancelled lessons of a program exactly these dates (restores the rest). */
export async function saveSkippedDates(program: string, dates: string[]): Promise<ActionResult> {
  return run(
    () =>
      api(`/admin/api/schedule/overrides/skipped-dates?program=${encodeURIComponent(program)}`, {
        method: "PUT",
        body: dates,
      }),
    "/admin/rozvrh",
  );
}

export async function deleteProgram(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/programs/${id}`, { method: "DELETE" }), "/admin/programy");
}

// --- articles ---
export async function saveArticle(id: string | null, body: unknown): Promise<ActionResult> {
  return run(
    () =>
      id
        ? api(`/admin/api/articles/${id}`, { method: "PUT", body })
        : api(`/admin/api/articles`, { method: "POST", body }),
    "/admin/aktuality",
  );
}

/** Like saveArticle, but returns the id so a new draft can switch the editor to its own address. */
export async function saveArticleDraft(
  id: string | null,
  body: unknown,
): Promise<ActionResult & { id?: string; published?: boolean }> {
  let saved: { id: string; published: boolean } | undefined;
  const res = await run(async () => {
    saved = await (id
      ? api<{ id: string; published: boolean }>(`/admin/api/articles/${id}`, { method: "PUT", body })
      : api<{ id: string; published: boolean }>(`/admin/api/articles`, { method: "POST", body }));
  }, "/admin/aktuality");
  return { ...res, id: saved?.id ?? id ?? undefined, published: saved?.published };
}

export async function deleteArticle(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/articles/${id}`, { method: "DELETE" }), "/admin/aktuality");
}

// --- locations ---
export async function saveLocation(id: string | null, body: unknown): Promise<ActionResult> {
  return run(
    () =>
      id
        ? api(`/admin/api/locations/${id}`, { method: "PUT", body })
        : api(`/admin/api/locations`, { method: "POST", body }),
    "/admin/mista",
  );
}

export async function deleteLocation(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/locations/${id}`, { method: "DELETE" }), "/admin/mista");
}

// --- family app ---
const SCHOOLS_PATH = "/admin/aplikace/skoly";
const CREWS_PATH = "/admin/aplikace/party";

/** Starts the register download in the background; the page shows progress via the summary. */
export async function startSchoolImport(): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/schools/import`, { method: "POST" }), SCHOOLS_PATH);
}

export async function deleteCrew(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/crews/${id}`, { method: "DELETE" }), CREWS_PATH);
}

export async function removeCrewMember(crewId: string, profileId: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/family-app/crews/${crewId}/members/${profileId}`, { method: "DELETE" }),
    CREWS_PATH,
  );
}

const CHALLENGES_PATH = "/admin/aplikace/vyzvy";
const FAMILIES_PATH = "/admin/aplikace/rodiny";

export async function saveChallenge(id: string | null, body: AdminChallengeInput): Promise<ActionResult> {
  return run(
    () =>
      id
        ? api(`/admin/api/family-app/challenges/${id}`, { method: "PUT", body })
        : api(`/admin/api/family-app/challenges`, { method: "POST", body }),
    CHALLENGES_PATH,
  );
}

export async function publishChallenge(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/challenges/${id}/publish`, { method: "POST" }), CHALLENGES_PATH);
}

export async function archiveChallenge(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/challenges/${id}/archive`, { method: "POST" }), CHALLENGES_PATH);
}

export async function deleteChallenge(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/challenges/${id}`, { method: "DELETE" }), CHALLENGES_PATH);
}

/** Points belong to a profile of the household (docs/app-v2.md §1). */
export async function adjustFamilyPoints(
  familyId: string,
  profileId: string,
  delta: number,
  note: string,
): Promise<ActionResult> {
  return run(
    () =>
      api(`/admin/api/family-app/families/${familyId}/points`, { method: "POST", body: { profileId, delta, note } }),
    `${FAMILIES_PATH}/${familyId}`,
  );
}

/** Free access through `until` (YYYY-MM-DD, inclusive); `until: null` revokes it. */
export async function setFamilyPremium(
  familyId: string,
  until: string | null,
  note: string | null,
): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/family-app/families/${familyId}/premium`, { method: "PUT", body: { until, note } }),
    `${FAMILIES_PATH}/${familyId}`,
  );
}

export async function deleteFamily(familyId: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/families/${familyId}`, { method: "DELETE" }), FAMILIES_PATH);
}

const WORKOUTS_PATH = "/admin/aplikace/treninky";
const REPORTS_PATH = "/admin/aplikace/nahlaseni";
const WARDROBE_PATH = "/admin/aplikace/satnik";

/** Soft delete with XP and challenge recalculation (docs/app-v2.md §3.6). */
export async function deleteWorkout(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/workouts/${id}`, { method: "DELETE" }), WORKOUTS_PATH);
}

/** "Odstranit": hides the reported photo, or the whole workout when no photo was reported. */
export async function removeReportedContent(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/reports/${id}/remove`, { method: "POST" }), REPORTS_PATH);
}

export async function dismissReport(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/reports/${id}/dismiss`, { method: "POST" }), REPORTS_PATH);
}

/** `key` only on create; it never changes afterwards (the app draws items by key). */
export async function saveWardrobeItem(id: string | null, body: WardrobeItemInput): Promise<ActionResult> {
  return run(
    () =>
      id
        ? api(`/admin/api/family-app/wardrobe/${id}`, { method: "PUT", body })
        : api(`/admin/api/family-app/wardrobe`, { method: "POST", body }),
    WARDROBE_PATH,
  );
}

const REWARDS_PATH = "/admin/aplikace/odmeny";
const SPONSORS_PATH = "/admin/aplikace/sponzori";
const PICKUP_PATH = "/admin/aplikace/vydej";

export async function saveReward(id: string | null, body: AdminRewardInput): Promise<ActionResult> {
  return run(
    () =>
      id
        ? api(`/admin/api/family-app/rewards/${id}`, { method: "PUT", body })
        : api(`/admin/api/family-app/rewards`, { method: "POST", body }),
    REWARDS_PATH,
  );
}

export async function deleteReward(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/rewards/${id}`, { method: "DELETE" }), REWARDS_PATH);
}

export async function saveSponsor(id: string | null, body: AdminSponsorInput): Promise<ActionResult> {
  const res = await run(
    () =>
      id
        ? api(`/admin/api/family-app/sponsors/${id}`, { method: "PUT", body })
        : api(`/admin/api/family-app/sponsors`, { method: "POST", body }),
    SPONSORS_PATH,
  );
  if (res.ok) revalidatePath(REWARDS_PATH); // rewards show sponsor names
  return res;
}

export async function deleteSponsor(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/family-app/sponsors/${id}`, { method: "DELETE" }), SPONSORS_PATH);
}

export interface PickupResult extends ActionResult {
  row?: PickupRow;
  /** Backend error code, e.g. NOT_FOUND for an unknown QR. */
  code?: string;
}

async function pickupCall(fn: () => Promise<PickupRow>): Promise<PickupResult> {
  try {
    const row = await fn();
    return { ok: true, row };
  } catch (e) {
    if (isRedirect(e)) throw e;
    if (e instanceof ApiRequestError) {
      return { ok: false, error: e.message, code: e.status === 404 ? "NOT_FOUND" : e.code };
    }
    return { ok: false, error: "Neočekávaná chyba" };
  }
}

/** Read-only lookup by the QR token or the short XXXX-XXXX code shown under it. */
export async function scanPickup(input: { token: string } | { code: string }): Promise<PickupResult> {
  return pickupCall(() =>
    api<PickupRow>("/admin/api/family-app/pickups/scan", { method: "POST", body: input }),
  );
}

export async function handOverPickup(redemptionId: string): Promise<PickupResult> {
  const res = await pickupCall(() =>
    api<PickupRow>(`/admin/api/family-app/redemptions/${redemptionId}/hand-over`, { method: "POST" }),
  );
  revalidatePath(PICKUP_PATH);
  return res;
}

// --- users ---
export async function inviteUser(email: string, role: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/users/invite`, { method: "POST", body: { email, role } }), "/admin/tym");
}

export async function changeUserRole(id: string, role: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/users/${id}/role?role=${role}`, { method: "POST" }), "/admin/tym");
}

export async function setUserHourlyRate(id: string, rate: number | null): Promise<ActionResult> {
  const qs = rate == null ? "" : `?rate=${rate}`;
  return run(() => api(`/admin/api/users/${id}/hourly-rate${qs}`, { method: "POST" }), "/admin/tym");
}

export async function deactivateUser(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/users/${id}/deactivate`, { method: "POST" }), "/admin/tym");
}

// --- attendance ---
export async function saveAttendance(
  program: string,
  date: string,
  entries: { childId: string; status: string | null; note?: string | null }[],
): Promise<ActionResult> {
  return run(() =>
    api(`/admin/api/attendance?program=${program}&date=${date}`, {
      method: "PUT",
      body: { entries },
    }),
  );
}

export async function fetchAttendanceRoster(program: string, date: string) {
  const { getAttendanceRoster } = await import("@/lib/admin-data");
  try {
    const res = await getAttendanceRoster(program, date);
    return { ok: true as const, items: res.items };
  } catch {
    return { ok: false as const, items: [] };
  }
}

export async function fetchAttendanceStats(program: string) {
  const { getAttendanceStats } = await import("@/lib/admin-data");
  try {
    const stats = await getAttendanceStats(program);
    return { ok: true as const, stats };
  } catch {
    return { ok: false as const, stats: null };
  }
}

// --- billing ---
export async function createInvoice(registrationId: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/billing/invoices?registration=${registrationId}`, { method: "POST" }),
    "/admin/fakturace",
  );
}

export async function markInvoicePaid(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/billing/invoices/${id}/paid`, { method: "POST" }), "/admin/fakturace");
}

export async function setInvoicePaidAmount(id: string, amount: number | null): Promise<ActionResult> {
  const q = amount == null ? "" : `?amount=${amount}`;
  return run(
    () => api(`/admin/api/billing/invoices/${id}/paid-amount${q}`, { method: "POST" }),
    "/admin/fakturace",
  );
}

export async function cancelInvoice(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/billing/invoices/${id}/cancel`, { method: "POST" }), "/admin/fakturace");
}

/** Issue a credit note (dobropis) for an invoice — cancels the invoice. */
export async function createCreditNote(invoiceId: string, reason?: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/billing/credit-notes`, { method: "POST", body: { invoiceId, reason } }),
    "/admin/fakturace",
  );
}

/** Send a credit note PDF to the payer by email. */
export async function sendCreditNoteEmail(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/billing/credit-notes/${id}/send`, { method: "POST" }), "/admin/fakturace");
}

export async function saveSupplierSettings(body: unknown): Promise<ActionResult> {
  return run(() => api(`/admin/api/billing/supplier`, { method: "PUT", body }), "/admin/fakturace");
}

/** Create invoice and return its id (for opening the PDF). */
export async function createInvoiceReturningId(
  registrationId: string,
): Promise<{ ok: boolean; id?: string; error?: string }> {
  try {
    const inv = await api<{ id: string }>(
      `/admin/api/billing/invoices?registration=${registrationId}`,
      { method: "POST" },
    );
    return { ok: true, id: inv.id };
  } catch (e) {
    if (isRedirect(e)) throw e;
    if (e instanceof ApiRequestError) return { ok: false, error: e.message };
    return { ok: false, error: "Neočekávaná chyba" };
  }
}

export async function lookupAres(ico: string): Promise<{
  ok: boolean;
  data?: { name?: string | null; address?: string | null; dic?: string | null };
  error?: string;
}> {
  try {
    const { aresLookup } = await import("@/lib/admin-data");
    const data = await aresLookup(ico);
    return { ok: true, data };
  } catch (e) {
    if (isRedirect(e)) throw e;
    if (e instanceof ApiRequestError) return { ok: false, error: e.message };
    return { ok: false, error: "Nepodařilo se načíst z ARESu" };
  }
}

export async function sendInvoiceEmail(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/billing/invoices/${id}/send`, { method: "POST" }), "/admin/fakturace");
}

// --- school contracts (faktury školky) ---

/** Create or update a kindergarten: lesson fields are written through to its program. */
export async function saveSchoolContract(
  id: string | null,
  body: SchoolContractInput,
): Promise<ActionResult> {
  return run(
    () =>
      api(`/admin/api/billing/school-contracts${id ? `/${id}` : ""}`, {
        method: id ? "PUT" : "POST",
        body,
      }),
    "/admin/fakturace",
  );
}

/** Removes the billing record only — the program stays in the calendar. */
export async function deleteSchoolContract(id: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/billing/school-contracts/${id}`, { method: "DELETE" }),
    "/admin/fakturace",
  );
}

/** Issue an invoice to a kindergarten; returns the new invoice id (to open its PDF). */
export async function createSchoolInvoice(
  id: string,
  body: { periodFrom?: string | null; periodTo?: string | null; lessonCount?: number | null; totalAmount?: number | null },
): Promise<{ ok: boolean; id?: string; error?: string }> {
  try {
    const inv = await api<{ id: string }>(`/admin/api/billing/school-contracts/${id}/invoice`, {
      method: "POST",
      body,
    });
    revalidatePath("/admin/fakturace");
    return { ok: true, id: inv.id };
  } catch (e) {
    if (isRedirect(e)) throw e;
    if (e instanceof ApiRequestError) return { ok: false, error: e.message };
    return { ok: false, error: "Neočekávaná chyba" };
  }
}

// --- bulk email ---
export async function fetchBulkRecipients(programs: string[]): Promise<{ ok: boolean; emails: string[] }> {
  try {
    const { getBulkRecipients } = await import("@/lib/admin-data");
    const res = await getBulkRecipients(programs);
    return { ok: true, emails: res.items };
  } catch {
    return { ok: false, emails: [] };
  }
}

export async function sendBulkEmail(
  programs: string[],
  subject: string,
  body: string,
  testTo?: string,
): Promise<{ ok: boolean; result?: { total: number; sent: number; failed: number; started: boolean }; error?: string }> {
  try {
    const result = await api<{ total: number; sent: number; failed: number; started: boolean }>("/admin/api/bulk-email", {
      method: "POST",
      body: { programs, subject, body, testTo: testTo || null },
    });
    return { ok: true, result };
  } catch (e) {
    if (isRedirect(e)) throw e;
    if (e instanceof ApiRequestError) return { ok: false, error: e.message };
    return { ok: false, error: "Odeslání selhalo" };
  }
}

// --- waitlist ---

export async function fetchWaitlist(program: string): Promise<{ ok: boolean; items: WaitlistEntry[] }> {
  try {
    const { listWaitlist } = await import("@/lib/admin-data");
    const res = await listWaitlist(program);
    return { ok: true, items: res.items };
  } catch {
    return { ok: false, items: [] };
  }
}

export async function setWaitlistStatus(id: string, status: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/waitlist/${id}/status?status=${status}`, { method: "POST" }), "/admin/registrace");
}

export async function deleteWaitlistEntry(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/waitlist/${id}`, { method: "DELETE" }), "/admin/registrace");
}

// --- documents ---
export async function saveDocument(id: string | null, body: unknown): Promise<ActionResult> {
  return run(
    () =>
      id
        ? api(`/admin/api/documents/${id}`, { method: "PUT", body })
        : api(`/admin/api/documents`, { method: "POST", body }),
    "/admin/dokumenty",
  );
}

export async function deleteDocument(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/documents/${id}`, { method: "DELETE" }), "/admin/dokumenty");
}

// --- shifts (prd §7.4) ---
export async function signupShift(programId: string, date: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/shifts/signup`, { method: "POST", body: { programId, date } }), "/admin/smeny");
}

export async function cancelShift(signupId: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/shifts/${signupId}`, { method: "DELETE" }), "/admin/smeny");
}

export async function approveShift(signupId: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/shifts/${signupId}/approve`, { method: "POST" }), "/admin/smeny");
}

export async function rejectShift(signupId: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/shifts/${signupId}/reject`, { method: "POST" }), "/admin/smeny");
}

// --- schedule overrides (prd §7.4) ---
export async function cancelLesson(programId: string, originalDate: string, note?: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/schedule/overrides/cancel`, { method: "POST", body: { programId, originalDate, note } }), "/admin/rozvrh");
}

export async function moveLesson(body: {
  programId: string; originalDate: string; newDate: string; newTime: string; durationMin?: number | null; locationId?: string | null; note?: string;
}): Promise<ActionResult> {
  return run(() => api(`/admin/api/schedule/overrides/move`, { method: "POST", body }), "/admin/rozvrh");
}

export async function addOneOffLesson(body: {
  programId?: string | null; title?: string | null; date: string; time: string; durationMin?: number | null; locationId?: string | null; note?: string; trainersNeeded?: number | null; adminOnly?: boolean;
}): Promise<ActionResult> {
  return run(() => api(`/admin/api/schedule/overrides/one-off`, { method: "POST", body }), "/admin/rozvrh");
}

export async function deleteOverride(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/schedule/overrides/${id}`, { method: "DELETE" }), "/admin/rozvrh");
}

// --- work logs (výkazy práce, prd todo #3) ---
export async function createWorkLog(body: {
  workDate: string;
  hours: number;
  note?: string;
  programId?: string;
  /** Whose report the row goes to (admin only). */
  trainerId?: string;
}): Promise<ActionResult> {
  return run(() => api(`/admin/api/work-logs`, { method: "POST", body }), "/admin/vykazy");
}

/** Spreadsheet-style entry: replaces the caller's manual rows of the month with these lines. */
export async function saveWorkLogMonth(
  period: string,
  lines: { workDate: string; hours: number; note?: string; programId?: string }[],
): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/work-logs/month?period=${encodeURIComponent(period)}`, { method: "PUT", body: lines }),
    "/admin/vykazy",
  );
}

export async function updateWorkLog(
  id: string,
  body: { workDate: string; hours: number; note?: string; programId?: string },
): Promise<ActionResult> {
  return run(() => api(`/admin/api/work-logs/${id}`, { method: "PUT", body }), "/admin/vykazy");
}

export async function deleteWorkLog(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/work-logs/${id}`, { method: "DELETE" }), "/admin/vykazy");
}

// --- monthly work reports ---
export async function submitWorkReport(period: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/work-reports/mine/submit?period=${period}`, { method: "POST" }), "/admin/vykazy");
}

export async function approveWorkReport(userId: string, period: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/work-reports/${userId}/${period}/approve`, { method: "POST" }), "/admin/vykazy");
}

export async function returnWorkReport(userId: string, period: string, note: string): Promise<ActionResult> {
  return run(
    () => api(`/admin/api/work-reports/${userId}/${period}/return`, { method: "POST", body: { note } }),
    "/admin/vykazy",
  );
}

export async function setWorkLogStatus(id: string, status: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/work-logs/${id}/status?status=${status}`, { method: "POST" }), "/admin/vykazy");
}

export async function seedWorkLogsFromShifts(
  from: string,
  to: string,
): Promise<{ ok: boolean; created?: number; error?: string }> {
  try {
    const res = await api<{ created: number }>(
      `/admin/api/work-logs/seed-from-shifts?from=${from}&to=${to}`,
      { method: "POST" },
    );
    return { ok: true, created: res.created };
  } catch (e) {
    if (isRedirect(e)) throw e;
    if (e instanceof ApiRequestError) return { ok: false, error: e.message };
    return { ok: false, error: "Import ze směn selhal" };
  }
}

// --- records (doklady, prd todo #8) ---
export async function deleteRecord(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/records/${id}`, { method: "DELETE" }), "/admin/doklady");
}

// --- payment-confirmation backfill ---
export async function getPendingConfirmations(): Promise<number> {
  try {
    const r = await api<{ pending: number }>(`/admin/api/billing/payment-confirmations/pending`);
    return r.pending;
  } catch {
    return 0;
  }
}

export async function sendTestConfirmation(to: string): Promise<{ ok: boolean; error?: string }> {
  try {
    const r = await api<{ sent: number }>(`/admin/api/billing/payment-confirmations/test?to=${encodeURIComponent(to)}`, { method: "POST" });
    return r.sent > 0 ? { ok: true } : { ok: false, error: "Odeslání testu selhalo" };
  } catch (e) {
    return { ok: false, error: e instanceof Error ? e.message : "Chyba" };
  }
}

export async function sendPendingConfirmations(): Promise<{ ok: boolean; sent?: number; failed?: number; error?: string }> {
  try {
    const r = await api<{ sent: number; failed: number }>(`/admin/api/billing/payment-confirmations/send-pending`, { method: "POST" });
    return { ok: true, sent: r.sent, failed: r.failed };
  } catch (e) {
    return { ok: false, error: e instanceof Error ? e.message : "Chyba" };
  }
}

export async function backfillWorkLogsFromShifts(): Promise<{ ok: boolean; created?: number; error?: string }> {
  try {
    const r = await api<{ created: number }>(`/admin/api/work-logs/backfill-from-shifts`, { method: "POST" });
    return { ok: true, created: r.created };
  } catch (e) {
    return { ok: false, error: e instanceof Error ? e.message : "Chyba" };
  }
}

// --- PR notes on shifts ---
export async function addShiftNote(programId: string, date: string, text: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/shifts/notes`, { method: "POST", body: { programId, date, text } }), "/admin/smeny");
}

export async function deleteShiftNote(noteId: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/shifts/notes/${noteId}`, { method: "DELETE" }), "/admin/smeny");
}

// --- PR week planner ---
export async function fetchPrPlan(from: string, to: string) {
  try {
    const plan = await api<{ items: PrPlanItem[]; shifts: PrPlanShift[] }>(`/admin/api/pr-plan?from=${from}&to=${to}`);
    return { ok: true as const, ...plan };
  } catch (e) {
    if (isRedirect(e)) throw e;
    return { ok: false as const, items: [] as PrPlanItem[], shifts: [] as PrPlanShift[] };
  }
}

export interface PrItemInput {
  date?: string;
  title?: string;
  note?: string;
  color?: string;
  done?: boolean;
}

export async function createPrItem(body: PrItemInput): Promise<ActionResult> {
  return run(() => api(`/admin/api/pr-plan`, { method: "POST", body }));
}

export async function updatePrItem(id: string, body: PrItemInput): Promise<ActionResult> {
  return run(() => api(`/admin/api/pr-plan/${id}`, { method: "PUT", body }));
}

export async function deletePrItem(id: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/pr-plan/${id}`, { method: "DELETE" }));
}

// --- lesson records + notes about children ---
export async function fetchLessons(program: string) {
  try {
    const res = await api<{ items: LessonSummary[] }>(`/admin/api/lesson-logs/lessons?program=${encodeURIComponent(program)}`);
    return { ok: true as const, items: res.items };
  } catch (e) {
    if (isRedirect(e)) throw e;
    return { ok: false as const, items: [] as LessonSummary[] };
  }
}

export async function fetchLesson(program: string, date: string) {
  try {
    const lesson = await api<LessonDetail>(`/admin/api/lesson-logs?program=${encodeURIComponent(program)}&date=${date}`);
    return { ok: true as const, lesson };
  } catch (e) {
    if (isRedirect(e)) throw e;
    return { ok: false as const, lesson: null };
  }
}

export async function saveLessonLog(
  program: string,
  date: string,
  body: { topic: string; summary: string; worked: string; notWorked: string },
): Promise<ActionResult> {
  return run(() =>
    api(`/admin/api/lesson-logs?program=${encodeURIComponent(program)}&date=${date}`, { method: "PUT", body }),
  );
}

export async function fetchChildHistory(childId: string) {
  try {
    const history = await api<ChildHistory>(`/admin/api/lesson-logs/children/${childId}`);
    return { ok: true as const, history };
  } catch (e) {
    if (isRedirect(e)) throw e;
    return { ok: false as const, history: null };
  }
}

export async function addChildNote(body: {
  childId: string;
  programId?: string;
  date?: string;
  category: string;
  text: string;
}): Promise<ActionResult> {
  return run(() => api(`/admin/api/lesson-logs/notes`, { method: "POST", body }));
}

export async function deleteChildNote(noteId: string): Promise<ActionResult> {
  return run(() => api(`/admin/api/lesson-logs/notes/${noteId}`, { method: "DELETE" }));
}

export async function toggleChildStar(childId: string, program: string, date: string) {
  try {
    const res = await api<{ star: boolean }>(`/admin/api/lesson-logs/star`, {
      method: "POST",
      body: { childId, program, date },
    });
    return { ok: true as const, star: res.star };
  } catch (e) {
    if (isRedirect(e)) throw e;
    return { ok: false as const, star: false, error: e instanceof ApiRequestError ? e.message : "Neočekávaná chyba" };
  }
}
