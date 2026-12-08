import { BatteryWarning, CheckCircle2, Clock, QrCode, Ship, Timer } from 'lucide-react';
import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import {
  cancelReservation,
  currentReservation,
  latestReservation,
  type ActiveReservation,
} from '../../api/reservations';
import { ApiError, useStore } from '../../api/store';
import {
  currentTrip,
  endCurrentTrip,
  type ProblemCategory,
  freeBerthsPerDock,
  tripEndRefusalOf,
  type ApiTrip,
  type ApiTripPrice,
  type DockFreeBerths,
  type NearestDock,
} from '../../api/trips';
import { CanalMap } from '../../components/CanalMap';
import { Alert, Battery, Empty, PageHead, TypeChip } from '../../components/ui';
import { PRICES, formatCents, holdFee, tripCharges } from '../../domain/pricing';
import { batteryAlert } from '../../domain/rules';
import { formatClock, formatDuration, formatTime } from '../../lib/format';
import { useNow } from '../../lib/useNow';

/** How often a reservation past its expiry is asked again while the server still holds it. */
const EXPIRY_RETRY_MS = 5000;

/** BR12: how long before the maximum the end user is warned of overtime. */
const WARNING_BEFORE_MAX_MINUTES = 10;

/** Ids of the ended reservations whose notice this device already showed (US-11). */
const SEEN_NOTICES_KEY = 'barkito.seenReservationNotices';

/** Only the latest notices are remembered, so the list never grows without bound. */
const MAX_SEEN_NOTICES = 20;

function seenNotices(): string[] {
  try {
    const parsed: unknown = JSON.parse(window.localStorage.getItem(SEEN_NOTICES_KEY) ?? '[]');
    return Array.isArray(parsed) ? parsed.filter((id): id is string => typeof id === 'string') : [];
  } catch {
    return [];
  }
}

function markNoticeSeen(id: string) {
  try {
    const others = seenNotices().filter((seen) => seen !== id);
    const latest = [...others, id].slice(-MAX_SEEN_NOTICES);
    window.localStorage.setItem(SEEN_NOTICES_KEY, JSON.stringify(latest));
  } catch {
    // A per-device convenience: without storage the notice may show again, which is harmless.
  }
}

/** What to tell the user about a reservation that ended while they were away, if anything. */
function endedNotice(reservation: ActiveReservation): string | null {
  if (reservation.endReason === 'EXPIRED') {
    const fee = formatCents(reservation.holdFeeCents ?? 0);
    return `Your reservation of ${reservation.boatCode} expired · ${fee} will be charged`;
  }
  if (reservation.endReason === 'BOAT_FAULT') {
    return `Your reservation of ${reservation.boatCode} was cancelled because the boat reported a fault · no charge`;
  }
  return null;
}

/**
 * The user's reservation from the REST API (US-10), loaded when the page opens and again when its
 * hold runs out. Without one, the latest reservation that expired or was cancelled by a fault is
 * shown once on this device (US-11).
 */
function useReservation() {
  const [reservation, setReservation] = useState<ActiveReservation | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loads, setLoads] = useState(0);

  useEffect(() => {
    let live = true;
    async function load() {
      const active = await currentReservation();
      if (!live) return;
      setReservation(active);
      if (active) return;
      const latest = await latestReservation();
      const text = latest ? endedNotice(latest) : null;
      if (live && latest && text && !seenNotices().includes(latest.id)) {
        markNoticeSeen(latest.id);
        setNotice(text);
      }
    }
    load().catch((e: unknown) => {
      if (live) setError(e instanceof ApiError ? e.message : 'Something went wrong.');
    });
    return () => {
      live = false;
    };
  }, [loads]);

  const reload = useCallback(() => setLoads((n) => n + 1), []);
  const dismissNotice = useCallback(() => setNotice(null), []);

  return { reservation, notice, error, reload, dismissNotice };
}

