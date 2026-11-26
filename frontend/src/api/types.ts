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
