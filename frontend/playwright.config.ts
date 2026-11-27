import { defineConfig } from '@playwright/test'

/**
 * End-to-end tests: a real browser clicking through the real app, against a running backend.
 *
 * Start everything first (docker compose, the backend, `npm run dev`), then:
 *   npm run e2e
 * E2E_BASE_URL points the tests at another frontend (default http://localhost:5173).
 */
export default defineConfig({
  testDir: './e2e',
  outputDir: './e2e-results',
  timeout: 30_000,
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:5173',
    // Locally, use the installed Google Chrome (no browser download). CI installs Chromium.
    channel: process.env.CI ? undefined : 'chrome',
    trace: 'retain-on-failure',
  },
})
