import { ArrowLeft, Archive, Power, PowerOff, Ship } from 'lucide-react';
import { useEffect, useState, type ReactNode } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import {
  ApiError,
  activateBoat,
  deactivateBoat,
  freeBerthsOf,
  loadBoat,
  retireBoat,
  useStore,
  type FreeBerth,
} from '../../api/store';
import { Alert, Battery, Dialog, Empty, StateBadge, TypeChip } from '../../components/ui';
import { RETIREMENT_REASONS } from '../../domain/rules';
import type { Boat, BoatState, RetirementReason } from '../../domain/types';
import { STATE_LABEL, TICKET_LABEL, formatTime } from '../../lib/format';

type Action = 'activate' | 'deactivate' | 'retire';

const DEACTIVATABLE: BoatState[] = ['AVAILABLE', 'CHARGING'];

const RETIREMENT_LABEL: Record<RetirementReason, string> = {
  IRREPARABLE: 'Beyond repair',
  LOST: 'Lost',
  SUNK: 'Sunk',
  STOLEN: 'Stolen',
};

const COPY: Record<
  Action,
  { title: (b: Boat) => string; body: (b: Boat) => string; confirm: (b: Boat) => string }
> = {
  activate: {
    title: (b) => `Activate ${b.code}?`,
    body: () =>
      'The boat starts charging and appears to users once its battery reaches 30 %. It must be at a dock and plugged in; choose the berth it is moored in.',
    confirm: (b) => `Activate ${b.code}`,
  },
  deactivate: {
    title: (b) => `Deactivate ${b.code}?`,
    body: () => 'The boat disappears from the app for users until you activate it again.',
    confirm: (b) => `Deactivate ${b.code}`,
  },
  retire: {
    title: (b) => `Retire ${b.code} for Good?`,
    body: (b) =>
      `Current state: ${STATE_LABEL[b.state]}. A retired boat leaves the fleet and its berth, and cannot come back.`,
    confirm: (b) => `Retire ${b.code}`,
  },
};

