import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiFetch } from './client'
import { medicationKeys } from './medications'
import type { HistoryFilters, HistoryPage, Note, RefillForecast, Report } from './types'

/** Builds "?from=...&to=..." from the values that are set (skips undefined and ''). */
export function queryString(params: Record<string, string | number | undefined>): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== '') search.set(key, String(value))
  }
  const text = search.toString()
  return text ? `?${text}` : ''
}

export function useRefills(circleId: number) {
  return useQuery({
    // Under the medications key, so anything that changes medications refreshes it too.
    queryKey: [...medicationKeys.list(circleId), 'refills'],
    queryFn: () => apiFetch<RefillForecast[]>(`/api/circles/${circleId}/refills`),
  })
}

export function useAddNote(circleId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: string) => apiFetch<Note>(`/api/circles/${circleId}/notes`, { method: 'POST', body: { body } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: medicationKeys.timelineAll(circleId) }),
  })
}

export function useHistory(circleId: number, filters: HistoryFilters) {
  return useQuery({
    queryKey: ['circles', circleId, 'history', filters],
    queryFn: () => apiFetch<HistoryPage>(`/api/circles/${circleId}/history${queryString(filters)}`),
    // Keep showing the current page while the next one loads (no flash of "Loading...").
    placeholderData: keepPreviousData,
  })
}

export function useReport(circleId: number, from: string, to: string) {
  return useQuery({
    queryKey: ['circles', circleId, 'report', from, to],
    queryFn: () => apiFetch<Report>(`/api/circles/${circleId}/report${queryString({ from, to })}`),
  })
}
