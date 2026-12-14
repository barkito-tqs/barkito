import { Download, Sailboat } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { ApiError } from '../../api/http';
import { getKpis, type KpiSummary, type Kpis as KpisOfPeriod } from '../../api/kpis';
import { Alert, Empty, PageHead, Stat } from '../../components/ui';
import { lastDays, previousMonth, today, type Period } from '../../domain/periods';
import { formatDuration, formatPercent } from '../../lib/format';

const PRESETS: { label: string; period: () => Period }[] = [
  { label: 'Last 7 days', period: () => lastDays(7) },
  { label: 'Last 30 days', period: () => lastDays(30) },
  { label: 'Previous month', period: previousMonth },
];

const NO_DATA = 'No data';
const MS_PER_HOUR = 60 * 60 * 1000;
/** From this many days on the bars are too thin to carry their own number. */
const MAX_DAYS_WITH_VALUES = 14;
/** About how many dates fit under the bars. */
const DAY_LABELS = 7;

const dayMonth = new Intl.DateTimeFormat('en-GB', {
  day: 'numeric',
  month: 'short',
  timeZone: 'UTC',
});
const dayMonthYear = new Intl.DateTimeFormat('en-GB', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
});
const average = new Intl.NumberFormat('en-GB', { maximumFractionDigits: 1 });

const formatDay = (day: string) => dayMonth.format(Date.parse(day));
/** A week cut to one day shows that day once. */
const formatWeek = ({ from, to }: Period) =>
  from === to ? formatDay(from) : `${formatDay(from)} – ${formatDay(to)}`;
/** With the year, since a period may cover two. */
const formatPeriod = ({ from, to }: Period) =>
  `${dayMonthYear.format(Date.parse(from))} – ${dayMonthYear.format(Date.parse(to))}`;
const formatHours = (hours: number) => formatDuration(hours * MS_PER_HOUR);
const percentOrNoData = (ratio: number | null) =>
  ratio === null ? NO_DATA : formatPercent(ratio, 1);
const hoursOrNoData = (hours: number | null) => (hours === null ? NO_DATA : formatHours(hours));
const count = (n: number, noun: string) => `${n} ${noun}${n === 1 ? '' : 's'}`;

const messageOf = (e: unknown) => (e instanceof ApiError ? e.message : 'Something went wrong.');

type Answer = { period: Period; kpis?: KpisOfPeriod; error?: string };

/** US-31: the business KPIs of the period the client manager chooses, to report to the city. */
export function Kpis() {
  const [period, setPeriod] = useState<Period>(PRESETS[0].period);
  const [answer, setAnswer] = useState<Answer | null>(null);
  // The figures of another period are never shown under the one being loaded.
  const current = answer?.period === period ? answer : null;
  const kpis = current?.kpis;

  useEffect(() => {
    let live = true;
    getKpis(period)
      .then((loaded) => {
        if (live) setAnswer({ period, kpis: loaded });
      })
      .catch((e: unknown) => {
        if (live) setAnswer({ period, error: messageOf(e) });
      });
    return () => {
      live = false;
    };
  }, [period]);

  return (
    <>
      <PageHead
        eyebrow="Municipality of Ria Nova"
        title="Service KPIs"
        lead="Evidence for the report to the city council."
        actions={
          <button
            type="button"
            className="btn btn-secondary"
            disabled={!kpis}
            onClick={() => kpis && exportCsv(kpis)}
          >
            <Download aria-hidden="true" /> Export CSV
          </button>
        }
      />
      <PeriodPicker
        key={`${period.from} ${period.to}`}
        period={period}
        onChange={(chosen) => setPeriod(chosen)}
      />
      {!current && (
        <p className="small muted" role="status">
          Loading the KPIs…
        </p>
      )}
      {current?.error && <Alert tone="danger">{current.error}</Alert>}
      {kpis && <Figures kpis={kpis} />}
    </>
  );
}

function PeriodPicker({
  period,
  onChange,
}: {
  period: Period;
  onChange: (period: Period) => void;
}) {
  const [draft, setDraft] = useState(period);

  function submit(event: FormEvent) {
    event.preventDefault();
    onChange({ ...draft });
  }

  return (
    <form className="row kpi-period" aria-label="Period" onSubmit={submit}>
      <div className="segmented" role="group" aria-label="Shortcuts">
        {PRESETS.map(({ label, period: presetPeriod }) => {
          const preset = presetPeriod();
          return (
            <button
              key={label}
              type="button"
              aria-pressed={preset.from === period.from && preset.to === period.to}
              onClick={() => onChange(preset)}
            >
              {label}
            </button>
          );
        })}
      </div>
      <div className="row">
        <label className="small" htmlFor="kpis-from">
          From
        </label>
        <input
          id="kpis-from"
          className="input"
          type="date"
          required
          max={today()}
          value={draft.from}
          onChange={(e) => setDraft({ ...draft, from: e.target.value })}
        />
      </div>
      <div className="row">
        <label className="small" htmlFor="kpis-to">
          To
        </label>
        <input
          id="kpis-to"
          className="input"
          type="date"
          required
          max={today()}
          value={draft.to}
          onChange={(e) => setDraft({ ...draft, to: e.target.value })}
        />
      </div>
      <button type="submit" className="btn btn-primary">
        Show
      </button>
    </form>
  );
}

