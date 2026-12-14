import { Anchor } from 'lucide-react';
import { useEffect, useState } from 'react';
import { getBerthLimits, saveBerthLimit, type DockBerths } from '../../api/berthLimits';
import { ApiError } from '../../api/http';
import { Alert, Dialog, Empty, PageHead } from '../../components/ui';

interface PendingChange {
  dock: DockBerths;
  to: number;
}

const messageOf = (e: unknown) => (e instanceof ApiError ? e.message : 'Something went wrong.');

const boats = (count: number) => `${count} ${count === 1 ? 'boat' : 'boats'}`;

/**
 * US-27: how many boats each dock takes. At the limit, no trip can end at that dock (BR14).
 * A change is a draft until it is saved and then confirmed, so a stray tap never closes a dock.
 */
export function Berths() {
  const [docks, setDocks] = useState<DockBerths[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [pending, setPending] = useState<PendingChange | null>(null);
  const [saving, setSaving] = useState(false);
  const [result, setResult] = useState<{ tone: 'ok' | 'danger'; text: string } | null>(null);

  useEffect(() => {
    let live = true;
    getBerthLimits()
      .then((loaded) => {
        if (live) setDocks(loaded);
      })
      .catch((e: unknown) => {
        if (live) setLoadError(messageOf(e));
      });
    return () => {
      live = false;
    };
  }, []);

  async function confirm() {
    if (!pending || saving) return;
    setSaving(true);
    try {
      const saved = await saveBerthLimit(pending.dock.id, pending.to);
      setDocks((all) => all && all.map((d) => (d.id === saved.id ? saved : d)));
      setResult({ tone: 'ok', text: `${saved.name} now takes up to ${boats(saved.berthLimit)}.` });
    } catch (e) {
      setResult({ tone: 'danger', text: messageOf(e) });
    } finally {
      setSaving(false);
      // Escape may have closed this change and another dock's may be open by now.
      setPending((current) => (current === pending ? null : current));
    }
  }

  return (
    <>
      <PageHead
        eyebrow="Client backoffice"
        title="Berth Limits"
        lead="Set how many boats crowded docks take. Once a dock reaches its limit, users end their trip at another dock."
      />
      {loadError && <Alert tone="danger">{loadError}</Alert>}
      {result && <Alert tone={result.tone}>{result.text}</Alert>}
      {!docks && !loadError && <p className="small muted">Loading the docks…</p>}
      {docks?.length === 0 && (
        <div className="card">
          <Empty icon={<Anchor aria-hidden="true" />} title="No docks are registered yet." />
        </div>
      )}
      <div className="dock-cards">
        {docks?.map((d) => (
          <DockBerthsCard
            key={`${d.id}-${d.berthLimit}`}
            dock={d}
            onSave={(to) => setPending({ dock: d, to })}
          />
        ))}
      </div>

      <ConfirmLimit
        pending={pending}
        saving={saving}
        onCancel={() => setPending(null)}
        onConfirm={() => void confirm()}
      />
    </>
  );
}

function DockBerthsCard({ dock, onSave }: { dock: DockBerths; onSave: (to: number) => void }) {
  const [draft, setDraft] = useState(dock.berthLimit);
  const changed = draft !== dock.berthLimit;

  return (
    <section className="card stack dock-card" aria-labelledby={`dock-${dock.id}`}>
      <div className="row between">
        <div>
          <h2 id={`dock-${dock.id}`}>{dock.name}</h2>
          <p className="small muted">{dock.district ?? '—'}</p>
        </div>
        <Anchor aria-hidden="true" className="muted" />
      </div>
      <dl className="facts">
        <div>
          <dt>Physical berths</dt>
          <dd>{dock.berthCount}</dd>
        </div>
        <div>
          <dt>Boats moored now</dt>
          <dd>{dock.mooredBoats}</dd>
        </div>
        <div>
          <dt>Free now</dt>
          <dd>{dock.freeBerths}</dd>
        </div>
      </dl>
      <div className="row between">
        <span className="label small" id={`berths-${dock.id}`} style={{ fontWeight: 700 }}>
          Berth limit
        </span>
        <div className="stepper" role="group" aria-labelledby={`berths-${dock.id}`}>
          <button
            type="button"
            aria-label="One berth fewer"
            disabled={draft <= 0}
            onClick={() => setDraft(draft - 1)}
          >
            −
          </button>
          <output aria-live="polite">{draft}</output>
          <button
            type="button"
            aria-label="One berth more"
            disabled={draft >= dock.berthCount}
            onClick={() => setDraft(draft + 1)}
          >
            +
          </button>
        </div>
      </div>
      <div className="row dock-card-actions">
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={!changed}
          onClick={() => setDraft(dock.berthLimit)}
        >
          Undo
        </button>
        <button
          type="button"
          className="btn btn-primary btn-sm"
          disabled={!changed}
          onClick={() => onSave(draft)}
        >
          Save Change
        </button>
      </div>
    </section>
  );
}

function ConfirmLimit({
  pending,
  saving,
  onCancel,
  onConfirm,
}: {
  pending: PendingChange | null;
  saving: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  if (!pending)
    return (
      <Dialog open={false} onClose={onCancel} labelledBy="berths-confirm-title">
        {null}
      </Dialog>
    );
  const { dock, to } = pending;
  const fullAfter = to <= dock.mooredBoats;

  return (
    <Dialog open onClose={onCancel} labelledBy="berths-confirm-title">
      <h2 id="berths-confirm-title">Change the Berth Limit of {dock.name}?</h2>
      <dl className="facts">
        <div>
          <dt>Berth limit now</dt>
          <dd>{dock.berthLimit}</dd>
        </div>
        <div className="total">
          <dt>After the change</dt>
          <dd>{to}</dd>
        </div>
      </dl>
      {fullAfter ? (
        <Alert tone="warn">
          {dock.name} will be full: users can no longer end a trip there until{' '}
          {to === 0 ? 'you raise the limit' : `it has fewer than ${boats(to)}`}. Trips in progress
          end at another dock. Boats already moored there stay until they leave.
        </Alert>
      ) : (
        <p className="muted small">
          The new value applies at once to users looking for a dock to end their trip.
        </p>
      )}
      <div className="dialog-actions">
        <button type="button" className="btn btn-secondary" disabled={saving} onClick={onCancel}>
          Keep {dock.berthLimit}
        </button>
        <button type="button" className="btn btn-primary" disabled={saving} onClick={onConfirm}>
          Confirm {to}
        </button>
      </div>
    </Dialog>
  );
}
