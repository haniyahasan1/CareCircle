import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { callsTo, circle, renderApp, sara } from '../test/renderApp'

const defaults = { firstAlertMinutes: 15, secondAlertMinutes: 30, adminAlertMinutes: 60 }

describe('SettingsPage', () => {
  it('lets an admin change when the alerts go out', async () => {
    const { fetchMock } = renderApp(
      '/settings',
      {
        'GET /api/circles/10/escalation-settings': defaults,
        'PUT /api/circles/10/escalation-settings': { ...defaults, firstAlertMinutes: 10 },
      },
      { loggedInAs: sara },
    )

    const first = await screen.findByLabelText(/^1st text/)
    await userEvent.clear(first)
    await userEvent.type(first, '10')
    await userEvent.click(screen.getByRole('button', { name: 'Save alert timing' }))

    expect(callsTo(fetchMock, 'PUT', '/api/circles/10/escalation-settings')).toEqual([
      { firstAlertMinutes: 10, secondAlertMinutes: 30, adminAlertMinutes: 60 },
    ])
    expect(await screen.findByText(/Saved\./)).toBeInTheDocument()
  })

  it('shows the server explaining an invalid order', async () => {
    renderApp(
      '/settings',
      {
        'GET /api/circles/10/escalation-settings': defaults,
        'PUT /api/circles/10/escalation-settings': () => ({
          status: 400,
          body: { detail: 'Each alert must come after the one before it, within 4 hours' },
        }),
      },
      { loggedInAs: sara },
    )

    await userEvent.click(await screen.findByRole('button', { name: 'Save alert timing' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Each alert must come after the one before it')
  })

  it('shows the timing read-only to caregivers', async () => {
    renderApp('/settings', { 'GET /api/circles/10/escalation-settings': defaults }, {
      loggedInAs: sara,
      circles: [circle({ myRole: 'CAREGIVER' })],
    })

    expect(await screen.findByText('1st text: 15 minutes after the dose time')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Save alert timing' })).not.toBeInTheDocument()
  })
})
