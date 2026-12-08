import { keycloak } from '../auth/keycloak';

/** A token that expires within this many seconds is refreshed before the request is sent. */
const MIN_VALIDITY_SECONDS = 30;

/** The session ended: the token could not be refreshed, so the user has to sign in again. */
export class SessionLostError extends Error {
  constructor() {
    super('The session has ended.');
  }
}

let onSessionLost: (() => void) | null = null;

/** The session provider registers here to send the user back to the sign-in page. */
export function setSessionLostHandler(handler: (() => void) | null) {
  onSessionLost = handler;
}

/**
 * The Authorization header with the user's Keycloak access token, refreshed first if it is about to
 * expire; none without a session. Throws SessionLostError when the refresh fails.
 */
export async function authorizationHeader(): Promise<Record<string, string>> {
  if (!keycloak.authenticated) return {};
  try {
    await keycloak.updateToken(MIN_VALIDITY_SECONDS);
  } catch {
    keycloak.clearToken();
    onSessionLost?.();
    throw new SessionLostError();
  }
  return keycloak.token ? { Authorization: `Bearer ${keycloak.token}` } : {};
}
