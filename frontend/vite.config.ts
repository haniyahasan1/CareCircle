/// <reference types="vitest/config" />
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // In development the React app runs on :5173 and the API on :8080.
    // The proxy forwards API calls to the backend, so the browser only ever talks to
    // one origin and we don't need CORS settings for local development.
    proxy: {
      '/api': 'http://localhost:8080',
      '/actuator': 'http://localhost:8080',
      // Live updates: ws: true forwards the WebSocket upgrade too.
      '/ws': { target: 'ws://localhost:8080', ws: true },
    },
  },
  test: {
    environment: 'jsdom', // a simulated browser DOM for component tests
    setupFiles: ['./src/test/setup.ts'],
  },
})
