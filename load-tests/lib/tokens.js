import crypto from 'k6/crypto';
import encoding from 'k6/encoding';

/**
 * Dev tokens (docs/qa/load-tests.md): HS256 JWTs signed with the dev secret, which the backend
 * trusts in its `dev` profile only (application-dev.properties). The same claims as DevTokens in
 * the backend tests: issuer barkito-dev, the role in realm_access, and for an end user the profile
 * claims the backend needs (name, email, birthdate).
 */
const SECRET = __ENV.DEV_JWT_SECRET || 'barkito-local-dev-secret-not-for-deploys-0123';
const ISSUER = 'barkito-dev';
const LIFETIME_SECONDS = 2 * 60 * 60;
/** An adult, so the minimum driver age (BR1) never refuses a boat. */
const BIRTH_DATE = '1990-01-01';

const base64url = (text) => encoding.b64encode(text, 'rawurl');

function sign(claims) {
  const header = base64url(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
  const payload = base64url(JSON.stringify(claims));
  const signature = crypto.hmac('sha256', SECRET, `${header}.${payload}`, 'base64rawurl');
  return `${header}.${payload}.${signature}`;
}

function claimsOf(subject, role) {
  const now = Math.floor(Date.now() / 1000);
  return {
    iss: ISSUER,
    sub: subject,
    iat: now,
    exp: now + LIFETIME_SECONDS,
    realm_access: { roles: [role] },
  };
}

/** The bearer token of an end user, new to Barkito when the subject is. */
export function endUserToken(subject) {
  return sign({
    ...claimsOf(subject, 'END_USER'),
    name: `Load ${subject}`,
    email: `${subject}@barkito.test`,
    birthdate: BIRTH_DATE,
  });
}

/** The bearer token of a staff user: OPERATOR, CLIENT_MANAGER, … */
export function staffToken(role) {
  return sign(claimsOf(`k6-${role.toLowerCase()}`, role));
}
