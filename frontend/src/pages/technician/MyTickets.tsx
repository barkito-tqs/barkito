import { ArrowLeft, CheckCircle2, ChevronRight, MapPin, Wrench } from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import {
  ApiError,
  addMyTicketNote,
  closeMyTicket,
  freeBerthsOf,
  loadMyTickets,
  recordMyTicketArrival,
  useStore,
  type FreeBerth,
} from '../../api/store';
import { Alert, Badge, Empty, PageHead } from '../../components/ui';
import type { ProblemCategory, ReportedProblem, TechnicianTicket } from '../../domain/types';
import { TICKET_LABEL, formatDuration, formatTime } from '../../lib/format';
import { useNow } from '../../lib/useNow';

/** Less than this left on the SLA deadline is shown as a warning. */
const DUE_SOON_MS = 30 * 60_000;

function DueBadge({ ticket, now }: { ticket: TechnicianTicket; now: number }) {
  if (ticket.dueAt < now)
    return <Badge tone="danger">Overdue {formatDuration(now - ticket.dueAt)}</Badge>;
  return (
    <Badge tone={ticket.dueAt - now < DUE_SOON_MS ? 'warn' : 'info'}>
      Due {formatTime(ticket.dueAt)} · in {formatDuration(ticket.dueAt - now)}
    </Badge>
  );
}

function TypeBadge({ ticket }: { ticket: TechnicianTicket }) {
  return (
    <Badge tone={ticket.type === 'TOW' || ticket.type === 'REPAIR' ? 'danger' : 'warn'} plain>
      {TICKET_LABEL[ticket.type]}
    </Badge>
  );
}

function errorOf(e: unknown): string {
  return e instanceof ApiError ? e.message : 'Something went wrong.';
}

/**
 * US-22: a Field Technician's own open tickets from the REST API, most urgent first. Each one opens
 * on its own page.
 */
export function MyTickets() {
  const now = useNow(30_000);
  const tickets = useStore((s) => s.myTickets);
  const error = useStore((s) => s.myTicketsError);

  useEffect(() => {
    void loadMyTickets();
  }, []);

  return (
    <>
      <PageHead
        eyebrow={`${tickets.length} open`}
        title="My Tickets"
        lead="Ordered by SLA deadline. Leave a ticket open with a note when a repair needs the workshop."
      />
      {error && <Alert tone="danger">{error}</Alert>}
      {tickets.length === 0 ? (
        <div className="card">
          <Empty icon={<Wrench aria-hidden="true" />} title="All Clear">
            <p>No open tickets. New ones show up here as soon as a boat needs you.</p>
          </Empty>
        </div>
      ) : (
        <ol className="card card-tight ticket-rows">
          {tickets.map((t) => (
            <li key={t.id}>
              <Link
                to={`/my-tickets/${t.id}`}
                className={`ticket-row${t.dueAt < now ? ' late' : ''}`}
              >
                <span className="ticket-row-main">
                  <span className="row" style={{ gap: 8 }}>
                    <TypeBadge ticket={t} />
                    <span className="code" translate="no">
                      {t.boatCode}
                    </span>
                  </span>
                  <span className="small muted">
                    {t.notes.length} {t.notes.length === 1 ? 'note' : 'notes'}
                  </span>
                </span>
                <DueBadge ticket={t} now={now} />
                <ChevronRight aria-hidden="true" className="chev" />
              </Link>
            </li>
          ))}
        </ol>
      )}
    </>
  );
}

/** US-22: one of the technician's tickets, with its notes and closing. */
export function TicketDetail() {
  const { ticketId } = useParams();
  const now = useNow(30_000);
  const tickets = useStore((s) => s.myTickets);
  const ticket = tickets.find((t) => t.id === ticketId);

  useEffect(() => {
    void loadMyTickets();
  }, []);

  if (!ticket) {
    return (
      <div className="card">
        <Empty icon={<Wrench aria-hidden="true" />} title="Ticket Not Found">
          <p>It may have been closed or reassigned to another technician.</p>
          <Link className="btn btn-primary" to="/my-tickets">
            Back to My Tickets
          </Link>
        </Empty>
      </div>
    );
  }
  return (
    <>
      <Link to="/my-tickets" className="btn btn-ghost btn-sm back-link">
        <ArrowLeft aria-hidden="true" /> My Tickets
      </Link>
      <TicketCard key={ticket.id} ticket={ticket} now={now} />
    </>
  );
}

