import { Client } from '@stomp/stompjs';
import { authorizationHeader } from './auth';

/** An alert pushed to the operators over WebSocket (US-24), as the backend sends it. */
export interface OperatorAlert {
  /** TICKET_OVERDUE (US-24) or LOW_BATTERY: a boat on a trip is low on battery (BR7). */
  type: 'TICKET_OVERDUE' | 'LOW_BATTERY';
  /** The id of what the alert is about, such as the overdue ticket. */
  subjectId: string;
  message: string;
  raisedAt: string;
}

/** US-30: what changed on the operator dashboard, so only that part is reloaded. */
export interface DashboardChange {
  what: 'FLEET' | 'TICKETS';
  /** The id of the boat or ticket that changed. */
  subjectId: string;
}

const OPERATOR_ALERTS = '/topic/operator/alerts';
const OPERATOR_DASHBOARD = '/topic/operator/dashboard';
const RECONNECT_MS = 5000;

/** The STOMP endpoint, on the same host as the page (proxied to the backend by Vite and nginx). */
export function brokerUrl(): string {
  const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws';
  return `${scheme}://${window.location.host}/api/v1/ws`;
}

/**
 * Listens to the operator alerts (US-24) and dashboard changes (US-30) on one connection until the
 * returned function is called, reconnecting when the connection drops. The token goes in the STOMP
 * CONNECT frame, never in the URL.
 */
export function listenToOperator(handlers: {
  onAlert: (alert: OperatorAlert) => void;
  onDashboardChange: (change: DashboardChange) => void;
}): () => void {
  const client = new Client({
    brokerURL: brokerUrl(),
    reconnectDelay: RECONNECT_MS,
    // Read on every attempt, so a reconnect sends the current token (refreshed if about to expire).
    beforeConnect: async () => {
      client.connectHeaders = await authorizationHeader();
    },
    onConnect: () => {
      client.subscribe(OPERATOR_ALERTS, (frame) =>
        handlers.onAlert(JSON.parse(frame.body) as OperatorAlert),
      );
      client.subscribe(OPERATOR_DASHBOARD, (frame) =>
        handlers.onDashboardChange(JSON.parse(frame.body) as DashboardChange),
      );
    },
  });
  client.activate();
  return () => void client.deactivate();
}
