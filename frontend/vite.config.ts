import { defineConfig } from 'vite';
import { configDefaults } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // The Spring Boot backend runs on 8080; /api calls, and the WebSocket of the alerts, are proxied to it.
    proxy: { '/api': { target: 'http://localhost:8080', ws: true } },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['src/test/setup.ts'],
    // The Playwright tests (e2e/) run against the whole system: npm run test:e2e
    exclude: [...configDefaults.exclude, 'e2e/**'],
  },
});
