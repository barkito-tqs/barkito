import { useSyncExternalStore } from 'react';
import { holdFee, tripCharges } from '../domain/pricing';
import {
  RULES,
  batteryAlert,
  canUnlockAt,
  fitsCapacity,
  freeBerths,
  isBookable,
  meetsMinimumAge,
} from '../domain/rules';
import type {
  Boat,
  BoatType,
  CardSummary,
  Dock,
  Reservation,
  Technician,
  TechnicianTicket,
  Ticket,
  TicketType,
  Trip,
  User,
} from '../domain/types';
import { toMapPoint } from '../domain/geo';
import { ApiError, http } from './http';
import { BOATS, DOCKS, TECHNICIANS, USERS, seedTickets, seedTrips } from './mockData';

/**
 * In-memory stand-in for the REST API and the WebSocket push (Product Specification 4.3).
 * Every action mirrors a future endpoint and throws ApiError with the same status code,
 * so the screens can be wired to the real backend without changing their error handling.
 */

export { ApiError };

export type ProblemCategory = 'ENGINE' | 'HULL' | 'BATTERY' | 'OTHER';

export interface Notice {
  id: number;
  audience: 'USER' | 'OPERATOR';
  tone: 'info' | 'warning' | 'danger';
  text: string;
  at: number;
}

export interface Settings {
  maxTripMinutes: number;
  opensAt: string;
  closesAt: string;
  minAge: Record<BoatType, number>;
  slaHours: Record<TicketType, number>;
}

export interface State {
  users: User[];
  docks: Dock[];
  /** Why the docks could not be loaded from the API, if they could not (US-04). */
  docksError: string | null;
  boats: Boat[];
  /** Why the fleet could not be loaded from the API, if it could not (US-07). */
  boatsError: string | null;
  reservations: Reservation[];
  trips: Trip[];
  tickets: Ticket[];
  /** Why the operator's tickets could not be loaded from the API, if they could not (US-21). */
  ticketsError: string | null;
  /** The open tickets of the signed-in Field Technician, from the API (US-22). */
  myTickets: TechnicianTicket[];
  /** Why the technician's tickets could not be loaded or changed, if they could not. */
  myTicketsError: string | null;
  technicians: Technician[];
  /** Why the Field Technicians could not be loaded from the API, if they could not (US-39). */
  techniciansError: string | null;
  settings: Settings;
  notices: Notice[];
  /** Expired reservations per user, for BR9. */
  expiredReservations: Record<string, number[]>;
  /** Alerts already sent per trip, so each BR7 alert goes out once. */
  sentAlerts: Record<string, string[]>;
}

const now = Date.now();

let state: State = {
  users: USERS,
  docks: DOCKS,
  docksError: null,
  boats: BOATS,
  boatsError: null,
  reservations: [],
  trips: seedTrips(now),
  tickets: seedTickets(now),
  ticketsError: null,
  myTickets: [],
  myTicketsError: null,
  technicians: TECHNICIANS,
  techniciansError: null,
  settings: {
    maxTripMinutes: RULES.maxTripMinutes,
    opensAt: '08:00',
    closesAt: '22:00',
    minAge: { ...RULES.minAge },
    slaHours: { TOW: 2, CHARGE: 2, RETURN: 4, REPAIR: 24 },
  },
  notices: [],
  expiredReservations: {},
  sentAlerts: {},
};

const listeners = new Set<() => void>();

function set(next: Partial<State>) {
  state = { ...state, ...next };
  listeners.forEach((l) => l());
}

export function getState(): State {
  return state;
}

export function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function useStore<T>(selector: (s: State) => T): T {
  return useSyncExternalStore(subscribe, () => selector(state));
}

let noticeId = 0;
function notify(audience: Notice['audience'], tone: Notice['tone'], text: string): Notice {
  const notice = { id: ++noticeId, audience, tone, text, at: Date.now() };
  return notice;
}

export function dismissNotice(id: number) {
  set({ notices: state.notices.filter((n) => n.id !== id) });
}

function findBoat(boatId: string): Boat {
  const boat = state.boats.find((b) => b.id === boatId);
  if (!boat) throw new ApiError(404, 'This boat does not exist.');
  return boat;
}

function findUser(userId: string): User {
  const user = state.users.find((u) => u.id === userId);
  if (!user) throw new ApiError(404, 'Unknown account.');
  return user;
}

