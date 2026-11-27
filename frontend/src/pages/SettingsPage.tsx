import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/client'
import { useEscalationSettings, useSaveEscalationSettings } from '../api/settings'
import type { EscalationSettings } from '../api/types'
import { useCurrentCircle } from '../circle/CircleContext'
import { ErrorMessage, FormField } from '../components/FormField'

/** The three alerts, in order: what each field means, in plain words. */
const STEPS: { field: keyof EscalationSettings; who: string; label: string }[] = [
  { field: 'firstAlertMinutes', label: '1st text', who: 'the caregiver assigned to the medication (or first in the alert order)' },
  { field: 'secondAlertMinutes', label: '2nd text', who: 'the next person in the alert order' },
  { field: 'adminAlertMinutes', label: '3rd text', who: 'an admin (the dose is now marked missed)' },
]

/**
 * Settings: when missed-dose texts go out. Admins can change the timing; everyone else can see it.
 */
export function SettingsPage() {
  const circle = useCurrentCircle()
  const settings = useEscalationSettings(circle.id)
  // Lives here, not in the form: the form is rebuilt after saving (see key below), and the
  // "Saved" message must survive that.
  const save = useSaveEscalationSettings(circle.id)

  return (
    <section>
      <h1>Settings</h1>
      <h2>Missed-dose alerts</h2>
      <p className="lead">
        If nobody marks a dose as given, CareCircle texts people one after another until someone does. The texts stop as
        soon as the dose is given or skipped.
      </p>
      <p className="muted">
        The order of people is set on the <Link to="/caregivers">Caregivers</Link> page. People need a mobile number on
        their account to receive texts.
      </p>

      {settings.isPending && <p className="muted">Loading…</p>}
      <ErrorMessage message={settings.error?.message} />
      {settings.data &&
        (circle.myRole === 'ADMIN' ? (
          // key: start the form again from the saved values whenever they change
          <TimingForm key={JSON.stringify(settings.data)} saved={settings.data} save={save} />
        ) : (
          <ol className="card-list">
            {STEPS.map((step) => (
              <li key={step.field} className="card">
                <p className="card__title">
                  {step.label}: {settings.data[step.field]} minutes after the dose time
                </p>
                <p className="muted">to {step.who}</p>
              </li>
            ))}
          </ol>
        ))}
    </section>
  )
}

type TimingFormProps = { saved: EscalationSettings; save: ReturnType<typeof useSaveEscalationSettings> }

function TimingForm({ saved, save }: TimingFormProps) {
  // Text while typing, numbers when sending (an empty box is "", not 0).
  const [values, setValues] = useState<Record<keyof EscalationSettings, string>>({
    firstAlertMinutes: String(saved.firstAlertMinutes),
    secondAlertMinutes: String(saved.secondAlertMinutes),
    adminAlertMinutes: String(saved.adminAlertMinutes),
  })
  const fieldErrors = save.error instanceof ApiError ? save.error.fieldErrors : {}

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    save.mutate({
      firstAlertMinutes: Number(values.firstAlertMinutes),
      secondAlertMinutes: Number(values.secondAlertMinutes),
      adminAlertMinutes: Number(values.adminAlertMinutes),
    })
  }

  return (
    <form className="narrow" onSubmit={handleSubmit} noValidate>
      <ErrorMessage message={save.error?.message} />
      {STEPS.map((step) => (
        <FormField
          key={step.field}
          label={`${step.label} (minutes after the dose time)`}
          hint={`Goes to ${step.who}.`}
          type="number"
          inputMode="numeric"
          min={1}
          max={240}
          value={values[step.field]}
          onChange={(e) => setValues({ ...values, [step.field]: e.target.value })}
          error={fieldErrors[step.field]}
        />
      ))}
      <button type="submit" className="button button--primary" disabled={save.isPending}>
        {save.isPending ? 'Saving…' : 'Save alert timing'}
      </button>
      {save.isSuccess && (
        <p className="alert alert--success" role="status">
          Saved. New timing applies to alerts already waiting, too.
        </p>
      )}
    </form>
  )
}
