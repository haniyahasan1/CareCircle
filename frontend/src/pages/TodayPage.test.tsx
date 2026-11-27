import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { Timeline, TimelineItem } from '../api/types'
import { callsTo, circle, renderApp, sara } from '../test/renderApp'

function item(overrides: Partial<TimelineItem>): TimelineItem {
  return {
    doseId: 1,
    medicationId: 7,
    medicationName: 'Fictionalol',
    dosage: '10 mg',
    instructions: null,
    dueAt: '2027-01-04T13:00:00Z',
    localTime: '08:00',
    status: 'UPCOMING',
    assignedTo: null,
    administeredBy: null,
    administeredAt: null,
    skipReason: null,
    alerts: [],
    ...overrides,
  }
}

const timeline: Timeline = {
  date: '2027-01-04',
  timezone: 'America/Toronto',
  notes: [],
  items: [
    item({
      doseId: 1,
      localTime: '08:00',
      status: 'GIVEN',
      administeredBy: { userId: 1, name: 'Sara' },
      administeredAt: '2027-01-04T13:04:00Z', // 8:04am in Toronto
    }),
    item({ doseId: 2, localTime: '12:30', medicationName: 'Calmazine', status: 'LATE', instructions: 'With food' }),
    item({ doseId: 3, localTime: '20:00', status: 'UPCOMING', assignedTo: { userId: 2, name: 'Omar' } }),
  ],
}

