import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiFetch } from './client'
import type { Medication, MedicationInput, Schedule, ScheduleInput, Timeline } from './types'

/*
 * TanStack Query hooks for medications, schedules and the timeline.
 *
 * Any change to a medication or schedule can change the timeline (doses are regenerated on the
 * server), so every mutation here invalidates the whole circle's medication AND timeline data.
 */

export const medicationKeys = {
  list: (circleId: number) => ['circles', circleId, 'medications'] as const,
  timelineAll: (circleId: number) => ['circles', circleId, 'timeline'] as const,
  /** date undefined = "today", which the server works out in the recipient's time zone. */
  timeline: (circleId: number, date: string | undefined) => ['circles', circleId, 'timeline', date ?? 'today'] as const,
}

function useInvalidateCircleData(circleId: number) {
  const queryClient = useQueryClient()
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: medicationKeys.list(circleId) }),
      queryClient.invalidateQueries({ queryKey: medicationKeys.timelineAll(circleId) }),
    ])
}

export function useMedications(circleId: number) {
  return useQuery({
    queryKey: medicationKeys.list(circleId),
    queryFn: () => apiFetch<Medication[]>(`/api/circles/${circleId}/medications`),
  })
}

export function useSaveMedication(circleId: number) {
  const invalidate = useInvalidateCircleData(circleId)
  return useMutation({
    /** With an id it's an edit (PUT), without one it's new (POST). */
    mutationFn: ({ id, input }: { id?: number; input: MedicationInput }) =>
      id === undefined
        ? apiFetch<Medication>(`/api/circles/${circleId}/medications`, { method: 'POST', body: input })
        : apiFetch<Medication>(`/api/circles/${circleId}/medications/${id}`, { method: 'PUT', body: input }),
    onSuccess: invalidate,
  })
}

export function useStopMedication(circleId: number) {
  const invalidate = useInvalidateCircleData(circleId)
  return useMutation({
    mutationFn: (medicationId: number) =>
      apiFetch<void>(`/api/circles/${circleId}/medications/${medicationId}`, { method: 'DELETE' }),
    onSuccess: invalidate,
  })
}

export function useSaveSchedule(circleId: number, medicationId: number) {
  const invalidate = useInvalidateCircleData(circleId)
  return useMutation({
    mutationFn: ({ id, input }: { id?: number; input: ScheduleInput }) =>
      id === undefined
        ? apiFetch<Schedule>(`/api/medications/${medicationId}/schedules`, { method: 'POST', body: input })
        : apiFetch<Schedule>(`/api/medications/${medicationId}/schedules/${id}`, { method: 'PUT', body: input }),
    onSuccess: invalidate,
  })
}

export function useDeleteSchedule(circleId: number, medicationId: number) {
  const invalidate = useInvalidateCircleData(circleId)
  return useMutation({
    mutationFn: (scheduleId: number) =>
      apiFetch<void>(`/api/medications/${medicationId}/schedules/${scheduleId}`, { method: 'DELETE' }),
    onSuccess: invalidate,
  })
}

export function useTimeline(circleId: number, date: string | undefined) {
  return useQuery({
    queryKey: medicationKeys.timeline(circleId, date),
    queryFn: () => apiFetch<Timeline>(`/api/circles/${circleId}/timeline${date ? `?date=${date}` : ''}`),
    // "Due" turns into "late" as time passes, and the server works that out. Until live updates
    // arrive (milestone 5), ask again every minute.
    refetchInterval: 60_000,
  })
}
