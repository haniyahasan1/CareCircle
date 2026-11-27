import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiFetch } from './client'
import { medicationKeys } from './medications'
import type { EscalationSettings } from './types'

const settingsKey = (circleId: number) => ['circles', circleId, 'escalation-settings'] as const

export function useEscalationSettings(circleId: number) {
  return useQuery({
    queryKey: settingsKey(circleId),
    queryFn: () => apiFetch<EscalationSettings>(`/api/circles/${circleId}/escalation-settings`),
  })
}

export function useSaveEscalationSettings(circleId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (settings: EscalationSettings) =>
      apiFetch<EscalationSettings>(`/api/circles/${circleId}/escalation-settings`, { method: 'PUT', body: settings }),
    onSuccess: (saved) => {
      queryClient.setQueryData(settingsKey(circleId), saved)
      // "Late" and "missed" on the timeline follow these times.
      return queryClient.invalidateQueries({ queryKey: medicationKeys.timelineAll(circleId) })
    },
  })
}
