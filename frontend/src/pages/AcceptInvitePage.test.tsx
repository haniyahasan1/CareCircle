import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { InvitePreview } from '../api/types'
import { callsTo, circle, renderApp, sara } from '../test/renderApp'

const invite: InvitePreview = {
  recipientName: 'Grandma Rose',
  invitedByName: 'Omar',
  email: 'sara@example.com',
  role: 'CAREGIVER',
  expiresAt: '2030-01-04T12:00:00Z',
  status: 'PENDING',
}

describe('AcceptInvitePage', () => {
  it('asks a logged-out visitor to sign up with the invited email', async () => {
    renderApp('/invites/tok123', { 'GET /api/invites/tok123': invite })

    expect(await screen.findByRole('heading', { name: "Join Grandma Rose's care circle" })).toBeInTheDocument()
    const signUp = screen.getByRole('link', { name: 'Create account' })
    expect(signUp).toHaveAttribute('href', '/signup?next=%2Finvites%2Ftok123&email=sara%40example.com')
  })

  it('lets the invited user join with one click', async () => {
    const { fetchMock, router } = renderApp(
      '/invites/tok123',
      {
        'GET /api/invites/tok123': invite,
        'GET /api/circles': [],
        'POST /api/invites/tok123/accept': circle({ myRole: 'CAREGIVER' }),
      },
      { loggedInAs: sara },
    )

    await userEvent.click(await screen.findByRole('button', { name: "Join Grandma Rose's circle" }))

    await screen.findByRole('heading', { name: /Today|Create a care circle/ })
    expect(callsTo(fetchMock, 'POST', '/api/invites/tok123/accept')).toHaveLength(1)
    expect(router.state.location.pathname).not.toBe('/invites/tok123')
  })

  it('explains when the logged-in email does not match the invite', async () => {
    renderApp('/invites/tok123', { 'GET /api/invites/tok123': invite }, {
      loggedInAs: { ...sara, email: 'someone.else@example.com' },
    })

    expect(await screen.findByText(/but this invite is for sara@example.com/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: "Join Grandma Rose's circle" })).toBeDisabled()
  })

  it('explains an expired invite', async () => {
    renderApp('/invites/tok123', { 'GET /api/invites/tok123': { ...invite, status: 'EXPIRED' } })

    expect(await screen.findByText(/This invite expired/)).toBeInTheDocument()
  })
})
