import { useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import {
  apiFetch,
  clearSession,
  refreshSession,
  saveSession,
  setSessionExpiredHandler,
  storedRefreshToken,
} from '../api/client'
import type { AuthResponse, User } from '../api/types'

/**
 * Who is logged in, shared with every component through React context.
 *
 * status:
 *  - 'loading'       we have a stored refresh token and are checking it (just after page load)
 *  - 'authenticated' user is set
 *  - 'anonymous'     nobody is logged in
 */
type AuthStatus = 'loading' | 'authenticated' | 'anonymous'

type SignUpInput = { name: string; email: string; password: string; phone?: string }

type AuthContextValue = {
  status: AuthStatus
  user: User | null
  logIn: (email: string, password: string) => Promise<void>
  signUp: (input: SignUpInput) => Promise<void>
  logOut: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [user, setUser] = useState<User | null>(null)
  const [status, setStatus] = useState<AuthStatus>(() => (storedRefreshToken() ? 'loading' : 'anonymous'))

  const startSession = useCallback((auth: AuthResponse) => {
    saveSession(auth)
    setUser(auth.user)
    setStatus('authenticated')
  }, [])

  const endSession = useCallback(() => {
    clearSession()
    queryClient.clear() // forget the previous user's cached data
    setUser(null)
    setStatus('anonymous')
  }, [queryClient])

  // On page load: if a refresh token is stored, exchange it for a session.
  useEffect(() => {
    if (!storedRefreshToken()) return
    refreshSession().then((auth) => {
      if (auth) {
        setUser(auth.user)
        setStatus('authenticated')
      } else {
        setStatus('anonymous')
      }
    })
  }, [])

  // If any API call finds the session can't be refreshed, show the login page.
  useEffect(() => {
    setSessionExpiredHandler(endSession)
    return () => setSessionExpiredHandler(null)
  }, [endSession])

  const value = useMemo<AuthContextValue>(
    () => ({
      status,
      user,
      logIn: async (email, password) => {
        const auth = await apiFetch<AuthResponse>('/api/auth/login', {
          method: 'POST',
          body: { email, password },
          auth: false,
        })
        startSession(auth)
      },
      signUp: async (input) => {
        const auth = await apiFetch<AuthResponse>('/api/auth/register', {
          method: 'POST',
          // Send no phone at all rather than "" (which would fail the format check).
          body: { ...input, phone: input.phone?.trim() || undefined },
          auth: false,
        })
        startSession(auth)
      },
      logOut: async () => {
        const refreshToken = storedRefreshToken()
        endSession()
        if (refreshToken) {
          // Revoke it on the server too. Ignore failures: we're logged out locally either way.
          await apiFetch('/api/auth/logout', { method: 'POST', body: { refreshToken }, auth: false }).catch(
            () => {},
          )
        }
      },
    }),
    [status, user, startSession, endSession],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// The hook lives next to its provider on purpose (standard React context pattern).
// oxlint-disable-next-line react/only-export-components
export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth must be used inside <AuthProvider>')
  return value
}
