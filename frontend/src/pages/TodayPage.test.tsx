import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { Timeline, TimelineItem } from '../api/types'
import { circle, renderApp, sara } from '../test/renderApp'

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
    ...overrides,
  }
}

const timeline: Timeline = {
  date: '2027-01-04',
  timezone: 'America/Toronto',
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
})