function patchBoat(boatId: string, patch: Partial<Boat>): Boat[] {
  return state.boats.map((b) => (b.id === boatId ? { ...b, ...patch } : b));
}

export function activeReservationOf(userId: string): Reservation | undefined {
  return state.reservations.find((r) => r.userId === userId);
}

export function activeTripOf(userId: string): Trip | undefined {
  return state.trips.find((t) => t.userId === userId && t.endedAt === null);
}

/** BR2, BR3: checks shared by reserving and unlocking. */
function checkAccount(user: User) {
  if (!user.hasPaymentMethod) {
    throw new ApiError(
      409,
      'Add a payment method in your wallet before you reserve or unlock a boat.',
    );
  }
  if (user.debtCents > 0) {
    throw new ApiError(
      409,
      'Settle your pending debt in your wallet before you reserve or unlock a boat.',
    );
  }
  if (activeReservationOf(user.id) || activeTripOf(user.id)) {
    throw new ApiError(409, 'You already have an active boat. End it before you take another one.');
  }
}

function checkAge(user: User, type: BoatType) {
  if (!meetsMinimumAge(user.birthDate, type, new Date())) {
    const min = state.settings.minAge[type];
    throw new ApiError(
      409,
      `${type === 'XL' ? 'XL' : 'Standard'} boats need a skipper aged ${min} or over.`,
    );
  }
}

/** US-11: cancelling pays the started minutes of hold. Returns the fee in cents. */
export function cancelReservation(userId: string): number {
  const reservation = activeReservationOf(userId);
  if (!reservation) throw new ApiError(404, 'You have no active reservation.');
  const boat = findBoat(reservation.boatId);
  const fee = holdFee(boat.type, (Date.now() - reservation.startedAt) / 1000);
  set({
    reservations: state.reservations.filter((r) => r.id !== reservation.id),
    boats: patchBoat(boat.id, { state: 'AVAILABLE', reservedBy: null }),
  });
  return fee;
}

function expireReservations() {
  const holdMs = RULES.holdMinutes * 60_000;
  const expired = state.reservations.filter((r) => Date.now() - r.startedAt >= holdMs);
  if (expired.length === 0) return;
  let boats = state.boats;
  const expiredReservations = { ...state.expiredReservations };
  const notices = [...state.notices];
  for (const r of expired) {
    boats = boats.map((b) =>
      b.id === r.boatId ? { ...b, state: 'AVAILABLE', reservedBy: null } : b,
    );
    expiredReservations[r.userId] = [...(expiredReservations[r.userId] ?? []), Date.now()];
    const boat = state.boats.find((b) => b.id === r.boatId);
    notices.push(
      notify(
        'USER',
        'warning',
        `Your reservation of ${boat?.code} expired. The full hold fee was charged.`,
      ),
    );
  }
  set({
    reservations: state.reservations.filter((r) => !expired.includes(r)),
    boats,
    expiredReservations,
    notices,
  });
}

/** US-12: unlock a boat by scanning its QR code or typing the code printed below it. */
export function unlock(userId: string, code: string, passengers: number): Trip {
  const user = findUser(userId);
  const boat = state.boats.find(
    (b) => b.unlockCode === code.trim() || b.code === code.trim().toUpperCase(),
  );
  if (!boat)
    throw new ApiError(
      404,
      'This code does not match any boat. Check the code below the QR code and try again.',
    );

  const reservation = activeReservationOf(userId);
  const ownReservation = reservation?.boatId === boat.id;
  if (boat.state === 'RESERVED' && !ownReservation) {
    throw new ApiError(
      409,
      `${boat.code} is reserved by someone else and cannot be unlocked. Pick another boat at this dock.`,
    );
  }
  if (reservation && !ownReservation) {
    throw new ApiError(
      409,
      'You have a reservation for another boat. Cancel it first, or go to the boat you reserved.',
    );
  }
  if (!ownReservation) {
    checkAccount(user);
    if (!isBookable(boat)) {
      throw new ApiError(
        409,
        `${boat.code} is not available right now. Pick another boat at this dock.`,
      );
    }
  }
  if (!canUnlockAt(new Date())) {
    throw new ApiError(
      409,
      `Boats can be unlocked between ${state.settings.opensAt} and ${state.settings.closesAt}.`,
    );
  }
  checkAge(user, boat.type);
  if (!fitsCapacity(boat.type, passengers)) {
    throw new ApiError(
      409,
      `${boat.type === 'XL' ? 'An XL' : 'A Standard'} boat carries up to ${RULES.capacity[boat.type]} people.`,
    );
  }

  const trip: Trip = {
    id: `TR-${Date.now()}`,
    boatId: boat.id,
    userId,
    startedAt: Date.now(),
    endedAt: null,
    passengers,
    holdSeconds: reservation && ownReservation ? (Date.now() - reservation.startedAt) / 1000 : 0,
    fromDockId: boat.dockId ?? '',
    toDockId: null,
    totalCents: null,
  };
  set({
    trips: [trip, ...state.trips],
    reservations: state.reservations.filter((r) => r !== reservation || !ownReservation),
    boats: patchBoat(boat.id, {
      state: 'IN_USE',
      reservedBy: null,
      dockId: null,
      berth: null,
      pluggedIn: false,
    }),
  });
  return trip;
}

