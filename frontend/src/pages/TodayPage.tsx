import { Link, useSearchParams } from 'react-router'
import { useTimeline } from '../api/medications'
import type { TimelineItem, TimelineStatus } from '../api/types'
import { useCurrentCircle } from '../circle/CircleContext'
import { ErrorMessage } from '../components/FormField'
import { addDays, formatLongDate, formatTimeInZone, formatTimeOfDay } from '../format'

const STATUS_LABELS: Record<TimelineStatus, string> = {
  UPCOMING: 'Upcoming',
  DUE: 'Due now',
  LATE: 'Late',
  MISSED: 'Missed',
  GIVEN: 'Given',
  SKIPPED: 'Skipped',
}

/**
 * The main screen (spec section 8): one day of doses as a vertical timeline.
 * The day is in the URL (?date=2027-01-04), so the back button and shared links work;
 * no date means "today where the care recipient lives".
 */
export function TodayPage() {
  const circle = useCurrentCircle()
  const [searchParams, setSearchParams] = useSearchParams()
  const requestedDate = searchParams.get('date') ?? undefined
  const timeline = useTimeline(circle.id, requestedDate)

  const date = timeline.data?.date
  const viewerZone = Intl.DateTimeFormat().resolvedOptions().timeZone

  function goTo(newDate: string | undefined) {
    setSearchParams(newDate ? { date: newDate } : {})
  }

  return (
    <section>
      <h1>{requestedDate ? 'Timeline' : 'Today'}</h1>
      <p className="lead">
        {date ? formatLongDate(date) : ' '}
        <span className="muted"> · {circle.recipientName}'s doses</span>
      </p>

      <nav className="day-nav" aria-label="Choose a day">
        <button className="button" disabled={!date} onClick={() => date && goTo(addDays(date, -1))}>
          ← Previous day
        </button>
        {requestedDate && (
          <button className="button" onClick={() => goTo(undefined)}>
            Today
          </button>
        )}
        <button className="button" disabled={!date} onClick={() => date && goTo(addDays(date, 1))}>
          Next day →
        </button>
      </nav>

      {timeline.data && timeline.data.timezone !== viewerZone && (
        <p className="muted">
          Times are {circle.recipientName}'s local time ({timeline.data.timezone}).
        </p>
      )}

      {timeline.isPending && <p className="muted">Loading doses…</p>}
      <ErrorMessage message={timeline.error?.message} />

      {timeline.data && timeline.data.items.length === 0 && (
        <div className="empty-state">
          <p>No doses scheduled for this day.</p>
          {circle.myRole === 'ADMIN' && (
            <p>
              <Link to="/medications">Add a medication and its schedule</Link> to see doses here.
            </p>
          )}
        </div>
      )}

      {timeline.data && timeline.data.items.length > 0 && (
        <ol className="timeline" aria-label="Doses">
          {timeline.data.items.map((item) => (
            <DoseCard key={item.doseId} item={item} timeZone={timeline.data.timezone} />
          ))}
        </ol>
      )}
    </section>
  )
}

function DoseCard({ item, timeZone }: { item: TimelineItem; timeZone: string }) {
  return (
    <li className={`dose-card dose-card--${item.status.toLowerCase()}`}>
      <p className="dose-card__time">{formatTimeOfDay(item.localTime)}</p>
      <div className="dose-card__body">
        <p className="dose-card__title">
          {item.medicationName} <span className="dose-card__dosage">{item.dosage}</span>
        </p>
        {item.instructions && <p className="muted">{item.instructions}</p>}
        <p className="muted">{item.assignedTo ? `Assigned to ${item.assignedTo.name}` : 'Not assigned'}</p>
        {item.administeredBy && item.administeredAt && (
          <p>
            {STATUS_LABELS[item.status]} by {item.administeredBy.name} at{' '}
            {formatTimeInZone(item.administeredAt, timeZone)}
          </p>
        )}
      </div>
      <span className={`status status--${item.status.toLowerCase()}`}>{STATUS_LABELS[item.status]}</span>
    </li>
  )
}
