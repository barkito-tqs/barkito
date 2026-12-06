import { fakeKeycloak, resetFakeKeycloak } from '../test/fakeKeycloak';
import { ApiError, http } from './http';

vi.mock('keycloak-js', async () => (await import('../test/fakeKeycloak')).keycloakJsMock());

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('REST client', () => {
  beforeEach(resetFakeKeycloak);
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('sends JSON under /api/v1 and returns the body', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(201, { id: 'd1' }));
    vi.stubGlobal('fetch', fetchMock);

    await expect(http.post('/docks', { name: 'Fish Market' })).resolves.toEqual({ id: 'd1' });
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/docks', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{"name":"Fish Market"}',
    });
  });

  it('sends the Keycloak access token of the signed-in user', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, []));
    vi.stubGlobal('fetch', fetchMock);
    fakeKeycloak.authenticated = true;
    fakeKeycloak.token = 'access-token';

    await http.get('/docks');

    expect(fetchMock.mock.calls[0][1].headers).toEqual({ Authorization: 'Bearer access-token' });
  });

  it('answers 401 without calling the API when the token cannot be refreshed', async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
    fakeKeycloak.authenticated = true;
    fakeKeycloak.token = 'expired';
    fakeKeycloak.updateToken.mockRejectedValue(new Error('refresh token expired'));

    await expect(http.get('/docks')).rejects.toMatchObject({
      status: 401,
      message: 'Sign in to continue.',
    });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each([409, 422])('throws the Problem Details detail of a %i', async (status) => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(status, { detail: 'Refused.' })));

    const error = await http.get('/docks').catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status, message: 'Refused.' });
  });

  it('keeps the other members of the Problem Details for the caller', async () => {
    const problem = { status: 409, detail: 'Refused.', reason: 'NOT_MOORED' };
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(409, problem)));

    await expect(http.post('/trips/current/end')).rejects.toMatchObject({ problem });
  });

  it('falls back to a generic message when the error has no detail', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('', { status: 400 })));

    await expect(http.get('/docks')).rejects.toMatchObject({
      status: 400,
      message: 'Check the fields and try again.',
    });
  });

  it('reports an unreachable server as 503', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await expect(http.get('/docks')).rejects.toMatchObject({ status: 503 });
  });
});
