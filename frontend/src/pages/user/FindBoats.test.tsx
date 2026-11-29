import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { SessionProvider } from '../../auth/session';
import { FindBoats } from './FindBoats';

const SESSION_KEY = 'barkito.session.userId';
const FRANCISCA_ID = 'u-francisca';

function openFindBoats() {
  window.localStorage.setItem(SESSION_KEY, FRANCISCA_ID);
  render(
    <MemoryRouter initialEntries={['/boats']}>
      <SessionProvider>
        <Routes>
          <Route path="/boats" element={<FindBoats />} />
        </Routes>
      </SessionProvider>
    </MemoryRouter>,
  );
}

const oldMarketPin = () => screen.getByRole('link', { name: /^Old Market: / });
const waterfrontPin = () => screen.getByRole('link', { name: /^Waterfront: / });
const dockHeading = (name: string) => screen.queryByRole('heading', { name, level: 2 });

/** BRK-506: a dock selected on the map can be cleared by clicking it again. */
describe('selecting a dock on the map (US-09)', () => {
  afterEach(() => {
    window.localStorage.clear();
  });

  it('shows the boats of the dock clicked on the map', () => {
    openFindBoats();

    fireEvent.click(oldMarketPin());

    expect(dockHeading('Old Market')).toBeInTheDocument();
    expect(oldMarketPin()).toHaveAttribute('aria-current', 'true');
  });

  it('clears the selection when the selected dock is clicked again', () => {
    openFindBoats();
    fireEvent.click(oldMarketPin());

    fireEvent.click(oldMarketPin());

    expect(dockHeading('Old Market')).not.toBeInTheDocument();
    expect(oldMarketPin()).not.toHaveAttribute('aria-current');
  });

  it('moves the selection to another dock', () => {
    openFindBoats();
    fireEvent.click(oldMarketPin());

    fireEvent.click(waterfrontPin());

    expect(dockHeading('Waterfront')).toBeInTheDocument();
    expect(dockHeading('Old Market')).not.toBeInTheDocument();
  });

  it('links the selected pin to the page without a dock and the others to their dock', () => {
    openFindBoats();
    fireEvent.click(oldMarketPin());

    expect(oldMarketPin()).not.toHaveAttribute('href', expect.stringContaining('dock='));
    expect(waterfrontPin()).toHaveAttribute('href', expect.stringContaining('dock='));
  });
});