/** US-13 + US-38: end the trip at a dock with a free berth, optionally reporting a problem. */
export function endTrip(
  userId: string,
  dockId: string,
  pluggedIn: boolean,
  problem?: { category: ProblemCategory; note: string },
): Trip {
  const trip = activeTripOf(userId);
  if (!trip) throw new ApiError(404, 'You have no trip in progress.');
  const dock = state.docks.find((d) => d.id === dockId);
  if (!dock) throw new ApiError(404, 'Unknown dock.');
  if (freeBerths(dock, state.boats) === 0) {
    throw new ApiError(409, `${dock.name} has no free berth. Go to another dock to end your trip.`);
  }
  const boat = findBoat(trip.boatId);
  const seconds = (Date.now() - trip.startedAt) / 1000;
  const charges = tripCharges(boat.type, seconds, trip.holdSeconds, state.settings.maxTripMinutes);
  const usedBerths = state.boats.filter((b) => b.dockId === dockId).map((b) => b.berth);
  const berth =
    Array.from({ length: dock.berthsInService }, (_, i) => i + 1).find(
      (n) => !usedBerths.includes(n),
    ) ?? 1;

  // BR20: a reported problem takes priority, then the charger, then the battery.
  let next: Boat['state'];
  if (problem) next = 'REPAIR_REQUIRED';
  else if (pluggedIn) next = boat.battery >= RULES.minBattery ? 'AVAILABLE' : 'CHARGING';
  else next = boat.battery >= RULES.minBattery ? 'AVAILABLE' : 'CHARGE_REQUIRED';

  const ended: Trip = { ...trip, endedAt: Date.now(), toDockId: dockId, totalCents: charges.total };
  let tickets = state.tickets;
  if (next === 'REPAIR_REQUIRED' || next === 'CHARGE_REQUIRED') {
    tickets = [
      ...tickets,
      openTicket(next === 'REPAIR_REQUIRED' ? 'REPAIR' : 'CHARGE', boat.id, dockId, problem?.note),
    ];
  }
  set({
    trips: state.trips.map((t) => (t.id === trip.id ? ended : t)),
    boats: patchBoat(boat.id, { state: next, dockId, berth, pluggedIn }),
    tickets,
  });
  return ended;
}

/** US-21 / US-39: assign to the technician who covers the dock, else the one with the fewest open tickets. */
function openTicket(
  type: TicketType,
  boatId: string,
  dockId: string | null,
  note?: string,
): Ticket {
  const covering = state.technicians.find((t) => t.dockId === dockId);
  const openCount = (id: string) =>
    state.tickets.filter((t) => t.technicianId === id && !t.closedAt).length;
  const fallback = [...state.technicians].sort((a, b) => openCount(a.id) - openCount(b.id))[0];
  const technician = covering ?? fallback;
  const openedAt = Date.now();
  return {
    id: `T-${Math.floor(openedAt / 1000) % 100000}`,
    type,
    boatId,
    technicianId: technician.id,
    openedAt,
    dueAt: openedAt + state.settings.slaHours[type] * 60 * 60 * 1000,
    closedAt: null,
    notes: note ? [`Reported by the user: ${note}`] : [],
  };
}

// ---------- Operator (US-03 to US-06, US-23, US-39) ----------