/** Reservation countdown (US-10, US-11) and the trip in progress (US-08, US-13, US-20, US-38). */
export function MyTrip() {
  const [ended, setEnded] = useState<ApiTrip | null>(null);
  const [cancelled, setCancelled] = useState<ActiveReservation | null>(null);
  const onCancelled = useCallback((ended: ActiveReservation) => {
    if (endedNotice(ended)) markNoticeSeen(ended.id);
    setCancelled(ended);
  }, []);
  const { reservation, notice, error, reload, dismissNotice } = useReservation();
  const trip = useCurrentTrip();

  if (trip && !ended) return <TripInProgress trip={trip} onEnded={setEnded} />;
  if (reservation && !cancelled) {
    return (
      <ReservationCountdown
        reservation={reservation}
        onCancelled={onCancelled}
        onExpired={reload}
      />
    );
  }
  if (ended) {
    return (
      <>
        <PageHead eyebrow="Trip ended" title="Thanks for Sailing with Barkito" />
        <Alert tone="ok">
          The boat is locked and the deposit is released, minus the amount below.
        </Alert>
        <article className="card receipt">
          <header className="row between">
            <h3>
              <span className="code" translate="no">
                {ended.boatCode}
              </span>{' '}
              <TypeChip type={ended.boatType} />
            </h3>
            <p className="small muted">
              {formatDuration(Date.parse(ended.endedAt ?? '') - Date.parse(ended.startedAt))}
            </p>
          </header>
          {ended.price ? (
            <Receipt price={ended.price} />
          ) : (
            <dl className="facts">
              <div className="total">
                <dt>Total</dt>
                <dd>{formatCents(ended.priceCents ?? 0)}</dd>
              </div>
            </dl>
          )}
        </article>
        <div className="row">
          <Link to="/boats" className="btn btn-primary">
            Find Another Boat
          </Link>
          <Link to="/trips" className="btn btn-secondary">
            See All Trips
          </Link>
        </div>
      </>
    );
  }
  return (
    <>
      <PageHead eyebrow="My trip" title="No Boat Yet" />
      {error && <Alert tone="danger">{error}</Alert>}
      {cancelled && (
        <Alert tone={endedNotice(cancelled) ? 'info' : 'ok'}>
          {endedNotice(cancelled) ??
            `Reservation cancelled · ${formatCents(cancelled.holdFeeCents ?? 0)} will be charged`}
        </Alert>
      )}
      {notice && (
        <Alert tone="info">
          <span>{notice}</span>{' '}
          <button type="button" className="btn btn-ghost" onClick={dismissNotice}>
            Dismiss
          </button>
        </Alert>
      )}
      <div className="card">
        <Empty icon={<Ship aria-hidden="true" />} title="You Have No Reservation or Trip">
          <p>Find a boat at a dock near you, or unlock one that is already in front of you.</p>
          <div className="row">
            <Link to="/boats" className="btn btn-primary">
              Find a Boat
            </Link>
            <Link to="/unlock" className="btn btn-secondary">
              Unlock with QR Code
            </Link>
          </div>
        </Empty>
      </div>
    </>
  );
}

interface ReservationCountdownProps {
  reservation: ActiveReservation;
  onCancelled: (ended: ActiveReservation) => void;
  onExpired: () => void;
}

/**
 * The reservation from the REST API, counting down to its expiry (BR8). The user can cancel it
 * after seeing the fee so far (US-11); when the hold runs out, the page loads it again.
 */
