import { useSyncExternalStore } from 'react';
import {
  RULES,
  batteryAlert,
  canUnlockAt,
  fitsCapacity,
  isBookable,
  meetsMinimumAge,
} from '../domain/rules';
import type {
  Boat,
  BoatType,
  CardSummary,
  Dock,
  Reservation,
  RetirementReason,
  RulesOfUse,
  Technician,
  TechnicianTicket,
  Ticket,
  TicketType,
  Trip,
  User,
} from '../domain/types';
import { toMapPoint } from '../domain/geo';
import { ApiError, http } from './http';
import type { DashboardChange, OperatorAlert } from './alerts';
import { getRulesOfUse, saveRulesOfUse } from './rules';
import { BOATS, DOCKS, TECHNICIANS, USERS, seedTickets, seedTrips } from './mockData';

/**
 * In-memory stand-in for the REST API and the WebSocket push (Product Specification 4.3).
 * Every action mirrors a future endpoint and throws ApiError with the same status code,
 * so the screens can be wired to the real backend without changing their error handling.
 */

export { ApiError };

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
  /** Why the rules of use could not be loaded from the API, if they could not (US-26). */
  rulesOfUseError: string | null;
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
  rulesOfUseError: null,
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

/**
 * Makes the account of the signed-in user known to the mock store, which keys reservations, trips
 * and the wallet flag by user id, until the API serves them. Accounts already there are kept.
 */