/** The latest telemetry reading of a boat, as the REST API returns it. */
export interface BoatStatusResponse {
  batteryPercent: number;
  berthId: string | null;
  latitude: number | null;
  longitude: number | null;
  locked: boolean;
  pluggedIn: boolean;
  faults: string[];
}

/** A boat as the REST API returns it (/api/v1/boats). `status` is null until it first reports. */
export interface BoatResponse {
  id: string;
  code: string;
  type: BoatType;
  state: Boat['state'];
  homeDockId: string;
  status: BoatStatusResponse | null;
}

/** Each berth id the API has returned, with its dock and number, to place the boats moored there. */
const berthsById = new Map<string, { dockId: string; number: number }>();

function rememberBerths(response: DockResponse) {
  for (const berth of response.berths ?? []) {
    berthsById.set(berth.id, { dockId: response.id, number: berth.number });
  }
}

/**
 * A boat moored in a berth is at that berth's dock; one that has not reported yet is shown at its
 * home dock, as registered; any other is on the canal. The API has no unlock code yet.
 */
export function toBoat(response: BoatResponse): Boat {
  const status = response.status;
  const berth = status?.berthId ? berthsById.get(status.berthId) : undefined;
  return {
    id: response.id,
    code: response.code,
    type: response.type,
    state: response.state,
    battery: status?.batteryPercent ?? 0,
    dockId: berth?.dockId ?? (status === null ? response.homeDockId : null),
    berth: berth?.number ?? null,
    pluggedIn: status?.pluggedIn ?? false,
    unlockCode: '',
    reservedBy: null,
    awaitingTelemetry: status === null,
  };
}

function withBoat(boat: Boat): Boat[] {
  return state.boats.some((b) => b.id === boat.id)
    ? state.boats.map((b) => (b.id === boat.id ? boat : b))
    : [...state.boats, boat];
}

/** Set once the fleet comes from the API, whose telemetry then replaces the simulator below. */
let fleetFromApi = false;

/**
 * The boats are placed by their berths, which come with the docks, so the docks are loaded before
 * the first boats are mapped. A page's own effect runs before App's, so it can be the first caller.
 */
function docksLoaded(): Promise<void> {
  return docksRequest ?? loadDocks();
}

/** US-07: loads the fleet from the API; on failure the boats already shown are kept. */
export async function loadBoats(): Promise<void> {
  await docksLoaded();
  try {
    const boats = await http.get<BoatResponse[]>('/boats');
    fleetFromApi = true;
    set({ boats: boats.map(toBoat), boatsError: null });
  } catch (e) {
    set({ boatsError: e instanceof ApiError ? e.message : 'The fleet could not be loaded.' });
  }
}

/**
 * US-07: reloads one boat from the API, for its page. A failure leaves the boats as they were; the
 * page shows "Boat Not Found" for a boat it does not have, and the fleet list keeps no error.
 */
export async function loadBoat(boatId: string): Promise<void> {
  await docksLoaded();
  try {
    const boat = toBoat(await http.get<BoatResponse>(`/boats/${boatId}`));
    set({ boats: withBoat(boat) });
  } catch {
    // Kept as it was; see above.
  }
}

/** US-03: registers a boat through the API; 400, 404 or 409 come back as ApiError. */
export async function registerBoat(code: string, type: BoatType, dockId: string): Promise<Boat> {
  const boat = toBoat(
    await http.post<BoatResponse>('/boats', { code: code.trim(), type, homeDockId: dockId }),
  );
  set({ boats: withBoat(boat) });
  return boat;
}

/** A dock as the REST API returns it (GET/POST /api/v1/docks, POST /api/v1/docks/{id}/berths). */
export interface DockResponse {
  id: string;
  name: string;
  district: string | null;
  latitude: number;
  longitude: number;
  berthCount: number;
  berthsInService: number;
  berths?: { id: string; number: number; inService: boolean }[];
}

export function toDock(response: DockResponse): Dock {
  rememberBerths(response);
  return {
    id: response.id,
    name: response.name,
    district: response.district ?? '—',
    latitude: response.latitude,
    longitude: response.longitude,
    ...toMapPoint(response.latitude, response.longitude),
    berths: response.berthCount,
    berthsInService: response.berthsInService,
  };
}

/** The latest request for the docks, which the boats wait for (see docksLoaded). */
let docksRequest: Promise<void> | null = null;

