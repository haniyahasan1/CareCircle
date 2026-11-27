import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { useAdministerDose, useSkipDose } from '../api/doses'
import { useAddNote } from '../api/records'
import { useTimeline } from '../api/medications'
import type { DoseAlert, Note, TimelineItem, TimelineStatus } from '../api/types'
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
            <DoseCard
              key={item.doseId}
              item={item}
              timeZone={timeline.data.timezone}
              circleId={circle.id}
              canLogDoses={circle.myRole !== 'VIEWER'}
            />
          ))}
        </ol>
      )}

      {timeline.data && (
        <NotesSection
          circleId={circle.id}
          notes={timeline.data.notes}
          timeZone={timeline.data.timezone}
          // New notes are written "now", so only offer the form on today's page.
          canWrite={circle.myRole !== 'VIEWER' && !requestedDate}
        />
      )}
    </section>
  )
}

/** Handoff notes for the day ("ate less today, seemed dizzy"), oldest first. */
function NotesSection({ circleId, notes, timeZone, canWrite }: {
  circleId: number
  notes: Note[]
  timeZone: string
  canWrite: boolean
}) {
  const addNote = useAddNote(circleId)
  const [body, setBody] = useState('')

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (body.trim()) addNote.mutate(body, { onSuccess: () => setBody('') })
  }

  return (
    <div className="section">
      <h2>Handoff notes</h2>
      {notes.length === 0 ? (
        <p className="muted">No notes for this day.</p>
      ) : (
        <ul className="note-list" aria-label="Notes">
          {notes.map((note) => (
            <li key={note.id} className="note">
              <p className="note__meta">
                <strong>{note.author.name}</strong> · {formatTimeInZone(note.createdAt, timeZone)}
              </p>
              <p className="note__body">{note.body}</p>
            </li>
          ))}
        </ul>
      )}
      {canWrite && (
        <form onSubmit={handleSubmit} className="note-form">
          <ErrorMessage message={addNote.error?.message} />
          <label htmlFor="note-body">Add a note for the next caregiver</label>
          <textarea
            id="note-body"
            rows={3}
            maxLength={1000}
            value={body}
            placeholder="e.g. Ate less at lunch, seemed a bit dizzy"
            onChange={(e) => setBody(e.target.value)}
          />
          <button type="submit" className="button" disabled={addNote.isPending || !body.trim()}>
            {addNote.isPending ? 'Saving…' : 'Add note'}
          </button>
        </form>
      )}
    </div>
  )
}

type DoseCardProps = { item: TimelineItem; timeZone: string; circleId: number; canLogDoses: boolean }

/** Pending doses that can be marked as given now (from 30 minutes before the due time). */
const GIVABLE: TimelineStatus[] = ['DUE', 'LATE', 'MISSED']

const SKIP_REASONS = ['Refused', 'Doctor paused it', 'Out of this medication', 'Asleep or away']

function DoseCard({ item, timeZone, circleId, canLogDoses }: DoseCardProps) {
  const administer = useAdministerDose(circleId)
  const skip = useSkipDose(circleId)
  const [skipping, setSkipping] = useState(false)

  const isPending = !['GIVEN', 'SKIPPED'].includes(item.status)
  const busy = administer.isPending || skip.isPending
  // e.g. "Already given by Sara at 8:04 AM" when someone else got there first (409)
  const error = administer.error ?? skip.error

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
            {item.skipReason && <span className="muted"> · {item.skipReason}</span>}
          </p>
        )}
        <AlertList alerts={item.alerts} timeZone={timeZone} />
      </div>
      <span className={`status status--${item.status.toLowerCase()}`}>{STATUS_LABELS[item.status]}</span>

      {canLogDoses && isPending && (
        <div className="dose-card__actions">
          <ErrorMessage message={error?.message} />
          {GIVABLE.includes(item.status) && !skipping && (
            <button
              className="button button--primary button--block button--large"
              disabled={busy}
              // A new key per tap. Automatic retries of this tap reuse it (see api/doses.ts).
              onClick={() => administer.mutate({ doseId: item.doseId, idempotencyKey: crypto.randomUUID() })}
            >
              {administer.isPending ? 'Saving…' : 'Mark as given'}
            </button>
          )}
          {skipping ? (
            <SkipForm
              medicationName={item.medicationName}
              busy={busy}
              onSkip={(reason) =>
                skip.mutate(
                  { doseId: item.doseId, idempotencyKey: crypto.randomUUID(), reason },
                  { onSuccess: () => setSkipping(false) },
                )
              }
              onCancel={() => setSkipping(false)}
            />
          ) : (
            <button className="button button--quiet" disabled={busy} onClick={() => setSkipping(true)}>
              Skip this dose…
            </button>
          )}
        </div>
      )}
    </li>
  )
}

/** "Text sent to Omar at 8:15 AM": the missed-dose alerts so far. Cancelled steps aren't shown. */
function AlertList({ alerts, timeZone }: { alerts: DoseAlert[]; timeZone: string }) {
  const shown = alerts.filter((alert) => !['CANCELLED', 'EXPIRED'].includes(alert.outcome))
  if (shown.length === 0) return null
  return (
    <ul className="alert-list" aria-label="Missed-dose alerts">
      {shown.map((alert) => {
        const who = alert.notified?.name ?? 'someone'
        const at = formatTimeInZone(alert.at, timeZone)
        const text = {
          SENT: `Text sent to ${who} at ${at}`,
          NO_PHONE: `Couldn't text ${who} at ${at}: no mobile number`,
          FAILED: `Text to ${who} failed at ${at}`,
          NO_RECIPIENT: `No one to text at ${at}`,
        }[alert.outcome as 'SENT' | 'NO_PHONE' | 'FAILED' | 'NO_RECIPIENT']
        return <li key={alert.step}>{text}</li>
      })}
    </ul>
  )
}

type SkipFormProps = { medicationName: string; busy: boolean; onSkip: (reason: string) => void; onCancel: () => void }

function SkipForm({ medicationName, busy, onSkip, onCancel }: SkipFormProps) {
  const [choice, setChoice] = useState(SKIP_REASONS[0])
  const [other, setOther] = useState('')
  const reason = choice === 'Other' ? other.trim() : choice

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (reason) onSkip(reason)
  }

  return (
    <form className="panel" onSubmit={handleSubmit}>
      <fieldset className="field">
        <legend>Why is {medicationName} being skipped?</legend>
        {[...SKIP_REASONS, 'Other'].map((option) => (
          <label key={option} className="radio">
            <input
              type="radio"
              name="skip-reason"
              value={option}
              checked={choice === option}
              onChange={() => setChoice(option)}
            />
            <span>{option}</span>
          </label>
        ))}
        {choice === 'Other' && (
          <input
            aria-label="Other reason"
            value={other}
            maxLength={200}
            onChange={(e) => setOther(e.target.value)}
            autoFocus
          />
        )}
      </fieldset>
      <div className="button-row">
        <button type="submit" className="button" disabled={busy || !reason}>
          Skip dose
        </button>
        <button type="button" className="button button--quiet" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </form>
  )
}
