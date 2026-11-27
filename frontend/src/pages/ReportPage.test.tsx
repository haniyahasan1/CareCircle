import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Report } from '../api/types'
import { renderApp, sara } from '../test/renderApp'

const report: Report = {
  recipientName: 'Grandma Rose',
  timezone: 'America/Toronto',
  from: '2027-01-01',
  to: '2027-01-30',
  generatedAt: '2027-01-30T15:00:00Z',
  lateAfterMinutes: 15,
  medications: [
    { medicationId: 7, name: 'Fictionalol', dosage: '10 mg', scheduled: 60, givenOnTime: 50, givenLate: 5,
      skipped: 2, missed: 3, pending: 0, adherencePercent: 92 },
  ],
  totals: { medicationId: null, name: 'All medications', dosage: null, scheduled: 60, givenOnTime: 50, givenLate: 5,
    skipped: 2, missed: 3, pending: 0, adherencePercent: 92 },
}

describe('ReportPage', () => {
  it('shows the adherence table and prints it', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {})
    renderApp('/report', { 'GET /api/circles/10/report': report }, { loggedInAs: sara })

    const sheet = await screen.findByRole('article', { name: 'Adherence report' })
    expect(within(sheet).getByRole('heading', { name: 'Medication adherence: Grandma Rose' })).toBeInTheDocument()
    expect(within(sheet).getByText(/within 15 minutes/)).toBeInTheDocument()
    const [, fictionalol, totals] = within(sheet).getAllByRole('row')
    const cells = within(fictionalol).getAllByRole('cell').map((cell) => cell.textContent)
    expect(cells).toEqual(['60', '50', '5', '2', '3', '92%']) // scheduled, on time, late, skipped, missed, given
    expect(totals).toHaveTextContent('All medications')

    await userEvent.click(screen.getByRole('button', { name: 'Print' }))
    expect(print).toHaveBeenCalled()
  })
})
