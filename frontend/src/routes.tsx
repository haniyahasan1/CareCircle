import type { RouteObject } from 'react-router'
import { RequireAuth, RequireCircle } from './auth/guards'
import { Layout } from './components/Layout'
import { AcceptInvitePage } from './pages/AcceptInvitePage'
import { CaregiversPage } from './pages/CaregiversPage'
import { CreateCirclePage } from './pages/CreateCirclePage'
import { LoginPage } from './pages/LoginPage'
import { MedicationsPage } from './pages/MedicationsPage'
import { NotFoundPage } from './pages/NotFoundPage'
import { PlaceholderPage } from './pages/PlaceholderPage'
import { SignUpPage } from './pages/SignUpPage'
import { TodayPage } from './pages/TodayPage'

/**
 * All routes of the app. Kept as plain data (not tied to a browser router) so tests can
 * render them with an in-memory router at any URL.
 *
 * Nesting = guards: a page inside RequireAuth only renders when logged in; inside
 * RequireCircle it also needs a current circle.
 */
export const routes: RouteObject[] = [
  {
    path: '/',
    element: <Layout />,
    children: [
      // Public pages
      { path: 'login', element: <LoginPage /> },
      { path: 'signup', element: <SignUpPage /> },
      { path: 'invites/:token', element: <AcceptInvitePage /> },

      {
        element: <RequireAuth />,
        children: [
          { path: 'circles/new', element: <CreateCirclePage /> },
          {
            element: <RequireCircle />,
            children: [
              { index: true, element: <TodayPage /> },
              { path: 'medications', element: <MedicationsPage /> },
              { path: 'caregivers', element: <CaregiversPage /> },
              {
                path: 'history',
                element: <PlaceholderPage title="History" description="Every dose, with filters." milestone={7} />,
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
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
