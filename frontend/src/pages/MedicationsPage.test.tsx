import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { Medication, Member } from '../api/types'
import { callsTo, circle, renderApp, sara } from '../test/renderApp'

const members: Member[] = [
  { userId: 1, name: 'Sara', email: 'sara@example.com', role: 'ADMIN', escalationOrder: 1 },
  { userId: 2, name: 'Omar', email: 'omar@example.com', role: 'CAREGIVER', escalationOrder: 2 },
  { userId: 3, name: 'Lena', email: 'lena@example.com', role: 'VIEWER', escalationOrder: null },
]

const fictionalol: Medication = {
  id: 7,
  name: 'Fictionalol',
  dosage: '10 mg',
  instructions: 'With breakfast',
  pillsRemaining: 28,
  pillsPerDose: 1,
  active: true,
  schedules: [
    {
      id: 70,
      medicationId: 7,
      timesOfDay: ['08:00', '20:00'],
      daysOfWeek: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'],
      assignedTo: { userId: 2, name: 'Omar' },
    },
  ],
}

const api = {
  'GET /api/circles/10/medications': [fictionalol],
  'GET /api/circles/10/members': members,
}

describe('MedicationsPage', () => {
  it('shows each medication with its pill count and readable schedule', async () => {
    renderApp('/medications', api, { loggedInAs: sara })

    const card = (await screen.findByRole('heading', { name: /Fictionalol/ })).closest('li')!
    expect(within(card).getByText('28')).toBeInTheDocument()
    const schedules = within(card).getByRole('list', { name: 'Fictionalol schedules' })
    expect(schedules).toHaveTextContent('8:00 AM, 8:00 PM · Every day · Omar')
  })

  it('shows viewers the list without any edit buttons', async () => {
    renderApp('/medications', api, { loggedInAs: sara, circles: [circle({ myRole: 'VIEWER' })] })

    await screen.findByRole('heading', { name: /Fictionalol/ })
    expect(screen.queryByRole('button', { name: 'Add medication' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Add schedule' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
  })

  it('lets an admin add a medication', async () => {
    const { fetchMock } = renderApp(
      '/medications',
      { ...api, 'POST /api/circles/10/medications': () => ({ status: 201, body: { ...fictionalol, id: 8 } }) },
      { loggedInAs: sara },
    )

    await userEvent.click(await screen.findByRole('button', { name: 'Add medication' }))
    await userEvent.type(screen.getByLabelText('Name'), 'Calmazine')
    await userEvent.type(screen.getByLabelText(/^Dose/), '5 mg')
    await userEvent.type(screen.getByLabelText(/^Pills left/), '60')
    await userEvent.click(screen.getByRole('button', { name: 'Add medication' }))

    expect(callsTo(fetchMock, 'POST', '/api/circles/10/medications')).toEqual([
      { name: 'Calmazine', dosage: '5 mg', instructions: '', pillsRemaining: 60, pillsPerDose: 1 },
    ])
  })

  it('shows server validation errors next to the field', async () => {
    renderApp(
      '/medications',
      {
        ...api,
        'POST /api/circles/10/medications': () => ({
          status: 400,
          body: { detail: 'Some fields are invalid', errors: { name: 'must not be blank' } },
        }),
      },
      { loggedInAs: sara },
    )

    await userEvent.click(await screen.findByRole('button', { name: 'Add medication' }))
    await userEvent.click(screen.getByRole('button', { name: 'Add medication' }))

    expect(await screen.findByText('must not be blank')).toBeInTheDocument()
    expect(screen.getByLabelText('Name')).toHaveAttribute('aria-invalid', 'true')
  })

  it('lets an admin add a schedule with times, days and an assigned caregiver', async () => {
    const { fetchMock } = renderApp(
      '/medications',
      {
        ...api,
        'POST /api/medications/7/schedules': () => ({ status: 201, body: fictionalol.schedules[0] }),
      },
      { loggedInAs: sara },
    )

    await userEvent.click(await screen.findByRole('button', { name: 'Add schedule' }))
    // Starts as 08:00 every day. Add a second time, untick the weekend, assign Omar.
    await userEvent.click(screen.getByRole('button', { name: 'Add another time' }))
    await userEvent.type(screen.getByLabelText('Time 2'), '21:30')
    await userEvent.click(screen.getByRole('checkbox', { name: 'Sat' }))
    await userEvent.click(screen.getByRole('checkbox', { name: 'Sun' }))
    // Viewers can't give doses, so they aren't offered.
    const assignee = screen.getByLabelText('Assigned caregiver')
    expect(within(assignee).queryByRole('option', { name: 'Lena' })).not.toBeInTheDocument()
    await userEvent.selectOptions(assignee, 'Omar')
    await userEvent.click(screen.getByRole('button', { name: 'Save schedule' }))

    expect(callsTo(fetchMock, 'POST', '/api/medications/7/schedules')).toEqual([
      {
        timesOfDay: ['08:00', '21:30'],
        daysOfWeek: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
        assignedUserId: 2,
      },
    ])
  })

  it('shows the predicted run-out date and flags a needed refill', async () => {
    renderApp(
      '/medications',
      {
        ...api,
        'GET /api/circles/10/refills': [
          {
            medicationId: 7, name: 'Fictionalol', dosage: '10 mg', pillsRemaining: 5, pillsPerDose: 1,
            dosesPerWeek: 14, runsOutOn: '2027-01-07', daysLeft: 3, needsRefill: true,
          },
        ],
      },
      { loggedInAs: sara },
    )

    expect(await screen.findByText(/Runs out around Thursday, January 7 \(in 3 days\)/)).toHaveTextContent(
      'Refill needed:',
    )
  })
})
