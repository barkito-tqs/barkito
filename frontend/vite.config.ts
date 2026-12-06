/// <reference types="vitest/config" />
import { existsSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

/**
 * The dev tokens of each role (dev-tokens.env at the repository root, US-02), so the dev server
 * can call the API as the persona picked on the sign-in page until real sign-in arrives (US-01).
 */
function devTokens(): Record<string, string> {
  const file = fileURLToPath(new URL('../dev-tokens.env', import.meta.url));
  if (!existsSync(file)) return {};
  const tokens: Record<string, string> = {};
  for (const line of readFileSync(file, 'utf8').split('\n')) {
    const match = /^TOKEN_([A-Z_]+)=(\S+)$/.exec(line.trim());
    if (match && match[1] !== 'ALL') tokens[match[1]] = match[2];
  }
  return tokens;
}

/**
 * The tokens of the deployment environment (D4), minted by .github/scripts/deploy.sh. Until US-01
 * they are built into the bundle, so anyone who opens the deployed web UI can act as every role.
 */
function demoTokens(): Record<string, string> {
  const json = process.env.BARKITO_DEMO_TOKENS;
  return json ? (JSON.parse(json) as Record<string, string>) : {};
}

export default defineConfig(({ command }) => ({
  plugins: [react()],
  define: {
    __DEV_TOKENS__: JSON.stringify(command === 'serve' ? devTokens() : demoTokens()),
    __DEMO_BUILD__: JSON.stringify(command === 'build' && Boolean(process.env.BARKITO_DEMO_TOKENS)),
  },
  server: {
    port: 5173,
    // The Spring Boot backend runs on 8080; /api calls, and the WebSocket of the alerts, are proxied to it.
    proxy: { '/api': { target: 'http://localhost:8080', ws: true } },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['src/test/setup.ts'],
  },
}));
