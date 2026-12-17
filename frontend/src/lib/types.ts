export type Role = "owner" | "admin" | "trainer" | "accountant" | "viewer" | "pr";

export interface Session {
  userId: string;
  email: string;
  role: Role;
  name?: string;
}

export interface PageResponse<T> {
  items: T[];
  total: number;
  page: number;
  pageSize: number;
}

export interface ApiError {
  error: { code: string; message: string };
}

export interface Program {
  id: string;
  type: "club" | "school" | "camp";
  name: string;
  slug?: string | null;
  locationId?: string | null;
  price: number;
  capacity?: number | null;
  spotsTaken: number;
  accessMode: "public" | "notice_only" | "code" | "unlisted";
  restrictionNote?: string | null;
  hasAccessCode: boolean;
  shirtPolicy: "none" | "optional" | "required";
  /** Gauging interest: registrations are acknowledged, no invoice until confirmed. */
  interestOnly?: boolean;
  status: "active" | "hidden" | "archived";
  weekday?: number | null;
  time?: string | null;
  schoolPart?: "morning" | "afternoon" | null;
  validFrom?: string | null;
  validTo?: string | null;
  durationMin?: number | null;
  trainersNeeded?: number | null;
  startDate?: string | null;
  endDate?: string | null;
  trainerIds?: string[];
}

export interface Trainer {
  id: string;
  name: string;
  email: string;
}

export type DocumentCategory = "pravidla" | "metodika" | "checklist" | "formular" | "ostatni";

export interface ShiftSignupTrainer {
  signupId: string;
  trainerId: string;
  trainerName: string;
  status: string;
  /** TRAINER = regular shift, FILMING = PR manager comes to film. */
  kind?: "TRAINER" | "FILMING";
}

export interface ShiftSlot {
  programId: string;
  programName: string;
  type: string;
  date: string;
  startTime?: string | null;
  endTime?: string | null;
  locationName?: string | null;
  trainersNeeded: number;
  approvedCount: number;
  pendingCount: number;
  mySignupId?: string | null;
  myStatus?: string | null;
  signups: ShiftSignupTrainer[];
}

export interface DocumentItem {
  id: string;
  title: string;
  category: DocumentCategory;
  fileUrl?: string | null;
  fileName?: string | null;
  content?: string | null;
  visibility: "trainers" | "admin";
  sortOrder: number;
}

export interface Location {
  id: string;
  name: string;
  kind: "kindergarten" | "school" | "venue";
  address?: string | null;
  contactName?: string | null;
  contactPhone?: string | null;
  contactEmail?: string | null;
  note?: string | null;
  inFamilyApp?: boolean;
}

/** Admin "Aplikace → Školy": kindergartens and primary schools from the MŠMT register (docs/family-app.md §11). */
export type SchoolKind = "kindergarten" | "primary";

export interface SchoolImport {
  id: string;
  source: "register" | "upload";
  status: "running" | "succeeded" | "failed";
  /** e.g. "kindergarten,primary" */
  kinds: string;
  startedAt: string;
  finishedAt: string | null;
  kindergartens: number | null;
  primarySchools: number | null;
  inserted: number | null;
  updated: number | null;
  deactivated: number | null;
  message: string | null;
}

export interface SchoolsSummary {
  kindergartens: number;
  primarySchools: number;
  /** Places gone from the register; children keep them. */
  inactive: number;
  childrenWithSchool: number;
  lastImport: SchoolImport | null;
  lastSuccess: SchoolImport | null;
  running: boolean;
}

export interface AdminSchoolRow {
  id: string;
  kind: SchoolKind;
  name: string;
  street: string | null;
  city: string;
  district: string;
  active: boolean;
  childCount: number;
}

/** Admin "Aplikace → Party" (docs/family-app.md §4.11). */
export interface AdminCrewRow {
  id: string;
  name: string;
  inviteCode: string;
  memberCount: number;
  ownerFamilyId: string;
  createdAt: string;
}

export interface AdminCrewMember {
  familyId: string;
  isOwner: boolean;
  joinedAt: string;
  children: { nickname: string; avatar: string }[];
  /** Challenge points this month (Prague). */
  points: number;
}

