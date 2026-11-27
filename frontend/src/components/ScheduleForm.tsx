import { useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import type { DayOfWeek, Member, Schedule, ScheduleInput } from '../api/types'
import { DAY_LABELS, DAYS_OF_WEEK } from '../format'
import { ErrorMessage } from './FormField'

type ScheduleFormProps = {
  schedule?: Schedule
  /** Admins and caregivers: the people who can be assigned. */
  assignableMembers: Member[]
  recipientName: string
  onSubmit: (input: ScheduleInput) => void
  onCancel: () => void
  isSaving: boolean
  error: Error | null
}

/**
 * Times of day, days of the week, and who is responsible. Times are the care recipient's
 * local time; the server turns them into exact moments for each date.
 */
export function ScheduleForm({
  schedule,
  assignableMembers,
  recipientName,
  onSubmit,
  onCancel,
  isSaving,
  error,
}: ScheduleFormProps) {
  const [times, setTimes] = useState<string[]>(schedule?.timesOfDay ?? ['08:00'])
  const [days, setDays] = useState<Set<DayOfWeek>>(new Set(schedule?.daysOfWeek ?? DAYS_OF_WEEK))
  const [assignedUserId, setAssignedUserId] = useState<string>(String(schedule?.assignedTo?.userId ?? ''))

  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {}

  function setTime(index: number, value: string) {
    setTimes(times.map((t, i) => (i === index ? value : t)))
  }

  function toggleDay(day: DayOfWeek) {
    const next = new Set(days)
    if (next.has(day)) next.delete(day)
    else next.add(day)
    setDays(next)
  }

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    onSubmit({
      timesOfDay: times.filter((t) => t !== ''),
      daysOfWeek: DAYS_OF_WEEK.filter((d) => days.has(d)),
      assignedUserId: assignedUserId === '' ? null : Number(assignedUserId),
    })
  }

  return (
    <form className="panel" onSubmit={handleSubmit} noValidate>
      <h4>{schedule ? 'Edit schedule' : 'Add a schedule'}</h4>
      <ErrorMessage message={error?.message} />

      <fieldset className="field">
        <legend>Times</legend>
        <p className="field__hint">{recipientName}'s local time.</p>
        {times.map((time, index) => (
          <div key={index} className="time-row">
            <input
              type="time"
              aria-label={`Time ${index + 1}`}
              value={time}
              onChange={(e) => setTime(index, e.target.value)}
              required
            />
            {times.length > 1 && (
              <button
                type="button"
                className="button button--quiet"
                aria-label={`Remove time ${index + 1}`}
                onClick={() => setTimes(times.filter((_, i) => i !== index))}
              >
                Remove
              </button>
            )}
          </div>
        ))}
        <button type="button" className="button" onClick={() => setTimes([...times, ''])}>
          Add another time
        </button>
        {fieldErrors.timesOfDay && <p className="field__error">{fieldErrors.timesOfDay}</p>}
      </fieldset>

      <fieldset className="field">
        <legend>Days</legend>
        <div className="day-picker">
          {DAYS_OF_WEEK.map((day) => (
            <label key={day} className="day-picker__day">
              <input type="checkbox" checked={days.has(day)} onChange={() => toggleDay(day)} />
              <span>{DAY_LABELS[day]}</span>
            </label>
          ))}
        </div>
        {fieldErrors.daysOfWeek && <p className="field__error">{fieldErrors.daysOfWeek}</p>}
      </fieldset>

      <div className="field">
        <label htmlFor="schedule-assignee">Assigned caregiver</label>
        <p className="field__hint">Contacted first if a dose is missed.</p>
        <select id="schedule-assignee" value={assignedUserId} onChange={(e) => setAssignedUserId(e.target.value)}>
          <option value="">No one in particular</option>
          {assignableMembers.map((member) => (
            <option key={member.userId} value={member.userId}>
              {member.name}
            </option>
          ))}
        </select>
      </div>

      <div className="button-row">
        <button type="submit" className="button button--primary" disabled={isSaving}>
          {isSaving ? 'Saving…' : 'Save schedule'}
        </button>
        <button type="button" className="button button--quiet" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </form>
  )
}
