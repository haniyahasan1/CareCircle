import { useApiHealth, type HealthStatus } from '../api/health'

const LABELS: Record<HealthStatus, string> = {
  UP: 'Connected to the CareCircle API',
  DOWN: 'The API is running but something is wrong (check the database)',
  UNREACHABLE: 'Cannot reach the CareCircle API',
}

/** Small footer indicator so it's obvious whether the frontend can talk to the backend. */
export function ApiStatus() {
  const { data, isPending } = useApiHealth()

  if (isPending) {
    return <p className="api-status">Checking connection…</p>
  }

  // fetchHealth never throws, but TypeScript can't know that, so treat "no data" as unreachable.
  const status = data ?? 'UNREACHABLE'

  return (
    // role="status" makes screen readers announce changes politely
    <p className={`api-status api-status--${status === 'UP' ? 'ok' : 'problem'}`} role="status">
      <span className="api-status__dot" aria-hidden="true" />
      {LABELS[status]}
    </p>
  )
}
