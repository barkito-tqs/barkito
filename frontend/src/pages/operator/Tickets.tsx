import { Ticket as TicketIcon } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError, loadTechnicians, loadTickets, reassignTicket, useStore } from '../../api/store';
import { Pagination, usePage } from '../../components/Pagination';
import { Alert, Badge, Empty, PageHead, Stat } from '../../components/ui';
import { isOverdue } from '../../domain/rules';
import type { Ticket } from '../../domain/types';
import { TICKET_LABEL, formatDuration, formatTime } from '../../lib/format';
import { useNow } from '../../lib/useNow';

/** Tickets from the API have a UUID; its first characters are enough to tell them apart here. */
const SHORT_ID_LENGTH = 8;
/** Less than this left on the SLA deadline is shown as a warning. */
const DUE_SOON_MS = 30 * 60_000;

/**
 * US-21, US-23, US-24: tickets from the REST API with technician and SLA deadline; overdue ones
 * stand out, and an open ticket can be handed to another technician.
 */
export function Tickets() {
  const now = useNow(30_000);
  const tickets = useStore((s) => s.tickets);
  const error = useStore((s) => s.ticketsError);
  const technicians = useStore((s) => s.technicians);
  const boats = useStore((s) => s.boats);
  const docks = useStore((s) => s.docks);
  const [params] = useSearchParams();
  const showClosed = params.get('view') === 'closed';
  const [reassignError, setReassignError] = useState<string | null>(null);

  const list = tickets
    .filter((t) => (showClosed ? t.closedAt : !t.closedAt))
    .sort((a, b) => (showClosed ? (b.closedAt ?? 0) - (a.closedAt ?? 0) : a.dueAt - b.dueAt));
  const { page, pages, rows } = usePage(list);
  const open = tickets.filter((t) => !t.closedAt);
  const overdue = open.filter((t) => isOverdue(t, now));

  useEffect(() => {
    void loadTickets();
    void loadTechnicians();
  }, []);

  async function reassign(ticketId: string, technicianId: string) {
    setReassignError(null);
    try {
      await reassignTicket(ticketId, technicianId);
    } catch (e) {
      setReassignError(e instanceof ApiError ? e.message : 'The ticket could not be reassigned.');
    }
  }

  const technicianOf = (t: Ticket) =>
    t.technicianName ?? technicians.find((x) => x.id === t.technicianId)?.name ?? 'Unassigned';

  return (
    <>
      <PageHead
        eyebrow="Maintenance"
        title="Tickets"
        lead="Tickets open and are assigned automatically when a boat needs a technician. Reassign one when its technician is unavailable."
      />
      {error && <Alert tone="danger">{error}</Alert>}
      {reassignError && <Alert tone="danger">{reassignError}</Alert>}
      <dl className="stats">
        <Stat label="Open" value={open.length} />
        <Stat
          label="Overdue"
          value={overdue.length}
          hint={overdue.length ? 'SLA breached' : 'All within SLA'}
        />
        <Stat
          label="Tow"
          value={open.filter((t) => t.type === 'TOW').length}
          hint="on site in 30 min"
        />
        <Stat
          label="Repair"
          value={open.filter((t) => t.type === 'REPAIR').length}
          hint="24 h SLA"
        />
      </dl>

      <nav className="segmented" aria-label="Ticket view">
        <Link to="?" aria-current={!showClosed ? 'true' : undefined} replace>
          Open
        </Link>
        <Link to="?view=closed" aria-current={showClosed ? 'true' : undefined} replace>
          Closed
        </Link>
      </nav>

      {list.length === 0 ? (
        <div className="card">
          <Empty
            icon={<TicketIcon aria-hidden="true" />}
            title={showClosed ? 'No Closed Tickets Yet' : 'No Open Tickets'}
          />
        </div>
      ) : (
        <div className="table-wrap">
          <table className="table table-cards">
            <thead>
              <tr>
                <th scope="col">Ticket</th>
                <th scope="col">Boat</th>
                <th scope="col">Deadline</th>
                <th scope="col">Technician</th>
                <th scope="col">Last note</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((t) => {
                const boat = boats.find((b) => b.id === t.boatId);
                // Shown only for a boat the page knows; the fleet comes from the API with BRK-678.
                const dock =
                  boat && (docks.find((d) => d.id === boat.dockId)?.name ?? 'On the canal');
                const late = isOverdue(t, now);
                return (
                  <tr key={t.id} className={late ? 'row-late' : undefined}>
                    <td data-label="Ticket">
                      <span className="cell-stack">
                        <span className="code" title={t.id}>
                          {t.id.slice(0, SHORT_ID_LENGTH)}
                        </span>
                        <span className="small muted">{TICKET_LABEL[t.type]}</span>
                      </span>
                    </td>
                    <td data-label="Boat">
                      <span className="cell-stack">
                        <span className="code" translate="no">
                          {t.boatCode ?? boat?.code}
                        </span>
                        {dock && <span className="small muted">{dock}</span>}
                      </span>
                    </td>
                    <td data-label="Deadline">
                      <span className="cell-stack">
                        {t.closedAt ? (
                          <Badge tone={t.closedAt <= t.dueAt ? 'ok' : 'danger'}>
                            Closed {formatTime(t.closedAt)} ·{' '}
                            {t.closedAt <= t.dueAt ? 'within SLA' : 'late'}
                          </Badge>
                        ) : late ? (
                          <Badge tone="danger">
                            Overdue by {formatDuration(Math.max(0, now - t.dueAt))}
                          </Badge>
                        ) : (
                          <Badge tone={t.dueAt - now < DUE_SOON_MS ? 'warn' : 'info'}>
                            {formatTime(t.dueAt)} · in {formatDuration(t.dueAt - now)}
                          </Badge>
                        )}
                        {!t.closedAt && t.onSiteDueAt != null && (
                          <span className="small muted">
                            On site by {formatTime(t.onSiteDueAt)}
                          </span>
                        )}
                      </span>
                    </td>
                    <td data-label="Technician">
                      {t.closedAt ? (
                        technicianOf(t)
                      ) : (
                        <>
                          <label className="visually-hidden" htmlFor={`assign-${t.id}`}>
                            Technician for ticket {t.id.slice(0, SHORT_ID_LENGTH)}
                          </label>
                          <select
                            id={`assign-${t.id}`}
                            className="select select-compact"
                            value={t.technicianId ?? ''}
                            onChange={(e) => void reassign(t.id, e.target.value)}
                          >
                            {t.technicianId === null && (
                              <option value="" disabled>
                                Unassigned
                              </option>
                            )}
                            {technicians.map((x) => (
                              <option key={x.id} value={x.id}>
                                {x.name}
                              </option>
                            ))}
                          </select>
                        </>
                      )}
                    </td>
                    <td className="small muted note-cell" data-label="Last note">
                      {t.notes.at(-1) ?? '—'}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
      <Pagination page={page} pages={pages} total={list.length} noun="tickets" />
    </>
  );
}
