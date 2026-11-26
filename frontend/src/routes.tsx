import type { RouteObject } from 'react-router'
import { Layout } from './components/Layout'
import { NotFoundPage } from './pages/NotFoundPage'
import { PlaceholderPage } from './pages/PlaceholderPage'

/**
 * All routes of the app. Kept as plain data (not tied to a browser router) so tests can
 * render them with an in-memory router at any URL.
 */
export const routes: RouteObject[] = [
  {
    path: '/',
    element: <Layout />,
    children: [
      {
        index: true,
        element: (
          <PlaceholderPage
            title="Today"
            description="Today's doses in order, with who gave each one and when."
            milestone={3}
          />
        ),
      },
      {
        path: 'medications',
        element: (
          <PlaceholderPage
            title="Medications"
            description="Each medication with its pill count and predicted refill date."
            milestone={3}
          />
        ),
      },
      {
        path: 'caregivers',
        element: (
          <PlaceholderPage
            title="Caregivers"
            description="Members of the care circle, their roles and escalation order."
            milestone={2}
          />
        ),
      },
      {
        path: 'history',
        element: (
          <PlaceholderPage title="History" description="Every dose, with filters." milestone={7} />
        ),
      },
      {
        path: 'report',
        element: (
          <PlaceholderPage
            title="Report"
            description="A printable adherence summary for doctor's appointments."
            milestone={7}
          />
        ),
      },
      {
        path: 'settings',
        element: (
          <PlaceholderPage
            title="Settings"
            description="Escalation timing and notification preferences."
            milestone={6}
          />
        ),
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
