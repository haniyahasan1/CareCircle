import { useSearchParams } from 'react-router'
import { useMembers } from '../api/circles'
import { useMedications } from '../api/medications'
import { useHistory } from '../api/records'
import type { HistoryFilters, HistoryItem, HistoryOutcome, TimelineStatus } from '../api/types'
import { useCurrentCircle } from '../circle/CircleContext'
import { ErrorMessage } from '../components/FormField'
import { formatShortDate, formatTimeInZone, formatTimeOfDay } from '../format'

const PAGE_SIZE = 25

const STATUS_TEXT: Record<TimelineStatus, string> = {
  GIVEN: 'Given',
  SKIPPED: 'Skipped',
  MISSED: 'Missed',
  LATE: 'Late (not yet given)',
  DUE: 'Due now',
  UPCOMING: 'Upcoming',
}

/**
 * Every dose that has come due, newest first, with filters. The filters live in the URL
 * (?status=MISSED&page=2), so the back button and shared links keep them.
 */
export function HistoryPage() {
  const circle = useCurrentCircle()
  const [params, setParams] = useSearchParams()
  const filters: HistoryFilters = {
    from: params.get('from') ?? undefined,
    to: params.get('to') ?? undefined,
    medicationId: params.get('medicationId') ? Number(params.get('medicationId')) : undefined,
    caregiverId: params.get('caregiverId') ? Number(params.get('caregiverId')) : undefined,
    status: (params.get('status') as HistoryOutcome | null) ?? undefined,
    page: Number(params.get('page') ?? 0),
    size: PAGE_SIZE,
  }
  const history = useHistory(circle.id, filters)
  const medications = useMedications(circle.id)
  const members = useMembers(circle.id)

  /** Changing a filter starts again from the first page. */
  function setFilter(name: string, value: string) {
    const next = new URLSearchParams(params)
    if (value) next.set(name, value)
    else next.delete(name)
    next.delete('page')
    setParams(next)
  }

  function goToPage(page: number) {
    const next = new URLSearchParams(params)
    next.set('page', String(page))
    setParams(next)
  }

  const data = history.data

  return (
    <section>
      <h1>History</h1>
      <p className="lead">Every dose for {circle.recipientName}, newest first.</p>

      <form className="filters" aria-label="Filter the history" onSubmit={(e) => e.preventDefault()}>
        <div className="field">
          <label htmlFor="history-from">From</label>
          <input id="history-from" type="date" value={filters.from ?? data?.from ?? ''}
            onChange={(e) => setFilter('from', e.target.value)} />
        </div>
        <div className="field">
          <label htmlFor="history-to">To</label>
          <input id="history-to" type="date" value={filters.to ?? data?.to ?? ''}
            onChange={(e) => setFilter('to', e.target.value)} />
        </div>
        <div className="field">
          <label htmlFor="history-medication">Medication</label>
          <select id="history-medication" value={filters.medicationId ?? ''}
            onChange={(e) => setFilter('medicationId', e.target.value)}>
            <option value="">All medications</option>
            {medications.data?.map((m) => (
              <option key={m.id} value={m.id}>{m.name}</option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="history-caregiver">Given or skipped by</label>
          <select id="history-caregiver" value={filters.caregiverId ?? ''}
            onChange={(e) => setFilter('caregiverId', e.target.value)}>
            <option value="">Anyone</option>
            {members.data?.filter((m) => m.role !== 'VIEWER').map((m) => (
              <option key={m.userId} value={m.userId}>{m.name}</option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="history-status">Status</label>
          <select id="history-status" value={filters.status ?? ''} onChange={(e) => setFilter('status', e.target.value)}>
            <option value="">Any status</option>
            <option value="GIVEN">Given</option>
            <option value="SKIPPED">Skipped</option>
            <option value="MISSED">Missed</option>
          </select>
        </div>
      </form>

      <ErrorMessage message={history.error?.message} />
      {history.isPending && <p className="muted">Loading history…</p>}

      {data && data.items.length === 0 && <p className="empty-state">No doses match these filters.</p>}
      {data && data.items.length > 0 && (
        <>
          <div className="table-scroll">
            <table className="data-table">
              <caption className="visually-hidden">Dose history</caption>
              <thead>
                <tr>
                  <th scope="col">Date</th>
                  <th scope="col">Time</th>
                  <th scope="col">Medication</th>
                  <th scope="col">Status</th>
                  <th scope="col">Details</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((item) => (
                  <HistoryRow key={item.doseId} item={item} timeZone={circle.recipientTimezone} />
                ))}
              </tbody>
            </table>
          </div>
          <nav className="pager" aria-label="Pages">
            <button className="button" disabled={data.page === 0} onClick={() => goToPage(data.page - 1)}>
              ← Newer
            </button>
            <p>
              Page {data.page + 1} of {Math.max(data.totalPages, 1)} · {data.totalItems} doses
            </p>
            <button className="button" disabled={data.page + 1 >= data.totalPages} onClick={() => goToPage(data.page + 1)}>
              Older →
            </button>
          </nav>
        </>
      )}
    </section>
  )
}

function HistoryRow({ item, timeZone }: { item: HistoryItem; timeZone: string }) {
  let details = ''
  if (item.administeredBy && item.administeredAt) {
    details = `${item.administeredBy.name} at ${formatTimeInZone(item.administeredAt, timeZone)}`
    if (item.minutesLate && item.minutesLate > 0) details += ` (${item.minutesLate} min late)`
    if (item.skipReason) details += `: ${item.skipReason}`
  }
  return (
    <tr>
      <td>{formatShortDate(item.localDate)}</td>
      <td>{formatTimeOfDay(item.localTime)}</td>
      <td>
        {item.medicationName} <span className="muted">{item.dosage}</span>
      </td>
      <td>
        <span className={`status status--${item.status.toLowerCase()}`}>{STATUS_TEXT[item.status]}</span>
      </td>
      <td>{details}</td>
    </tr>
  )
}