export interface AdminCrewDetail {
  id: string;
  name: string;
  inviteCode: string;
  createdAt: string;
  maxMembers: number;
  members: AdminCrewMember[];
}

/** Admin "Aplikace → Výzvy". Distance targets are in meters. */
export type ChallengeType = "steps" | "distance" | "manual";
export type ChallengeGoalKind = "total" | "daily" | "manual";
export type ChallengeStatus = "draft" | "published" | "archived";

export interface AdminChallenge {
  id: string;
  type: ChallengeType;
  title: string;
  description: string;
  goalKind: ChallengeGoalKind;
  target: number | null;
  dailyTarget: number | null;
  requiredDays: number | null;
  startsOn: string; // YYYY-MM-DD (Europe/Prague)
  endsOn: string;
  syncGraceUntil: string; // Instant
  points: number;
  sponsorId: string | null;
  status: ChallengeStatus;
  publishedAt: string | null;
  createdAt: string;
  joinedFamilies: number;
  completedFamilies: number;
}

export interface AdminChallengeInput {
  type: ChallengeType;
  goalKind: ChallengeGoalKind;
  title: string;
  description: string;
  target: number | null;
  dailyTarget: number | null;
  requiredDays: number | null;
  startsOn: string;
  endsOn: string;
  syncGraceUntil: string | null; // null = backend default (noon the day after the end)
  points: number;
}

/** Where active access comes from: paid in the store (RevenueCat) or granted in the admin. */
export type SubscriptionSource = "store" | "manual";

/** Admin "Aplikace → Rodiny". */
export interface FamilyRow {
  id: string;
  parentEmails: string[];
  childCount: number;
  balance: number;
  createdAt: string;
  /** Always true while subscriptions are switched off; use subscriptionSource for a real grant. */
  subscriptionActive: boolean;
  subscriptionSource: SubscriptionSource | null;
}

/** Family subscription (docs/family-app.md §10). manualUntil = end of the picked day (Prague). */
export interface FamilySubscription {
  active: boolean;
  /** Paywall switched on (FAMILY_PREMIUM_ENABLED). */
  required: boolean;
  /** The later of storeUntil and manualUntil, may be in the past. */
  until: string | null;
  source: SubscriptionSource | null;
  storeUntil: string | null;
  manualUntil: string | null;
  manualNote: string | null;
}

/** RevenueCat webhook event as stored. */
export interface SubscriptionEventRow {
  id: string;
  type: string;
  productId: string | null;
  store: string | null;
  environment: string | null;
  expiresAt: string | null;
  receivedAt: string;
}

export type PointsReason = "challenge_completed" | "redemption" | "redemption_refund" | "admin_adjustment";

export interface FamilyLedgerRow {
  id: string;
  delta: number;
  reason: PointsReason;
  challengeId: string | null;
  challengeTitle: string | null;
  redemptionId: string | null;
  note: string | null;
  createdBy: string | null;
  createdAt: string;
  /** Admin who made an adjustment. */
  createdByName: string | null;
}

export interface FamilyDetail {
  id: string;
  createdAt: string;
  leaderboardOptIn: boolean;
  publicNickname: string | null;
  parents: { id: string; email: string; createdAt: string; lastSeenAt: string | null }[];
  children: {
    id: string;
    nickname: string;
    avatar: string;
    /** School fields are null when the child has none. */
    schoolId: string | null;
    schoolName: string | null;
    schoolKind: SchoolKind | null;
    schoolStreet: string | null;
    schoolCity: string | null;
  }[];
  crews: { id: string; name: string; isOwner: boolean; memberCount: number }[];
  points: { balance: number; totalEarned: number; earnedToday: number; dailyCap: number };
  ledger: FamilyLedgerRow[];
  progress: {
    challengeId: string;
    challengeTitle: string | null;
    status: "in_progress" | "completed" | "failed";
    current: number;
    target: number;
    completedDays: number | null;
    completedAt: string | null;
    /** What current/target mean: steps, meters, days that hit dailyTarget, or 0/1. */
    challengeType: ChallengeType | null;
    goalKind: ChallengeGoalKind | null;
    dailyTarget: number | null;
    requiredDays: number | null;
  }[];
  subscription: FamilySubscription;
  subscriptionEvents: SubscriptionEventRow[];
}

