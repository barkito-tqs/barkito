import { formatCents } from '../domain/pricing';
import { getState } from './store';
import { showNotice, type LowBatteryNotice } from './notices';

function lowBattery(changes: Partial<LowBatteryNotice>): LowBatteryNotice {
  return {
    type: 'LOW_BATTERY',
    tripId: 't-1',
    batteryPercent: 18,
    advice: 'NEAREST_WITH_FREE_BERTH',
    dock: 'Old Market',
    freeBerths: 2,
    ...changes,
  };
}

function lastNotice() {
  return getState().notices.at(-1);
}

describe('the notices pushed to the end user', () => {
  it('shows the overtime warning (BR12)', () => {
    showNotice({ type: 'APPROACHING', tripId: 't-1', maxMinutes: 90, overtimeCentsPerMinute: 75 });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'warning' });
    expect(lastNotice()?.text).toMatch(/^10 minutes left before overtime\./);
  });

  it('sends the user to the nearest dock with a free berth (BR7, BR14)', () => {
    showNotice(lowBattery({}));

    expect(lastNotice()).toMatchObject({
      audience: 'USER',
      tone: 'warning',
      text: 'Battery at 18 %. Head to Old Market now: 2 free berths.',
    });
  });

  it('says one free berth in the singular', () => {
    showNotice(lowBattery({ freeBerths: 1 }));

    expect(lastNotice()?.text).toBe('Battery at 18 %. Head to Old Market now: 1 free berth.');
  });

  it('tells the user what to do when every berth is taken', () => {
    showNotice(lowBattery({ advice: 'NEAREST_FULL', freeBerths: 0 }));

    expect(lastNotice()?.text).toBe(
      'Battery at 18 %. Head to Old Market now. Its berths are all taken at the moment; wait close' +
        ' to it and end your trip as soon as one is free. The operator has been told.',
    );
  });

  it('sends the user back to where the trip started when the boat has no position', () => {
    showNotice(lowBattery({ advice: 'TRIP_START', freeBerths: 0 }));

    expect(lastNotice()?.text).toBe(
      'Battery at 18 %. Head back to Old Market, where your trip started.',
    );
  });

  it('sends the user to the nearest dock when no dock is known', () => {
    showNotice(lowBattery({ advice: 'NONE', dock: null, freeBerths: 0 }));

    expect(lastNotice()?.text).toBe('Battery at 18 %. Head back to the nearest dock now.');
  });

  it('tells the user the trip ended because the battery ran out (BR16)', () => {
    showNotice({
      type: 'TRIP_ENDED',
      tripId: 't-1',
      reason: 'BATTERY_EMPTY',
      priceCents: 750,
      recoveryFeeCents: 0,
    });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'danger' });
    expect(lastNotice()?.text).toBe(
      `Your boat ran out of battery, so your trip has ended. You paid ${formatCents(750)}, with no towing fee. The boat will be towed back to a dock.`,
    );
    expect(lastNotice()?.text).toContain('€7.50');
  });

  it('tells the user the trip ended because the boat broke down (BR16)', () => {
    showNotice({
      type: 'TRIP_ENDED',
      tripId: 't-1',
      reason: 'BOAT_FAULT',
      priceCents: 700,
      recoveryFeeCents: 0,
    });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'danger' });
    expect(lastNotice()?.text).toBe(
      `Your boat broke down, so your trip has ended. You paid ${formatCents(700)}, with no towing fee. The boat will be towed back to a dock.`,
    );
  });

  it('warns that the boat has not moved and the trip will end (BR15)', () => {
    showNotice({
      type: 'ABANDON_WARNING',
      tripId: 't-1',
      stationarySince: '2026-12-14T10:00:00Z',
      recoveryFeeCents: 2000,
    });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'warning' });
    expect(lastNotice()?.text).toBe(
      'Your boat has not moved for 5 minutes. If it stays still for 5 more, your trip ends and you pay until it stopped, plus a €20.00 recovery fee if it is outside a dock.',
    );
  });

  it('names the recovery fee of the boat in the warning (BR15)', () => {
    showNotice({
      type: 'ABANDON_WARNING',
      tripId: 't-1',
      stationarySince: '2026-12-14T10:00:00Z',
      recoveryFeeCents: 4000,
    });

    expect(lastNotice()?.text).toContain(`plus a ${formatCents(4000)} recovery fee`);
  });

  it('tells the user the trip ended because the boat was left still outside a dock (BR15)', () => {
    showNotice({
      type: 'TRIP_ENDED',
      tripId: 't-1',
      reason: 'ABANDONED',
      priceCents: 3100,
      recoveryFeeCents: 2000,
    });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'danger' });
    expect(lastNotice()?.text).toBe(
      `Your boat was left still for 10 minutes, so your trip has ended. You paid ${formatCents(3100)}, including a ${formatCents(2000)} recovery fee. A technician will bring the boat back.`,
    );
  });

  it('tells the user the boat stays at the dock when the abandoned trip ends there (BR15)', () => {
    showNotice({
      type: 'TRIP_ENDED',
      tripId: 't-1',
      reason: 'ABANDONED',
      priceCents: 750,
      recoveryFeeCents: 0,
    });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'danger' });
    expect(lastNotice()?.text).toBe(
      `Your boat was left still for 10 minutes, so your trip has ended. You paid ${formatCents(750)}. The boat stays at the dock.`,
    );
  });
});
