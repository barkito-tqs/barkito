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
    showNotice({ type: 'TRIP_ENDED', tripId: 't-1', reason: 'BATTERY_EMPTY', priceCents: 750 });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'danger' });
    expect(lastNotice()?.text).toBe(
      `Your boat ran out of battery, so your trip has ended. You paid ${formatCents(750)}, with no towing fee. The boat will be towed back to a dock.`,
    );
    expect(lastNotice()?.text).toContain('€7.50');
  });

  it('tells the user the trip ended because the boat broke down (BR16)', () => {
    showNotice({ type: 'TRIP_ENDED', tripId: 't-1', reason: 'BOAT_FAULT', priceCents: 700 });

    expect(lastNotice()).toMatchObject({ audience: 'USER', tone: 'danger' });
    expect(lastNotice()?.text).toBe(
      `Your boat broke down, so your trip has ended. You paid ${formatCents(700)}, with no towing fee. The boat will be towed back to a dock.`,
    );
  });
});
