import { Link, NavLink, Outlet, useNavigate } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { useCircles } from '../circle/CircleContext'
import { LiveUpdates } from '../live/LiveUpdates'
import { ApiStatus } from './ApiStatus'

/** The screens from the UI design (spec section 8), in the order caregivers use them. */
const NAV_ITEMS = [
  { to: '/', label: 'Today' },
  { to: '/medications', label: 'Medications' },
  { to: '/caregivers', label: 'Caregivers' },
  { to: '/history', label: 'History' },
  { to: '/report', label: 'Report' },
  { to: '/settings', label: 'Settings' },
]

/**
 * Shared page frame: header, the current page, and a footer.
 * <Outlet /> is where React Router renders the page that matches the URL.
 * The navigation only appears once you're logged in and in a circle.
 */
export function Layout() {
  const { status, user, logOut } = useAuth()
  const { circles, current, selectCircle } = useCircles()
  const navigate = useNavigate()

  async function handleLogOut() {
    await logOut()
    navigate('/login')
  }

  return (
    <div className="app">
      <header className="app-header">
        <div className="app-header__inner">
          <div className="app-header__top">
            <Link to="/" className="brand">
              CareCircle
            </Link>
            {status === 'authenticated' && user && (
              <div className="account">
                <span className="muted">{user.name}</span>
                <button className="button button--quiet" onClick={handleLogOut}>
                  Log out
                </button>
              </div>
            )}
          </div>

          {status === 'authenticated' && current && (
            <div className="circle-picker">
              {circles.length > 1 ? (
                <>
                  <label htmlFor="circle-picker">Caring for</label>
                  <select
                    id="circle-picker"
                    value={current.id}
                    onChange={(e) => selectCircle(Number(e.target.value))}
                  >
                    {circles.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.recipientName}
                      </option>
                    ))}
                  </select>
                </>
              ) : (
                <p>
                  Caring for <strong>{current.recipientName}</strong>
                </p>
              )}
              <Link to="/circles/new" className="muted">
                New circle
              </Link>
              {/* key: a different circle or user gets a brand new connection */}
              {user && <LiveUpdates key={`${current.id}-${user.id}`} circleId={current.id} myUserId={user.id} />}
            </div>
          )}

          {status === 'authenticated' && current && (
            <nav aria-label="Main">
              <ul className="nav-list">
                {NAV_ITEMS.map((item) => (
                  <li key={item.to}>
                    {/* NavLink adds class "active" and aria-current="page" on the current route */}
                    <NavLink to={item.to} end={item.to === '/'} className="nav-link">
                      {item.label}
                    </NavLink>
                  </li>
                ))}
              </ul>
            </nav>
          )}
        </div>
      </header>

      <main className="app-main">
        <Outlet />
      </main>

      <footer className="app-footer">
        <ApiStatus />
        <p className="disclaimer">Portfolio project with fictional data. Not a medical device.</p>
      </footer>
    </div>
  )
}
