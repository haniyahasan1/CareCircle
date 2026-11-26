// Adds DOM matchers such as toBeInTheDocument() to Vitest's expect().
import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, vi } from 'vitest'
import { clearSession } from '../api/client'

afterEach(() => {
  cleanup() // unmount components rendered by the previous test
  clearSession() // forget the in-memory access token
  localStorage.clear()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})
