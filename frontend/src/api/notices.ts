import { Client } from '@stomp/stompjs';
import { formatCents } from '../domain/pricing';
import { brokerUrl } from './alerts';
import { authorizationHeader } from './auth';
import { pushNotice } from './store';

/** A warning about the maximum duration of the trip, pushed to the end user over WebSocket (BR12). */
export interface OvertimeWarningNotice {
  type: 'APPROACHING' | 'LIMIT_REACHED';
  tripId: string;
  maxMinutes: number;
  overtimeCentsPerMinute: number;
}

const NOTICES = '/user/queue/notices';
const RECONNECT_MS = 5000;

function show(notice: OvertimeWarningNotice) {
  const perMinute = formatCents(notice.overtimeCentsPerMinute);
  if (notice.type === 'APPROACHING') {
    pushNotice(
      'USER',
      'warning',
      `10 minutes left before overtime. Every minute after ${notice.maxMinutes} costs ${perMinute}.`,
    );
  } else {
    pushNotice(
      'USER',
      'danger',
      `You reached the ${notice.maxMinutes}-minute maximum. Every extra minute costs ${perMinute}.`,
    );
  }
}

/**
 * Listens to the signed-in end user's notices until the returned function is called, reconnecting
 * when the connection drops, and shows each one as a toast. The token goes in the STOMP CONNECT
 * frame, never in the URL.
 */
export function connectNotices(): () => void {
  const client = new Client({
    brokerURL: brokerUrl(),
    reconnectDelay: RECONNECT_MS,
    // Read on every attempt, so a reconnect sends the current token, not the first one.
    beforeConnect: async () => {
      client.connectHeaders = await authorizationHeader();
    },
    onConnect: () => {
      client.subscribe(NOTICES, (frame) => show(JSON.parse(frame.body) as OvertimeWarningNotice));
    },
  });
  client.activate();
  return () => void client.deactivate();
}
