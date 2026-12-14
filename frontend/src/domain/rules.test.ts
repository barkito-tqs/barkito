import {
  rulesOfUseProblem,
  batteryAlert,
  berthsLeftToAdd,
  canReserveAt,
  canUnlockAt,
  fitsCapacity,
  fleetByDock,
  freeBerths,
  isBookable,
  meetsMinimumAge,
} from './rules';
import type { Boat, Dock, RulesOfUse } from './types';

function boat(overrides: Partial<Boat> = {}): Boat {
  return {
    id: 'b1',
    code: 'B-01',
    type: 'STANDARD',
    state: 'AVAILABLE',
    battery: 80,
    dockId: 'd1',
    berth: 1,
    pluggedIn: true,
    unlockCode: '000000',
    reservedBy: null,
    ...overrides,
  };
}

function dock(overrides: Partial<Dock> = {}): Dock {
  return {
    id: 'd1',
    name: 'Dock',
    district: 'Centre',
    latitude: 40.64,
    longitude: -8.65,
    x: 0,
    y: 0,
    berths: 4,
    berthLimit: 4,
    berthsInService: 4,
    ...overrides,
  };
}

function at(hours: number, minutes: number): Date {
  return new Date(2026, 10, 20, hours, minutes);
}

describe('bookable boats (BR5)', () => {
  it('refuses 29 % and accepts 30 %', () => {
    expect(isBookable(boat({ battery: 29 }))).toBe(false);
    expect(isBookable(boat({ battery: 30 }))).toBe(true);
  });

  it('refuses a boat that is not AVAILABLE', () => {
    expect(isBookable(boat({ state: 'RESERVED' }))).toBe(false);
  });
});

describe('operating hours (BR6)', () => {
  it('accepts a reservation at 21:45 and refuses it at 21:46', () => {
    expect(canReserveAt(at(21, 45))).toBe(true);
    expect(canReserveAt(at(21, 46))).toBe(false);
  });

  it('accepts an unlock at 21:59 and refuses it at 22:00', () => {
    expect(canUnlockAt(at(21, 59))).toBe(true);
    expect(canUnlockAt(at(22, 0))).toBe(false);
  });

  it('refuses an unlock at 07:59 and accepts it at 08:00', () => {
    expect(canUnlockAt(at(7, 59))).toBe(false);
    expect(canUnlockAt(at(8, 0))).toBe(true);
  });
});

describe('minimum age (BR1) and capacity (BR4)', () => {
  const on = new Date(2026, 10, 20);

  it('refuses 17 and accepts 18 on a Standard boat', () => {
    expect(meetsMinimumAge('2009-11-21', 'STANDARD', on)).toBe(false);
    expect(meetsMinimumAge('2008-11-20', 'STANDARD', on)).toBe(true);
  });

  it('refuses 20 and accepts 21 on an XL boat', () => {
    expect(meetsMinimumAge('2006-01-01', 'XL', on)).toBe(false);
    expect(meetsMinimumAge('2005-11-20', 'XL', on)).toBe(true);
  });

  it('accepts 5 and refuses 6 passengers on Standard; 10 / 11 on XL', () => {
    expect(fitsCapacity('STANDARD', 5)).toBe(true);
    expect(fitsCapacity('STANDARD', 6)).toBe(false);
    expect(fitsCapacity('XL', 10)).toBe(true);
    expect(fitsCapacity('XL', 11)).toBe(false);
  });
});

describe('low battery (BR7)', () => {
  it('warns the user at 20 % but not at 21 %', () => {
    expect(batteryAlert(21)).toBe('NONE');
    expect(batteryAlert(20)).toBe('USER');
  });

  it('alerts the operator at 10 % but not at 11 %', () => {
    expect(batteryAlert(11)).toBe('USER');
    expect(batteryAlert(10)).toBe('OPERATOR');
  });
});