function ReservationCountdown({ reservation, onCancelled, onExpired }: ReservationCountdownProps) {
  const now = useNow();
  const [confirming, setConfirming] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);
  const docks = useStore((s) => s.docks);
  const dock = docks.find((d) => d.id === reservation.dockId);

  const startedAt = Date.parse(reservation.startedAt);
  const expiresAt = Date.parse(reservation.expiresAt);
  const holdMs = expiresAt - startedAt;
  const elapsed = Math.max(0, now - startedAt);
  const left = Math.max(0, expiresAt - now);
  const feeSoFar = holdFee(reservation.boatType, elapsed / 1000);
  const progress = Math.min(1, elapsed / holdMs);
  const expired = left === 0;

  useEffect(() => {
    if (!expired) return undefined;
    onExpired();
    // The device clock may run ahead of the server: keep asking until the server expires it.
    const retry = window.setInterval(onExpired, EXPIRY_RETRY_MS);
    return () => window.clearInterval(retry);
  }, [expired, onExpired]);

  async function cancel() {
    setCancelling(true);
    setCancelError(null);
    try {
      onCancelled(await cancelReservation(reservation.id));
    } catch (e) {
      setCancelError(e instanceof ApiError ? e.message : 'Something went wrong.');
      setCancelling(false);
      setConfirming(false);
      // 409: it ended meanwhile (expiry or a fault) or is still being made; show its real state.
      if (e instanceof ApiError && e.status === 409) onExpired();
    }
  }

  const title = dock
    ? `${reservation.boatCode} Is Waiting at ${dock.name}`
    : `${reservation.boatCode} Is Waiting for You`;

  return (
    <>
      <PageHead
        eyebrow="Reservation"
        title={title}
        lead="Walk to the dock and scan the QR code on the boat. If you do not unlock it in time, the reservation expires and you pay the full hold fee."
      />
      <div className="grid-2 grid-split">
        <section className="card countdown-card" aria-labelledby="countdown-title">
          <h2 id="countdown-title" className="visually-hidden">
            Time left
          </h2>
          <div
            className="ring"
            style={{ ['--p' as string]: progress }}
            role="timer"
            aria-label={`${formatClock(left / 1000)} left`}
          >
            <div>
              <span className="ring-time num">{formatClock(left / 1000)}</span>
              <span className="ring-label">left to unlock</span>
            </div>
          </div>
          <dl className="facts">
            <div>
              <dt>Boat</dt>
              <dd>
                <span translate="no">{reservation.boatCode}</span>{' '}
                <TypeChip type={reservation.boatType} />
              </dd>
            </div>
            {dock && (
              <div>
                <dt>Dock</dt>
                <dd>
                  {dock.name} · {dock.district}
                </dd>
              </div>
            )}
            <div>
              <dt>Hold fee so far</dt>
              <dd>{formatCents(feeSoFar)}</dd>
            </div>
          </dl>
          <Link to="/unlock" className="btn btn-primary btn-lg btn-block">
            <QrCode aria-hidden="true" /> Scan the QR Code
          </Link>
          {cancelError && <Alert tone="danger">{cancelError}</Alert>}
          {confirming ? (
            <div className="stack">
              <p>{`Cancel now? Hold fee so far: about ${formatCents(feeSoFar)}`}</p>
              <div className="row">
                <button
                  type="button"
                  className="btn btn-danger"
                  disabled={cancelling}
                  onClick={() => void cancel()}
                >
                  Yes, Cancel
                </button>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setConfirming(false)}
                >
                  Keep It
                </button>
              </div>
            </div>
          ) : (
            <button
              type="button"
              className="btn btn-ghost btn-block"
              onClick={() => setConfirming(true)}
            >
              Cancel Reservation
            </button>
          )}
        </section>
        <CanalMap
          label="Dock of your reserved boat"
          markers={docks.map((d) => ({
            dock: d,
            count: d.id === dock?.id ? 1 : 0,
            tone: d.id === dock?.id ? 'ok' : 'empty',
          }))}
          selectedId={dock?.id}
        />
      </div>
    </>
  );
}

/** How often the trip is read again, so the dock and berths follow the boat (one reading per 5 s). */
const TRIP_REFRESH_MS = 5_000;

/**
 * The user's trip in progress from the REST API (US-13), or null when there is none. It is read
 * again every few seconds, so the dock the boat reached and its free berths show up (BR14); a failed
 * read keeps what was shown.
 */
function useCurrentTrip() {
  const [trip, setTrip] = useState<ApiTrip | null>(null);

  useEffect(() => {
    let live = true;
    const load = () =>
      currentTrip()
        .then((found) => {
          if (live) setTrip(found);
        })
        .catch(() => undefined);
    void load();
    const id = window.setInterval(() => void load(), TRIP_REFRESH_MS);
    return () => {
      live = false;
      window.clearInterval(id);
    };
  }, []);

  return trip;
}

/** The free berths of each dock from the REST API (BR14); empty until they load. */
function useFreeBerths() {
  const [docks, setDocks] = useState<DockFreeBerths[]>([]);

  useEffect(() => {
    let live = true;
    freeBerthsPerDock()
      .then((list) => {
        if (live) setDocks(list);
      })
      .catch(() => {
        if (live) setDocks([]);
      });
    return () => {
      live = false;
    };
  }, []);

  return docks;
}

/** The price of an ended trip, shown apart (BR8, BR11, BR12); overtime and the hold fee only when charged. */
function Receipt({ price }: { price: ApiTripPrice }) {
  return (
    <dl className="facts">
      <div>
        <dt>Unlock fee</dt>
        <dd>{formatCents(price.unlockCents)}</dd>
      </div>
      <div>
        <dt>
          {price.normalMinutes} min × {formatCents(price.minutesCents / price.normalMinutes)}
        </dt>
        <dd>{formatCents(price.minutesCents)}</dd>
      </div>
      {price.overtimeMinutes > 0 && (
        <div>
          <dt>{price.overtimeMinutes} min overtime</dt>
          <dd>{formatCents(price.overtimeCents)}</dd>
        </div>
      )}
      {price.holdFeeCents > 0 && (
        <div>
          <dt>Hold fee</dt>
          <dd>{formatCents(price.holdFeeCents)}</dd>
        </div>
      )}
      <div className="total">
        <dt>Total</dt>
        <dd>{formatCents(price.totalCents)}</dd>
      </div>
    </dl>
  );
}

