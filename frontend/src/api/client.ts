import type { AuthResponse } from './types'

/**
 * The one place the frontend talks to the API.
 *
 * Token handling:
 * - The access token (valid 15 minutes) is kept only in memory, in this module.
 * - The refresh token (valid 14 days) is kept in localStorage, so reloading the page or
 *   opening a new tab doesn't log you out.
 * - When a request comes back 401 (access token expired), we use the refresh token to get a
 *   new pair and retry the request once. The user never notices.
 *
 * Trade-off worth knowing for interviews: localStorage can be read by any JavaScript on the
 * page, so a cross-site-scripting bug could steal the refresh token. An httpOnly cookie is
 * safer but needs CSRF protection. React escapes output by default, which makes XSS less
 * likely, and we keep the simpler approach for now.
 */

const REFRESH_TOKEN_KEY = 'carecircle.refreshToken'

let accessToken: string | null = null
let accessTokenExpiresAt = 0 // epoch milliseconds
let refreshInFlight: Promise<AuthResponse | null> | null = null
let onSessionExpired: (() => void) | null = null

/** A failed API call. `detail` is the server's message; `fieldErrors` maps field names to messages. */
export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

export function saveSession(auth: AuthResponse) {
  accessToken = auth.accessToken
  accessTokenExpiresAt = Date.parse(auth.accessTokenExpiresAt)
  localStorage.setItem(REFRESH_TOKEN_KEY, auth.refreshToken)
}

export function clearSession() {
  accessToken = null
  accessTokenExpiresAt = 0
  localStorage.removeItem(REFRESH_TOKEN_KEY)
}

export function storedRefreshToken(): string | null {
  return localStorage.getItem(REFRESH_TOKEN_KEY)
}

/**
 * An access token that is valid for at least another minute, refreshing first if needed.
 * Used by the live-updates WebSocket, which sends the token once when it connects (so it
 * can't rely on the "retry after 401" logic in apiFetch).
 */
export async function freshAccessToken(): Promise<string | null> {
  if (!accessToken || accessTokenExpiresAt - Date.now() < 60_000) {
    await refreshSession()
  }
  return accessToken
}

/** The AuthProvider registers here to find out when the session can't be refreshed any more. */
export function setSessionExpiredHandler(handler: (() => void) | null) {
  onSessionExpired = handler
}

/**
 * Swaps the stored refresh token for a new access + refresh token pair.
 * If several requests fail with 401 at the same moment, they all wait for the same refresh
 * call instead of each sending their own (which would fail, since each refresh token is single use).
 */
export function refreshSession(): Promise<AuthResponse | null> {
  if (!refreshInFlight) {
    refreshInFlight = doRefresh().finally(() => {
      refreshInFlight = null
    })
  }
  return refreshInFlight
}

async function doRefresh(): Promise<AuthResponse | null> {
  const token = storedRefreshToken()
  if (!token) return null

  const response = await send('/api/auth/refresh', 'POST', { refreshToken: token }, null)
  if (response.ok) {
    const auth = (await response.json()) as AuthResponse
    saveSession(auth)
    return auth
  }
  // Another browser tab may have refreshed at the same time and stored a newer token.
  const latest = storedRefreshToken()
  if (latest && latest !== token) return doRefresh()

  clearSession()
  return null
}

type RequestOptions = {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  /** false for login/register: a 401 there means "wrong password", not "token expired". */
  auth?: boolean
  /** Extra request headers, e.g. { 'Idempotency-Key': '...' }. */
  headers?: Record<string, string>
}

export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, auth = true, headers = {} } = options

  if (auth && !accessToken && storedRefreshToken()) {
    await refreshSession() // e.g. right after a page reload
  }

  let response = await send(path, method, body, auth ? accessToken : null, headers)

  if (auth && response.status === 401 && storedRefreshToken()) {
    const refreshed = await refreshSession()
    if (refreshed) {
      response = await send(path, method, body, accessToken, headers)
    }
  }
  if (auth && response.status === 401) {
    clearSession()
    onSessionExpired?.()
  }

  return parseResponse<T>(response)
}

function send(path: string, method: string, body: unknown, token: string | null, extraHeaders = {}) {
  const headers: Record<string, string> = { ...extraHeaders }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (token) headers['Authorization'] = `Bearer ${token}`

  return fetch(path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  })
}

async function parseResponse<T>(response: Response): Promise<T> {
  if (response.status === 204) return undefined as T

  const text = await response.text()
  const data = text ? JSON.parse(text) : undefined

  if (!response.ok) {
    // The backend sends RFC 9457 "problem details": { status, title, detail, errors? }
    const message = data?.detail ?? data?.title ?? `Request failed (${response.status})`
    throw new ApiError(response.status, message, data?.errors ?? {})
  }
  return data as T
}
