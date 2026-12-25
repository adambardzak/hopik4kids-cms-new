import { api } from "./api";
import type {
  LessonProgram,
  Article,
  AttendanceRow,
  AttendanceStats,
  DashboardStats,
  DocumentItem,
  AdminChallenge,
  AdminReward,
  AdminSponsor,
  FamilyAppStats,
  PickupRow,
  FamilyDetail,
  AdminCrewDetail,
  AdminCrewRow,
  AdminSchoolRow,
  SchoolsSummary,
  FamilyRow,
  AdminWorkoutRow,
  AdminWorkoutDetail,
  AdminReportRow,
  WardrobeItem,
  Invoice,
  CreditNote,
  Location,
  MarketingStats,
  PageResponse,
  Program,
  Registration,
  ScheduleEntry,
  ShiftSlot,
  SchoolContract,
  SupplierSettings,
  Trainer,
  User,
  WaitlistEntry,
  WorkLog,
  WorkLogSummary,
  RecordDocument,
  WorkReport,
  MediaConsentGroup,
} from "./types";

// --- registrations ---
export function listRegistrations(
  params: { program?: string; paymentStatus?: string; q?: string; scope?: string } = {},
) {
  const query = new URLSearchParams();
  if (params.program) query.set("program", params.program);
  if (params.paymentStatus) query.set("paymentStatus", params.paymentStatus);
  if (params.q) query.set("q", params.q);
  if (params.scope) query.set("scope", params.scope);
  const qs = query.toString();
  return api<PageResponse<Registration>>(`/admin/api/registrations${qs ? `?${qs}` : ""}`);
}

export function getRegistration(id: string) {
  return api<Registration>(`/admin/api/registrations/${id}`);
}

// --- programs ---
export function listPrograms() {
  return api<PageResponse<Program>>("/admin/api/programs");
}

export function listWorkLogPrograms() {
  return api<PageResponse<Program>>("/admin/api/programs/worklog-options");
}

export function getProgram(id: string) {
  return api<Program>(`/admin/api/programs/${id}`);
}

// --- sellable packages on for this deployment ---
export interface ProductModule {
  key: string;
  label: string;
  description: string;
  enabled: boolean;
}
/** Enabled package keys; if the call fails everything stays visible (the API still enforces it). */
export async function enabledPacks(): Promise<string[] | undefined> {
  try {
    const list = await api<ProductModule[]>("/admin/api/modules");
    return list.filter((m) => m.enabled).map((m) => m.key);
  } catch {
    return undefined;
  }
}

// --- locations ---
export function listLocations() {
  return api<PageResponse<Location>>("/admin/api/locations");
}
// --- family app ---
export function getSchoolsSummary() {
  return api<SchoolsSummary>("/admin/api/family-app/schools/summary");
}

/** Search by name, street or city (diacritics ignored); schools with most children first. */
export function searchSchools(params: { q?: string; page?: number; pageSize?: number } = {}) {
  const query = new URLSearchParams();
  if (params.q) query.set("q", params.q);
  if (params.page) query.set("page", String(params.page));
  if (params.pageSize) query.set("pageSize", String(params.pageSize));
  const qs = query.toString();
  return api<PageResponse<AdminSchoolRow>>(`/admin/api/family-app/schools${qs ? `?${qs}` : ""}`);
}

export function listCrews() {
  return api<PageResponse<AdminCrewRow>>("/admin/api/family-app/crews");
}

export function getCrew(id: string) {
  return api<AdminCrewDetail>(`/admin/api/family-app/crews/${encodeURIComponent(id)}`);
}

export function listChallenges() {
  return api<PageResponse<AdminChallenge>>("/admin/api/family-app/challenges");
}

export function searchFamilies(params: { email?: string; page?: number; pageSize?: number } = {}) {
  const query = new URLSearchParams();
  if (params.email) query.set("email", params.email);
  if (params.page) query.set("page", String(params.page));
  if (params.pageSize) query.set("pageSize", String(params.pageSize));
  const qs = query.toString();
  return api<PageResponse<FamilyRow>>(`/admin/api/family-app/families${qs ? `?${qs}` : ""}`);
}