/**
 * The trip in progress (US-13). Telemetry reports the dock the boat is at, and the user chooses one
 * of its free berths to end the trip in (BR14).
 */
function TripInProgress({ trip, onEnded }: { trip: ApiTrip; onEnded: (t: ApiTrip) => void }) {
  const now = useNow();
  const maxMinutes = trip.maxMinutes;
  const freeDocks = useFreeBerths();
  const [ending, setEnding] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [nearest, setNearest] = useState<NearestDock | null>(null);
  const [chosenBerth, setChosenBerth] = useState('');
  const [reporting, setReporting] = useState(false);
  const [category, setCategory] = useState<ProblemCategory>('ENGINE');
  const [note, setNote] = useState('');
  // The free berths change as the trip is read again: a berth no longer free falls back to the first.
  const berthId = trip.freeBerths.some((b) => b.id === chosenBerth)
    ? chosenBerth
    : (trip.freeBerths[0]?.id ?? '');
  const atADock = trip.dockId !== null;
  const canEnd = atADock && trip.freeBerths.length > 0;

  const startedAt = Date.parse(trip.startedAt);
  const seconds = (now - startedAt) / 1000;
  const minutes = seconds / 60;
  const charges = tripCharges(trip.boatType, seconds, 0, maxMinutes);
  const alert = trip.batteryPercent === null ? 'NONE' : batteryAlert(trip.batteryPercent);
  const warnAt = maxMinutes - WARNING_BEFORE_MAX_MINUTES;

  async function submit(event: FormEvent) {
    event.preventDefault();
    setEnding(true);
    setError(null);
    setNearest(null);
    try {
      const trimmed = note.trim();
      const problem = reporting ? { category, ...(trimmed ? { note: trimmed } : {}) } : undefined;
      onEnded(await endCurrentTrip(berthId, problem));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong. Try again.');
      setNearest(tripEndRefusalOf(e)?.nearestDock ?? null);
      setEnding(false);
    }
  }

  return (
    <>
      <PageHead
        eyebrow="Trip in progress"
        title={`On the Water with ${trip.boatCode}`}
        lead={`Started at ${formatTime(startedAt)}.`}
      />

      {alert !== 'NONE' && (
        <Alert tone="warn">
          <strong>Battery at {trip.batteryPercent} %.</strong> Head to a dock with a free berth on
          the map.
        </Alert>
      )}
      {minutes >= maxMinutes ? (
        <Alert tone="danger">
          You reached the {maxMinutes}-minute maximum. Every extra minute costs{' '}
          {formatCents(PRICES.overtimePerMinute[trip.boatType])}.
        </Alert>
      ) : (
        minutes >= warnAt && (
          <Alert tone="warn">
            {Math.ceil(maxMinutes - minutes)} minutes left before overtime (
            {formatCents(PRICES.overtimePerMinute[trip.boatType])}/min).
          </Alert>
        )
      )}

      <div className="trip-hero">
        <div className="trip-clock">
          <Timer aria-hidden="true" />
          <span className="num" role="timer" aria-label="Trip time">
            {formatClock(seconds)}
          </span>
        </div>
        <dl className="trip-figures">
          <div>
            <dt>So far</dt>
            <dd className="num">{formatCents(charges.total)}</dd>
          </div>
          {trip.batteryPercent !== null && (
            <div>
              <dt>Battery</dt>
              <dd>
                <Battery level={trip.batteryPercent} />
              </dd>
            </div>
          )}
          <div>
            <dt>Overtime from</dt>
            <dd className="num">{maxMinutes} min</dd>
          </div>
        </dl>
      </div>

      <div className="grid-2 grid-split">
        <div className="stack">
          <CanalMap
            label="Docks and free berths"
            markers={freeDocks.map((d) => ({
              dock: { id: d.dockId, name: d.name, x: d.x, y: d.y },
              count: d.freeBerths,
              tone: d.freeBerths > 0 ? 'ok' : 'alert',
            }))}
            highlight={nearest?.dockId ?? null}
          />
          <ul className="small muted" aria-label="Free berths">
            {freeDocks.map((d) => (
              <li key={d.dockId}>
                {d.name} — {d.freeBerths === 0 ? 'full' : `${d.freeBerths} free`}
              </li>
            ))}
          </ul>
        </div>

        <form className="card stack" onSubmit={submit} aria-labelledby="end-title" noValidate>
          <h2 id="end-title">End Your Trip</h2>
          {!atADock ? (
            <p className="small muted">Bring the boat to a dock to end your trip.</p>
          ) : canEnd ? (
            <div className="field">
              <label htmlFor="end-berth">Berth to moor in</label>
              <select
                id="end-berth"
                name="berth"
                className="select"
                value={berthId}
                onChange={(e) => setChosenBerth(e.target.value)}
              >
                {trip.freeBerths.map((berth) => (
                  <option key={berth.id} value={berth.id}>
                    Berth {berth.number}
                  </option>
                ))}
              </select>
            </div>
          ) : (
            <p className="small muted">
              This dock has no free berth. Head to another dock on the map.
            </p>
          )}
          {canEnd && (
            <ProblemReport
              reporting={reporting}
              onReporting={setReporting}
              category={category}
              onCategory={setCategory}
              note={note}
              onNote={setNote}
            />
          )}
          <dl className="facts">
            <div>
              <dt>Unlock fee</dt>
              <dd>{formatCents(charges.unlockFee)}</dd>
            </div>
            <div>
              <dt>
                {charges.normalMinutes} min × {formatCents(PRICES.perMinute[trip.boatType])}
              </dt>
              <dd>{formatCents(charges.normalCost)}</dd>
            </div>
            {charges.overtimeMinutes > 0 && (
              <div>
                <dt>{charges.overtimeMinutes} min overtime</dt>
                <dd>{formatCents(charges.overtimeCost)}</dd>
              </div>
            )}
            <div className="total">
              <dt>If you end now</dt>
              <dd>{formatCents(charges.total)}</dd>
            </div>
          </dl>
          {error && (
            <p className="error" role="alert">
              {error}
              {nearest && (
                <>
                  {' '}
                  Nearest dock with a free berth: {nearest.name} ({nearest.freeBerths} free,{' '}
                  {nearest.distanceMetres} m away).
                </>
              )}
            </p>
          )}
          <button
            type="submit"
            className="btn btn-primary btn-lg btn-block"
            disabled={ending || !canEnd}
          >
            <CheckCircle2 aria-hidden="true" /> End Trip
          </button>
          <p className="small muted row">
            <Clock aria-hidden="true" width={16} height={16} /> A trip in progress at closing time
            continues normally.
          </p>
        </form>
      </div>
      {alert === 'OPERATOR' && (
        <p className="small muted row">
          <BatteryWarning aria-hidden="true" width={16} height={16} /> The operator was alerted and
          can help if you get stuck.
        </p>
      )}
    </>
  );
}