/** US-04: loads the docks from the API; on failure the docks already shown are kept. */
export function loadDocks(): Promise<void> {
  docksRequest = fetchDocks();
  return docksRequest;
}

async function fetchDocks(): Promise<void> {
  try {
    const docks = await http.get<DockResponse[]>('/docks');
    set({ docks: docks.map(toDock), docksError: null });
  } catch (e) {
    set({ docksError: e instanceof ApiError ? e.message : 'The docks could not be loaded.' });
  }
}

export interface NewDock {
  name: string;
  district: string;
  latitude: number;
  longitude: number;
  berths: number;
}

/** US-04: registers a dock through the API (400, 409 or 422 come back as ApiError). */
export async function registerDock(input: NewDock): Promise<Dock> {
  const response = await http.post<DockResponse>('/docks', {
    name: input.name,
    district: input.district.trim() || null,
    latitude: input.latitude,
    longitude: input.longitude,
    berthCount: input.berths,
  });
  const dock = toDock(response);
  set({ docks: [...state.docks, dock] });
  return dock;
}

/**
 * BRK-321: adds berths to a dock through the API; they continue its numbering and are in
 * service. 404 or 422 come back as ApiError and leave the dock as it was.
 */
export async function addBerths(dockId: string, count: number): Promise<Dock> {
  const response = await http.post<DockResponse>(`/docks/${dockId}/berths`, { count });
  const dock = toDock(response);
  set({ docks: state.docks.map((d) => (d.id === dock.id ? dock : d)) });
  return dock;
}

/**
 * US-05 / BR19: activates a boat through the API; it must be inactive, moored and plugged in. A
 * refusal (409) comes back as ApiError and leaves the boat as it was.
 */
export async function activateBoat(boatId: string): Promise<Boat> {
  const boat = toBoat(await http.post<BoatResponse>(`/boats/${boatId}/activation`, {}));
  set({ boats: withBoat(boat) });
  return boat;
}

/** US-05 / BR19: deactivates an available or charging boat through the API (409 when refused). */
export async function deactivateBoat(boatId: string): Promise<Boat> {
  const boat = toBoat(await http.post<BoatResponse>(`/boats/${boatId}/deactivation`, {}));
  set({ boats: withBoat(boat) });
  return boat;
}

const RETIRABLE: Boat['state'][] = [
  'INACTIVE',
  'REPAIR_REQUIRED',
  'TOW_REQUIRED',
  'RETURN_REQUIRED',
];

export function retireBoat(boatId: string) {
  const boat = findBoat(boatId);
  if (!RETIRABLE.includes(boat.state)) {
    throw new ApiError(
      409,
      `${boat.code} cannot be retired while ${boat.state.toLowerCase().replace('_', ' ')}.`,
    );
  }
  set({ boats: patchBoat(boatId, { state: 'RETIRED', dockId: null, berth: null }) });
}

export function reassignTicket(ticketId: string, technicianId: string) {
  set({ tickets: state.tickets.map((t) => (t.id === ticketId ? { ...t, technicianId } : t)) });
}

/** A Field Technician as the REST API returns it (/api/v1/technicians). */
export interface TechnicianResponse {
  id: string;
  name: string;
  assignedDockId: string;
}

export function toTechnician(response: TechnicianResponse): Technician {
  return { id: response.id, name: response.name, dockId: response.assignedDockId };
}

/** Set once the technicians come from the API, so a later failure keeps them. */
let techniciansFromApi = false;

/**
 * US-39: loads the Field Technicians for the operator. On failure the technicians from an earlier
 * load are kept; before any load the seed technicians are cleared, so they cannot be moved as if
 * they were real.
 */
export async function loadTechnicians(): Promise<void> {
  try {
    const technicians = await http.get<TechnicianResponse[]>('/technicians');
    techniciansFromApi = true;
    set({ technicians: technicians.map(toTechnician), techniciansError: null });
  } catch (e) {
    set({
      technicians: techniciansFromApi ? state.technicians : [],
      techniciansError: e instanceof ApiError ? e.message : 'The technicians could not be loaded.',
    });
  }
}

/**
 * US-39: moves a technician to a dock; new tickets follow the move (BR17). A dock that already has
 * a technician (409) or an unknown technician or dock (404) comes back as ApiError.
 */
