import { useState } from 'react';
import { ApiError, setTechnicianDock, useStore } from '../../api/store';
import { Alert, Dialog, PageHead } from '../../components/ui';
import type { Dock, Technician } from '../../domain/types';
import { initials } from '../../lib/format';

interface PendingChange {
  technician: Technician;
  dockId: string;
}

/**
 * US-39: the dock each Field Technician is in charge of, used to assign tickets automatically. A
 * dock has at most one technician. A new dock is a draft until it is saved and then confirmed, so a
 * stray tap never moves anyone.
 */
export function Technicians() {
  const technicians = useStore((s) => s.technicians);
  const docks = useStore((s) => s.docks);
  const error = useStore((s) => s.techniciansError);
  const [pending, setPending] = useState<PendingChange | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const withoutTechnician = docks.filter((d) => !technicians.some((t) => t.dockId === d.id));
  const dockName = (id: string) => docks.find((d) => d.id === id)?.name ?? 'an unknown dock';

  async function confirm() {
    if (!pending) return;
    setBusy(true);
    try {
      await setTechnicianDock(pending.technician.id, pending.dockId);
      setDone(`${pending.technician.name} is now in charge of ${dockName(pending.dockId)}.`);
      setFailed(null);
    } catch (e) {
      setFailed(e instanceof ApiError ? e.message : 'Something went wrong.');
      setDone(null);
    } finally {
      setBusy(false);
      setPending(null);
    }
  }

  return (
    <>
      <PageHead
        eyebrow="Maintenance"
        title="Field Technicians"
        lead="Each technician is in charge of one dock, and a dock has at most one technician. A dock without one gets help from the technician of the nearest dock that has one. Changes apply to tickets opened afterwards."
      />
      {error && <Alert tone="danger">{error}</Alert>}
      {failed && <Alert tone="danger">{failed}</Alert>}
      {done && <Alert tone="ok">{done}</Alert>}
      {withoutTechnician.length > 0 && (
        <Alert tone="info">
          No technician is in charge of {withoutTechnician.map((d) => d.name).join(', ')}. Their
          tickets go to the technician of the nearest dock that has one.
        </Alert>
      )}
      <div className="grid-2">
        {technicians.map((t) => (
          <TechnicianCard
            key={`${t.id}-${t.dockId}`}
            technician={t}
            technicians={technicians}
            docks={docks}
            onSave={(dockId) => setPending({ technician: t, dockId })}
          />
        ))}
      </div>

      <Dialog open={pending !== null} onClose={() => setPending(null)} labelledBy="move-title">
        {pending && (
          <>
            <h2 id="move-title">Move {pending.technician.name}?</h2>
            <dl className="facts">
              <div>
                <dt>From</dt>
                <dd>{dockName(pending.technician.dockId)}</dd>
              </div>
              <div>
                <dt>To</dt>
                <dd>{dockName(pending.dockId)}</dd>
              </div>
            </dl>
            <p className="muted small">
              New tickets follow the move. Open tickets keep their technician unless you reassign
              them.
            </p>
            <div className="dialog-actions">
              <button type="button" className="btn btn-secondary" onClick={() => setPending(null)}>
                Keep Current Dock
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={busy}
                onClick={() => void confirm()}
              >
                Confirm Move
              </button>
            </div>
          </>
        )}
      </Dialog>
    </>
  );
}

function TechnicianCard({
  technician,
  technicians,
  docks,
  onSave,
}: {
  technician: Technician;
  technicians: Technician[];
  docks: Dock[];
  onSave: (dockId: string) => void;
}) {
  const tickets = useStore((s) => s.tickets);
  const [draft, setDraft] = useState(technician.dockId);
  const open = tickets.filter((x) => x.technicianId === technician.id && !x.closedAt).length;
  const changed = draft !== technician.dockId;
  const inChargeOf = (dockId: string) =>
    technicians.find((t) => t.dockId === dockId && t.id !== technician.id);

  return (
    <section className="card stack" aria-labelledby={`tech-${technician.id}`}>
      <div className="row">
        <span className="avatar" aria-hidden="true">
          {initials(technician.name)}
        </span>
        <div>
          <h2 id={`tech-${technician.id}`}>{technician.name}</h2>
          <p className="small muted">
            {open} open {open === 1 ? 'ticket' : 'tickets'}
          </p>
        </div>
      </div>
      <div className="field">
        <label htmlFor={`dock-${technician.id}`}>In charge of</label>
        <select
          id={`dock-${technician.id}`}
          className="select"
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
        >
          {docks.map((d) => {
            const other = inChargeOf(d.id);
            return (
              <option key={d.id} value={d.id} disabled={other !== undefined}>
                {other ? `${d.name} · ${other.name}` : d.name}
              </option>
            );
          })}
        </select>
      </div>
      <div className="row dock-card-actions">
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={!changed}
          onClick={() => setDraft(technician.dockId)}
        >
          Undo
        </button>
        <button
          type="button"
          className="btn btn-primary btn-sm"
          disabled={!changed}
          onClick={() => onSave(draft)}
        >
          Save Changes
        </button>
      </div>
    </section>
  );
}