const PROBLEM_CATEGORIES: { value: ProblemCategory; label: string }[] = [
  { value: 'ENGINE', label: 'Engine' },
  { value: 'HULL', label: 'Hull' },
  { value: 'BATTERY', label: 'Battery' },
  { value: 'OTHER', label: 'Other' },
];

/** The most a note may say, as the server accepts (US-38). */
const MAX_NOTE_LENGTH = 1000;

interface ProblemReportProps {
  reporting: boolean;
  onReporting: (reporting: boolean) => void;
  category: ProblemCategory;
  onCategory: (category: ProblemCategory) => void;
  note: string;
  onNote: (note: string) => void;
}

/**
 * US-38: the user can report a problem with the boat as they end the trip, so the next user does
 * not get a broken boat. It sends the boat to repair; the price does not change.
 */
function ProblemReport({
  reporting,
  onReporting,
  category,
  onCategory,
  note,
  onNote,
}: ProblemReportProps) {
  return (
    <div className="stack-sm">
      <label className="row" style={{ gap: 8 }}>
        <input
          type="checkbox"
          checked={reporting}
          onChange={(e) => onReporting(e.target.checked)}
        />
        Report a problem with the boat
      </label>
      {reporting && (
        <>
          <div className="field">
            <label htmlFor="problem-category">What is wrong?</label>
            <select
              id="problem-category"
              className="select"
              value={category}
              onChange={(e) => onCategory(e.target.value as ProblemCategory)}
            >
              {PROBLEM_CATEGORIES.map((c) => (
                <option key={c.value} value={c.value}>
                  {c.label}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="problem-note">Tell us more (optional)</label>
            <textarea
              id="problem-note"
              className="input"
              rows={3}
              maxLength={MAX_NOTE_LENGTH}
              value={note}
              onChange={(e) => onNote(e.target.value)}
            />
          </div>
          <p className="small muted">The boat goes to repair. Your price does not change.</p>
        </>
      )}
    </div>
  );
}
