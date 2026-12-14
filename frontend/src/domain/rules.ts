import type {
  Boat,
  BoatState,
  BoatType,
  Dock,
  RetirementReason,
  RulesOfUse,
  Ticket,
} from './types';

/** Default values of the business rules (Product Specification 3.2). */
export const RULES = {
  /** BR1: minimum age per boat type. */
  minAge: { STANDARD: 18, XL: 21 } as Record<BoatType, number>,
  /** BR4: passengers per boat type. */
  capacity: { STANDARD: 5, XL: 10 } as Record<BoatType, number>,
  /** BR5: minimum battery for a boat to be booked. */
  minBattery: 30,
  /** BR6: operating hours, in minutes after midnight. */
  opensAt: 8 * 60,
  closesAt: 22 * 60,
  /** BR7: low-battery thresholds during a trip. */
  userWarnBattery: 20,
  operatorAlertBattery: 10,
  /** BR8: a reservation holds the boat for 15 minutes. */
  holdMinutes: 15,
  /** BR12: maximum trip duration and its warnings. */
  maxTripMinutes: 90,
  tripWarnMinutes: [80, 90],
  /** US-04, BRK-321: a dock has at most 10 berths. */
  maxBerthsPerDock: 10,
} as const;

/** Boats in service that a Field Technician must see to (US-21). */
export const ATTENTION_STATES: BoatState[] = [
  'CHARGE_REQUIRED',
  'REPAIR_REQUIRED',
  'TOW_REQUIRED',
  'RETURN_REQUIRED',
];

/** US-30: the boats of one dock, or of the canal when `dock` is null, by what they need. */
export interface DockFleet {
  dock: Dock | null;
  available: number;
  charging: number;
  attention: number;
  /** Every boat there that is not retired. */
  total: number;
}

/**
 * US-30: the fleet by dock, in the order of the docks, then the boats out on the canal if any.
 * Retired boats are left out.
 */
export function fleetByDock(docks: Dock[], boats: Boat[]): DockFleet[] {
  const active = boats.filter((b) => b.state !== 'RETIRED');
  const summary = (dock: Dock | null): DockFleet => {
    const here = active.filter((b) => b.dockId === (dock?.id ?? null));
    return {
      dock,
      available: here.filter((b) => b.state === 'AVAILABLE').length,
      charging: here.filter((b) => b.state === 'CHARGING').length,
      attention: here.filter((b) => ATTENTION_STATES.includes(b.state)).length,
      total: here.length,
    };
  };
  const canal = summary(null);
  return [...docks.map(summary), ...(canal.total > 0 ? [canal] : [])];
}

/**
 * US-26: the limits of the rules of use, as the backend checks them. The maximum trip must be
 * longer than the first overtime warning (BR12); no driver may be younger than 16 (BR1).
 */
export const RULES_OF_USE_LIMITS = { maxTripMinutesFloor: 10, minDriverAgeFloor: 16 } as const;

function minutesOf(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number);
  return h * 60 + m;
}

/**
 * US-26: why the backend would refuse these rules of use, in its own words, or null when they are
 * within the limits. Only for immediate feedback: the backend checks them again.
 */
export function rulesOfUseProblem(r: RulesOfUse): string | null {
  const { maxTripMinutesFloor, minDriverAgeFloor } = RULES_OF_USE_LIMITS;
  if (!(r.maxTripMinutes > maxTripMinutesFloor)) {
    return `The maximum trip duration must be more than ${maxTripMinutesFloor} minutes.`;
  }
  const opens = minutesOf(r.opensAt);
  const closes = minutesOf(r.closesAt);
  if (!(opens < closes)) {
    return 'The operating hours must open before they close, on the same day.';
  }
  if (closes - opens <= RULES.holdMinutes) {
    return `The operating hours must last more than ${RULES.holdMinutes} minutes, to leave time to reserve.`;
  }
  if (Object.values(r.minDriverAge).some((age) => !(age >= minDriverAgeFloor))) {
    return `The minimum driver age must be at least ${minDriverAgeFloor}.`;
  }
  return null;
}

