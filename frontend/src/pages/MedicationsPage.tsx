import { useState } from 'react'
import { useMembers } from '../api/circles'
import { useRefills } from '../api/records'
import {
  useDeleteSchedule,
  useMedications,
  useSaveMedication,
  useSaveSchedule,
  useStopMedication,
} from '../api/medications'
import type { Circle, Medication, Member, RefillForecast, Schedule } from '../api/types'
import { useCurrentCircle } from '../circle/CircleContext'
import { ErrorMessage } from '../components/FormField'
import { MedicationForm } from '../components/MedicationForm'
import { ScheduleForm } from '../components/ScheduleForm'
import { formatDays, formatLongDate, formatTimeOfDay } from '../format'

/**
 * The medication manager: every active medication with its pill count and schedules.
 * Everyone can look; only admins see the add / edit / stop buttons (the server enforces the
 * same rule, this just hides buttons that would fail).
 */
export function MedicationsPage() {
  const circle = useCurrentCircle()
  const isAdmin = circle.myRole === 'ADMIN'
  const medications = useMedications(circle.id)
  const members = useMembers(circle.id)
  const refills = useRefills(circle.id)
  const saveMedication = useSaveMedication(circle.id)
  const [adding, setAdding] = useState(false)

  // medicationId -> forecast, built once (O(n)), so each card's lookup is O(1).
  const refillById = new Map((refills.data ?? []).map((r) => [r.medicationId, r]))

  // Only people who can log doses can be assigned a schedule.
  const assignable = (members.data ?? []).filter((m) => m.role !== 'VIEWER')

  return (
    <section>
      <h1>Medications</h1>
      <p className="lead">What {circle.recipientName} takes, and when.</p>

      {isAdmin && !adding && (
        <button className="button button--primary" onClick={() => setAdding(true)}>
          Add medication
        </button>
      )}
      {adding && (
        <MedicationForm
          onSubmit={(input) => saveMedication.mutate({ input }, { onSuccess: () => setAdding(false) })}
          onCancel={() => {
            saveMedication.reset()
            setAdding(false)
          }}
          isSaving={saveMedication.isPending}
          error={saveMedication.error}
        />
      )}

      {medications.isPending && <p className="muted">Loading medications…</p>}
      <ErrorMessage message={medications.error?.message} />
      {medications.data && medications.data.length === 0 && (
        <p className="empty-state">
          No medications yet.{isAdmin ? ' Add one to start building the daily timeline.' : ''}
        </p>
      )}

      <ul className="card-list section">
        {medications.data?.map((medication) => (
          <MedicationCard
            key={medication.id}
            circle={circle}
            medication={medication}
            isAdmin={isAdmin}
            assignable={assignable}
            refill={refillById.get(medication.id)}
          />
        ))}
      </ul>
    </section>
  )
}

type CardProps = {
  circle: Circle
  medication: Medication
  isAdmin: boolean
  assignable: Member[]
  refill?: RefillForecast
}

/** What the card is showing: just details, or one of the edit forms. */
type Mode = { kind: 'view' } | { kind: 'edit' } | { kind: 'schedule'; schedule?: Schedule }

function MedicationCard({ circle, medication, isAdmin, assignable, refill }: CardProps) {
  const [mode, setMode] = useState<Mode>({ kind: 'view' })
  const saveMedication = useSaveMedication(circle.id)
  const stopMedication = useStopMedication(circle.id)
  const saveSchedule = useSaveSchedule(circle.id, medication.id)
  const deleteSchedule = useDeleteSchedule(circle.id, medication.id)

  function close() {
    saveMedication.reset()
    saveSchedule.reset()
    setMode({ kind: 'view' })
  }

  return (
    <li className="card card--stacked">
      <div className="card__main">
        <h2 className="card__title">
          {medication.name} <span className="dose-card__dosage">{medication.dosage}</span>
        </h2>
        {medication.instructions && <p className="muted">{medication.instructions}</p>}
        <p>
          <strong>{medication.pillsRemaining}</strong> pills left · {medication.pillsPerDose} per dose
        </p>
        {refill && <RefillLine refill={refill} />}
      </div>

      <ErrorMessage message={stopMedication.error?.message ?? deleteSchedule.error?.message} />

      {medication.schedules.length === 0 ? (
        <p className="muted">No schedule yet, so no doses appear on the timeline.</p>
      ) : (
        <ul className="schedule-list" aria-label={`${medication.name} schedules`}>
          {medication.schedules.map((schedule) => (
            <li key={schedule.id} className="schedule-list__item">
              <span>
                <strong>{schedule.timesOfDay.map(formatTimeOfDay).join(', ')}</strong> · {formatDays(schedule.daysOfWeek)}
                {schedule.assignedTo && <span className="muted"> · {schedule.assignedTo.name}</span>}
              </span>
              {isAdmin && mode.kind === 'view' && (
                <span className="button-row">
                  <button className="button button--quiet" onClick={() => setMode({ kind: 'schedule', schedule })}>
                    Edit
                  </button>
                  <button
                    className="button button--quiet"
                    disabled={deleteSchedule.isPending}
                    onClick={() => {
                      if (window.confirm('Delete this schedule? Its upcoming doses will be removed.')) {
                        deleteSchedule.mutate(schedule.id)
                      }
                    }}
                  >
                    Delete
                  </button>
                </span>
              )}
            </li>
          ))}
        </ul>
      )}

      {mode.kind === 'edit' && (
        <MedicationForm
          medication={medication}
          onSubmit={(input) => saveMedication.mutate({ id: medication.id, input }, { onSuccess: close })}
          onCancel={close}
          isSaving={saveMedication.isPending}
          error={saveMedication.error}
        />
      )}
      {mode.kind === 'schedule' && (
        <ScheduleForm
          schedule={mode.schedule}
          assignableMembers={assignable}
          recipientName={circle.recipientName}
          onSubmit={(input) => saveSchedule.mutate({ id: mode.schedule?.id, input }, { onSuccess: close })}
          onCancel={close}
          isSaving={saveSchedule.isPending}
          error={saveSchedule.error}
        />
      )}

      {isAdmin && mode.kind === 'view' && (
        <div className="button-row">
          <button className="button" onClick={() => setMode({ kind: 'schedule' })}>
            Add schedule
          </button>
          <button className="button" onClick={() => setMode({ kind: 'edit' })}>
            Edit details
          </button>
          <button
            className="button button--quiet"
            disabled={stopMedication.isPending}
            onClick={() => {
              if (window.confirm(`Stop ${medication.name}? Its upcoming doses will be removed. History is kept.`)) {
                stopMedication.mutate(medication.id)
              }
            }}
          >
            Stop medication
          </button>
        </div>
      )}
    </li>
  )
}

/** "Runs out around Monday, January 18 (in 14 days)", highlighted when a refill is needed. */
function RefillLine({ refill }: { refill: RefillForecast }) {
  if (refill.runsOutOn === null || refill.daysLeft === null) return null
  const when =
    refill.daysLeft === 0 ? 'today' : refill.daysLeft === 1 ? 'tomorrow' : `in ${refill.daysLeft} days`
  return (
    <p className={refill.needsRefill ? 'refill refill--soon' : 'refill'}>
      {refill.needsRefill && <strong>Refill needed: </strong>}
      Runs out around {formatLongDate(refill.runsOutOn)} ({when})
    </p>
  )
}
