import Keycloak, { type KeycloakInitOptions } from 'keycloak-js';

const DEFAULT_URL = 'http://localhost:8180/auth';

/** The Keycloak realm of Barkito; the web UI is its public client barkito-web. */
export const keycloak = new Keycloak({
  url: import.meta.env.VITE_KEYCLOAK_URL || DEFAULT_URL,
  realm: 'barkito',
  clientId: 'barkito-web',
});

/**
 * check-sso restores the session after a reload without forcing a login; the silent check runs in
 * a hidden iframe on public/silent-check-sso.html (a full redirect if the browser blocks it).
 */
export const KEYCLOAK_INIT: KeycloakInitOptions = {
  onLoad: 'check-sso',
  pkceMethod: 'S256',
  silentCheckSsoRedirectUri: `${window.location.origin}/silent-check-sso.html`,
  checkLoginIframe: false,
};

/** Where Keycloak sends the browser back to after signing in, registering or signing out. */
export function appRoot(): string {
  return `${window.location.origin}/`;
}
