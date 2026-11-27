import react from '@vitejs/plugin-react'
import { configDefaults, defineConfig } from 'vitest/config'

// Where the dev server forwards API calls. Normally the backend on :8080; the end-to-end tests
// can point it elsewhere (API_URL=http://localhost:8081 npm run dev).
const apiUrl = process.env.API_URL ?? 'http://localhost:8080'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // In development the React app runs on :5173 and the API on :8080.
    // The proxy forwards API calls to the backend, so the browser only ever talks to
    // one origin and we don't need CORS settings for local development.
    proxy: {
      '/api': apiUrl,
      '/actuator': apiUrl,
      // Live updates: ws: true forwards the WebSocket upgrade too.
      '/ws': { target: apiUrl.replace(/^http/, 'ws'), ws: true },
    },
  },
  test: {
    environment: 'jsdom', // a simulated browser DOM for component tests
    setupFiles: ['./src/test/setup.ts'],
    exclude: [...configDefaults.exclude, 'e2e/**'], // Playwright runs those, not Vitest
  },
})
