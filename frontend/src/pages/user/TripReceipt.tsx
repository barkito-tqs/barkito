import type { ApiPastTrip } from '../../api/trips';
import { TypeChip } from '../../components/ui';
import { formatCents } from '../../domain/pricing';
import { formatDateTime, formatDuration } from '../../lib/format';

/** Said in place of a dock the trip has no name for. */
const START_DOCK_NOT_RECORDED = 'Start dock not recorded';
const ENDED_ON_THE_CANAL = 'Ended on the canal';

function Dock({ name, missing }: { name: string | null; missing: string }) {
  return name ?? <span className="muted">{missing}</span>;
}

/**
 * An ended trip with its charges as they were made, apart: unlock fee, minutes, overtime, hold fee
 * and recovery fee, then the total (US-29, BR8, BR11, BR12, BR15).
 */
export function TripReceipt({ trip }: { trip: ApiPastTrip }) {
  const startedAt = Date.parse(trip.startedAt);
  const endedAt = Date.parse(trip.endedAt);
  const { price } = trip;

  return (
    <article className="card receipt">
      <header className="row between">
        <div>
          <h3>
            <Dock name={trip.startDock} missing={START_DOCK_NOT_RECORDED} /> →{' '}
            <Dock name={trip.endDock} missing={ENDED_ON_THE_CANAL} />
          </h3>
          <p className="small muted">
            {formatDateTime(startedAt)} · {formatDuration(endedAt - startedAt)}
          </p>
        </div>
        <span className="row">
          <span className="code" translate="no">
            {trip.boatCode}
          </span>
          <TypeChip type={trip.boatType} />
        </span>
      </header>
      <dl className="facts">
        <div>
          <dt>Unlock fee</dt>
          <dd>{formatCents(price.unlockCents)}</dd>
        </div>
        <div>
          <dt>{price.normalMinutes} min</dt>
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
        {price.recoveryFeeCents > 0 && (
          <div>
            <dt>Recovery fee</dt>
            <dd>{formatCents(price.recoveryFeeCents)}</dd>
          </div>
        )}
        <div className="total">
          <dt>Total</dt>
          <dd>{formatCents(price.totalCents)}</dd>
        </div>
      </dl>
    </article>
  );
}