export function adoptUser(user: User) {
  if (state.users.some((u) => u.id === user.id)) return;
  set({ users: [...state.users, user] });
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

/** US-24: an alert pushed to the operator is shown as a notice; an overdue ticket reloads the tickets. */
export function receiveOperatorAlert(alert: OperatorAlert) {
  set({ notices: [...state.notices, notify('OPERATOR', 'danger', alert.message)] });
  if (alert.type === 'TICKET_OVERDUE') void loadTickets();
}

/** US-30: however many changes arrive, each part of the dashboard reloads at most once in this. */
const DASHBOARD_RELOAD_MS = 1000;

const DASHBOARD_RELOADS: Record<DashboardChange['what'], () => Promise<void>> = {
  FLEET: () => loadBoats(),
  TICKETS: () => loadTickets(),
};

const pendingReloads = new Set<DashboardChange['what']>();

/**
 * US-30: something on the operator dashboard changed. The part that changed reloads after a short
 * wait; the changes that arrive meanwhile join that reload, so telemetry readings do not reload the
 * fleet for each boat.
 */
export function receiveDashboardChange(change: DashboardChange) {
  if (pendingReloads.has(change.what)) return;
  pendingReloads.add(change.what);
  setTimeout(() => {
    pendingReloads.delete(change.what);
    void DASHBOARD_RELOADS[change.what]();
  }, DASHBOARD_RELOAD_MS);
}

/** A notice pushed by the backend to the signed-in audience, such as an overtime warning (BR12). */
export function pushNotice(audience: Notice['audience'], tone: Notice['tone'], text: string) {
  set({ notices: [...state.notices, notify(audience, tone, text)] });
}

export function dismissNotice(id: number) {
  set({ notices: state.notices.filter((n) => n.id !== id) });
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

// ---------- Operator (US-03 to US-06, US-23, US-39) ----------

/** The latest telemetry reading of a boat, as the REST API returns it. */
export interface BoatStatusResponse {
  batteryPercent: number;
  /** The dock the boat reports being at, null on the canal. */
  dockId: string | null;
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
  /** The berth a person chose for the boat, null while it is not moored. */
  berthId: string | null;
  /** US-06: why the boat was retired, null unless it is RETIRED. */
  retirementReason: RetirementReason | null;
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
  const berth = response.berthId ? berthsById.get(response.berthId) : undefined;
  return {
    id: response.id,
    code: response.code,
    type: response.type,
    state: response.state,
    battery: status?.batteryPercent ?? 0,
    dockId: status === null ? response.homeDockId : status.dockId,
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
 * US-05 / BR19: activates a boat through the API in the berth the operator chose; it must be
 * inactive, at that berth's dock and plugged in. A refusal (409) comes back as ApiError and leaves
 * the boat as it was.
 */
export async function activateBoat(boatId: string, berthId: string): Promise<Boat> {
  const boat = toBoat(await http.post<BoatResponse>(`/boats/${boatId}/activation`, { berthId }));
  set({ boats: withBoat(boat) });
  return boat;
}

/** A berth a boat can be moored in. */
export interface FreeBerth {
  id: string;
  number: number;
}

/** BR19: the berths of a dock in service with no boat moored in them, by number. */
export function freeBerthsOf(dockId: string): Promise<FreeBerth[]> {
  return http.get<FreeBerth[]>(`/docks/${dockId}/free-berths`);
}

/** US-05 / BR19: deactivates an available or charging boat through the API (409 when refused). */
export async function deactivateBoat(boatId: string): Promise<Boat> {
  const boat = toBoat(await http.post<BoatResponse>(`/boats/${boatId}/deactivation`, {}));
  set({ boats: withBoat(boat) });
  return boat;
}

/**
 * US-06: retires a boat for good, for a reason that fits its state. A boat in another state, or a
 * reason that does not fit, comes back as a 409 ApiError.
 */
export async function retireBoat(boatId: string, reason: RetirementReason): Promise<Boat> {
  const boat = toBoat(await http.post<BoatResponse>(`/boats/${boatId}/retirement`, { reason }));
  set({ boats: withBoat(boat) });
  return boat;
}

/**
 * US-23: hands an open ticket to another technician. A closed ticket (409) or an unknown ticket or
 * technician (404) comes back as ApiError, and the tickets are reloaded, since the ticket may have
 * closed meanwhile.
 */
export async function reassignTicket(ticketId: string, technicianId: string): Promise<void> {
  let response: TicketResponse;
  try {
    response = await http.put<TicketResponse>(`/tickets/${ticketId}/technician`, { technicianId });
  } catch (e) {
    void loadTickets();
    throw e;
  }
  const ticket = toTicket(response);
  set({ tickets: state.tickets.map((t) => (t.id === ticket.id ? ticket : t)) });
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
 * US-39: moves a technician to a dock; new tickets follow the move (BR17). The backend may then
 * assign tickets that had no technician, so the tickets are reloaded. A dock that already has a
 * technician (409) or an unknown technician or dock (404) comes back as ApiError, and the
 * technicians are reloaded, since someone else may have moved meanwhile.
 */
export async function setTechnicianDock(technicianId: string, dockId: string): Promise<void> {
  let response: TechnicianResponse;
  try {
    response = await http.put<TechnicianResponse>(`/technicians/${technicianId}/dock`, { dockId });
  } catch (e) {
    void loadTechnicians();
    throw e;
  }
  const technician = toTechnician(response);
  set({ technicians: state.technicians.map((t) => (t.id === technician.id ? technician : t)) });
  void loadTickets();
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
  overdue: boolean;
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
    overdue: response.overdue,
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

function withRulesOfUse(rules: RulesOfUse): Settings {
  return {
    ...state.settings,
    maxTripMinutes: rules.maxTripMinutes,
    opensAt: rules.opensAt,
    closesAt: rules.closesAt,
    minAge: { ...rules.minDriverAge },
  };
}

/** US-26: loads the rules of use in force into the settings the other screens read. */
export async function loadRulesOfUse(): Promise<void> {
  try {
    const rules = await getRulesOfUse();
    set({ settings: withRulesOfUse(rules), rulesOfUseError: null });
  } catch (e) {
    set({ rulesOfUseError: failedWith(e, 'The rules of use could not be loaded.') });
  }
}

/**
 * US-26: changes the rules of use. A refusal (400, or 422 for a value outside the limits) comes
 * back as ApiError and leaves the settings as they were.
 */
export async function changeRulesOfUse(next: RulesOfUse): Promise<void> {
  const rules = await saveRulesOfUse(next);
  set({ settings: withRulesOfUse(rules), rulesOfUseError: null });
}

/** US-28 (mock until it is built): the SLA deadline of each ticket type, in hours. */
export function updateSlaHours(slaHours: Record<TicketType, number>) {
  set({ settings: { ...state.settings, slaHours } });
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
