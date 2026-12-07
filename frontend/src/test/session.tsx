import type { ReactNode } from 'react';
import { SessionContext } from '../auth/session';
import { USERS } from '../api/mockData';

/** Renders the children as one of the seed accounts, without going through keycloak-js. */
export function SignedInAs({ userId, children }: { userId: string; children: ReactNode }) {
  const user = USERS.find((u) => u.id === userId);
  if (!user) throw new Error(`No seed account ${userId}`);
  return (
    <SessionContext.Provider
      value={{
        status: 'ready',
        user,
        roleless: false,
        signIn: async () => {},
        register: async () => {},
        signOut: () => {},
      }}
    >
      {children}
    </SessionContext.Provider>
  );
}
