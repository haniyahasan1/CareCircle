import { Navigate, Outlet, useLocation } from 'react-router'
import { useCircles } from '../circle/CircleContext'
import { useAuth } from './AuthContext'

/**
 * Route guards. They wrap groups of routes in routes.tsx and render <Outlet /> (the child page)
 * only when their condition holds.
 */

/** Logged-in users only. Others go to the login page, then come back here afterwards. */
export function RequireAuth() {
  const { status } = useAuth()
  const location = useLocation()

  if (status === 'loading') return <p className="muted">Loading…</p>
  if (status === 'anonymous') {
    const next = encodeURIComponent(location.pathname + location.search)
    return <Navigate to={`/login?next=${next}`} replace />
  }
  return <Outlet />
}

/** Pages that show a circle's data. Users with no circle yet are sent to create one. */
export function RequireCircle() {
  const { current, isLoading } = useCircles()

  if (isLoading) return <p className="muted">Loading…</p>
  if (!current) return <Navigate to="/circles/new" replace />
  return <Outlet />
}
