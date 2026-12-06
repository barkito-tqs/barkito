import { ArrowRight, CalendarDays, CircleAlert, ShieldCheck, UserRound } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Navigate } from 'react-router-dom';
import logo from '../assets/barkito-logo-dark.png';
import { HOME_BY_ROLE, useSession } from '../auth/session';

function Welcome() {
  return (
    <div>
      <h2 id="signin-title">Welcome aboard</h2>
      <p className="entry-lead">Sign in with your Barkito account, or create one in a minute.</p>
    </div>
  );
}

function Redirecting() {
  return (
    <div className="signin-inner redirect" role="status" aria-live="polite">
      <span className="spinner" aria-hidden="true" />
      <h2 id="signin-title">Signing you in…</h2>
      <p className="muted">Taking you to the Barkito sign-in page.</p>
    </div>
  );
}

function Notice({ title, children }: { title: string; children: string }) {
  return (
    <div className="notice" role="alert">
      <CircleAlert aria-hidden="true" />
      <div>
        <strong>{title}</strong>
        <p className="small">{children}</p>
      </div>
    </div>
  );
}

/** The entry screen: both buttons open the Barkito sign-in page of Keycloak (US-01). */
export function SignIn() {
  const { status, user, roleless, signIn, register, signOut } = useSession();
  const [leaving, setLeaving] = useState(false);

  // Back from the Keycloak page can restore this page from the back/forward cache as it was left.
  useEffect(() => {
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted) setLeaving(false);
    };
    window.addEventListener('pageshow', onPageShow);
    return () => window.removeEventListener('pageshow', onPageShow);
  }, []);

  /** Opens the Keycloak page; if that fails, the entry buttons come back. */
  const leaveFor = (open: () => Promise<void>) => {
    setLeaving(true);
    open().catch(() => setLeaving(false));
  };

  if (user) return <Navigate to={HOME_BY_ROLE[user.role]} replace />;

  return (
    <div className="signin">
      <section className="signin-hero">
        <img src={logo} alt="Barkito" width={240} height={240} />
        <h1>Shared Electric Boats on the Canals of Ria Nova</h1>
        <p>
          Reserve a boat while you walk to the dock, unlock it with its QR code and leave it at any
          dock with a free berth.
        </p>
        <svg className="wake" viewBox="0 0 1200 120" preserveAspectRatio="none" aria-hidden="true">
          <path d="M0 70 C 200 30, 400 110, 600 70 S 1000 30, 1200 70" />
          <path d="M0 95 C 250 60, 450 125, 700 92 S 1050 60, 1200 95" />
        </svg>
      </section>
      <section className="signin-panel" aria-labelledby="signin-title">
        {status === 'starting' || leaving ? (
          <Redirecting />
        ) : status === 'unreachable' ? (
          <div className="signin-inner entry">
            <Welcome />
            <Notice title="The sign-in service is not answering.">Try again in a moment.</Notice>
            <div className="entry-actions">
              <button
                type="button"
                className="btn btn-primary btn-block"
                onClick={() => window.location.reload()}
              >
                Try again
              </button>
            </div>
          </div>
        ) : roleless ? (
          <div className="signin-inner entry">
            <Welcome />
            <Notice title="This account has no Barkito role yet.">
              Ask the administrator to give it one, then sign in again.
            </Notice>
            <div className="entry-actions">
              <button type="button" className="btn btn-primary btn-block" onClick={signOut}>
                Sign out
              </button>
            </div>
          </div>
        ) : (
          <div className="signin-inner entry">
            <Welcome />
            <div className="entry-actions">
              <button
                type="button"
                className="btn btn-primary btn-block"
                onClick={() => leaveFor(signIn)}
              >
                Sign in
                <ArrowRight aria-hidden="true" />
              </button>
              <div className="divider">New to Barkito?</div>
              <button
                type="button"
                className="btn btn-secondary btn-block"
                onClick={() => leaveFor(register)}
              >
                Create an account
              </button>
            </div>
            <ul className="entry-facts" aria-label="What you need to know">
              <li>
                <CalendarDays aria-hidden="true" />
                <span>We ask for your date of birth: Standard boats need 18+, XL boats 21+.</span>
              </li>
              <li>
                <ShieldCheck aria-hidden="true" />
                <span>
                  Your password stays with the Barkito sign-in service, never in this app.
                </span>
              </li>
              <li>
                <UserRound aria-hidden="true" />
                <span>
                  Staff accounts (operators, technicians, managers) are created by the
                  administrator.
                </span>
              </li>
            </ul>
            <p className="entry-foot">
              Both buttons open the Barkito sign-in page and bring you back here.
            </p>
          </div>
        )}
      </section>
    </div>
  );
}
