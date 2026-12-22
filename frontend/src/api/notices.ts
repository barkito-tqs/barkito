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

/**
 * The trip ended without the end user ending it at a berth: BR16 because the boat ran out of
 * battery or broke down on the canal, or BR15 because it was left still and abandoned.
 * `recoveryFeeCents` is 0 for BR16 reasons and for an abandoned trip that ended at a dock.
 */
export interface TripEndedNotice {
  type: 'TRIP_ENDED';
  tripId: string;
  reason: 'BATTERY_EMPTY' | 'BOAT_FAULT' | 'ABANDONED';
  priceCents: number;
  recoveryFeeCents: number;
}

/** BR15: the boat has not moved during the trip; it ends if it stays still for 5 more minutes. */
export interface AbandonWarningNotice {
  type: 'ABANDON_WARNING';
  tripId: string;
  stationarySince: string;
  recoveryFeeCents: number;
}

/** Every notice pushed to the end user, told apart by its type. */
export type TripNotice =
  OvertimeWarningNotice | LowBatteryNotice | TripEndedNotice | AbandonWarningNotice;

const NOTICES = '/user/queue/notices';
const RECONNECT_MS = 5000;

/** BR15: minutes still before the end user is warned, and before the trip ends. */
const ABANDON_WARN_MINUTES = 5;
const ABANDON_END_MINUTES = 10;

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

function abandonWarningText({ recoveryFeeCents }: AbandonWarningNotice): string {
  return (
    `Your boat has not moved for ${ABANDON_WARN_MINUTES} minutes. If it stays still for` +
    ` ${ABANDON_END_MINUTES - ABANDON_WARN_MINUTES} more, your trip ends and you pay until it` +
    ` stopped, plus a ${formatCents(recoveryFeeCents)} recovery fee if it is outside a dock.`
  );
}

function abandonedTripText({ priceCents, recoveryFeeCents }: TripEndedNotice): string {
  const end = `Your boat was left still for ${ABANDON_END_MINUTES} minutes, so your trip has ended.`;
  if (recoveryFeeCents > 0) {
    return (
      `${end} You paid ${formatCents(priceCents)}, including a ${formatCents(recoveryFeeCents)}` +
      ' recovery fee. A technician will bring the boat back.'
    );
  }
  return `${end} You paid ${formatCents(priceCents)}. The boat stays at the dock.`;
}

function tripEndedText(notice: TripEndedNotice): string {
  if (notice.reason === 'ABANDONED') return abandonedTripText(notice);
  const cause = notice.reason === 'BATTERY_EMPTY' ? 'ran out of battery' : 'broke down';
  return (
    `Your boat ${cause}, so your trip has ended. You paid ${formatCents(notice.priceCents)}, with` +
    ' no towing fee. The boat will be towed back to a dock.'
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
  if (notice.type === 'ABANDON_WARNING') {
    pushNotice('USER', 'warning', abandonWarningText(notice));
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
