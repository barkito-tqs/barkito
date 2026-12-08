import type { KeycloakTokenParsed } from 'keycloak-js';

/**
 * Stands in for the keycloak-js instance in unit tests: mock the module with
 * `vi.mock('keycloak-js', ...)` returning this object from the constructor, then drive it from the
 * test.
 */
export const fakeKeycloak = {
  authenticated: false,
  token: undefined as string | undefined,
  tokenParsed: undefined as KeycloakTokenParsed | undefined,
  init: vi.fn(),
  login: vi.fn(),
  register: vi.fn(),
  logout: vi.fn(),
  updateToken: vi.fn(),
  clearToken: vi.fn(),
};

export function resetFakeKeycloak() {
  fakeKeycloak.authenticated = false;
  fakeKeycloak.token = undefined;
  fakeKeycloak.tokenParsed = undefined;
  fakeKeycloak.init.mockReset().mockResolvedValue(false);
  fakeKeycloak.login.mockReset().mockResolvedValue(undefined);
  fakeKeycloak.register.mockReset().mockResolvedValue(undefined);
  fakeKeycloak.logout.mockReset().mockResolvedValue(undefined);
  fakeKeycloak.updateToken.mockReset().mockResolvedValue(false);
  fakeKeycloak.clearToken.mockReset();
}

/** The mock factory for `vi.mock('keycloak-js', ...)`. */
export async function keycloakJsMock() {
  const { fakeKeycloak: fake } = await import('./fakeKeycloak');
  return {
    default: function Keycloak() {
      return fake;
    },
  };
}

export function signInFake(claims: KeycloakTokenParsed, token = 'access-token') {
  fakeKeycloak.authenticated = true;
  fakeKeycloak.token = token;
  fakeKeycloak.tokenParsed = claims;
  fakeKeycloak.init.mockResolvedValue(true);
}
