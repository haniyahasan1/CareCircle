// Adds DOM matchers such as toBeInTheDocument() to Vitest's expect().
import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, vi } from 'vitest'
import { clearSession } from '../api/client'
import { FakeStompClient } from './fakeStomp'

// No real WebSocket connections in component tests: every test gets the fake STOMP client.
vi.mock('@stomp/stompjs', async () => ({ Client: (await import('./fakeStomp')).FakeStompClient }))

afterEach(() => {
  cleanup() // unmount components rendered by the previous test
  clearSession() // forget the in-memory access token
  localStorage.clear()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  FakeStompClient.instances = []
})
