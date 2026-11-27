import type { DayOfWeek, Role } from './api/types'

export const ROLE_LABELS: Record<Role, string> = {
  ADMIN: 'Admin',
  CAREGIVER: 'Caregiver',
  VIEWER: 'Viewer',
}

export const ROLE_DESCRIPTIONS: Record<Role, string> = {
  ADMIN: 'Full control: medications, members and settings',
  CAREGIVER: 'Logs doses and writes notes',
  VIEWER: 'Can see everything, cannot change anything',
}

/** "Sat, Nov 28, 3:15 PM" in the viewer's own time zone. */
export function formatDateTime(iso: string): string {
  return new Intl.DateTimeFormat(undefined, {
    weekday: 'short',
    month: 'short',
    day: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  }).format(new Date(iso))
}

/** "08:00" (24-hour, from the API) -> "8:00 AM" in the viewer's language. */
export function formatTimeOfDay(hhmm: string): string {
  const [hours, minutes] = hhmm.split(':').map(Number)
  // A fixed date in UTC, formatted in UTC: only the hour and minute matter here.
  return new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit', timeZone: 'UTC' }).format(
    new Date(Date.UTC(2000, 0, 1, hours, minutes)),
  )
}

/** An exact moment (ISO string) as a time on the care recipient's clock: "8:04 AM". */
export function formatTimeInZone(iso: string, timeZone: string): string {
  return new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit', timeZone }).format(new Date(iso))
}

/** "2027-01-04" -> "Monday, January 4". Calendar dates have no time zone, so format in UTC. */
export function formatLongDate(isoDate: string): string {
  return new Intl.DateTimeFormat(undefined, { weekday: 'long', month: 'long', day: 'numeric', timeZone: 'UTC' }).format(
    new Date(`${isoDate}T00:00:00Z`),
  )
}

/** "2027-01-04" plus 1 day -> "2027-01-05" (works across month and year ends). */
export function addDays(isoDate: string, days: number): string {
  const date = new Date(`${isoDate}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() + days)
  return date.toISOString().slice(0, 10)
}

export const DAYS_OF_WEEK: DayOfWeek[] = [
  'MONDAY',
  'TUESDAY',
  'WEDNESDAY',
  'THURSDAY',
  'FRIDAY',
  'SATURDAY',
  'SUNDAY',
]

export const DAY_LABELS: Record<DayOfWeek, string> = {
  MONDAY: 'Mon',
  TUESDAY: 'Tue',
  WEDNESDAY: 'Wed',
  THURSDAY: 'Thu',
  FRIDAY: 'Fri',
  SATURDAY: 'Sat',
  SUNDAY: 'Sun',
}

/** ["MONDAY", ..., "SUNDAY"] -> "Every day"; weekdays -> "Weekdays"; otherwise "Mon, Wed". */
export function formatDays(days: DayOfWeek[]): string {
  const set = new Set(days)
  if (set.size === 7) return 'Every day'
  const weekdays = DAYS_OF_WEEK.slice(0, 5)
  if (set.size === 5 && weekdays.every((d) => set.has(d))) return 'Weekdays'
  if (set.size === 2 && set.has('SATURDAY') && set.has('SUNDAY')) return 'Weekends'
  return DAYS_OF_WEEK.filter((d) => set.has(d))
    .map((d) => DAY_LABELS[d])
    .join(', ')
}

/** Today's date ("YYYY-MM-DD") in a given time zone, e.g. the care recipient's. */
export function todayIn(timeZone: string): string {
  // en-CA formats dates as YYYY-MM-DD.
  return new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(
    new Date(),
  )
}

/** "2027-01-04" -> "Jan 4, 2027". */
export function formatShortDate(isoDate: string): string {
  return new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', year: 'numeric', timeZone: 'UTC' }).format(
    new Date(`${isoDate}T00:00:00Z`),
  )
}