/** Admin "Aplikace → Odměny / Sponzoři / Výdej odměn". */
export type RewardType = "code" | "physical";
export type RewardStatus = "draft" | "published" | "archived";

export interface AdminReward {
  id: string;
  type: RewardType;
  title: string;
  description: string;
  imageMediaId: string | null;
  imageUrl: string | null;
  pricePoints: number;
  sponsorId: string | null;
  stockLeft: number | null; // null = unlimited
  availableUntil: string | null; // Instant; redeemable while now < availableUntil
  pickupDays: number | null; // physical only; null = server default
  status: RewardStatus;
  createdAt: string;
  freeCodes: number;
  usedCodes: number;
  redemptions: number;
}

export interface AdminRewardInput {
  type: RewardType;
  title: string;
  description: string;
  imageMediaId: string | null;
  pricePoints: number;
  sponsorId: string | null;
  stockLeft: number | null;
  availableUntil: string | null;
  pickupDays: number | null;
  status: RewardStatus;
}

export interface AdminSponsor {
  id: string;
  name: string;
  logoMediaId: string | null;
  logoUrl: string | null;
  websiteUrl: string | null;
  createdAt: string;
}

export interface AdminSponsorInput {
  name: string;
  logoMediaId: string | null;
  websiteUrl: string | null;
}

export interface CodesImportResult {
  imported: number;
  skipped: number; // duplicates in the upload or already stored
  invalid: number;
  freeCodes: number;
}

export type RedemptionStatus =
  | "pending_pickup"
  | "handed_over"
  | "code_issued"
  | "code_used"
  | "expired"
  | "cancelled";

export interface PickupRow {
  redemptionId: string;
  rewardId: string;
  rewardTitle: string | null;
  rewardType: RewardType | null;
  rewardImageUrl: string | null;
  status: RedemptionStatus;
  pointsSpent: number;
  createdAt: string;
  pickupDeadline: string | null;
  handedOverAt: string | null;
  children: {
    nickname: string;
    schoolId: string | null;
    schoolName: string | null;
    schoolCity: string | null;
  }[];
  parentEmails: string[] | null; // null for trainers
}

/** Admin "Aplikace → Přehled". Week = Monday–Sunday, month = calendar month (Prague). */
export interface FamilyAppStats {
  familiesTotal: number;
  activeFamiliesWeek: number;
  activeFamiliesMonth: number;
  challengesCompletedWeek: number;
  challengesCompletedMonth: number;
  pointsAwardedWeek: number;
  pointsAwardedMonth: number;
  redemptionsMonth: Partial<Record<RedemptionStatus, number>>;
  pendingPickups: number;
  weekStart: string;
  monthStart: string;
  /** Paywall switched on; when false everyone has full access. */
  subscriptionsRequired: boolean;
  storeSubscriptionsActive: number;
  manualGrantsActive: number;
  crewsTotal: number;
  /** Families in at least one crew. */
  familiesInCrews: number;
}

export interface Registration {
  id: string;
  programId: string;
  programName: string;
  programType: string;
  programLocationName?: string | null;
  programWeekday?: number | null;
  programTime?: string | null;
  programSchoolPart?: string | null;
  childName: string;
  birthDate: string;
  personalId: string;
  childAddress: string;
  healthInsurance: string;
  className?: string | null;
  parentName: string;
  parentPhone: string;
  parentEmail: string;
  secondParentName?: string | null;
  secondParentPhone?: string | null;
  wantsShirt: boolean;
  shirtSize?: string | null;
  nickName?: string | null;
  allergies?: string | null;
  note?: string | null;
  consentPersonalData: boolean;
  consentMedia: boolean;
  wantsInsuranceConfirmation: boolean;
  insuranceConfirmationSent: boolean;
  paymentStatus: "unpaid" | "invoice_sent" | "paid" | "cancelled";
  overdue: boolean;
  invoiceId?: string | null;
  priceSnapshot: number;
  status: "active" | "cancelled";
  source?: string | null;
  createdAt: string;
}