describe('berths (BR14)', () => {
  it('counts free berths in service', () => {
    expect(freeBerths(dock({ berthsInService: 2 }), [boat(), boat({ id: 'b2' })])).toBe(0);
    expect(freeBerths(dock({ berthsInService: 3 }), [boat()])).toBe(2);
  });

  /** US-41: a boat left in a berth put out of service does not take one of the others. */
  it('does not count a boat moored in a berth out of service against the berths in service', () => {
    const twoBerths = dock({
      berths: 2,
      berthsInService: 1,
      berthList: [
        { id: 'berth-1', number: 1, inService: true },
        { id: 'berth-2', number: 2, inService: false },
      ],
    });

    expect(freeBerths(twoBerths, [boat({ berth: 2 })])).toBe(1);
    expect(freeBerths(twoBerths, [boat({ berth: 1 })])).toBe(0);
  });

  it('counts no more than the berth limit leaves, and never below zero (US-27)', () => {
    expect(freeBerths(dock({ berthLimit: 2 }), [boat()])).toBe(1);
    expect(freeBerths(dock({ berthLimit: 1 }), [boat(), boat({ id: 'b2' })])).toBe(0);
  });
});

describe('adding berths to a dock (BRK-321)', () => {
  it('leaves room up to 10 berths per dock', () => {
    expect(berthsLeftToAdd(dock({ berths: 4 }))).toBe(6);
    expect(berthsLeftToAdd(dock({ berths: 9 }))).toBe(1);
    expect(berthsLeftToAdd(dock({ berths: 10 }))).toBe(0);
  });
});

describe('the fleet by dock (US-30)', () => {
  it('counts the boats of each dock by what they need, then the boats out on the canal', () => {
    const boats = [
      boat({ id: 'b1', state: 'AVAILABLE' }),
      boat({ id: 'b2', state: 'CHARGING' }),
      boat({ id: 'b3', state: 'REPAIR_REQUIRED' }),
      boat({ id: 'b4', state: 'RETIRED' }),
      boat({ id: 'b5', state: 'IN_USE', dockId: null }),
    ];

    expect(fleetByDock([dock(), dock({ id: 'd2' })], boats)).toEqual([
      { dock: dock(), available: 1, charging: 1, attention: 1, total: 3 },
      { dock: dock({ id: 'd2' }), available: 0, charging: 0, attention: 0, total: 0 },
      { dock: null, available: 0, charging: 0, attention: 0, total: 1 },
    ]);
  });
});

describe('limits of the rules of use (US-26)', () => {
  const CITY: RulesOfUse = {
    maxTripMinutes: 90,
    opensAt: '08:00',
    closesAt: '22:00',
    minDriverAge: { STANDARD: 18, XL: 21 },
  };

  it('accepts the city rules', () => {
    expect(rulesOfUseProblem(CITY)).toBeNull();
  });

  it.each([
    [10, 'The maximum trip duration must be more than 10 minutes.'],
    [11, null],
  ])('maximum of %i minutes -> %s', (maxTripMinutes, problem) => {
    expect(rulesOfUseProblem({ ...CITY, maxTripMinutes })).toBe(problem);
  });

  it.each([
    ['22:00', '22:00'],
    ['22:00', '08:00'],
    ['08:00', '00:00'],
  ])('opening %s and closing %s are refused', (opensAt, closesAt) => {
    expect(rulesOfUseProblem({ ...CITY, opensAt, closesAt })).toBe(
      'The operating hours must open before they close, on the same day.',
    );
  });

  it.each([
    ['08:15', 'The operating hours must last more than 15 minutes, to leave time to reserve.'],
    ['08:16', null],
  ])('opening 08:00 and closing %s -> %s', (closesAt, problem) => {
    expect(rulesOfUseProblem({ ...CITY, closesAt })).toBe(problem);
  });

  it.each([
    [15, 'The minimum driver age must be at least 16.'],
    [16, null],
  ])('minimum age %i -> %s', (age, problem) => {
    expect(rulesOfUseProblem({ ...CITY, minDriverAge: { STANDARD: age, XL: 21 } })).toBe(problem);
  });
});
