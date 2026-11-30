import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { authResponse, callsTo, circle, renderApp, sara } from '../test/renderApp'

describe('LoginPage', () => {
  it('logs in and goes to the page the user originally asked for', async () => {
    const { fetchMock, router } = renderApp('/login?next=%2Fcaregivers', {
      'POST /api/auth/login': authResponse(sara),
      'GET /api/circles': [circle()],
      'GET /api/circles/10/members': [],
      'GET /api/circles/10/invites': [],
    })

    await userEvent.type(screen.getByLabelText('Email'), 'sara@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'correct-horse')
    await userEvent.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('heading', { name: 'Caregivers' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/caregivers')
    expect(callsTo(fetchMock, 'POST', '/api/auth/login')).toEqual([
      { email: 'sara@example.com', password: 'correct-horse' },
    ])
  })

  it('shows the server message when the password is wrong', async () => {
    renderApp('/login', {
      'POST /api/auth/login': () => ({ status: 401, body: { detail: 'Incorrect email or password' } }),
    })

    await userEvent.type(screen.getByLabelText('Email'), 'sara@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'wrong')
    await userEvent.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Incorrect email or password')
  })

  it('never redirects to another website after login', async () => {
    const { router } = renderApp('/login?next=https%3A%2F%2Fevil.example', {
      'POST /api/auth/login': authResponse(sara),
      'GET /api/circles': [circle()],
    })

    await userEvent.type(screen.getByLabelText('Email'), 'sara@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'correct-horse')
    await userEvent.click(screen.getByRole('button', { name: 'Log in' }))

    await screen.findByRole('heading', { name: 'Today' })
    expect(router.state.location.pathname).toBe('/')
  })

  it('offers the demo account when the server has one', async () => {
    const { fetchMock } = renderApp('/login', {
      'GET /api/demo': { enabled: true, email: 'demo@carecircle.example', password: 'demo-pass' },
      'POST /api/auth/login': authResponse(sara),
      'GET /api/circles': [circle()],
      'GET /api/circles/10/timeline': { date: '2027-01-04', timezone: 'America/Toronto', items: [], notes: [] },
    })

    await userEvent.click(await screen.findByRole('button', { name: 'Log in to the demo' }))

    expect(callsTo(fetchMock, 'POST', '/api/auth/login')).toEqual([
      { email: 'demo@carecircle.example', password: 'demo-pass' },
    ])
    await screen.findByRole('heading', { name: 'Today' })
  })

  it('shows the rate-limit message after too many attempts', async () => {
    renderApp('/login', {
      'POST /api/auth/login': () => ({
        status: 429,
        body: { detail: 'Too many incorrect passwords for this account. Please wait 15 minutes and try again.' },
      }),
    })

    await userEvent.type(await screen.findByLabelText('Email'), 'sara@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'guess')
    await userEvent.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Please wait 15 minutes')
    expect(screen.queryByRole('button', { name: 'Log in to the demo' })).not.toBeInTheDocument()
  })
})
