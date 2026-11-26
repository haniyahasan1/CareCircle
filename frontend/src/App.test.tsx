import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { routes } from './routes'

/** Renders the real app routes at a given URL, with fetch replaced by a fake. */
function renderAppAt(url: string, fakeFetch: typeof fetch) {
  vi.stubGlobal('fetch', fakeFetch)
  // retry: false so a failing request shows its result immediately in tests
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const router = createMemoryRouter(routes, { initialEntries: [url] })
  render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

const healthyApi = vi.fn(async () => Response.json({ status: 'UP' })) as unknown as typeof fetch
const offlineApi = vi.fn(async () => {
  throw new TypeError('Failed to fetch')
}) as unknown as typeof fetch

describe('app shell', () => {
  it('shows the Today screen by default', async () => {
    renderAppAt('/', healthyApi)

    expect(screen.getByRole('heading', { level: 1, name: 'Today' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Today' })).toHaveAttribute('aria-current', 'page')
  })

  it('navigates between screens with the main menu', async () => {
    renderAppAt('/', healthyApi)

    await userEvent.click(screen.getByRole('link', { name: 'Medications' }))

    expect(screen.getByRole('heading', { level: 1, name: 'Medications' })).toBeInTheDocument()
  })

  it('shows a not-found page for unknown URLs', () => {
    renderAppAt('/no-such-page', healthyApi)

    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  })
})

describe('API status indicator', () => {
  it('says connected when the backend reports UP', async () => {
    renderAppAt('/', healthyApi)

    expect(await screen.findByText('Connected to the CareCircle API')).toBeInTheDocument()
    expect(healthyApi).toHaveBeenCalledWith('/actuator/health')
  })

  it('says unreachable when the backend is not running', async () => {
    renderAppAt('/', offlineApi)

    expect(await screen.findByText('Cannot reach the CareCircle API')).toBeInTheDocument()
  })
})
