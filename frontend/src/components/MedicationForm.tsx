import { useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import type { Medication, MedicationInput } from '../api/types'
import { ErrorMessage, FormField } from './FormField'

type MedicationFormProps = {
  /** Editing an existing medication, or undefined to add a new one. */
  medication?: Medication
  onSubmit: (input: MedicationInput) => void
  onCancel: () => void
  isSaving: boolean
  error: Error | null
}

/** Add or edit a medication's details. Schedules are edited separately (ScheduleForm). */
export function MedicationForm({ medication, onSubmit, onCancel, isSaving, error }: MedicationFormProps) {
  const [name, setName] = useState(medication?.name ?? '')
  const [dosage, setDosage] = useState(medication?.dosage ?? '')
  const [instructions, setInstructions] = useState(medication?.instructions ?? '')
  // Number inputs are kept as text while typing (an empty box is "", not 0).
  const [pillsRemaining, setPillsRemaining] = useState(String(medication?.pillsRemaining ?? ''))
  const [pillsPerDose, setPillsPerDose] = useState(String(medication?.pillsPerDose ?? 1))

  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {}

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    onSubmit({
      name,
      dosage,
      instructions,
      pillsRemaining: Number(pillsRemaining),
      pillsPerDose: Number(pillsPerDose),
    })
  }

  return (
    <form className="panel" onSubmit={handleSubmit} noValidate>
      <h3>{medication ? `Edit ${medication.name}` : 'Add a medication'}</h3>
      <p className="muted">This is a demo app: please use made-up medications only.</p>
      <ErrorMessage message={error?.message} />
      <FormField label="Name" value={name} onChange={(e) => setName(e.target.value)} error={fieldErrors.name} required />
      <FormField
        label="Dose"
        hint="For example: 10 mg, or 2 puffs"
        value={dosage}
        onChange={(e) => setDosage(e.target.value)}
        error={fieldErrors.dosage}
        required
      />
      <FormField
        label="Instructions (optional)"
        hint="For example: Take with food"
        value={instructions}
        onChange={(e) => setInstructions(e.target.value)}
        error={fieldErrors.instructions}
      />
      <div className="field-row">
        <FormField
          label="Pills left"
          type="number"
          inputMode="numeric"
          min={0}
          value={pillsRemaining}
          onChange={(e) => setPillsRemaining(e.target.value)}
          error={fieldErrors.pillsRemaining}
          required
        />
        <FormField
          label="Pills per dose"
          type="number"
          inputMode="numeric"
          min={1}
          value={pillsPerDose}
          onChange={(e) => setPillsPerDose(e.target.value)}
          error={fieldErrors.pillsPerDose}
          required
        />
      </div>
      <div className="button-row">
        <button type="submit" className="button button--primary" disabled={isSaving}>
          {isSaving ? 'Saving…' : medication ? 'Save changes' : 'Add medication'}
        </button>
        <button type="button" className="button button--quiet" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </form>
  )
}
