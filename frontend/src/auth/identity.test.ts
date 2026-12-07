import { userFromToken } from './identity';

const FRANCISCA = {
  sub: '3f1c0a52-9b1e-4a37-8f7d-2c5d6e7a8b90',
  name: 'Francisca Borges',
  preferred_username: 'francisca',
  email: 'francisca@barkito.example',
  birthdate: '1992-04-03',
  realm_access: { roles: ['default-roles-barkito', 'offline_access', 'END_USER'] },
};

describe('the signed-in user from the Keycloak token', () => {
  it('takes id, name, email and date of birth from the claims and the role from the realm roles', () => {
    expect(userFromToken(FRANCISCA)).toEqual({
      id: '3f1c0a52-9b1e-4a37-8f7d-2c5d6e7a8b90',
      name: 'Francisca Borges',
      email: 'francisca@barkito.example',
      role: 'END_USER',
      birthDate: '1992-04-03',
      hasPaymentMethod: false,
      debtCents: 0,
    });
  });

  it('falls back to the username when the token has no name', () => {
    expect(userFromToken({ ...FRANCISCA, name: undefined })?.name).toBe('francisca');
  });

  it.each(['END_USER', 'OPERATOR', 'TECHNICIAN', 'CLIENT_MANAGER', 'ADMIN'])(
    'picks the Barkito role %s among the Keycloak default roles',
    (role) => {
      const claims = {
        ...FRANCISCA,
        realm_access: { roles: ['uma_authorization', role, 'default-roles-barkito'] },
      };

      expect(userFromToken(claims)?.role).toBe(role);
    },
  );

  it('has no user when the account has no Barkito role', () => {
    const claims = { ...FRANCISCA, realm_access: { roles: ['default-roles-barkito'] } };

    expect(userFromToken(claims)).toBeNull();
    expect(userFromToken({ ...FRANCISCA, realm_access: undefined })).toBeNull();
  });

  it('picks the most privileged role when an account has several', () => {
    const claims = { ...FRANCISCA, realm_access: { roles: ['END_USER', 'OPERATOR'] } };

    expect(userFromToken(claims)?.role).toBe('OPERATOR');
  });

  it('has no user without a subject', () => {
    expect(userFromToken({ ...FRANCISCA, sub: undefined })).toBeNull();
  });
});
