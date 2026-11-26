import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiFetch } from './client'
import type { Circle, InviteCreated, InvitePreview, Member, PendingInvite, Role } from './types'

/*
 * TanStack Query hooks for circles, members and invites.
 *
 * useQuery  = read data. It's cached under a "query key"; every component using the same key
 *             shares one request and one cached result.
 * useMutation = change data. On success we "invalidate" the affected keys, which makes any
 *             screen showing that data refetch it, so the UI never shows stale members.
 */

export const circleKeys = {
  all: ['circles'] as const,
  members: (circleId: number) => ['circles', circleId, 'members'] as const,
  invites: (circleId: number) => ['circles', circleId, 'invites'] as const,
}

export function fetchMyCircles() {
  return apiFetch<Circle[]>('/api/circles')
}

export function useCreateCircle() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: { recipientName: string; recipientTimezone: string }) =>
      apiFetch<Circle>('/api/circles', { method: 'POST', body: input }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: circleKeys.all }),
  })
}

export function useMembers(circleId: number) {
  return useQuery({
    queryKey: circleKeys.members(circleId),
    queryFn: () => apiFetch<Member[]>(`/api/circles/${circleId}/members`),
  })
}

export function useChangeRole(circleId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: { userId: number; role: Role }) =>
      apiFetch<Member>(`/api/circles/${circleId}/members/${input.userId}`, {
        method: 'PATCH',
        body: { role: input.role },
      }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: circleKeys.all }),
  })
}

export function useRemoveMember(circleId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (userId: number) =>
      apiFetch<void>(`/api/circles/${circleId}/members/${userId}`, { method: 'DELETE' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: circleKeys.all }),
  })
}

export function useReorderChain(circleId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (userIds: number[]) =>
      apiFetch<Member[]>(`/api/circles/${circleId}/escalation-order`, {
        method: 'PUT',
        body: { userIds },
      }),
    // The response is the updated member list, so put it straight into the cache.
    onSuccess: (members) => queryClient.setQueryData(circleKeys.members(circleId), members),
  })
}

export function usePendingInvites(circleId: number, enabled: boolean) {
  return useQuery({
    queryKey: circleKeys.invites(circleId),
    queryFn: () => apiFetch<PendingInvite[]>(`/api/circles/${circleId}/invites`),
    enabled, // only admins may list invites
  })
}

export function useCreateInvite(circleId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: { email: string; role: Role }) =>
      apiFetch<InviteCreated>(`/api/circles/${circleId}/invites`, { method: 'POST', body: input }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: circleKeys.invites(circleId) }),
  })
}

export function useInvitePreview(token: string) {
  return useQuery({
    queryKey: ['invite', token],
    queryFn: () => apiFetch<InvitePreview>(`/api/invites/${token}`, { auth: false }),
    retry: false,
  })
}

export function useAcceptInvite(token: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => apiFetch<Circle>(`/api/invites/${token}/accept`, { method: 'POST' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: circleKeys.all }),
  })
}
