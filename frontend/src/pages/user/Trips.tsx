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

interface Dashboard {
  past: ApiPastTrip[] | null;
  active: ApiTrip | null;
  error: string | null;
}

/** The user's past trips and trip in progress from the REST API; `past` is null until loaded. */
function useDashboard(): Dashboard {
  const [dashboard, setDashboard] = useState<Dashboard>({ past: null, active: null, error: null });

  useEffect(() => {
    let live = true;
    pastTrips()
      .then((past) => {
        if (live) setDashboard((d) => ({ ...d, past }));
      })
      .catch(() => {
        if (live) setDashboard((d) => ({ ...d, past: [], error: NOT_LOADED }));
      });
    currentTrip()
      .then((active) => {
        if (live) setDashboard((d) => ({ ...d, active }));
      })
      .catch(() => undefined);
    return () => {
      live = false;
    };
  }, []);

  return dashboard;
}

/** US-29: active and past trips with their charges. */
export function Trips() {
  const now = useNow();
  const { past, active, error } = useDashboard();
  const trips = past ?? [];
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
        <Stat label="Trips" value={trips.length} />
        <Stat label="Time on the water" value={`${Math.round(minutes)} min`} />
        <Stat label="Spent" value={formatCents(spent)} />
        <Stat
          label="Active trip"
          value={active ? formatClock((now - Date.parse(active.startedAt)) / 1000) : 'None'}
          hint={active ? <Link to="/trip">Open my trip</Link> : undefined}
        />
      </dl>

      {past !== null && trips.length === 0 && !error && (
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