export interface Article {
  id: string;
  title: string;
  slug: string;
  excerpt?: string | null;
  content?: string | null;
  coverId?: string | null;
  coverUrl?: string | null;
  publishedAt?: string | null;
  published: boolean;
}

export interface User {
  id: string;
  name: string;
  email: string;
  role: Role;
  status: "invited" | "active" | "disabled";
  phone?: string | null;
  color?: string | null;
  lastLoginAt?: string | null;
  /** CZK per hour for monthly work reports. */
  hourlyRate?: number | null;
}

export interface Media {
  id: string;
  url: string;
  alt?: string | null;
  width?: number | null;
  height?: number | null;
}

export interface UnderfilledProgram {
  id: string;
  name: string;
  type: string;
  capacity: number;
  spotsTaken: number;
  occupancyPct: number;
}

export interface DashboardStats {
  registrationsToday: number;
  registrationsThisWeek: number;
  activePrograms: number;
  totalActiveRegistrations: number;
  totalCapacity: number;
  totalSpotsTaken: number;
  confirmedRevenue: number;
  expectedRevenue: number;
  potentialRevenue: number;
  unpaidCount: number;
  unpaidAmount: number;
  withoutMediaConsent: number;
  underfilled: UnderfilledProgram[];
}

export type AttendanceStatus = "present" | "excused" | "absent";

export interface AttendanceRow {
  childId: string;
  childName: string;
  status: AttendanceStatus | null;
  note?: string | null;
}

export interface AttendanceStats {
  children: {
    childId: string;
    childName: string;
    present: number;
    excused: number;
    absent: number;
    totalRecorded: number;
  }[];
  lessons: {
    date: string;
    present: number;
    excused: number;
    absent: number;
  }[];
  /** Held / remaining lessons from the schedule (null when the program has no date range). */
  plan: {
    total: number;
    done: number;
    remaining: number;
    nextDate: string | null;
    validFrom: string;
    validTo: string;
  } | null;
}

export interface Invoice {
  id: string;
  invoiceNumber: string;
  /** Null on kindergarten invoices (those carry schoolContractId instead). */
  registrationId: string | null;
  schoolContractId?: string | null;
  payerKind: "parent" | "school";
  type: string;
  payerName: string;
  payerAddress?: string | null;
  payerEmail?: string | null;
  payerIco?: string | null;
  periodFrom?: string | null;
  periodTo?: string | null;
  items: string; // JSON array
  totalAmount: number;
  programAmount: number;
  shirtAmount: number;
  issueDate: string;
  dueDate: string;
  variableSymbol: string;
  status: "unpaid" | "paid" | "cancelled";
  paidAt?: string | null;
  paidAmount?: number | null;
  /** When the invoice was last e-mailed to the payer; null = never sent. */
  sentAt?: string | null;
  sentCount: number;
}

/** Kindergarten morning program with its billing data ("Faktury školky"). */
export interface SchoolContract {
  id: string;
  programId: string;
  schoolName: string;
  locationId?: string | null;
  locationName?: string | null;
  locationAddress?: string | null;
  weekday?: number | null;
  time?: string | null;
  durationMin?: number | null;
  periodFrom?: string | null;
  periodTo?: string | null;
  trainersNeeded: number;
  programStatus: string;
  billingName?: string | null;
  billingEmail?: string | null;
  billingAddress?: string | null;
  ico?: string | null;
  dic?: string | null;
  price: number;
  priceUnit: SchoolPriceUnit;
  note?: string | null;
  /** Lessons in the program's whole period (cancelled ones excluded). */
  lessonsInPeriod: number;
  /** What a single invoice for the whole period would come to. */
  periodAmount: number;
}

export type SchoolPriceUnit = "lesson" | "month" | "period";

export interface SchoolContractInput {
  programId?: string | null;
  schoolName?: string | null;
  locationId?: string | null;
  weekday?: number | null;
  time?: string | null;
  durationMin?: number | null;
  periodFrom?: string | null;
  periodTo?: string | null;
  trainersNeeded?: number | null;
  billingName?: string | null;
  billingEmail?: string | null;
  billingAddress?: string | null;
  ico?: string | null;
  dic?: string | null;
  price?: number | null;
  priceUnit?: SchoolPriceUnit | null;
  note?: string | null;
}

