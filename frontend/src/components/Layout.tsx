import { NavLink, Outlet } from 'react-router'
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
 * Shared page frame: header with navigation, the current page, and a footer.
 * <Outlet /> is where React Router renders the page that matches the URL.
 */
export function Layout() {
  return (
    <div className="app">
      <header className="app-header">
        <div className="app-header__inner">
          <NavLink to="/" className="brand">
            CareCircle
          </NavLink>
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
        </div>
      </header>

      <main className="app-main">
        <Outlet />
      </main>

      <footer className="app-footer">
        <ApiStatus />
        <p className="disclaimer">
          Portfolio project with fictional data. Not a medical device.
        </p>
      </footer>
    </div>
  )
}
