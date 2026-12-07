import type { KeycloakTokenParsed } from 'keycloak-js';
import type { Role, User } from '../domain/types';

/** Barkito roles from the most to the least privileged; an account with several gets the first. */
const ROLES_BY_PRECEDENCE: Role[] = [
  'ADMIN',
  'CLIENT_MANAGER',
  'OPERATOR',
  'TECHNICIAN',
  'END_USER',
];

/** The claims of the Keycloak access token that Barkito reads. */
type Claims = KeycloakTokenParsed & {
  name?: string;
  preferred_username?: string;
  email?: string;
  birthdate?: string;
};

/**
 * The signed-in user from the access token: id is the subject, the role is the Barkito role among
 * the realm roles (Keycloak adds its own, such as default-roles-barkito). Null when the token has
 * no subject or the account has no Barkito role.
 */
export function userFromToken(claims: Claims): User | null {
  const role = ROLES_BY_PRECEDENCE.find((r) => claims.realm_access?.roles.includes(r));
  if (!claims.sub || !role) return null;
  return {
    id: claims.sub,
    name: claims.name ?? claims.preferred_username ?? '',
    email: claims.email ?? '',
    role,
    birthDate: claims.birthdate ?? '',
    // The wallet is not read from the token; the wallet page and the mock store fill it in.
    hasPaymentMethod: false,
    debtCents: 0,
  };
}