export async function setTechnicianDock(technicianId: string, dockId: string): Promise<void> {
  const technician = toTechnician(
    await http.put<TechnicianResponse>(`/technicians/${technicianId}/dock`, { dockId }),
  );
  set({ technicians: state.technicians.map((t) => (t.id === technician.id ? technician : t)) });
}

// ---------- Technician (US-22) ----------

/** A ticket as the REST API returns it (/api/v1/tickets, /api/v1/technician/tickets). */
export interface TicketResponse {
  id: string;
  boatId: string;
  boatCode: string | null;
  type: TicketType;
  status: 'OPEN' | 'CLOSED';
  technicianId: string | null;
  technicianName: string | null;
  openedAt: string;
  dueAt: string;
  onSiteDueAt: string | null;
  closedAt: string | null;
  notes: { technicianId: string; text: string; createdAt: string }[];
}

const toTime = (iso: string | null) => (iso === null ? null : Date.parse(iso));

export function toTechnicianTicket(response: TicketResponse): TechnicianTicket {
  return {
    id: response.id,
    type: response.type,
    boatId: response.boatId,
    boatCode: response.boatCode,
    openedAt: Date.parse(response.openedAt),
    dueAt: Date.parse(response.dueAt),
    onSiteDueAt: toTime(response.onSiteDueAt),
    closedAt: toTime(response.closedAt),
    notes: response.notes.map((n) => ({ text: n.text, createdAt: Date.parse(n.createdAt) })),
  };
}

function failedWith(e: unknown, fallback: string): string {
  return e instanceof ApiError ? e.message : fallback;
}

export function toTicket(response: TicketResponse): Ticket {
  return {
    id: response.id,
    type: response.type,
    boatId: response.boatId,
    boatCode: response.boatCode,
    technicianId: response.technicianId,
    technicianName: response.technicianName,
    openedAt: Date.parse(response.openedAt),
    dueAt: Date.parse(response.dueAt),
    onSiteDueAt: toTime(response.onSiteDueAt),
    closedAt: toTime(response.closedAt),
    notes: response.notes.map((n) => n.text),
  };
}

/** Set once the tickets come from the API, so a later failure keeps them. */
let ticketsFromApi = false;

/**
 * US-21: loads every ticket for the operator. On failure the tickets from an earlier load are kept;
 * before any load the seed tickets are cleared, so mock tickets are not taken for real ones.
 */
export async function loadTickets(): Promise<void> {
  try {
    const tickets = await http.get<TicketResponse[]>('/tickets');
    ticketsFromApi = true;
    set({ tickets: tickets.map(toTicket), ticketsError: null });
  } catch (e) {
    set({
      tickets: ticketsFromApi ? state.tickets : [],
      ticketsError: failedWith(e, 'The tickets could not be loaded.'),
    });
  }
}

/** US-22: loads the open tickets of the signed-in technician, most urgent first. */
export async function loadMyTickets(): Promise<void> {
  try {
    const tickets = await http.get<TicketResponse[]>('/technician/tickets');
    set({ myTickets: tickets.map(toTechnicianTicket), myTicketsError: null });
  } catch (e) {
    set({ myTicketsError: failedWith(e, 'Your tickets could not be loaded.') });
  }
}

/** US-22: records a note on one of the technician's tickets, which stays open. */
export async function addMyTicketNote(ticketId: string, text: string): Promise<void> {
  const response = await http.post<TicketResponse>(`/technician/tickets/${ticketId}/notes`, {
    text,
  });
  const ticket = toTechnicianTicket(response);
  set({ myTickets: state.myTickets.map((t) => (t.id === ticket.id ? ticket : t)) });
}

/**
 * US-22: closes one of the technician's tickets; the backend moves the boat (BR20). A refusal (for
 * example a boat that still reports a fault, 409) comes back as ApiError and leaves it open.
 */
export async function closeMyTicket(ticketId: string): Promise<TechnicianTicket> {
  const response = await http.post<TicketResponse>(`/technician/tickets/${ticketId}/closure`, {});
  set({ myTickets: state.myTickets.filter((t) => t.id !== ticketId) });
  return toTechnicianTicket(response);
}

// ---------- Client manager (US-26 to US-28) ----------

export function updateSettings(next: Settings) {
  if (next.maxTripMinutes < 15)
    throw new ApiError(400, 'The maximum trip duration must be at least 15 minutes.');
  if (next.opensAt >= next.closesAt)
    throw new ApiError(400, 'Closing time must be after opening time.');
  set({ settings: next });
}

