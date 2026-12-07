import { Client } from '@stomp/stompjs';
import { authorizationHeader } from './auth';

/** An alert pushed to the operators over WebSocket (US-24), as the backend sends it. */
export interface OperatorAlert {
  type: 'TICKET_OVERDUE';
  /** The id of what the alert is about, such as the overdue ticket. */
  subjectId: string;
  message: string;
  raisedAt: string;
}

const OPERATOR_ALERTS = '/topic/operator/alerts';
const RECONNECT_MS = 5000;

/** The STOMP endpoint, on the same host as the page (proxied to the backend by Vite and nginx). */
export function brokerUrl(): string {
  const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws';
  return `${scheme}://${window.location.host}/api/v1/ws`;
}

/**
 * Listens to the operator alerts until the returned function is called, reconnecting when the
 * connection drops. The token goes in the STOMP CONNECT frame, never in the URL.
 */
export function listenToOperatorAlerts(onAlert: (alert: OperatorAlert) => void): () => void {
  const client = new Client({
    brokerURL: brokerUrl(),
    reconnectDelay: RECONNECT_MS,
    // Read on every attempt, so a reconnect sends the current token (refreshed if about to expire).
    beforeConnect: async () => {
      client.connectHeaders = await authorizationHeader();
    },
    onConnect: () => {
      client.subscribe(OPERATOR_ALERTS, (frame) =>
        onAlert(JSON.parse(frame.body) as OperatorAlert),
      );
    },
  });
  client.activate();
  return () => void client.deactivate();
}
