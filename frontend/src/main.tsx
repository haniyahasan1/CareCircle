import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { createBrowserRouter, RouterProvider } from 'react-router'
import { ApiError } from './api/client'
import { AuthProvider } from './auth/AuthContext'
import { CircleProvider } from './circle/CircleContext'
import './index.css'
import { routes } from './routes'

// One QueryClient for the whole app: it holds the cache of server data
// (circles, members, timeline, ...) that TanStack Query hooks read from.
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      // Retry network hiccups, but not 4xx answers like 403: retrying won't change those.
      retry: (failureCount, error) => !(error instanceof ApiError && error.status < 500) && failureCount < 2,
    },
  },
})

// The browser router keeps the URL in the address bar in sync with the page shown.
const router = createBrowserRouter(routes)

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <CircleProvider>
          <RouterProvider router={router} />
        </CircleProvider>
      </AuthProvider>
    </QueryClientProvider>
  </StrictMode>,
)