export function getFamilyAppStats() {
  return api<FamilyAppStats>("/admin/api/family-app/stats");
}

export function getFamily(id: string) {
  return api<FamilyDetail>(`/admin/api/family-app/families/${encodeURIComponent(id)}`);
}

export function listRewards() {
  return api<PageResponse<AdminReward>>("/admin/api/family-app/rewards");
}

export function listSponsors() {
  return api<PageResponse<AdminSponsor>>("/admin/api/family-app/sponsors");
}

/** Admin "Tréninky": filters by type, source and Prague days of the start; deleted ones only with deleted=true. */
export function listWorkouts(
  params: { type?: string; source?: string; from?: string; to?: string; deleted?: boolean; page?: number } = {},
) {
  const query = new URLSearchParams();
  if (params.type) query.set("type", params.type);
  if (params.source) query.set("source", params.source);
  if (params.from) query.set("from", params.from);
  if (params.to) query.set("to", params.to);
  if (params.deleted) query.set("deleted", "true");
  if (params.page) query.set("page", String(params.page));
  const qs = query.toString();
  return api<PageResponse<AdminWorkoutRow>>(`/admin/api/family-app/workouts${qs ? `?${qs}` : ""}`);
}

export function getWorkout(id: string) {
  return api<AdminWorkoutDetail>(`/admin/api/family-app/workouts/${encodeURIComponent(id)}`);
}

/** Status open (default), removed, dismissed or all. */
export function listReports(status: "open" | "removed" | "dismissed" | "all" = "open") {
  return api<PageResponse<AdminReportRow>>(`/admin/api/family-app/reports?status=${status}`);
}

export function listWardrobe() {
  return api<WardrobeItem[]>("/admin/api/family-app/wardrobe");
}

/** Pending pickups, newest first; pageSize max 200. */
export function listPendingPickups(params: { pageSize?: number } = {}) {
  const query = new URLSearchParams({ status: "pending_pickup" });
  if (params.pageSize) query.set("pageSize", String(params.pageSize));
  return api<PageResponse<PickupRow>>(`/admin/api/family-app/redemptions?${query}`);
}

// --- articles ---
export function listArticles() {
  return api<PageResponse<Article>>("/admin/api/articles");
}

export function getArticle(id: string) {
  return api<Article>(`/admin/api/articles/${id}`);
}

// --- users ---
export function listUsers() {
  return api<PageResponse<User>>("/admin/api/users");
}

// --- schedule ---
export function listSchedule(params: { from: string; to: string; location?: string }) {
  const query = new URLSearchParams();
  query.set("from", params.from);
  query.set("to", params.to);
  if (params.location) query.set("location", params.location);
  return api<PageResponse<ScheduleEntry>>(`/admin/api/schedule?${query.toString()}`);
}

// --- dashboard ---
export function getDashboardStats() {
  return api<DashboardStats>("/admin/api/dashboard/stats");
}

// --- attendance ---
export function getAttendanceRoster(program: string, date: string) {
  return api<PageResponse<AttendanceRow>>(
    `/admin/api/attendance?program=${program}&date=${date}`,
  );
}

export function getAttendanceStats(program: string) {
  return api<AttendanceStats>(`/admin/api/attendance/stats?program=${program}`);
}

// --- billing ---
export function listInvoices(filters?: {
  from?: string;
  to?: string;
  status?: string;
  type?: string;
  payerKind?: string;
}) {
  const q = new URLSearchParams();
  if (filters?.from) q.set("from", filters.from);
  if (filters?.to) q.set("to", filters.to);
  if (filters?.status) q.set("status", filters.status);
  if (filters?.type) q.set("type", filters.type);
  if (filters?.payerKind) q.set("payerKind", filters.payerKind);
  const qs = q.toString();
  return api<PageResponse<Invoice>>(`/admin/api/billing/invoices${qs ? `?${qs}` : ""}`);
}

// --- school contracts (faktury školky) ---
export function listSchoolContracts() {
  return api<PageResponse<SchoolContract>>("/admin/api/billing/school-contracts");
}

