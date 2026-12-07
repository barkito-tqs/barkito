import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { SessionContext, type Session } from '../auth/session';
import { SignIn } from './SignIn';

function show(overrides: Partial<Session> = {}) {
  const session: Session = {
    status: 'ready',
    user: null,
    roleless: false,
    signIn: vi.fn().mockResolvedValue(undefined),
    register: vi.fn().mockResolvedValue(undefined),
    signOut: vi.fn(),
    ...overrides,
  };
  render(
    <MemoryRouter initialEntries={['/sign-in']}>
      <SessionContext.Provider value={session}>
        <SignIn />
      </SessionContext.Provider>
    </MemoryRouter>,
  );
  return session;
}

describe('entry screen', () => {
  it('welcomes the visitor and opens the Keycloak sign-in page from "Sign in"', async () => {
    const session = show();

    expect(screen.getByRole('heading', { name: 'Welcome aboard' })).toBeInTheDocument();
    expect(
      screen.getByText('Sign in with your Barkito account, or create one in a minute.'),
    ).toBeInTheDocument();
    expect(screen.getByText('New to Barkito?')).toBeInTheDocument();
    expect(
      screen.getByText('Both buttons open the Barkito sign-in page and bring you back here.'),
    ).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(session.signIn).toHaveBeenCalledTimes(1);
    expect(session.register).not.toHaveBeenCalled();
  });

  it('opens the Keycloak registration page from "Create an account"', async () => {
    const session = show();

    await userEvent.click(screen.getByRole('button', { name: 'Create an account' }));

    expect(session.register).toHaveBeenCalledTimes(1);
    expect(session.signIn).not.toHaveBeenCalled();
  });

  it('shows "Signing you in…" while keycloak-js starts', () => {
    show({ status: 'starting' });

    expect(screen.getByRole('status')).toHaveTextContent('Signing you in…');
    expect(screen.queryByRole('button', { name: 'Sign in' })).not.toBeInTheDocument();
  });

  it('shows "Signing you in…" after the button is pressed, while the browser leaves for Keycloak', async () => {
    show();

    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(screen.getByRole('status')).toHaveTextContent('Signing you in…');
  });

  it('says the sign-in service is not answering and offers to try again', async () => {
    const reload = vi.fn();
    vi.stubGlobal('location', { ...window.location, reload });
    show({ status: 'unreachable' });

    expect(screen.getByRole('alert')).toHaveTextContent('The sign-in service is not answering.');
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));

    expect(reload).toHaveBeenCalledTimes(1);
    vi.unstubAllGlobals();
  });

  it('tells an account without a Barkito role and offers to sign out', async () => {
    const session = show({ roleless: true });

    expect(screen.getByRole('alert')).toHaveTextContent('has no Barkito role');
    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));

    expect(session.signOut).toHaveBeenCalledTimes(1);
  });

  it('returns to the entry buttons when the page comes back from the back/forward cache', async () => {
    show();
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(screen.getByRole('status')).toBeInTheDocument();

    act(() => {
      window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true }));
    });

    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('stays on "Signing you in…" on a normal page show', async () => {
    show();
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    act(() => {
      window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: false }));
    });

    expect(screen.getByRole('status')).toBeInTheDocument();
  });

  it.each([
    ['Sign in', 'signIn'],
    ['Create an account', 'register'],
  ] as const)('returns to the entry buttons when "%s" fails', async (name, action) => {
    const session = show({ [action]: vi.fn().mockRejectedValue(new Error('no endpoint')) });

    await userEvent.click(screen.getByRole('button', { name }));

    expect(await screen.findByRole('button', { name })).toBeInTheDocument();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
    expect(session[action]).toHaveBeenCalledTimes(1);
  });
});
