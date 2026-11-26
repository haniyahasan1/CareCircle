import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { renderApp, sara } from './test/renderApp'

describe('routing and guards', () => {
  it('sends logged-out visitors to the login page', async () => {
    const { router } = renderApp('/caregivers')

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument()
    expect(router.state.location.search).toBe('?next=%2Fcaregivers') // comes back here after login
  })

  it('shows the Today screen and navigation once logged in', async () => {
    renderApp('/', {}, { loggedInAs: sara })

    expect(await screen.findByRole('heading', { level: 1, name: 'Today' })).toBeInTheDocument()
    expect(screen.getByText('Grandma Rose')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Today' })).toHaveAttribute('aria-current', 'page')
  })

  it('navigates between screens with the main menu', async () => {
    renderApp('/', { 'GET /api/circles/10/members': [] , 'GET /api/circles/10/invites': [] }, { loggedInAs: sara })

    await userEvent.click(await screen.findByRole('link', { name: 'Medications' }))

    expect(screen.getByRole('heading', { level: 1, name: 'Medications' })).toBeInTheDocument()
  })

  it('asks users without a circle to create one', async () => {
    renderApp('/', {}, { loggedInAs: sara, circles: [] })

    expect(await screen.findByRole('heading', { name: 'Create a care circle' })).toBeInTheDocument()
  })

  it('shows a not-found page for unknown URLs', async () => {
    renderApp('/no-such-page')

    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  })
})

describe('API status indicator', () => {
  it('says connected when the backend reports UP', async () => {
    renderApp('/login')

    expect(await screen.findByText('Connected to the CareCircle API')).toBeInTheDocument()
  })

  it('says unreachable when the backend is not running', async () => {
    renderApp('/login', { 'GET /actuator/health': () => ({ status: 502, body: 'Bad gateway' }) })

    expect(await screen.findByText(/Cannot reach|something is wrong/)).toBeInTheDocument()
  })
})
