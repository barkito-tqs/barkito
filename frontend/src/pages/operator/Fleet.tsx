import { Plus, Ship } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError, loadBoats, loadTickets, registerBoat, useStore } from '../../api/store';
import { BoatRows } from '../../components/BoatRows';
import { PAGE_SIZE, Pagination, usePage } from '../../components/Pagination';
import { Alert, Dialog, Empty, PageHead, Stat } from '../../components/ui';
import { TicketDeadline } from '../../components/TicketDeadline';
import { ATTENTION_STATES, fleetByDock, isOverdue } from '../../domain/rules';
import type { BoatState, BoatType } from '../../domain/types';
import { TICKET_LABEL } from '../../lib/format';
import { useNow } from '../../lib/useNow';

/** US-30: how many of the most urgent open tickets the dashboard shows. */
const URGENT_TICKETS = 5;

const FILTERS: { value: string; label: string; states: BoatState[] }[] = [
  { value: 'all', label: 'All', states: [] },
  {
    value: 'service',
    label: 'In service',
    states: ['AVAILABLE', 'RESERVED', 'IN_USE', 'CHARGING'],
  },
  { value: 'attention', label: 'Needs attention', states: ATTENTION_STATES },
  { value: 'inactive', label: 'Inactive', states: ['INACTIVE', 'RETIRED'] },
];

/**
 * US-03, US-07, US-30: the operator dashboard. The fleet by state and by dock, and the most urgent
 * open tickets, updated live over WebSocket. Each boat opens on its own page.
 */