export interface CreditNote {
  id: string;
  number: string;
  invoiceId: string;
  invoiceNumber: string;
  payerName: string;
  payerAddress?: string | null;
  payerEmail?: string | null;
  items: string;
  totalAmount: number;
  issueDate: string;
  variableSymbol?: string | null;
  reason?: string | null;
  createdAt: string;
}

export interface SupplierSettings {
  id?: string;
  name: string;
  ico?: string | null;
  dic?: string | null;
  address?: string | null;
  iban?: string | null;
  accountNumber?: string | null;
  web?: string | null;
  email?: string | null;
  defaultDueDays: number;
  footerText?: string | null;
}

export interface WaitlistEntry {
  id: string;
  programId: string;
  programName: string;
  childName: string;
  parentName: string;
  parentPhone: string;
  parentEmail: string;
  note?: string | null;
  status: "waiting" | "offered" | "converted" | "cancelled";
  createdAt: string;
}

export interface MarketingStats {
  sources: { source: string; count: number }[];
  registrationsWithoutSource: number;
  returningChildren: number;
  totalDistinctChildren: number;
  retentionPct: number;
  clubsNotInCamp: { childName: string; parentName: string; parentPhone: string; parentEmail: string }[];
  campChildren: number;
}

export interface ScheduleEntry {
  programId: string;
  programName: string;
  type: "club" | "school";
  status?: "active" | "hidden" | "archived";
  overrideId?: string | null;
  overrideType?: "cancelled" | "moved" | "one_off" | null;
  title?: string | null;
  date: string; // ISO date
  weekday: number; // 1=Mon..7=Sun
  startTime: string; // "HH:MM"
  endTime?: string | null;
  durationMin?: number | null;
  schoolPart?: "morning" | "afternoon" | null;
  locationId?: string | null;
  locationName?: string | null;
  locationAddress?: string | null;
  contactName?: string | null;
  contactPhone?: string | null;
  contactEmail?: string | null;
  validFrom?: string | null;
  validTo?: string | null;
  capacity?: number | null;
  spotsTaken: number;
}

export interface WorkLog {
  id: string;
  trainerId: string;
  trainerName: string;
  workDate: string;
  hours: number;
  note?: string | null;
  source: "manual" | "shift";
  status: "pending" | "approved" | "rejected";
  programId?: string | null;
  programName?: string | null;
  createdAt: string;
}

export interface WorkLogSummary {
  trainerId: string;
  trainerName: string;
  approvedHours: number;
  pendingHours: number;
  entryCount: number;
}

export type WorkReportStatus = "draft" | "submitted" | "approved" | "returned";

/** Monthly work report of one person (totals live until approved, then frozen). */
export interface WorkReport {
  userId: string;
  userName: string;
  role: Role;
  period: string; // YYYY-MM
  status: WorkReportStatus;
  totalHours: number;
  hourlyRate?: number | null;
  totalAmount?: number | null;
  entryCount: number;
  pendingCount: number;
  submittedAt?: string | null;
  decidedAt?: string | null;
  decidedByName?: string | null;
  returnNote?: string | null;
}

/** Children of a program with only their photo/video consent (for the PR manager). */
export interface MediaConsentGroup {
  programId: string;
  programName: string;
  locationName?: string | null;
  locationAddress?: string | null;
  consentCount: number;
  children: { name: string; consentMedia: boolean }[];
}

export interface RecordDocument {
  id: string;
  type: "receipt" | "dpp" | "contract" | "other";
  title: string;
  personId?: string | null;
  personName?: string | null;
  docDate?: string | null;
  amount?: number | null;
  note?: string | null;
  originalName?: string | null;
  contentType?: string | null;
  sizeBytes?: number | null;
  createdAt: string;
}

export interface BankMatch {
  txId: string;
  txDate?: string | null;
  amount: number;
  variableSymbol?: string | null;
  counterparty?: string | null;
  message?: string | null;
  matchStatus: "exact" | "partial" | "none" | "already" | "outgoing" | string;
  invoiceId?: string | null;
  invoiceNumber?: string | null;
  invoiceAmount?: number | null;
  invoiceAlreadyPaid: boolean;
}
