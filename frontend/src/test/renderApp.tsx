import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { vi } from 'vitest'
import type { AuthResponse, Circle, User } from '../api/types'
import { AuthProvider } from '../auth/AuthContext'
import { CircleProvider } from '../circle/CircleContext'
import { routes } from '../routes'

/**
 * A fake backend for component tests. Keys are "METHOD /path"; values are either a JSON body
 * (status 200) or a function returning { status, body }. Unknown routes return 404.
 */
type FakeResponse = { status?: number; body?: unknown }
type Handler = unknown | ((requestBody: unknown) => FakeResponse)
export type FakeRoutes = Record<string, Handler>

export function fakeApi(routes: FakeRoutes) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    const path = new URL(String(input), 'http://localhost').pathname
    const handler = routes[`${method} ${path}`]
    if (handler === undefined) {
      return Response.json({ detail: `No fake for ${method} ${path}` }, { status: 404 })
    }
    const requestBody = init?.body ? JSON.parse(String(init.body)) : undefined
    const { status = 200, body } =
      typeof handler === 'function' ? (handler as (b: unknown) => FakeResponse)(requestBody) : { body: handler }
    return status === 204 ? new Response(null, { status }) : Response.json(body ?? {}, { status })
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

/** Calls the fake received for one route, with their parsed JSON bodies. */
export function callsTo(fetchMock: ReturnType<typeof fakeApi>, method: string, path: string): unknown[] {
  return fetchMock.mock.calls
    .filter(([input, init]) => (init?.method ?? 'GET') === method && String(input) === path)
    .map(([, init]) => (init?.body ? JSON.parse(String(init.body)) : undefined))
}

export const sara: User = { id: 1, name: 'Sara', email: 'sara@example.com', phone: null }

export function circle(overrides: Partial<Circle> = {}): Circle {
  return { id: 10, recipientName: 'Grandma Rose', recipientTimezone: 'America/Toronto', myRole: 'ADMIN', ...overrides }
}

export function authResponse(user: User): AuthResponse {
  return {
    accessToken: 'access-token',
    accessTokenExpiresAt: '2030-01-01T00:00:00Z',
    refreshToken: 'new-refresh-token',
    user,
  }
}

type RenderOptions = {
  /** Start logged in: a refresh token is stored and the fake refresh endpoint accepts it. */
  loggedInAs?: User
  circles?: Circle[]
}

/** Renders the whole app (real routes, providers and pages) at `url` against a fake API. */
export function renderApp(url: string, routesForApi: FakeRoutes = {}, options: RenderOptions = {}) {
  const apiRoutes: FakeRoutes = {
    'GET /actuator/health': { status: 'UP' },
    ...routesForApi,
  }
  if (options.loggedInAs) {
    localStorage.setItem('carecircle.refreshToken', 'stored-refresh-token')
    apiRoutes['POST /api/auth/refresh'] ??= authResponse(options.loggedInAs)
    apiRoutes['GET /api/circles'] ??= options.circles ?? [circle()]
  }
  const fetchMock = fakeApi(apiRoutes)

  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const router = createMemoryRouter(routes, { initialEntries: [url] })
  render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <CircleProvider>
          <RouterProvider router={router} />
        </CircleProvider>
      </AuthProvider>
    </QueryClientProvider>,
  )
  return { fetchMock, router }
}
