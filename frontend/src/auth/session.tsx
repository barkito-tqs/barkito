import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import { setSessionLostHandler } from '../api/auth';
import { adoptUser } from '../api/store';
import type { Role, User } from '../domain/types';
import { userFromToken } from './identity';
import { appRoot, keycloak, KEYCLOAK_INIT } from './keycloak';

/**
 * Session from the Barkito realm of Keycloak (OpenID Connect, authorization code with PKCE). The
 * user and the role come from the access token; the role decides which area is shown (US-02).
 */

/** starting: keycloak-js is checking the session; unreachable: Keycloak did not answer. */
export type SessionStatus = 'starting' | 'ready' | 'unreachable';

export interface Session {
  status: SessionStatus;
  user: User | null;
  /** Signed in at Keycloak, but the account has no Barkito role, so there is no user. */
  roleless: boolean;
  /** Opens the Keycloak page; rejects if it cannot be opened. */
  signIn: () => Promise<void>;
  register: () => Promise<void>;
  signOut: () => void;
}

export const SessionContext = createContext<Session | null>(null);

interface Identity {
  status: SessionStatus;
  user: User | null;
  roleless: boolean;
}

const STARTING: Identity = { status: 'starting', user: null, roleless: false };

function identityOf(authenticated: boolean): Identity {
  if (!authenticated || !keycloak.tokenParsed) {
    return { status: 'ready', user: null, roleless: false };
  }
  const user = userFromToken(keycloak.tokenParsed);
  if (user) adoptUser(user);
  return { status: 'ready', user, roleless: user === null };
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const [identity, setIdentity] = useState<Identity>(STARTING);
  // keycloak-js can be initialised once; React runs effects twice in development.
  const starting = useRef<Promise<boolean> | null>(null);

  useEffect(() => {
    let current = true;
    starting.current ??= keycloak.init(KEYCLOAK_INIT);
    starting.current.then(
      (authenticated) => {
        if (current) setIdentity(identityOf(authenticated));
      },
      () => {
        if (current) setIdentity({ status: 'unreachable', user: null, roleless: false });
      },
    );
    setSessionLostHandler(() => setIdentity(identityOf(false)));
    return () => {
      current = false;
      setSessionLostHandler(null);
    };
  }, []);

  const signIn = useCallback(() => keycloak.login({ redirectUri: appRoot() }), []);
  const register = useCallback(() => keycloak.register({ redirectUri: appRoot() }), []);
  const signOut = useCallback(() => void keycloak.logout({ redirectUri: appRoot() }), []);

  const value = useMemo<Session>(
    () => ({ ...identity, signIn, register, signOut }),
    [identity, signIn, register, signOut],
  );

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): Session {
  const session = useContext(SessionContext);
  if (!session) throw new Error('useSession must be used inside SessionProvider');
  return session;
}

/** The signed-in user; only call it inside a route that requires a session. */
export function useUser(): User {
  const { user } = useSession();
  if (!user) throw new Error('No signed-in user');
  return user;
}

export const ROLE_LABEL: Record<Role, string> = {
  END_USER: 'End user',
  OPERATOR: 'Operator',
  TECHNICIAN: 'Field Technician',
  CLIENT_MANAGER: 'Client manager',
  ADMIN: 'Platform admin',
};

export const HOME_BY_ROLE: Record<Role, string> = {
  END_USER: '/boats',
  OPERATOR: '/fleet',
  TECHNICIAN: '/my-tickets',
  CLIENT_MANAGER: '/kpis',
  ADMIN: '/admin',
};
