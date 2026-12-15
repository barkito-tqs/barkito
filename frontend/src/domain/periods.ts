/** Days from `from` to `to`, both included, as `yyyy-MM-dd`. */
export interface Period {
  from: string;
  to: string;
}

/** The service runs on Lisbon time, whatever the zone of the browser. */
const SERVICE_ZONE = 'Europe/Lisbon';
const MS_PER_DAY = 24 * 60 * 60 * 1000;

/** The Swedish locale writes dates as yyyy-MM-dd. */
const isoDay = new Intl.DateTimeFormat('sv-SE', { timeZone: SERVICE_ZONE });

const toIso = (utcMs: number) => new Date(utcMs).toISOString().slice(0, 10);

export function today(now = Date.now()): string {
  return isoDay.format(now);
}

/** The last `days` days, today included. */
export function lastDays(days: number): Period {
  const to = today();
  return { from: toIso(Date.parse(to) - (days - 1) * MS_PER_DAY), to };
}

/** The calendar month before this one. */
export function previousMonth(): Period {
  const [year, month] = today().split('-').map(Number);
  // Months count from 0 in Date.UTC, and day 0 is the last day of the month before.
  return { from: toIso(Date.UTC(year, month - 2, 1)), to: toIso(Date.UTC(year, month - 1, 0)) };
}