function TicketCard({ ticket, now }: { ticket: TechnicianTicket; now: number }) {
  const navigate = useNavigate();
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  /** The berth chosen at a dock; dropped when the boat reports another dock. */
  const [choice, setChoice] = useState({ dockId: ticket.boatDockId, berthId: '' });
  const berthId = choice.dockId === ticket.boatDockId ? choice.berthId : '';
  /** Bumped when a closing is refused, so the free berths are read again. */
  const [closingTries, setClosingTries] = useState(0);
  const late = ticket.dueAt < now;
  const moorsTheBoat = ticket.type === 'TOW' || ticket.type === 'RETURN';
  const waitsForArrival = ticket.type === 'TOW' && ticket.arrivedAt === null;

  async function run(action: () => Promise<void>) {
    setBusy(true);
    try {
      await action();
      setError(null);
    } catch (e) {
      setError(errorOf(e));
    } finally {
      setBusy(false);
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    void run(async () => {
      await addMyTicketNote(ticket.id, note.trim());
      setNote('');
    });
  }

  return (
    <article className={`card ticket-card${late ? ' late' : ''}`}>
      <div className="row between">
        <div className="row">
          <TypeBadge ticket={ticket} />
          <span className="code" translate="no">
            {ticket.boatCode}
          </span>
        </div>
        <DueBadge ticket={ticket} now={now} />
      </div>

      {ticket.onSiteDueAt !== null &&
        (ticket.arrivedAt === null ? (
          <Badge tone={now > ticket.onSiteDueAt ? 'danger' : 'warn'}>
            Be on site by {formatTime(ticket.onSiteDueAt)}
          </Badge>
        ) : (
          <Badge tone={ticket.arrivedAt > ticket.onSiteDueAt ? 'danger' : 'info'}>
            Arrived at {formatTime(ticket.arrivedAt)}
          </Badge>
        ))}

      {ticket.reportedProblem && <ReportedByTheUser problem={ticket.reportedProblem} />}

      {ticket.notes.length > 0 && (
        <ul className="notes">
          {ticket.notes.map((n) => (
            <li key={n.createdAt + n.text}>
              <span className="small muted">{formatTime(n.createdAt)}</span> {n.text}
            </li>
          ))}
        </ul>
      )}

      <form className="note-form" onSubmit={submit}>
        <label className="visually-hidden" htmlFor={`note-${ticket.id}`}>
          Note for {ticket.boatCode}
        </label>
        <input
          id={`note-${ticket.id}`}
          name="note"
          className="input"
          autoComplete="off"
          placeholder="What did you find or do…"
          value={note}
          onChange={(e) => setNote(e.target.value)}
        />
        <button type="submit" className="btn btn-secondary" disabled={busy || !note.trim()}>
          Add Note
        </button>
      </form>

      {error && <Alert tone="danger">{error}</Alert>}

      {waitsForArrival && (
        <button
          type="button"
          className="btn btn-secondary btn-block"
          disabled={busy}
          onClick={() => void run(() => recordMyTicketArrival(ticket.id))}
        >
          <MapPin aria-hidden="true" /> Arrived on Site
        </button>
      )}

      {moorsTheBoat && !waitsForArrival && (
        <BerthPicker
          key={`${ticket.boatDockId}:${closingTries}`}
          dockId={ticket.boatDockId}
          value={berthId}
          onChange={(id) => setChoice({ dockId: ticket.boatDockId, berthId: id })}
        />
      )}

      <button
        type="button"
        className="btn btn-primary btn-block"
        disabled={busy || waitsForArrival || (moorsTheBoat && !berthId)}
        onClick={() =>
          void run(async () => {
            try {
              await closeMyTicket(ticket.id, moorsTheBoat ? berthId : undefined);
            } catch (e) {
              // the berth may have been taken meanwhile: choose again from a fresh list
              setChoice({ dockId: ticket.boatDockId, berthId: '' });
              setClosingTries((n) => n + 1);
              throw e;
            }
            navigate('/my-tickets');
          })
        }
      >
        <CheckCircle2 aria-hidden="true" /> Close Ticket
      </button>
    </article>
  );
}

/**
 * US-25: the free berths of the dock the towed or brought back boat reports being at, to moor it
 * in. A boat still on the canal has no dock, so it cannot be moored yet. The caller remounts it to
 * read the free berths again.
 */
function BerthPicker({
  dockId,
  value,
  onChange,
}: {
  dockId: string | null;
  value: string;
  onChange: (berthId: string) => void;
}) {
  const [berths, setBerths] = useState<FreeBerth[] | null>(null);

  useEffect(() => {
    if (dockId === null) return;
    let current = true;
    freeBerthsOf(dockId)
      .then((free) => current && setBerths(free))
      .catch(() => current && setBerths([]));
    return () => {
      current = false;
    };
  }, [dockId]);

  if (dockId === null) {
    return <Alert tone="warn">The boat does not report being at a dock yet.</Alert>;
  }
  return (
    <div className="stack-sm">
      <label htmlFor="berth">Berth</label>
      <select
        id="berth"
        className="input"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        disabled={berths === null || berths.length === 0}
      >
        <option value="">{berths?.length === 0 ? 'No free berth' : 'Choose a berth'}</option>
        {berths?.map((b) => (
          <option key={b.id} value={b.id}>
            Berth {b.number}
          </option>
        ))}
      </select>
    </div>
  );
}

const CATEGORY_LABEL: Record<ProblemCategory, string> = {
  ENGINE: 'Engine',
  HULL: 'Hull',
  BATTERY: 'Battery',
  OTHER: 'Other',
};

/**
 * US-38: what the end user reported when ending the trip, apart from the technician's own notes.
 * The box stays, empty, when they wrote no note.
 */
function ReportedByTheUser({ problem }: { problem: ReportedProblem }) {
  return (
    <section className="stack-sm" aria-labelledby="reported-title">
      <h3 id="reported-title" className="small">
        Reported by the user
      </h3>
      <Badge tone="warn">{CATEGORY_LABEL[problem.category]}</Badge>
      <p className="input" aria-label="The user's note" style={{ minHeight: '3em', margin: 0 }}>
        {problem.note ?? ''}
      </p>
    </section>
  );
}
