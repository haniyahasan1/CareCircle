import type { Role } from './api/types'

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
