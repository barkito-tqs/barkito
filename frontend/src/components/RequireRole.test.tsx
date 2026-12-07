import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { SignedInAs } from '../test/session';
import { RequireRole } from './RequireRole';

const ADMIN_ID = 'u-admin';
const OPERATOR_ID = 'u-armando';

function openOperatorAreaAs(userId: string) {
  render(
    <MemoryRouter>
      <SignedInAs userId={userId}>
        <RequireRole role="OPERATOR">
          <p>Fleet page</p>
        </RequireRole>
      </SignedInAs>
    </MemoryRouter>,
  );
}

/** US-02: the web UI shows only the pages of the user's role. */
describe('RequireRole (US-02)', () => {
  it('refuses an operator area to another role and points to the own area', () => {
    openOperatorAreaAs(ADMIN_ID);

    expect(screen.getByText('This Area Belongs to Another Role')).toBeInTheDocument();
    expect(screen.queryByText('Fleet page')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to Your Area' })).toHaveAttribute('href', '/admin');
  });

  it('shows the page to a user with the matching role', () => {
    openOperatorAreaAs(OPERATOR_ID);

    expect(screen.getByText('Fleet page')).toBeInTheDocument();
    expect(screen.queryByText('This Area Belongs to Another Role')).not.toBeInTheDocument();
  });
});