export function Fleet() {
  const now = useNow(30_000);
  const boats = useStore((s) => s.boats);
  const error = useStore((s) => s.boatsError);
  const tickets = useStore((s) => s.tickets);
  const docks = useStore((s) => s.docks);
  const [params] = useSearchParams();
  const filter = FILTERS.find((f) => f.value === params.get('state')) ?? FILTERS[0];
  const [registering, setRegistering] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  const shown = boats.filter((b) => filter.states.length === 0 || filter.states.includes(b.state));
  const count = (states: BoatState[]) => boats.filter((b) => states.includes(b.state)).length;
  const { page, pages, rows } = usePage(shown, PAGE_SIZE);
  const overdue = tickets.filter((t) => isOverdue(t, now)).length;
  const urgent = tickets
    .filter((t) => !t.closedAt)
    .sort((a, b) => a.dueAt - b.dueAt)
    .slice(0, URGENT_TICKETS);

  useEffect(() => {
    void loadBoats();
    void loadTickets();
  }, []);

  return (
    <>
      <PageHead
        eyebrow="Operations"
        title="Fleet"
        lead="Boat states, battery levels and tickets update live."
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setRegistering(true)}>
            <Plus aria-hidden="true" /> Register Boat
          </button>
        }
      />

      <dl className="stats">
        <Stat
          label="Available"
          value={count(['AVAILABLE'])}
          hint={`of ${boats.filter((b) => b.state !== 'RETIRED').length} boats`}
        />
        <Stat
          label="On the water"
          value={count(['IN_USE', 'RESERVED'])}
          hint="trips and reservations"
        />
        <Stat
          label="Need attention"
          value={FILTERS[2].states.reduce((n, s) => n + count([s]), 0)}
          hint="charge, repair, tow, return"
        />
        <Stat
          label="Overdue tickets"
          value={overdue}
          hint={<Link to="/tickets">Open tickets</Link>}
        />
      </dl>

      {error && <Alert tone="danger">{error}</Alert>}
      {message && <Alert tone="ok">{message}</Alert>}

      <div className="stack">
        <section className="stack" aria-labelledby="by-dock">
          <h2 id="by-dock">Boats by Dock</h2>
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th scope="col">Dock</th>
                  <th scope="col">Available</th>
                  <th scope="col">Charging</th>
                  <th scope="col">Need attention</th>
                  <th scope="col">Total</th>
                </tr>
              </thead>
              <tbody>
                {fleetByDock(docks, boats).map((row) => (
                  <tr key={row.dock?.id ?? 'canal'}>
                    <th scope="row">
                      {row.dock ? (
                        <Link to={`/docks/${row.dock.id}`}>{row.dock.name}</Link>
                      ) : (
                        'On the canal'
                      )}
                    </th>
                    <td className="num">{row.available}</td>
                    <td className="num">{row.charging}</td>
                    <td className="num">{row.attention}</td>
                    <td className="num">{row.total}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>

        <section className="stack" aria-labelledby="urgent-tickets">
          <h2 id="urgent-tickets">Most Urgent Tickets</h2>
          {urgent.length === 0 ? (
            <p className="card muted">No open tickets.</p>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th scope="col">Boat</th>
                    <th scope="col">Technician</th>
                    <th scope="col">Deadline</th>
                  </tr>
                </thead>
                <tbody>
                  {urgent.map((t) => (
                    <tr key={t.id} className={isOverdue(t, now) ? 'row-late' : undefined}>
                      <th scope="row">
                        <span className="cell-stack">
                          <span className="code" translate="no">
                            {t.boatCode ?? boats.find((b) => b.id === t.boatId)?.code}
                          </span>
                          <span className="small muted">{TICKET_LABEL[t.type]}</span>
                        </span>
                      </th>
                      <td>{t.technicianName ?? 'Unassigned'}</td>
                      <td>
                        <TicketDeadline ticket={t} now={now} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <Link to="/tickets">All tickets</Link>
        </section>
      </div>

      <div className="row between">
        <nav className="segmented" aria-label="Filter boats">
          {FILTERS.map((f) => (
            <Link
              key={f.value}
              to={f.value === 'all' ? '?' : `?state=${f.value}`}
              aria-current={filter === f ? 'true' : undefined}
              replace
            >
              {f.label}
            </Link>
          ))}
        </nav>
        <span className="small muted num">{shown.length} boats</span>
      </div>

      {shown.length === 0 ? (
        <div className="card">
          <Empty icon={<Ship aria-hidden="true" />} title="No Boats in This View" />
        </div>
      ) : (
        <BoatRows boats={rows} label="Boats" />
      )}
      <Pagination page={page} pages={pages} total={shown.length} noun="boats" />

      <RegisterBoatDialog
        open={registering}
        onClose={() => setRegistering(false)}
        onDone={(code) =>
          setMessage(`${code} registered. It stays inactive until you activate it.`)
        }
      />
    </>
  );
}

function RegisterBoatDialog({
  open,
  onClose,
  onDone,
}: {
  open: boolean;
  onClose: () => void;
  onDone: (code: string) => void;
}) {
  const docks = useStore((s) => s.docks);
  const [code, setCode] = useState('');
  const [type, setType] = useState<BoatType>('STANDARD');
  const [dockId, setDockId] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    try {
      const boat = await registerBoat(code, type, dockId);
      onDone(boat.code);
      setCode('');
      setError(null);
      onClose();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} labelledBy="register-title">
      <form className="stack" onSubmit={submit} noValidate>
        <h2 id="register-title">Register a Boat</h2>
        <div className="field">
          <label htmlFor="boat-code">Boat code</label>
          <input
            id="boat-code"
            name="boatCode"
            className="input"
            autoComplete="off"
            spellCheck={false}
            placeholder="e.g. B-16…"
            value={code}
            onChange={(e) => setCode(e.target.value)}
            aria-invalid={error ? true : undefined}
            aria-describedby={error ? 'register-error' : undefined}
          />
        </div>
        <div className="field">
          <span className="label" id="type-label">
            Type
          </span>
          <div className="segmented" role="radiogroup" aria-labelledby="type-label">
            {(['STANDARD', 'XL'] as BoatType[]).map((t) => (
              <button
                key={t}
                type="button"
                role="radio"
                aria-checked={type === t}
                onClick={() => setType(t)}
              >
                {t === 'XL' ? 'XL · 10 people' : 'Standard · 5 people'}
              </button>
            ))}
          </div>
        </div>
        <div className="field">
          <label htmlFor="boat-dock">Home dock</label>
          <select
            id="boat-dock"
            name="homeDock"
            className="select"
            value={dockId}
            onChange={(e) => setDockId(e.target.value)}
          >
            <option value="">Choose a dock…</option>
            {docks.map((d) => (
              <option key={d.id} value={d.id}>
                {d.name}
              </option>
            ))}
          </select>
        </div>
        {error && (
          <p
            id="register-error"
            className="error"
            role="alert"
            style={{ color: 'var(--danger)', fontWeight: 600 }}
          >
            {error}
          </p>
        )}
        <p className="small muted">
          A new boat starts inactive. Activate it once telemetry shows it moored and plugged in.
        </p>
        <div className="dialog-actions">
          <button type="button" className="btn btn-secondary" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            Register Boat
          </button>
        </div>
      </form>
    </Dialog>
  );
}
