import { Anchor, ArrowLeft, Plus } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError, addBerths, setBerthInService, useStore } from '../../api/store';
import { BoatRows } from '../../components/BoatRows';
import { Alert, Badge, Dialog, Empty, PageHead, Stat } from '../../components/ui';
import { RULES, berthsLeftToAdd, freeBerths, isBookable } from '../../domain/rules';
import type { Boat, Dock, DockBerth } from '../../domain/types';
import { NEEDS_ATTENTION } from './Docks';

/**
 * US-04 + US-30: one dock with its berths and the boats moored there; each boat opens its own page.
 * BRK-321: the operator adds berths to the dock, up to the maximum per dock.
 * US-41: the operator puts a failed berth out of service and back.
 */
export function DockDetail() {
  const { dockId } = useParams();
  const dock = useStore((s) => s.docks).find((d) => d.id === dockId);
  const boats = useStore((s) => s.boats);
  const [adding, setAdding] = useState(false);
  const [added, setAdded] = useState<string | null>(null);

  if (!dock) {
    return (
      <div className="card">
        <Empty icon={<Anchor aria-hidden="true" />} title="Dock Not Found">
          <Link className="btn btn-primary" to="/docks">
            Back to Docks
          </Link>
        </Empty>
      </div>
    );
  }

  // Boats needing attention first, then by berth.
  const moored = boats
    .filter((b) => b.dockId === dock.id && b.state !== 'RETIRED')
    .sort(
      (a, b) =>
        Number(NEEDS_ATTENTION.includes(b.state)) - Number(NEEDS_ATTENTION.includes(a.state)) ||
        (a.berth ?? 99) - (b.berth ?? 99),
    );

  return (
    <>
      <Link to="/docks" className="btn btn-ghost btn-sm back-link">
        <ArrowLeft aria-hidden="true" /> Docks
      </Link>
      <PageHead
        eyebrow={dock.district}
        title={dock.name}
        actions={
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => setAdding(true)}
            disabled={berthsLeftToAdd(dock) === 0}
            title={
              berthsLeftToAdd(dock) === 0
                ? `A dock has at most ${RULES.maxBerthsPerDock} berths.`
                : undefined
            }
          >
            <Plus aria-hidden="true" /> Add Berths
          </button>
        }
      />
      {added && <Alert tone="ok">{added}</Alert>}

      <dl className="stats">
        <Stat
          label="Boats moored"
          value={moored.length}
          hint={`${moored.filter(isBookable).length} bookable now`}
        />
        <Stat
          label="Free berths"
          value={freeBerths(dock, boats)}
          hint={
            dock.berthLimit < dock.berthsInService
              ? `berth limit of ${dock.berthLimit}`
              : `of ${dock.berthsInService} in service`
          }
        />
        <Stat
          label="Berths in service"
          value={dock.berthsInService}
          hint={`of ${dock.berths} physical`}
        />
        <Stat
          label="Need attention"
          value={moored.filter((b) => NEEDS_ATTENTION.includes(b.state)).length}
          hint="charge, repair, tow, return"
        />
      </dl>

      {dock.berthList && <Berths dock={dock} berths={dock.berthList} moored={moored} />}

      {moored.length === 0 ? (
        <div className="card">
          <Empty icon={<Anchor aria-hidden="true" />} title="No Boats Moored Here" />
        </div>
      ) : (
        <BoatRows boats={moored} fromDockId={dock.id} label={`Boats at ${dock.name}`} />
      )}
      <AddBerthsDialog
        dock={dock}
        open={adding}
        onClose={() => setAdding(false)}
        onDone={setAdded}
      />
    </>
  );
}

/**
 * US-41: each berth of the dock with the boat moored in it, if any. A berth that fails, for
 * example with a broken charger, is put out of service and takes no boat until it is back.
 */
function Berths({ dock, berths, moored }: { dock: Dock; berths: DockBerth[]; moored: Boat[] }) {
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function change(berth: DockBerth) {
    setBusy(berth.id);
    try {
      await setBerthInService(dock.id, berth.id, !berth.inService);
      setError(null);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'The berth could not be changed.');
    } finally {
      setBusy(null);
    }
  }

  return (
    <section className="stack" aria-labelledby="berth-list">
      <h2 id="berth-list">Berths</h2>
      {error && <Alert tone="danger">{error}</Alert>}
      <div className="table-wrap">
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Berth</th>
              <th scope="col">State</th>
              <th scope="col">Boat</th>
              <th scope="col">
                <span className="visually-hidden">Action</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {berths.map((berth) => (
              <tr key={berth.id} aria-label={`Berth ${berth.number}`}>
                <th scope="row" className="num">
                  {berth.number}
                </th>
                <td>
                  <Badge tone={berth.inService ? 'ok' : 'danger'}>
                    {berth.inService ? 'In service' : 'Out of service'}
                  </Badge>
                </td>
                <td translate="no">{moored.find((b) => b.berth === berth.number)?.code ?? '—'}</td>
                <td>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    disabled={busy !== null}
                    onClick={() => void change(berth)}
                  >
                    {berth.inService ? 'Out of Service' : 'Back in Service'}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function AddBerthsDialog({
  dock,
  open,
  onClose,
  onDone,
}: {
  dock: Dock;
  open: boolean;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const [count, setCount] = useState(1);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const left = berthsLeftToAdd(dock);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    try {
      const updated = await addBerths(dock.id, count);
      const first = dock.berths + 1;
      const last = updated.berths;
      const added =
        last === first
          ? `Berth ${first}`
          : `Berths ${first} ${last === first + 1 ? 'and' : 'to'} ${last}`;
      onDone(`${added} added to ${updated.name}, in service.`);
      setCount(1);
      setError(null);
      onClose();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} labelledBy="berths-title">
      <form className="stack" onSubmit={submit} noValidate>
        <h2 id="berths-title">Add Berths to {dock.name}</h2>
        <p className="small muted">
          The dock has <span className="num">{dock.berths}</span> berths and can take{' '}
          <span className="num">{left}</span> more. New berths continue the numbering and start in
          service.
        </p>
        <div className="row between">
          <span className="label small" id="berths-count" style={{ fontWeight: 700 }}>
            Berths to add
          </span>
          <div className="stepper" role="group" aria-labelledby="berths-count">
            <button
              type="button"
              aria-label="One berth fewer"
              disabled={count <= 1}
              onClick={() => setCount(count - 1)}
            >
              −
            </button>
            <output aria-live="polite">{count}</output>
            <button
              type="button"
              aria-label="One berth more"
              disabled={count >= left}
              onClick={() => setCount(count + 1)}
            >
              +
            </button>
          </div>
        </div>
        {error && <Alert tone="danger">{error}</Alert>}
        <div className="dialog-actions">
          <button type="button" className="btn btn-secondary" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            Add Berths
          </button>
        </div>
      </form>
    </Dialog>
  );
}
