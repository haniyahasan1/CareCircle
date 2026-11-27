// TypeScript shapes of the JSON the backend sends and receives.
// They mirror the Java records in AuthDtos.java and CircleDtos.java.

export type Role = 'ADMIN' | 'CAREGIVER' | 'VIEWER'

export type User = {
  id: number
  name: string
  email: string
  phone: string | null
}

export type AuthResponse = {
  accessToken: string
  accessTokenExpiresAt: string
  refreshToken: string
  user: User
}

export type Circle = {
  id: number
  recipientName: string
  recipientTimezone: string
  myRole: Role
}

export type Member = {
  userId: number
  name: string
  email: string
  role: Role
  escalationOrder: number | null
}

export type InviteCreated = {
  id: number
  email: string
  role: Role
  expiresAt: string
  inviteUrl: string
}

export type PendingInvite = {
  id: number
  email: string
  role: Role
  expiresAt: string
}

export type InvitePreview = {
  recipientName: string
  invitedByName: string
  email: string
  role: Role
  expiresAt: string
  status: 'PENDING' | 'ACCEPTED' | 'EXPIRED'
}

// ----- Medications and schedules (MedicationDtos.java) -----

export type DayOfWeek = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'

/** Someone shown inside another object: "assigned to Omar", "given by Sara". */
export type PersonRef = { userId: number; name: string }

export type Schedule = {
  id: number
  medicationId: number
  /** Local times in the care recipient's time zone, "HH:mm", sorted. */
  timesOfDay: string[]
  daysOfWeek: DayOfWeek[]
  assignedTo: PersonRef | null
}

export type Medication = {
  id: number
  name: string
  dosage: string
  instructions: string | null
  pillsRemaining: number
  pillsPerDose: number
  active: boolean
  schedules: Schedule[]
}

export type MedicationInput = {
  name: string
  dosage: string
  instructions: string
  pillsRemaining: number
  pillsPerDose: number
}

export type ScheduleInput = {
  timesOfDay: string[]
  daysOfWeek: DayOfWeek[]
  assignedUserId: number | null
}

// ----- Timeline (TimelineDtos.java) -----

export type TimelineStatus = 'UPCOMING' | 'DUE' | 'LATE' | 'MISSED' | 'GIVEN' | 'SKIPPED'

export type TimelineItem = {
  doseId: number
  medicationId: number
  medicationName: string
  dosage: string
  instructions: string | null
  /** The exact moment, UTC ISO string. */
  dueAt: string
  /** The same moment on the care recipient's clock, "HH:mm". */
  localTime: string
  status: TimelineStatus
  assignedTo: PersonRef | null
  /** Who gave or skipped it, and when (null while pending). */
  administeredBy: PersonRef | null
  administeredAt: string | null
  skipReason: string | null
  /** Missed-dose alerts sent so far, oldest first. */
  alerts: DoseAlert[]
}

export type DoseAlert = {
  step: 1 | 2 | 3
  notified: PersonRef | null
  outcome: 'SENT' | 'NO_PHONE' | 'NO_RECIPIENT' | 'FAILED' | 'CANCELLED' | 'EXPIRED'
  at: string
}

export type Timeline = {
  /** "YYYY-MM-DD" in the care recipient's calendar. */
  date: string
  timezone: string
  items: TimelineItem[]
  /** Handoff notes written that day, oldest first. */
  notes: Note[]
}

export type Note = {
  id: number
  author: PersonRef
  body: string
  createdAt: string
}

// ----- Giving and skipping doses (DoseDtos.java) -----

export type DoseResult = {
  doseId: number
  medicationId: number
  medicationName: string
  status: 'PENDING' | 'GIVEN' | 'SKIPPED'
  administeredBy: PersonRef | null
  administeredAt: string | null
  skipReason: string | null
  /** Pills left after a dose was given; null for a skip. */
  pillsRemaining: number | null
}

// ----- Live updates (TimelineChangedEvent.java), received over the WebSocket -----

export type LiveEvent = {
  circleId: number
  type: 'DOSE_GIVEN' | 'DOSE_SKIPPED' | 'NOTE_ADDED' | 'TIMELINE_CHANGED'
  doseId: number | null
  medicationName: string | null
  actor: PersonRef | null
  occurredAt: string
}

// ----- Escalation settings (EscalationSettingsController.java) -----

/** Minutes after the due time at which each missed-dose alert goes out. */
export type EscalationSettings = {
  firstAlertMinutes: number
  secondAlertMinutes: number
  adminAlertMinutes: number
}

// ----- Refills, history, report (RefillService, HistoryService, ReportService) -----

export type RefillForecast = {
  medicationId: number
  name: string
  dosage: string
  pillsRemaining: number
  pillsPerDose: number
  dosesPerWeek: number
  /** "YYYY-MM-DD": the first day a dose can't be given. Null if nothing is scheduled. */
  runsOutOn: string | null
  daysLeft: number | null
  /** Runs out within 7 days. */
  needsRefill: boolean
}

export type HistoryOutcome = 'GIVEN' | 'SKIPPED' | 'MISSED'

export type HistoryFilters = {
  from?: string
  to?: string
  medicationId?: number
  caregiverId?: number
  status?: HistoryOutcome
  page: number
  size: number
}

export type HistoryItem = {
  doseId: number
  dueAt: string
  localDate: string
  localTime: string
  medicationId: number
  medicationName: string
  dosage: string
  status: TimelineStatus
  administeredBy: PersonRef | null
  administeredAt: string | null
  /** Given doses only: minutes after the due time. */
  minutesLate: number | null
  skipReason: string | null
}

export type HistoryPage = {
  from: string
  to: string
  items: HistoryItem[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export type ReportRow = {
  medicationId: number | null
  name: string
  dosage: string | null
  scheduled: number
  givenOnTime: number
  givenLate: number
  skipped: number
  missed: number
  pending: number
  adherencePercent: number | null
}

export type Report = {
  recipientName: string
  timezone: string
  from: string
  to: string
  generatedAt: string
  lateAfterMinutes: number
  medications: ReportRow[]
  totals: ReportRow
}
