import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { loadBoats, loadDocks, type DockResponse } from '../../api/store';
import { Docks } from './Docks';

const SALT_QUAY: DockResponse = {
  id: '0c0c0c0c-0000-4000-8000-000000000002',
  name: 'Salt Quay',
  district: 'Salinas',
  latitude: 40.6405,
  longitude: -8.6538,
  berthCount: 6,
  berthLimit: 6,
  berthsInService: 5,
  berths: [1, 2, 3, 4, 5, 6].map((number) => ({
    id: `berth-${number}`,
    number,
    inService: number !== 6,
  })),
};

function reply(body: unknown) {
  return Promise.resolve(
    new Response(JSON.stringify(body), { headers: { 'Content-Type': 'application/json' } }),
  );
}

/** The dock list with Salt Quay as its only dock and no boats. */
async function showDockWith(berthLimit: number) {
  vi.stubGlobal(
    'fetch',
    vi.fn((url: string) =>
      reply(url.startsWith('/api/v1/docks') ? [{ ...SALT_QUAY, berthLimit }] : []),
    ),
  );
  await loadDocks();
  await loadBoats();
  render(
    <MemoryRouter>
      <Docks />
    </MemoryRouter>,
  );
  return screen.findByRole('link', { name: /Salt Quay.*berths free/ });
}

describe('the free berths in the dock list (US-04, US-27)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('counts them out of the berth limit when the dock takes fewer boats', async () => {
    expect(await showDockWith(2)).toHaveTextContent('2 of 2 berths free');
  });

  it('counts them out of the berths in service when the limit is higher', async () => {
    expect(await showDockWith(6)).toHaveTextContent('5 of 5 berths free');
  });
});
