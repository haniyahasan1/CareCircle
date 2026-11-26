import { describe, expect, it, vi } from 'vitest'
import { authResponse, callsTo, fakeApi, sara } from '../test/renderApp'
import { ApiError, apiFetch, saveSession, setSessionExpiredHandler, storedRefreshToken } from './client'

describe('apiFetch', () => {
  it('sends the access token as a Bearer header', async () => {
    const fetchMock = fakeApi({ 'GET /api/me': sara })
    saveSession({ ...authResponse(sara), accessToken: 'token-123' })

    await apiFetch('/api/me')

    const headers = fetchMock.mock.calls[0][1]?.headers as Record<string, string>
    expect(headers.Authorization).toBe('Bearer token-123')
  })

  it('refreshes an expired access token and retries the request once', async () => {
    let meCalls = 0
    const fetchMock = fakeApi({
      // First call: token expired (401). Second call, after refresh: OK.
      'GET /api/me': () => (++meCalls === 1 ? { status: 401 } : { body: sara }),
      'POST /api/auth/refresh': authResponse(sara),
    })
    saveSession({ ...authResponse(sara), refreshToken: 'old-refresh' })

    const me = await apiFetch('/api/me')

    expect(me).toEqual(sara)
    expect(callsTo(fetchMock, 'POST', '/api/auth/refresh')).toEqual([{ refreshToken: 'old-refresh' }])
    expect(storedRefreshToken()).toBe('new-refresh-token') // rotated
  })

  it('shares one refresh call between requests that fail at the same time', async () => {
    const expired = new Set<string>()
    const fetchMock = fakeApi({
      'GET /api/a': () => (expired.has('a') ? { body: 'a' } : (expired.add('a'), { status: 401 })),
      'GET /api/b': () => (expired.has('b') ? { body: 'b' } : (expired.add('b'), { status: 401 })),
      'POST /api/auth/refresh': authResponse(sara),
    })
    saveSession(authResponse(sara))

    await Promise.all([apiFetch('/api/a'), apiFetch('/api/b')])

    expect(callsTo(fetchMock, 'POST', '/api/auth/refresh')).toHaveLength(1)
  })

  it('ends the session when the refresh token is no longer valid', async () => {
    fakeApi({
      'GET /api/me': () => ({ status: 401 }),
      'POST /api/auth/refresh': () => ({ status: 401, body: { detail: 'Session expired' } }),
    })
    saveSession(authResponse(sara))
    const onExpired = vi.fn()
    setSessionExpiredHandler(onExpired)

    await expect(apiFetch('/api/me')).rejects.toBeInstanceOf(ApiError)

    expect(onExpired).toHaveBeenCalled()
    expect(storedRefreshToken()).toBeNull()
    setSessionExpiredHandler(null)
  })

  it('turns problem-details responses into ApiError with field errors', async () => {
    fakeApi({
      'POST /api/auth/register': () => ({
        status: 400,
        body: { detail: 'Some fields are invalid', errors: { email: 'must be a well-formed email address' } },
      }),
    })

    const error = (await apiFetch('/api/auth/register', { method: 'POST', body: {}, auth: false }).catch(
      (e: unknown) => e,
    )) as ApiError

    expect(error).toBeInstanceOf(ApiError)
    expect(error.status).toBe(400)
    expect(error.message).toBe('Some fields are invalid')
    expect(error.fieldErrors).toEqual({ email: 'must be a well-formed email address' })
  })
})
