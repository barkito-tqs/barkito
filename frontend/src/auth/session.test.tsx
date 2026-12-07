import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeKeycloak, resetFakeKeycloak, signInFake } from '../test/fakeKeycloak';
import { SessionProvider, useSession } from './session';

vi.mock('keycloak-js', async () => (await import('../test/fakeKeycloak')).keycloakJsMock());

const OPERATOR_CLAIMS = {
  sub: 'op-1',
  name: 'Armando Teles',
  realm_access: { roles: ['default-roles-barkito', 'OPERATOR'] },
};

function Probe() {
  const { status, user, roleless, signIn, register, signOut } = useSession();
  return (
    <div>
      <p>status: {status}</p>
      <p>user: {user ? `${user.name} (${user.role})` : 'none'}</p>
      <p>roleless: {String(roleless)}</p>
      <button onClick={signIn}>sign in</button>
      <button onClick={register}>register</button>
      <button onClick={signOut}>sign out</button>
    </div>
  );
}

function open() {
  render(
    <SessionProvider>
      <Probe />
    </SessionProvider>,
  );
}

describe('session from Keycloak', () => {
  beforeEach(resetFakeKeycloak);

  it('starts Keycloak with PKCE S256 for the barkito-web client and waits for it', async () => {
    open();

    expect(screen.getByText('status: starting')).toBeInTheDocument();
    await screen.findByText('status: ready');
    expect(fakeKeycloak.init).toHaveBeenCalledWith(
      expect.objectContaining({ onLoad: 'check-sso', pkceMethod: 'S256' }),
    );
  });

  it('has no user when nobody is signed in', async () => {
    open();

    await screen.findByText('status: ready');
    expect(screen.getByText('user: none')).toBeInTheDocument();
  });

  it('has the user of the token: name and role', async () => {
    signInFake(OPERATOR_CLAIMS);
    open();

    expect(await screen.findByText('user: Armando Teles (OPERATOR)')).toBeInTheDocument();
  });

  it('flags an account that has no Barkito role and has no user', async () => {
    signInFake({ sub: 'x', name: 'No Role', realm_access: { roles: ['default-roles-barkito'] } });
    open();

    await screen.findByText('roleless: true');
    expect(screen.getByText('user: none')).toBeInTheDocument();
  });

  it('reports an unreachable Keycloak', async () => {
    fakeKeycloak.init.mockRejectedValue(new Error('Failed to fetch'));
    open();

    expect(await screen.findByText('status: unreachable')).toBeInTheDocument();
  });

  it('opens the Keycloak sign-in and registration pages and comes back to the app root', async () => {
    open();
    await screen.findByText('status: ready');

    await userEvent.click(screen.getByRole('button', { name: 'sign in' }));
    await userEvent.click(screen.getByRole('button', { name: 'register' }));

    const backHere = { redirectUri: `${window.location.origin}/` };
    expect(fakeKeycloak.login).toHaveBeenCalledWith(backHere);
    expect(fakeKeycloak.register).toHaveBeenCalledWith(backHere);
  });

  it('signs out through Keycloak and returns to the app root', async () => {
    signInFake(OPERATOR_CLAIMS);
    open();
    await screen.findByText('user: Armando Teles (OPERATOR)');

    await userEvent.click(screen.getByRole('button', { name: 'sign out' }));

    expect(fakeKeycloak.logout).toHaveBeenCalledWith({ redirectUri: `${window.location.origin}/` });
  });

  it('drops the user when the token can no longer be refreshed', async () => {
    signInFake(OPERATOR_CLAIMS);
    fakeKeycloak.updateToken.mockRejectedValue(new Error('refresh token expired'));
    open();
    await screen.findByText('user: Armando Teles (OPERATOR)');

    const { authorizationHeader } = await import('../api/auth');
    await authorizationHeader().catch(() => undefined);

    await waitFor(() => expect(screen.getByText('user: none')).toBeInTheDocument());
  });
});
