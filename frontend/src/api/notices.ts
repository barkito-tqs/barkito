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

/** BR7, BR14: the battery of the user's boat is low; where to go, as the backend chose it. */
export interface LowBatteryNotice {
  type: 'LOW_BATTERY';
  tripId: string;
  batteryPercent: number;
  advice: 'NEAREST_WITH_FREE_BERTH' | 'NEAREST_FULL' | 'TRIP_START' | 'NONE';
  /** The dock to go to; null with NONE. */
  dock: string | null;
  freeBerths: number;
}

/** BR16: the trip ended on the canal because the boat ran out of battery or broke down. */
export interface TripEndedNotice {
  type: 'TRIP_ENDED';
  tripId: string;
  reason: 'BATTERY_EMPTY' | 'BOAT_FAULT';
  priceCents: number;
}

/** Every notice pushed to the end user, told apart by its type. */
export type TripNotice = OvertimeWarningNotice | LowBatteryNotice | TripEndedNotice;

const NOTICES = '/user/queue/notices';
const RECONNECT_MS = 5000;

function lowBatteryText({ batteryPercent, advice, dock, freeBerths }: LowBatteryNotice): string {
  const battery = `Battery at ${batteryPercent} %.`;
  switch (advice) {
    case 'NEAREST_WITH_FREE_BERTH':
      return `${battery} Head to ${dock} now: ${freeBerths} free ${freeBerths === 1 ? 'berth' : 'berths'}.`;
    case 'NEAREST_FULL':
      return (
        `${battery} Head to ${dock} now. Its berths are all taken at the moment; wait close to it` +
        ' and end your trip as soon as one is free. The operator has been told.'
      );
    case 'TRIP_START':
      return `${battery} Head back to ${dock}, where your trip started.`;
    case 'NONE':
      return `${battery} Head back to the nearest dock now.`;
  }
}

function tripEndedText({ reason, priceCents }: TripEndedNotice): string {
  const cause = reason === 'BATTERY_EMPTY' ? 'ran out of battery' : 'broke down';
  return (
    `Your boat ${cause}, so your trip has ended. You paid ${formatCents(priceCents)}, with no` +
    ' towing fee. The boat will be towed back to a dock.'
  );
}

/** Shows a notice pushed to the end user as a toast. */
export function showNotice(notice: TripNotice) {
  if (notice.type === 'LOW_BATTERY') {
    pushNotice('USER', 'warning', lowBatteryText(notice));
    return;
  }
  if (notice.type === 'TRIP_ENDED') {
    pushNotice('USER', 'danger', tripEndedText(notice));
    return;
  }
  showOvertime(notice);
}

function showOvertime(notice: OvertimeWarningNotice) {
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
      client.subscribe(NOTICES, (frame) => showNotice(JSON.parse(frame.body) as TripNotice));
    },
  });
  client.activate();
  return () => void client.deactivate();
}
