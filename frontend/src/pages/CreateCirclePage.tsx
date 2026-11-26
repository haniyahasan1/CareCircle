import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/client'
import { useCreateCircle } from '../api/circles'
import { useCircles } from '../circle/CircleContext'
import { ErrorMessage, FormField } from '../components/FormField'

const TIME_ZONES = Intl.supportedValuesOf('timeZone')

export function CreateCirclePage() {
  const navigate = useNavigate()
  const { circles, selectCircle } = useCircles()
  const createCircle = useCreateCircle()

  const [recipientName, setRecipientName] = useState('')
  // Default to this browser's zone; the person setting it up usually lives nearby.
  const [timezone, setTimezone] = useState(() => Intl.DateTimeFormat().resolvedOptions().timeZone)

  const fieldErrors = createCircle.error instanceof ApiError ? createCircle.error.fieldErrors : {}

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    createCircle.mutate(
      { recipientName, recipientTimezone: timezone },
      {
        onSuccess: (circle) => {
          selectCircle(circle.id)
          navigate('/caregivers')
        },
      },
    )
  }

  return (
    <section className="narrow">
      <h1>Create a care circle</h1>
      <p className="lead">
        {circles.length === 0
          ? "You're not in a care circle yet. Create one, or ask a family member to send you an invite link."
          : 'A care circle is built around one person who needs care.'}
      </p>
      <form onSubmit={handleSubmit} noValidate>
        <ErrorMessage message={createCircle.error?.message} />
        <FormField
          label="Who are you caring for?"
          hint='For example "Mom" or "Grandpa Joe"'
          value={recipientName}
          onChange={(e) => setRecipientName(e.target.value)}
          error={fieldErrors.recipientName}
          required
        />
        <div className="field">
          <label htmlFor="timezone">Their time zone</label>
          <p className="field__hint">Medication times are shown in this time zone.</p>
          <select id="timezone" value={timezone} onChange={(e) => setTimezone(e.target.value)}>
            {TIME_ZONES.map((zone) => (
              <option key={zone} value={zone}>
                {zone.replaceAll('_', ' ')}
              </option>
            ))}
          </select>
        </div>
        <button type="submit" className="button button--primary button--block" disabled={createCircle.isPending}>
          {createCircle.isPending ? 'Creating…' : 'Create circle'}
        </button>
      </form>
    </section>
  )
}