export function setBerthsInService(dockId: string, berthsInService: number) {
  const dock = state.docks.find((d) => d.id === dockId);
  if (!dock) throw new ApiError(404, 'Unknown dock.');
  if (berthsInService < 0 || berthsInService > dock.berths) {
    throw new ApiError(400, `${dock.name} has ${dock.berths} physical berths.`);
  }
  set({ docks: state.docks.map((d) => (d.id === dockId ? { ...d, berthsInService } : d)) });
}

// ---------- Telemetry simulator (stands in for MQTT + WebSocket push) ----------

const TICK_MS = 4000;
/** Battery drained per tick on a trip; accelerated so the BR7 alerts show up in a demo. */
const DRAIN_PER_TICK = 1;
const CHARGE_PER_TICK = 2;

function tick() {
  expireReservations();
  const notices = [...state.notices];
  const sentAlerts = { ...state.sentAlerts };
  const boats = state.boats.map((b) => {
    if (fleetFromApi) return b;
    if (b.state === 'IN_USE') {
      const battery = Math.max(0, b.battery - DRAIN_PER_TICK);
      const trip = state.trips.find((t) => t.boatId === b.id && t.endedAt === null);
      const alert = batteryAlert(battery);
      if (trip && alert !== 'NONE') {
        const sent = sentAlerts[trip.id] ?? [];
        if (!sent.includes('USER')) {
          notices.push(
            notify(
              'USER',
              'warning',
              `Battery at ${battery} %. Head to the nearest dock with a free berth.`,
            ),
          );
          sentAlerts[trip.id] = [...sent, 'USER'];
        }
        if (alert === 'OPERATOR' && !(sentAlerts[trip.id] ?? []).includes('OPERATOR')) {
          notices.push(
            notify('OPERATOR', 'danger', `${b.code} is on a trip with ${battery} % battery.`),
          );
          sentAlerts[trip.id] = [...(sentAlerts[trip.id] ?? []), 'OPERATOR'];
        }
      }
      return { ...b, battery };
    }
    if (b.state === 'CHARGING' && b.pluggedIn) {
      const battery = Math.min(100, b.battery + CHARGE_PER_TICK);
      return {
        ...b,
        battery,
        state: battery >= RULES.minBattery ? 'AVAILABLE' : 'CHARGING',
      } as Boat;
    }
    if (b.state === 'AVAILABLE' && b.pluggedIn && b.battery < 100) {
      return { ...b, battery: Math.min(100, b.battery + 1) };
    }
    return b;
  });
  set({ boats, notices, sentAlerts });
}

if (typeof window !== 'undefined' && import.meta.env.MODE !== 'test') {
  window.setInterval(tick, TICK_MS);
}

/* ---------- Payment method (US-16) ---------- */

/** A started card setup (POST /api/v1/payment-method/setup-intent). */
export interface CardSetupResponse {
  setupId: string;
  clientSecret: string;
  /** STRIPE: confirm with Stripe.js. FAKE: the backend has no Stripe key; save it as it is. */
  mode: 'STRIPE' | 'FAKE';
}

/** Keeps the account flag that the reserve and unlock mocks check (BR2) in step with the API. */
function markPaymentMethod(userId: string, hasPaymentMethod: boolean) {
  set({ users: state.users.map((u) => (u.id === userId ? { ...u, hasPaymentMethod } : u)) });
}

/** US-16: the saved card of the signed-in end user, or null. */
export async function loadPaymentMethod(userId: string): Promise<CardSummary | null> {
  const { card } = await http.get<{ card: CardSummary | null }>('/payment-method');
  markPaymentMethod(userId, card !== null);
  return card;
}

/** US-16: starts a card setup; the card details then go from the browser straight to Stripe. */
export function startCardSetup(): Promise<CardSetupResponse> {
  return http.post<CardSetupResponse>('/payment-method/setup-intent');
}

/** US-16: saves the card of a confirmed setup, replacing the previous one. */
export async function saveCard(userId: string, setupId: string): Promise<CardSummary> {
  const card = await http.put<CardSummary>('/payment-method', { setupId });
  markPaymentMethod(userId, true);
  return card;
}

/** US-16: removes the saved card. */
export async function removeCard(userId: string): Promise<void> {
  await http.delete('/payment-method');
  markPaymentMethod(userId, false);
}
