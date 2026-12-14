export type BoatType = 'STANDARD' | 'XL';

/** US-28: the SLA deadline of each ticket type, in whole minutes, as the API serves it (BR18). */
export interface SlaDeadlines {
  deadlineMinutes: Record<TicketType, number>;
}

/** US-26: the rules of use the client manager sets; times are "HH:mm". */
export interface RulesOfUse {
  maxTripMinutes: number;
  opensAt: string;
  closesAt: string;
  minDriverAge: Record<BoatType, number>;
}

/** Boat lifecycle states (Product Specification 3.3). */
export type BoatState =
  | 'INACTIVE'
  | 'CHARGING'
  | 'AVAILABLE'
  | 'RESERVED'
  | 'IN_USE'
  | 'CHARGE_REQUIRED'
  | 'REPAIR_REQUIRED'
  | 'TOW_REQUIRED'
  | 'RETURN_REQUIRED'
  | 'RETIRED';

/** The five roles of the specification (US-02). */
export const ROLES = ['END_USER', 'OPERATOR', 'TECHNICIAN', 'CLIENT_MANAGER', 'ADMIN'] as const;

export type Role = (typeof ROLES)[number];

export interface Dock {
  id: string;
  name: string;
  district: string;
  latitude: number;
  longitude: number;
  /** Position on the canal map, in map units (0–1000 × 0–600), from the latitude and longitude. */
  x: number;
  y: number;
  /** The physical berths. */
  berths: number;
  /** US-27: the most boats the client lets moor there (BR14). */
  berthLimit: number;
  berthsInService: number;
  /** US-41: each berth, by number; only when the dock comes from the REST API. */
  berthList?: DockBerth[];
}

/** US-41: one berth of a dock; one out of service has failed and takes no boat. */
export interface DockBerth {
  id: string;
  number: number;
  inService: boolean;
}

/** US-06: why the operator retired a boat. */
export type RetirementReason = 'IRREPARABLE' | 'LOST' | 'SUNK' | 'STOLEN';

export interface Boat {
  id: string;
  code: string;
  type: BoatType;
  state: BoatState;
  battery: number;
  dockId: string | null;
  berth: number | null;
  /** The berth a boat from the API is moored in, with the dock it belongs to. */
  mooredIn?: { id: string; number: number; dockId: string } | null;
  pluggedIn: boolean;
  /** Code printed below the boat's QR code (US-12). */
  unlockCode: string;
  reservedBy: string | null;
  /** True for a boat from the API that has sent no telemetry yet, so its battery is unknown. */
  awaitingTelemetry?: boolean;
}

export interface Reservation {
  id: string;
  boatId: string;
  userId: string;
  startedAt: number;
}

export interface Trip {
  id: string;
  boatId: string;
  userId: string;
  startedAt: number;
  endedAt: number | null;
  passengers: number;
  holdSeconds: number;
  fromDockId: string;
  toDockId: string | null;
  /** Charges in cents, set when the trip ends. */
  totalCents: number | null;
}

export type TicketType = 'CHARGE' | 'REPAIR' | 'TOW' | 'RETURN';

export interface Ticket {
  id: string;
  type: TicketType;
  boatId: string;
  /** Null when no technician could be assigned (BR17). */
  technicianId: string | null;
  /** Given by the API with the ticket; the mock looks the boat and technician up instead. */
  boatCode?: string | null;
  technicianName?: string | null;
  openedAt: number;
  dueAt: number;
  /** TOW only: when the technician must be on site (BR18). */
  onSiteDueAt?: number | null;
  closedAt: number | null;
  /** Marked by the backend once the ticket missed its SLA deadline (US-24); the mock leaves it out. */
  overdue?: boolean;
  notes: string[];
}

/** A note a Field Technician wrote on a ticket (US-22). */
export interface TicketNote {
  text: string;
  createdAt: number;
}

/** A ticket of the signed-in Field Technician, from the REST API (US-22). */
export interface TechnicianTicket {
  id: string;
  type: TicketType;
  boatId: string;
  boatCode: string | null;
  openedAt: number;
  dueAt: number;
  /** TOW only (BR18). */
  onSiteDueAt: number | null;
  /** US-25: TOW only; when the technician arrived on site. */
  arrivedAt: number | null;
  /** US-25: the dock the boat reports being at, where a towed or brought back boat is moored. */
  boatDockId: string | null;
  closedAt: number | null;
  notes: TicketNote[];
  /** US-38: what the end user reported when ending a trip; null when nobody did. */
  reportedProblem: ReportedProblem | null;
}

/** US-38: what the end user says is wrong with the boat. */
export type ProblemCategory = 'ENGINE' | 'HULL' | 'BATTERY' | 'OTHER';

/** US-38: a problem reported by the end user; the note is null when they wrote none. */
export interface ReportedProblem {
  category: ProblemCategory;
  note: string | null;
}

export interface Technician {
  id: string;
  name: string;
  /** The one dock the technician is in charge of; a dock has at most one (BR17). */
  dockId: string;
}

/** A saved card as the payment provider describes it (US-16). */
export interface CardSummary {
  brand: string;
  last4: string;
  expiryMonth: number;
  expiryYear: number;
}

export interface User {
  id: string;
  name: string;
  email: string;
  role: Role;
  birthDate: string;
  hasPaymentMethod: boolean;
  debtCents: number;
}
