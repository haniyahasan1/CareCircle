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
})