describe('TodayPage', () => {
  it('shows the day in order with time, status and who gave each dose', async () => {
    renderApp('/', { 'GET /api/circles/10/timeline': timeline }, { loggedInAs: sara })

    const doses = await screen.findByRole('list', { name: 'Doses' })
    const cards = within(doses).getAllByRole('listitem')
    expect(cards.map((card) => card.querySelector('.dose-card__time')?.textContent)).toEqual([
      '8:00 AM',
      '12:30 PM',
      '8:00 PM',
    ])
    expect(screen.getByText('Monday, January 4')).toBeInTheDocument()

    expect(within(cards[0]).getByText('Given by Sara at 8:04 AM')).toBeInTheDocument()
    expect(within(cards[1]).getByText('Late')).toBeInTheDocument()
    expect(within(cards[1]).getByText('With food')).toBeInTheDocument()
    expect(within(cards[2]).getByText('Assigned to Omar')).toBeInTheDocument()
    expect(within(cards[2]).getByText('Upcoming')).toBeInTheDocument()
  })

  it('moves between days using the date in the URL', async () => {
    const { fetchMock, router } = renderApp('/', { 'GET /api/circles/10/timeline': timeline }, { loggedInAs: sara })

    await userEvent.click(await screen.findByRole('button', { name: 'Next day →' }))

    expect(router.state.location.search).toBe('?date=2027-01-05')
    const timelineUrls = fetchMock.mock.calls.map(([input]) => String(input)).filter((u) => u.includes('timeline'))
    expect(timelineUrls).toContain('/api/circles/10/timeline?date=2027-01-05')
    expect(await screen.findByRole('button', { name: 'Today' })).toBeInTheDocument()
  })

  it('points admins to the medication manager when a day is empty', async () => {
    renderApp('/', { 'GET /api/circles/10/timeline': { ...timeline, items: [] } }, { loggedInAs: sara })

    expect(await screen.findByText('No doses scheduled for this day.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Add a medication and its schedule' })).toHaveAttribute(
      'href',
      '/medications',
    )
  })

  it('does not offer viewers a link to add medications', async () => {
    renderApp('/', { 'GET /api/circles/10/timeline': { ...timeline, items: [] } }, {
      loggedInAs: sara,
      circles: [circle({ myRole: 'VIEWER' })],
    })

    expect(await screen.findByText('No doses scheduled for this day.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Add a medication/ })).not.toBeInTheDocument()
  })

  describe('giving and skipping', () => {
    const dueDose = item({ doseId: 42, status: 'DUE' })
    const dueTimeline: Timeline = { ...timeline, items: [dueDose] }

    it('marks a dose as given, sending a fresh Idempotency-Key', async () => {
      const { fetchMock } = renderApp(
        '/',
        {
          'GET /api/circles/10/timeline': dueTimeline,
          'POST /api/doses/42/administer': { doseId: 42, status: 'GIVEN' },
        },
        { loggedInAs: sara },
      )

      await userEvent.click(await screen.findByRole('button', { name: 'Mark as given' }))

      const call = fetchMock.mock.calls.find(([input]) => String(input) === '/api/doses/42/administer')!
      const headers = call[1]?.headers as Record<string, string>
      expect(headers['Idempotency-Key']).toMatch(/^[0-9a-f-]{36}$/)
    })

    it('shows who already gave it when someone else got there first', async () => {
      renderApp(
        '/',
        {
          'GET /api/circles/10/timeline': dueTimeline,
          'POST /api/doses/42/administer': () => ({
            status: 409,
            body: { detail: 'Already given by Omar at 8:04 AM', administeredBy: { userId: 2, name: 'Omar' } },
          }),
        },
        { loggedInAs: sara },
      )

      await userEvent.click(await screen.findByRole('button', { name: 'Mark as given' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Already given by Omar at 8:04 AM')
    })

    it('skips a dose with a chosen reason', async () => {
      const { fetchMock } = renderApp(
        '/',
        {
          'GET /api/circles/10/timeline': dueTimeline,
          'POST /api/doses/42/skip': { doseId: 42, status: 'SKIPPED' },
        },
        { loggedInAs: sara },
      )

      await userEvent.click(await screen.findByRole('button', { name: 'Skip this dose…' }))
      await userEvent.click(screen.getByRole('radio', { name: 'Other' }))
      await userEvent.type(screen.getByLabelText('Other reason'), 'Vomiting')
      await userEvent.click(screen.getByRole('button', { name: 'Skip dose' }))

      expect(callsTo(fetchMock, 'POST', '/api/doses/42/skip')).toEqual([{ reason: 'Vomiting' }])
    })

    it('offers only Skip for a dose that is not due yet', async () => {
      renderApp('/', { 'GET /api/circles/10/timeline': { ...timeline, items: [item({ status: 'UPCOMING' })] } }, {
        loggedInAs: sara,
      })

      expect(await screen.findByRole('button', { name: 'Skip this dose…' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Mark as given' })).not.toBeInTheDocument()
    })

    it('shows viewers no buttons, and shows why a dose was skipped', async () => {
      const skipped = item({
        status: 'SKIPPED',
        administeredBy: { userId: 2, name: 'Omar' },
        administeredAt: '2027-01-04T13:10:00Z',
        skipReason: 'Refused',
      })
      renderApp('/', { 'GET /api/circles/10/timeline': { ...timeline, items: [dueDose, skipped] } }, {
        loggedInAs: sara,
        circles: [circle({ myRole: 'VIEWER' })],
      })

      expect(await screen.findByText(/Skipped by Omar at 8:10 AM/)).toHaveTextContent('Refused')
      expect(screen.queryByRole('button', { name: 'Mark as given' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: /Skip/ })).not.toBeInTheDocument()
    })
  })

  it('lists the missed-dose texts sent for a late dose', async () => {
    const late = item({
      status: 'LATE',
      alerts: [
        { step: 1, notified: { userId: 2, name: 'Omar' }, outcome: 'SENT', at: '2027-01-04T13:15:00Z' },
        { step: 2, notified: { userId: 3, name: 'Priya' }, outcome: 'NO_PHONE', at: '2027-01-04T13:30:00Z' },
      ],
    })
    renderApp('/', { 'GET /api/circles/10/timeline': { ...timeline, items: [late] } }, { loggedInAs: sara })

    const alerts = await screen.findByRole('list', { name: 'Missed-dose alerts' })
    expect(alerts).toHaveTextContent('Text sent to Omar at 8:15 AM')
    expect(alerts).toHaveTextContent("Couldn't text Priya at 8:30 AM: no mobile number")
  })

  it('shows the day\'s notes and lets a caregiver add one', async () => {
    const withNote: Timeline = {
      ...timeline,
      items: [],
      notes: [{ id: 1, author: { userId: 2, name: 'Omar' }, body: 'Ate less today', createdAt: '2027-01-04T14:30:00Z' }],
    }
    const { fetchMock } = renderApp(
      '/',
      {
        'GET /api/circles/10/timeline': withNote,
        'POST /api/circles/10/notes': () => ({ status: 201, body: { id: 2 } }),
      },
      { loggedInAs: sara },
    )

    const notes = await screen.findByRole('list', { name: 'Notes' })
    expect(notes).toHaveTextContent('Omar · 9:30 AM')
    expect(notes).toHaveTextContent('Ate less today')

    await userEvent.type(screen.getByLabelText('Add a note for the next caregiver'), 'Took a nap after lunch')
    await userEvent.click(screen.getByRole('button', { name: 'Add note' }))

    expect(callsTo(fetchMock, 'POST', '/api/circles/10/notes')).toEqual([{ body: 'Took a nap after lunch' }])
  })

  it('does not let viewers write notes', async () => {
    renderApp('/', { 'GET /api/circles/10/timeline': { ...timeline, items: [] } }, {
      loggedInAs: sara,
      circles: [circle({ myRole: 'VIEWER' })],
    })

    expect(await screen.findByText('No notes for this day.')).toBeInTheDocument()
    expect(screen.queryByLabelText('Add a note for the next caregiver')).not.toBeInTheDocument()
  })
})