/**
 * US-06, transitions 25 to 28: the states a boat can be retired from, each with the reasons that
 * fit it. The backend enforces the rule; this only fills the form.
 */
export const RETIREMENT_REASONS: Partial<Record<BoatState, RetirementReason[]>> = {
  INACTIVE: ['IRREPARABLE', 'LOST', 'SUNK', 'STOLEN'],
  REPAIR_REQUIRED: ['IRREPARABLE'],
  TOW_REQUIRED: ['LOST', 'SUNK'],
  RETURN_REQUIRED: ['LOST', 'STOLEN'],
};

/**
 * US-24: an open ticket past its SLA deadline (BR18). The backend's mark counts first, so a ticket
 * shows as overdue as soon as the backend alerts, whatever the time on this device.
 */
export function isOverdue(ticket: Ticket, now: number): boolean {
  return !ticket.closedAt && (ticket.overdue === true || ticket.dueAt < now);
}

export function isBookable(boat: Boat): boolean {
  return boat.state === 'AVAILABLE' && boat.battery >= RULES.minBattery;
}

/** BRK-321: how many berths can still be added to a dock. */
export function berthsLeftToAdd(dock: Dock): number {
  return Math.max(0, RULES.maxBerthsPerDock - dock.berths);
}

/**
 * BR14: how many more boats a dock takes: its berths in service without a boat, and no more than
 * its berth limit leaves (US-27). With the dock's berths known (US-41), a boat left in a berth put
 * out of service does not take one of the berths in service.
 */
export function freeBerths(dock: Dock, boats: Boat[]): number {
  const moored = boats.filter((b) => b.dockId === dock.id && b.state !== 'RETIRED');
  const taken = new Set(moored.map((b) => b.berth));
  const freeInService = dock.berthList
    ? dock.berthList.filter((b) => b.inService && !taken.has(b.number)).length
    : dock.berthsInService - moored.length;
  return Math.max(0, Math.min(freeInService, dock.berthLimit - moored.length));
}

function minutesOfDay(date: Date): number {
  return date.getHours() * 60 + date.getMinutes();
}

/** BR6: reservations close one hold (15 min) before closing time: 21:45 accepted, 21:46 refused. */
export function canReserveAt(date: Date): boolean {
  const m = minutesOfDay(date);
  return m >= RULES.opensAt && m <= RULES.closesAt - RULES.holdMinutes;
}

/** BR6: unlocking is accepted until 21:59; at 22:00 it is refused. */
export function canUnlockAt(date: Date): boolean {
  const m = minutesOfDay(date);
  return m >= RULES.opensAt && m < RULES.closesAt;
}

/** BR1: age in whole years on the given date. */
export function ageOn(birthDate: string, on: Date): number {
  const birth = new Date(birthDate);
  let age = on.getFullYear() - birth.getFullYear();
  const beforeBirthday =
    on.getMonth() < birth.getMonth() ||
    (on.getMonth() === birth.getMonth() && on.getDate() < birth.getDate());
  if (beforeBirthday) age -= 1;
  return age;
}

export function meetsMinimumAge(birthDate: string, type: BoatType, on: Date): boolean {
  return ageOn(birthDate, on) >= RULES.minAge[type];
}

/** BR4: passengers cannot exceed the capacity of the boat type. */
export function fitsCapacity(type: BoatType, passengers: number): boolean {
  return passengers >= 1 && passengers <= RULES.capacity[type];
}

export type BatteryAlert = 'NONE' | 'USER' | 'OPERATOR';

/** BR7: ≤ 20 % warns the user; ≤ 10 % also alerts the operator. */
export function batteryAlert(battery: number): BatteryAlert {
  if (battery <= RULES.operatorAlertBattery) return 'OPERATOR';
  if (battery <= RULES.userWarnBattery) return 'USER';
  return 'NONE';
}
