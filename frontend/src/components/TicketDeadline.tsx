import { isOverdue } from '../domain/rules';
import type { Ticket } from '../domain/types';
import { formatDuration, formatTime } from '../lib/format';
import { Badge } from './ui';

/** Less than this left on the SLA deadline is shown as a warning. */
const DUE_SOON_MS = 30 * 60_000;

/** US-21, US-24: a ticket's SLA deadline: met or late once closed, overdue, due soon or due. */
export function TicketDeadline({ ticket, now }: { ticket: Ticket; now: number }) {
  if (ticket.closedAt) {
    const met = ticket.closedAt <= ticket.dueAt;
    return (
      <Badge tone={met ? 'ok' : 'danger'}>
        Closed {formatTime(ticket.closedAt)} · {met ? 'within SLA' : 'late'}
      </Badge>
    );
  }
  if (isOverdue(ticket, now)) {
    return (
      <Badge tone="danger">Overdue by {formatDuration(Math.max(0, now - ticket.dueAt))}</Badge>
    );
  }
  return (
    <Badge tone={ticket.dueAt - now < DUE_SOON_MS ? 'warn' : 'info'}>
      {formatTime(ticket.dueAt)} · in {formatDuration(ticket.dueAt - now)}
    </Badge>
  );
}