/** School programs that have no billing record yet — offered when adding a kindergarten. */
export function listSchoolContractCandidates() {
  return api<PageResponse<Program>>("/admin/api/billing/school-contracts/candidates");
}

export function getSupplierSettings() {
  return api<SupplierSettings>("/admin/api/billing/supplier");
}

export function listCreditNotes() {
  return api<PageResponse<CreditNote>>("/admin/api/billing/credit-notes");
}

export function aresLookup(ico: string) {
  return api<{ ico: string; name?: string | null; address?: string | null; dic?: string | null }>(
    `/admin/api/billing/ares/${encodeURIComponent(ico)}`,
  );
}

// --- bulk email ---
/** Empty list = every parent with an active registration. */
export function getBulkRecipients(programs: string[]) {
  const qs = programs.map((p) => `program=${encodeURIComponent(p)}`).join("&");
  return api<PageResponse<string>>(`/admin/api/bulk-email/recipients${qs ? `?${qs}` : ""}`);
}

// --- waitlist ---
export function listWaitlist(program: string) {
  return api<PageResponse<WaitlistEntry>>(`/admin/api/waitlist?program=${program}`);
}

// --- marketing ---
export function getMarketingStats() {
  return api<MarketingStats>("/admin/api/marketing/stats");
}

// --- trainers ---
export function listTrainers() {
  return api<PageResponse<Trainer>>("/admin/api/trainers");
}

// --- documents ---
export function listDocuments() {
  return api<PageResponse<DocumentItem>>("/admin/api/documents");
}

// --- shifts (prd §7.4) ---
export function listOpenShifts(from: string, to: string) {
  return api<PageResponse<ShiftSlot>>(`/admin/api/shifts/open?from=${from}&to=${to}`);
}

export function listMyShifts(from: string, to: string) {
  return api<PageResponse<ShiftSlot>>(`/admin/api/shifts/mine?from=${from}&to=${to}`);
}

// --- work logs (výkazy práce) ---
export function listWorkLogs(from?: string, to?: string) {
  const q = new URLSearchParams();
  if (from) q.set("from", from);
  if (to) q.set("to", to);
  const qs = q.toString();
  return api<PageResponse<WorkLog>>(`/admin/api/work-logs${qs ? `?${qs}` : ""}`);
}

export function getWorkLogSummary(from?: string, to?: string) {
  const q = new URLSearchParams();
  if (from) q.set("from", from);
  if (to) q.set("to", to);
  const qs = q.toString();
  return api<PageResponse<WorkLogSummary>>(`/admin/api/work-logs/summary${qs ? `?${qs}` : ""}`);
}

// --- records (doklady: účtenky, DPP, smlouvy) ---
export function listRecords(type?: string, person?: string) {
  const q = new URLSearchParams();
  if (type) q.set("type", type);
  if (person) q.set("person", person);
  const qs = q.toString();
  return api<PageResponse<RecordDocument>>(`/admin/api/records${qs ? `?${qs}` : ""}`);
}

export interface EmailLogEntry {
  id: string;
  sentAt: string;
  recipient: string;
  subject: string;
  success: boolean;
  error: string | null;
  attachment: string | null;
}

export function listEmailLog(q?: string) {
  return api<PageResponse<EmailLogEntry>>(`/admin/api/email-log${q ? `?q=${encodeURIComponent(q)}` : ""}`);
}

// --- monthly work reports ---
export function getMyWorkReport(period: string) {
  return api<WorkReport>(`/admin/api/work-reports/mine?period=${period}`);
}

export function listWorkReports(period: string) {
  return api<PageResponse<WorkReport>>(`/admin/api/work-reports?period=${period}`);
}

// --- media consents (PR manager) ---
export function listMediaConsents() {
  return api<PageResponse<MediaConsentGroup>>("/admin/api/media-consents");
}

// --- lesson records ---
export function listLessonPrograms() {
  return api<PageResponse<LessonProgram>>("/admin/api/lesson-logs/programs");
}
