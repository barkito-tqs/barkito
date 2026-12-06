import { fakeKeycloak, resetFakeKeycloak } from '../test/fakeKeycloak';
import { authorizationHeader, SessionLostError, setSessionLostHandler } from './auth';

vi.mock('keycloak-js', async () => (await import('../test/fakeKeycloak')).keycloakJsMock());

const SECONDS_BEFORE_EXPIRY = 30;

describe('Keycloak token on API calls', () => {
  beforeEach(resetFakeKeycloak);
  afterEach(() => setSessionLostHandler(null));

  it('sends no token without a session', async () => {
    await expect(authorizationHeader()).resolves.toEqual({});
    expect(fakeKeycloak.updateToken).not.toHaveBeenCalled();
  });

  it('sends the access token as a bearer token, refreshed if it expires within 30 seconds', async () => {
    fakeKeycloak.authenticated = true;
    fakeKeycloak.token = 'access-1';
    fakeKeycloak.updateToken.mockImplementation(async () => {
      fakeKeycloak.token = 'access-2';
      return true;
    });

    await expect(authorizationHeader()).resolves.toEqual({ Authorization: 'Bearer access-2' });
    expect(fakeKeycloak.updateToken).toHaveBeenCalledWith(SECONDS_BEFORE_EXPIRY);
  });

  it('ends the session and tells the app when the token cannot be refreshed', async () => {
    const onLost = vi.fn();
    setSessionLostHandler(onLost);
    fakeKeycloak.authenticated = true;
    fakeKeycloak.token = 'expired';
    fakeKeycloak.updateToken.mockRejectedValue(new Error('refresh token expired'));

    await expect(authorizationHeader()).rejects.toBeInstanceOf(SessionLostError);
    expect(fakeKeycloak.clearToken).toHaveBeenCalled();
    expect(onLost).toHaveBeenCalledTimes(1);
  });
});