function Figures({ kpis }: { kpis: KpisOfPeriod }) {
  const { total } = kpis;
  return (
    <>
      <dl className="stats">
        <Stat
          label="Utilisation"
          value={percentOrNoData(total.utilisation)}
          hint={`of ${count(kpis.boatsInService, 'boat')} in service`}
        />
        <Stat
          label="Availability"
          value={percentOrNoData(total.availability)}
          hint={`${total.ticketsClosedInTime} of ${count(total.ticketsDue, 'ticket')} within the SLA`}
        />
        <Stat
          label="Trips per day"
          value={average.format(total.tripsPerDay)}
          hint={count(total.trips, 'trip')}
        />
        <Stat
          label="Time to repair"
          value={hoursOrNoData(total.averageRepairHours)}
          hint={`SLA ${formatHours(kpis.repairDeadlineHours)}`}
        />
      </dl>
      <TripsPerDay kpis={kpis} />
      <Weeks weeks={kpis.weeks} />
      <p className="small muted">
        Utilisation is the time on trips of the boats now in service over their operating hours.
        Availability is the share of tickets closed by their SLA deadline. Time to repair counts
        operating hours only.
      </p>
    </>
  );
}

function TripsPerDay({ kpis }: { kpis: KpisOfPeriod }) {
  const days = kpis.tripsPerDay;
  const max = Math.max(...days.map((d) => d.trips));
  const dense = days.length > MAX_DAYS_WITH_VALUES;
  const labelEvery = Math.ceil(days.length / DAY_LABELS);

  return (
    <section className="card" aria-labelledby="trips-title">
      <div className="card-head">
        <h2 id="trips-title">Trips per Day</h2>
        <p>
          {formatPeriod(kpis)} · {count(kpis.total.trips, 'trip')}
        </p>
      </div>
      {max === 0 ? (
        <Empty icon={<Sailboat aria-hidden="true" />} title="No trips in this period" />
      ) : (
        <ol className={`bars${dense ? ' bars-dense' : ''}`} aria-label="Trips per day">
          {days.map((d, i) => (
            <li key={d.day} title={`${formatDay(d.day)}: ${count(d.trips, 'trip')}`}>
              <span className="visually-hidden">
                {formatDay(d.day)}: {count(d.trips, 'trip')}
              </span>
              <span className="bar-value num" aria-hidden="true">
                {dense ? '' : d.trips}
              </span>
              <span
                className="bar"
                style={{ height: `${(d.trips / max) * 100}%` }}
                aria-hidden="true"
              />
              <span className="bar-label" aria-hidden="true">
                {i % labelEvery === 0 ? formatDay(d.day) : ''}
              </span>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

function Weeks({ weeks }: { weeks: KpiSummary[] }) {
  return (
    <div className="table-wrap">
      <table className="table table-cards">
        <caption className="visually-hidden">KPIs per week</caption>
        <thead>
          <tr>
            <th scope="col">Week</th>
            <th scope="col" className="right">
              Utilisation
            </th>
            <th scope="col" className="right">
              Availability
            </th>
            <th scope="col" className="right">
              Trips
            </th>
            <th scope="col" className="right">
              Trips per day
            </th>
            <th scope="col" className="right">
              Time to repair
            </th>
          </tr>
        </thead>
        <tbody>
          {weeks.map((week) => (
            <tr key={week.from}>
              <td data-label="Week">{formatWeek(week)}</td>
              <td data-label="Utilisation" className="num">
                {percentOrNoData(week.utilisation)}
              </td>
              <td data-label="Availability" className="num">
                {percentOrNoData(week.availability)}
              </td>
              <td data-label="Trips" className="num">
                {week.trips}
              </td>
              <td data-label="Trips per day" className="num">
                {average.format(week.tripsPerDay)}
              </td>
              <td data-label="Time to repair" className="num">
                {hoursOrNoData(week.averageRepairHours)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

const CSV_HEADER = [
  'scope',
  'from',
  'to',
  'trips',
  'trips_per_day',
  'utilisation_percent',
  'tickets_due',
  'tickets_closed_in_time',
  'availability_percent',
  'repairs_closed',
  'average_repair_hours',
];

type Cell = string | number | null;

/** At most 2 decimals; no data is empty. */
const decimal = (value: number | null) => (value === null ? null : Number(value.toFixed(2)));
const percent = (ratio: number | null) => decimal(ratio === null ? null : ratio * 100);

const summaryRow = (scope: 'period' | 'week', s: KpiSummary): Cell[] => [
  scope,
  s.from,
  s.to,
  s.trips,
  decimal(s.tripsPerDay),
  percent(s.utilisation),
  s.ticketsDue,
  s.ticketsClosedInTime,
  percent(s.availability),
  s.repairsClosed,
  decimal(s.averageRepairHours),
];

/** A Portuguese Excel splits the columns at semicolons and reads decimals with a comma. */
const CSV_SEPARATOR = ';';
const csvCell = (cell: Cell) =>
  typeof cell === 'number' ? String(cell).replace('.', ',') : (cell ?? '');

/** One table: the whole period, then each week, then each day, which has only its trips. */
function toCsv(kpis: KpisOfPeriod): string {
  const rows: Cell[][] = [
    CSV_HEADER,
    summaryRow('period', kpis.total),
    ...kpis.weeks.map((week) => summaryRow('week', week)),
    ...kpis.tripsPerDay.map(({ day, trips }) =>
      CSV_HEADER.map((_, i) => ['day', day, day, trips][i] ?? null),
    ),
  ];
  return rows.map((row) => row.map(csvCell).join(CSV_SEPARATOR)).join('\n');
}

function exportCsv(kpis: KpisOfPeriod) {
  const url = URL.createObjectURL(new Blob([toCsv(kpis)], { type: 'text/csv' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `barkito-kpis-${kpis.from}-to-${kpis.to}.csv`;
  link.click();
  URL.revokeObjectURL(url);
}
