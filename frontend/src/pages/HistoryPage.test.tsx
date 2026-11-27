import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { HistoryItem, HistoryPage } from '../api/types'
import { renderApp, sara } from '../test/renderApp'

function row(overrides: Partial<HistoryItem>): HistoryItem {
  return {
    doseId: 1, dueAt: '2027-01-05T13:00:00Z', localDate: '2027-01-05', localTime: '08:00', medicationId: 7,
    medicationName: 'Fictionalol', dosage: '10 mg', status: 'GIVEN', administeredBy: { userId: 2, name: 'Omar' },
    administeredAt: '2027-01-05T13:40:00Z', minutesLate: 40, skipReason: null, ...overrides,
  }
}

function page(overrides: Partial<HistoryPage> = {}): HistoryPage {
  return {
    from: '2026-12-07', to: '2027-01-05', page: 0, size: 25, totalItems: 30, totalPages: 2,
    items: [row({}), row({ doseId: 2, status: 'SKIPPED', minutesLate: null, skipReason: 'Refused',
      administeredAt: '2027-01-05T13:05:00Z' })],
    ...overrides,
  }
}

function historyUrls(fetchMock: ReturnType<typeof renderApp>['fetchMock']) {
  return fetchMock.mock.calls.map(([input]) => String(input)).filter((url) => url.includes('/history'))
}

const api = {
  'GET /api/circles/10/history': page(),
  'GET /api/circles/10/medications': [],
  'GET /api/circles/10/members': [],
}

describe('HistoryPage', () => {
  it('shows each dose with who handled it, how late, and why it was skipped', async () => {
    renderApp('/history', api, { loggedInAs: sara })

    const rows = within(await screen.findByRole('table')).getAllByRole('row').slice(1) // skip the header
    expect(rows[0]).toHaveTextContent('Omar at 8:40 AM (40 min late)')
    expect(rows[1]).toHaveTextContent('Skipped')
    expect(rows[1]).toHaveTextContent('Omar at 8:05 AM: Refused')
    expect(screen.getByText('Page 1 of 2 · 30 doses')).toBeInTheDocument()
  })

  it('sends the chosen filters to the API and starts again at page 1', async () => {
    const { fetchMock } = renderApp('/history?page=1', api, { loggedInAs: sara })

    await userEvent.selectOptions(await screen.findByLabelText('Status'), 'MISSED')

    expect(historyUrls(fetchMock).at(-1)).toBe('/api/circles/10/history?status=MISSED&page=0&size=25')
  })

  it('moves to older pages', async () => {
    const { fetchMock } = renderApp('/history', api, { loggedInAs: sara })

    await userEvent.click(await screen.findByRole('button', { name: 'Older →' }))

    expect(historyUrls(fetchMock).at(-1)).toBe('/api/circles/10/history?page=1&size=25')
  })
})
