import { useQuery } from '@tanstack/react-query'

export type HealthStatus = 'UP' | 'DOWN' | 'UNREACHABLE'

/**
 * Asks the backend's Spring Boot Actuator endpoint whether it is healthy.
 * Actuator answers 200 {"status":"UP"} when healthy and 503 {"status":"DOWN"}
 * when a component such as the database is down.
 */
export async function fetchHealth(): Promise<HealthStatus> {
  try {
    const response = await fetch('/actuator/health')
    const body = (await response.json()) as { status?: string }
    return body.status === 'UP' ? 'UP' : 'DOWN'
  } catch {
    // Network error, or the dev proxy returned a non-JSON error page: backend isn't running.
    return 'UNREACHABLE'
  }
}

/**
 * TanStack Query hook: fetches the status, caches it, and refetches every 30 seconds.
 * Components get { data, isPending } and re-render when the status changes.
 */
export function useApiHealth() {
  return useQuery({
    queryKey: ['health'],
    queryFn: fetchHealth,
    refetchInterval: 30_000,
  })
}
