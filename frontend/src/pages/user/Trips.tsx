import { History } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { currentTrip, pastTrips, type ApiPastTrip, type ApiTrip } from '../../api/trips';
import { Alert, Empty, PageHead, Stat } from '../../components/ui';
import { formatCents } from '../../domain/pricing';
import { formatClock } from '../../lib/format';
import { useNow } from '../../lib/useNow';
import { TripReceipt } from './TripReceipt';

const NOT_LOADED = 'Your trips could not be loaded. Try again later.';
/** Shown in a box whose value is not known: still loading, or it could not be loaded. */
const UNKNOWN = '—';

interface Dashboard {
  past: ApiPastTrip[] | null;
  active: ApiTrip | null;
  activeUnavailable: boolean;
  error: string | null;
}

/**
 * The user's past trips and trip in progress from the REST API; `past` is null until loaded, and
 * `activeUnavailable` says the trip in progress could not be read, so it is not shown as none.
 */
function useDashboard(): Dashboard {
  const [dashboard, setDashboard] = useState<Dashboard>({
    past: null,
    active: null,
    activeUnavailable: false,
    error: null,
  });

  useEffect(() => {
    let live = true;
    pastTrips()
      .then((past) => {
        if (live) setDashboard((d) => ({ ...d, past }));
      })
      .catch(() => {
        if (live) setDashboard((d) => ({ ...d, error: NOT_LOADED }));
      });
    currentTrip()
      .then((active) => {
        if (live) setDashboard((d) => ({ ...d, active }));
      })
      .catch(() => {
        if (live) setDashboard((d) => ({ ...d, activeUnavailable: true }));
      });
    return () => {
      live = false;
    };
  }, []);

  return dashboard;
}

/** The running clock of the trip in progress, "None" without one, "Unavailable" when not read. */
function activeValue(active: ApiTrip | null, unavailable: boolean, now: number): string {
  if (active) return formatClock((now - Date.parse(active.startedAt)) / 1000);
  return unavailable ? 'Unavailable' : 'None';
}

/** US-29: active and past trips with their charges. */
export function Trips() {
  const now = useNow();
  const { past, active, activeUnavailable, error } = useDashboard();
  const trips = past ?? [];
  const known = past !== null;
  const spent = trips.reduce((sum, t) => sum + t.price.totalCents, 0);
  const minutes = trips.reduce(
    (sum, t) => sum + (Date.parse(t.endedAt) - Date.parse(t.startedAt)) / 60_000,
    0,
  );

  return (
    <>
      <PageHead
        eyebrow="History"
        title="Your Trips"
        lead="Every trip with its unlock fee, minutes, overtime and hold fee, so you know what you paid and why."
      />

      {error && <Alert tone="danger">{error}</Alert>}

      <dl className="stats">
        <Stat label="Trips" value={known ? trips.length : UNKNOWN} />
        <Stat label="Time on the water" value={known ? `${Math.round(minutes)} min` : UNKNOWN} />
        <Stat label="Spent" value={known ? formatCents(spent) : UNKNOWN} />
        <Stat
          label="Active trip"
          value={activeValue(active, activeUnavailable, now)}
          hint={active ? <Link to="/trip">Open my trip</Link> : undefined}
        />
      </dl>

      {known && trips.length === 0 && (
        <div className="card">
          <Empty icon={<History aria-hidden="true" />} title="No Trips Yet">
            <p>Your trips show up here once you end them at a dock.</p>
          </Empty>
        </div>
      )}
      {trips.length > 0 && (
        <div className="receipts">
          {trips.map((t) => (
            <TripReceipt key={t.id} trip={t} />
          ))}
        </div>
      )}
    </>
  );
}
