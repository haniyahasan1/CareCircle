import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ApiError, apiFetch } from './client'
import { medicationKeys } from './medications'
import type { DoseResult } from './types'

/*
 * Giving and skipping doses.
 *
 * Every tap gets a fresh random Idempotency-Key (made by the button, passed in here). If the
 * request fails because the network dropped, TanStack Query retries it with the SAME variables,
 * so the same key: the server then returns the first result instead of "already given".
 * Errors the server actually answered (409 already given, 403, ...) are never retried.
 */

type DoseAction = { doseId: number; idempotencyKey: string }

function retryOnlyNetworkFailures(failureCount: number, error: Error) {
  return !(error instanceof ApiError) && failureCount < 3
}

function useRefreshAfterDoseAction(circleId: number) {
  const queryClient = useQueryClient()
  // Success or failure, reload: after a 409 the card should show who gave it.
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: medicationKeys.timelineAll(circleId) }),
      queryClient.invalidateQueries({ queryKey: medicationKeys.list(circleId) }), // pill counts
    ])
}

export function useAdministerDose(circleId: number) {
  const refresh = useRefreshAfterDoseAction(circleId)
  return useMutation({
    mutationFn: ({ doseId, idempotencyKey }: DoseAction) =>
      apiFetch<DoseResult>(`/api/doses/${doseId}/administer`, {
        method: 'POST',
        headers: { 'Idempotency-Key': idempotencyKey },
      }),
    retry: retryOnlyNetworkFailures,
    onSettled: refresh,
  })
}

export function useSkipDose(circleId: number) {
  const refresh = useRefreshAfterDoseAction(circleId)
  return useMutation({
    mutationFn: ({ doseId, idempotencyKey, reason }: DoseAction & { reason: string }) =>
      apiFetch<DoseResult>(`/api/doses/${doseId}/skip`, {
        method: 'POST',
        body: { reason },
        headers: { 'Idempotency-Key': idempotencyKey },
      }),
    retry: retryOnlyNetworkFailures,
    onSettled: refresh,
  })
}
