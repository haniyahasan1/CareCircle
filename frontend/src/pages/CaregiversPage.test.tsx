import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { Member } from '../api/types'
import { callsTo, circle, renderApp, sara } from '../test/renderApp'

const members: Member[] = [
  { userId: 1, name: 'Sara', email: 'sara@example.com', role: 'ADMIN', escalationOrder: 1 },
  { userId: 2, name: 'Omar', email: 'omar@example.com', role: 'CAREGIVER', escalationOrder: 2 },
  { userId: 3, name: 'Lena', email: 'lena@example.com', role: 'VIEWER', escalationOrder: null },
]

describe('CaregiversPage', () => {
  it('shows a viewer the members but no admin controls', async () => {
    renderApp('/caregivers', { 'GET /api/circles/10/members': members }, {
      loggedInAs: { ...sara, id: 3, name: 'Lena' },
      circles: [circle({ myRole: 'VIEWER' })],
    })

    expect(await screen.findByText('omar@example.com')).toBeInTheDocument()
    expect(screen.getAllByText('Caregiver').length).toBeGreaterThan(0)
    expect(screen.queryByRole('heading', { name: 'Invite someone' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Move .* up/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: /Role for/ })).not.toBeInTheDocument()
  })

  it('lists only admins and caregivers in the alert order', async () => {
    renderApp('/caregivers', { 'GET /api/circles/10/members': members, 'GET /api/circles/10/invites': [] }, {
      loggedInAs: sara,
    })

    const alertOrder = (await screen.findByRole('heading', { name: 'Missed-dose alert order' })).parentElement!
    const items = within(alertOrder).getAllByRole('listitem')
    expect(items.map((li) => li.querySelector('.card__title')?.textContent)).toEqual(['1. Sara', '2. Omar'])
  })

  it('lets an admin create an invite link', async () => {
    const { fetchMock } = renderApp(
      '/caregivers',
      {
        'GET /api/circles/10/members': members,
        'GET /api/circles/10/invites': [],
        'POST /api/circles/10/invites': () => ({
          status: 201,
          body: {
            id: 5,
            email: 'priya@example.com',
            role: 'VIEWER',
            expiresAt: '2030-01-04T12:00:00Z',
            inviteUrl: 'http://localhost:5173/invites/abc123',
          },
        }),
      },
      { loggedInAs: sara },
    )

    await userEvent.type(await screen.findByLabelText('Their email'), 'priya@example.com')
    await userEvent.click(screen.getByRole('radio', { name: /Viewer/ }))
    await userEvent.click(screen.getByRole('button', { name: 'Create invite link' }))

    expect(await screen.findByLabelText('Invite link')).toHaveValue('http://localhost:5173/invites/abc123')
    expect(callsTo(fetchMock, 'POST', '/api/circles/10/invites')).toEqual([
      { email: 'priya@example.com', role: 'VIEWER' },
    ])
  })

  it('sends the complete new order when an admin moves someone up', async () => {
    const { fetchMock } = renderApp(
      '/caregivers',
      {
        'GET /api/circles/10/members': members,
        'GET /api/circles/10/invites': [],
        'PUT /api/circles/10/escalation-order': members,
      },
      { loggedInAs: sara },
    )

    await userEvent.click(await screen.findByRole('button', { name: 'Move Omar up' }))

    expect(callsTo(fetchMock, 'PUT', '/api/circles/10/escalation-order')).toEqual([{ userIds: [2, 1] }])
  })
})
