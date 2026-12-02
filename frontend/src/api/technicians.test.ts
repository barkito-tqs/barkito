import { getState, loadTechnicians, setTechnicianDock, type TechnicianResponse } from './store';

const TIAGO: TechnicianResponse = {
  id: '7ec40000-0000-4000-8000-000000000001',
  name: 'Tiago Ferreira',
  assignedDockId: 'd0c0a000-0000-4000-8000-000000000001',
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('Field Technicians and their dock from the REST API (BRK-62)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('loads the technicians with the dock each is in charge of', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(reply(200, [TIAGO])));

    await loadTechnicians();

    expect(getState().technicians).toEqual([
      { id: TIAGO.id, name: 'Tiago Ferreira', dockId: TIAGO.assignedDockId },
    ]);
  });

  it('puts the new dock and shows the technician in charge of it', async () => {
    const salt = 'd0c0a000-0000-4000-8000-000000000003';
    const fetchMock = vi.fn().mockResolvedValue(reply(200, { ...TIAGO, assignedDockId: salt }));
    vi.stubGlobal('fetch', fetchMock);

    await setTechnicianDock(TIAGO.id, salt);

    expect(fetchMock.mock.calls[0][0]).toBe(`/api/v1/technicians/${TIAGO.id}/dock`);
    expect(fetchMock.mock.calls[0][1].method).toBe('PUT');
    expect(JSON.parse(fetchMock.mock.calls[0][1].body as string)).toEqual({ dockId: salt });
    expect(getState().technicians[0].dockId).toBe(salt);
  });
});