/** US-05 + US-06: one boat, with its telemetry, open tickets and lifecycle actions, each confirmed first. */
export function BoatDetail() {
  const { boatId } = useParams();
  const boat = useStore((s) => s.boats).find((b) => b.id === boatId);
  const docks = useStore((s) => s.docks);
  const tickets = useStore((s) => s.tickets);
  const [params] = useSearchParams();
  const fromDock = docks.find((d) => d.id === params.get('from'));
  const [pending, setPending] = useState<Action | null>(null);
  const [result, setResult] = useState<{ tone: 'ok' | 'danger'; text: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [freeBerths, setFreeBerths] = useState<FreeBerth[] | null>(null);
  const [berthId, setBerthId] = useState('');
  const [reason, setReason] = useState<RetirementReason | ''>('');

  useEffect(() => {
    if (boatId) void loadBoat(boatId);
  }, [boatId]);

  const reportedDock = boat?.dockId ?? null;
  // A boat still moored at the dock goes back into service there even when the dock is full.
  const ownBerth = boat?.mooredIn?.dockId === reportedDock ? boat?.mooredIn : null;
  const ownBerthId = ownBerth?.id;
  useEffect(() => {
    if (pending !== 'activate' || !reportedDock) return;
    let live = true;
    freeBerthsOf(reportedDock)
      .then((berths) => {
        if (!live) return;
        setFreeBerths(berths);
        setBerthId(ownBerthId ?? berths[0]?.id ?? '');
      })
      .catch(() => {
        if (!live) return;
        setFreeBerths([]);
        setBerthId(ownBerthId ?? '');
      });
    return () => {
      live = false;
    };
  }, [pending, reportedDock, ownBerthId]);

  if (!boat) {
    return (
      <div className="card">
        <Empty icon={<Ship aria-hidden="true" />} title="Boat Not Found">
          <Link className="btn btn-primary" to="/fleet">
            Back to Fleet
          </Link>
        </Empty>
      </div>
    );
  }

  const dock = docks.find((d) => d.id === boat.dockId);
  const open = tickets.filter((t) => t.boatId === boat.id && !t.closedAt);
  const canActivate = boat.state === 'INACTIVE';
  const canDeactivate = DEACTIVATABLE.includes(boat.state);
  const retirementReasons = RETIREMENT_REASONS[boat.state] ?? [];

  async function confirm() {
    if (!pending || !boat) return;
    const run = {
      activate: (id: string) => activateBoat(id, berthId),
      deactivate: deactivateBoat,
      retire: (id: string) => retireBoat(id, reason as RetirementReason),
    }[pending];
    setBusy(true);
    try {
      await run(boat.id);
      setResult({
        tone: 'ok',
        text: `${boat.code}: ${pending === 'retire' ? 'retired' : pending === 'activate' ? 'activated' : 'deactivated'}.`,
      });
    } catch (e) {
      setResult({
        tone: 'danger',
        text: e instanceof ApiError ? e.message : 'Something went wrong.',
      });
    } finally {
      setBusy(false);
    }
    setPending(null);
  }

  return (
    <>
      <Link
        to={fromDock ? `/docks/${fromDock.id}` : '/fleet'}
        className="btn btn-ghost btn-sm back-link"
      >
        <ArrowLeft aria-hidden="true" /> {fromDock ? fromDock.name : 'Fleet'}
      </Link>

      <header className="page-head">
        <div>
          <span className="eyebrow">Boat</span>
          <h1 className="row" style={{ gap: 12 }}>
            <span translate="no">{boat.code}</span>
            <TypeChip type={boat.type} />
          </h1>
        </div>
        <StateBadge state={boat.state} />
      </header>

      {result && <Alert tone={result.tone}>{result.text}</Alert>}

      <div className="grid-2">
        <section className="card stack" aria-labelledby="boat-status">
          <h2 id="boat-status">Status</h2>
          <dl className="facts">
            <div>
              <dt>Battery</dt>
              <dd>
                {boat.awaitingTelemetry ? 'No telemetry yet' : <Battery level={boat.battery} />}
              </dd>
            </div>
            <div>
              <dt>Dock</dt>
              <dd>
                {dock ? dock.name : 'On the canal'}
                {boat.berth ? `, berth ${boat.berth}` : ''}
              </dd>
            </div>
            <div>
              <dt>Charger</dt>
              <dd>{boat.pluggedIn ? 'Plugged in' : 'Unplugged'}</dd>
            </div>
            <div>
              <dt>QR code to print on the boat</dt>
              <dd>
                {boat.unlockCode ? (
                  <UnlockLabel boatCode={boat.code} unlockCode={boat.unlockCode} />
                ) : (
                  '—'
                )}
              </dd>
            </div>
          </dl>
          {open.length > 0 && (
            <div className="stack-sm">
              <h3>Open Tickets</h3>
              {open.map((t) => (
                <p key={t.id} className="small">
                  <span className="code">{t.id}</span> · {TICKET_LABEL[t.type]} · due{' '}
                  {formatTime(t.dueAt)}
                </p>
              ))}
            </div>
          )}
        </section>

        <section className="card stack" aria-labelledby="boat-actions">
          <h2 id="boat-actions">Actions</h2>
          <ActionRow
            icon={<Power aria-hidden="true" />}
            title="Activate"
            text="Put an inactive boat back in service."
            enabled={canActivate}
            disabledText="Only an inactive boat can be activated."
            onClick={() => {
              setFreeBerths(null);
              setPending('activate');
            }}
          />
          <ActionRow
            icon={<PowerOff aria-hidden="true" />}
            title="Deactivate"
            text="Take an available or charging boat out of service."
            enabled={canDeactivate}
            disabledText={
              boat.state === 'IN_USE' || boat.state === 'RESERVED'
                ? 'The boat is on a trip or reserved. Deactivate it once it is back.'
                : 'Only an available or charging boat can be deactivated.'
            }
            onClick={() => setPending('deactivate')}
          />
          <ActionRow
            icon={<Archive aria-hidden="true" />}
            title="Retire"
            text="Remove a lost or irreparable boat from the fleet for good."
            enabled={retirementReasons.length > 0}
            disabledText={
              boat.state === 'RETIRED'
                ? 'This boat is already retired.'
                : 'Only an inactive boat, or one waiting for a repair, a tow or a return, can be retired.'
            }
            onClick={() => {
              setReason(retirementReasons.length === 1 ? retirementReasons[0] : '');
              setPending('retire');
            }}
            danger
          />
        </section>
      </div>

      <Dialog open={pending !== null} onClose={() => setPending(null)} labelledBy="action-title">
        {pending && (
          <>
            <h2 id="action-title">{COPY[pending].title(boat)}</h2>
            <p className="muted">{COPY[pending].body(boat)}</p>
            {pending === 'activate' && (
              <BerthChoice
                atADock={reportedDock !== null}
                ownBerth={ownBerth ?? null}
                freeBerths={freeBerths}
                berthId={berthId}
                onChange={setBerthId}
              />
            )}
            {pending === 'retire' && (
              <div className="field">
                <label htmlFor="retirement-reason">Reason</label>
                <select
                  id="retirement-reason"
                  className="select"
                  value={reason}
                  onChange={(e) => setReason(e.target.value as RetirementReason)}
                >
                  <option value="" disabled>
                    Choose a reason
                  </option>
                  {retirementReasons.map((r) => (
                    <option key={r} value={r}>
                      {RETIREMENT_LABEL[r]}
                    </option>
                  ))}
                </select>
              </div>
            )}
            <div className="dialog-actions">
              <button type="button" className="btn btn-secondary" onClick={() => setPending(null)}>
                Cancel
              </button>
              <button
                type="button"
                className={`btn ${pending === 'retire' ? 'btn-danger-solid' : 'btn-primary'}`}
                disabled={
                  busy || (pending === 'activate' && !berthId) || (pending === 'retire' && !reason)
                }
                onClick={() => void confirm()}
              >
                {COPY[pending].confirm(boat)}
              </button>
            </div>
          </>
        )}
      </Dialog>
    </>
  );
}

/**
 * BR19: the berth the boat is already moored in, if any, and the free berths of the dock it reports
 * being at, to choose where it is moored.
 */
function BerthChoice({
  atADock,
  ownBerth,
  freeBerths,
  berthId,
  onChange,
}: {
  atADock: boolean;
  ownBerth: FreeBerth | null;
  freeBerths: FreeBerth[] | null;
  berthId: string;
  onChange: (berthId: string) => void;
}) {
  if (!atADock) return <p className="small">The boat does not report being at a dock.</p>;
  if (freeBerths === null) return <p className="small muted">Loading the free berths…</p>;
  if (!ownBerth && freeBerths.length === 0)
    return <p className="small">This dock has no free berth.</p>;
  return (
    <div className="field">
      <label htmlFor="activation-berth">Berth</label>
      <select
        id="activation-berth"
        name="berth"
        className="select"
        value={berthId}
        onChange={(e) => onChange(e.target.value)}
      >
        {ownBerth && <option value={ownBerth.id}>Berth {ownBerth.number} (moored here)</option>}
        {freeBerths.map((berth) => (
          <option key={berth.id} value={berth.id}>
            Berth {berth.number}
          </option>
        ))}
      </select>
    </div>
  );
}

function ActionRow({
  icon,
  title,
  text,
  enabled,
  disabledText,
  onClick,
  danger,
}: {
  icon: ReactNode;
  title: string;
  text: string;
  enabled: boolean;
  disabledText: string;
  onClick: () => void;
  danger?: boolean;
}) {
  return (
    <div className="action-row">
      <span className={`action-icon${danger ? ' danger' : ''}`}>{icon}</span>
      <div className="action-text">
        <strong>{title}</strong>
        <span className="small muted">{enabled ? text : disabledText}</span>
      </div>
      <button
        type="button"
        className={`btn btn-sm ${danger ? 'btn-danger' : 'btn-secondary'}`}
        disabled={!enabled}
        onClick={onClick}
      >
        {title}
      </button>
    </div>
  );
}

/** Pixels of the QR code on screen, large enough to scan from a phone held at arm's length. */
const QR_SIZE = 144;

/**
 * US-12: the label printed on the boat, as on a Bolt scooter: the QR code, which holds the unlock
 * code, and the same six digits below it for a user without a camera. Always dark on light, so it
 * scans in the dark theme too.
 */
function UnlockLabel({ boatCode, unlockCode }: { boatCode: string; unlockCode: string }) {
  return (
    <figure
      role="img"
      aria-label={`QR code of ${boatCode}`}
      style={{ margin: 0, display: 'inline-grid', justifyItems: 'center', gap: 4 }}
    >
      <QRCodeSVG
        value={unlockCode}
        size={QR_SIZE}
        marginSize={2}
        bgColor="#ffffff"
        fgColor="#000000"
      />
      <figcaption className="num" translate="no">
        {unlockCode}
      </figcaption>
    </figure>
  );
}
