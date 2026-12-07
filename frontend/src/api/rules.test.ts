import { ApiError } from './http';
import { getRulesOfUse, saveRulesOfUse, type RulesOfUse } from './rules';

const RULES: RulesOfUse = {
  maxTripMinutes: 90,
  opensAt: '08:00',
  closesAt: '22:00',
  minDriverAge: { STANDARD: 18, XL: 21 },
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('rules of use through the REST API (US-26)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('reads the rules of use in force', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, RULES));
    vi.stubGlobal('fetch', fetchMock);

    expect(await getRulesOfUse()).toEqual(RULES);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/v1/rules-of-use');
    expect(init.method).toBe('GET');
  });

  it('saves the rules of use and returns those now in force', async () => {
    const changed: RulesOfUse = { ...RULES, closesAt: '20:00' };
    const fetchMock = vi.fn().mockResolvedValue(reply(200, changed));
    vi.stubGlobal('fetch', fetchMock);

    expect(await saveRulesOfUse(changed)).toEqual(changed);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/v1/rules-of-use');
    expect(init.method).toBe('PUT');
    expect(JSON.parse(init.body)).toEqual(changed);
  });

  it('refuses rules outside the limits with the reason of the backend', async () => {
    const detail = 'The maximum trip duration must be more than 10 minutes.';
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(422, { status: 422, detail })));

    const error = await saveRulesOfUse({ ...RULES, maxTripMinutes: 10 }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).status).toBe(422);
    expect((error as ApiError).message).toBe(detail);
  });
});
