package pt.ua.tqs.barkito.accounts.adapter.security;

import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * A token issuer the resource server trusts, with the decoder that validates its tokens (D7). A
 * token is validated by the decoder of the issuer in its {@code iss} claim; any other issuer is
 * refused.
 */
record TrustedIssuer(String issuer, JwtDecoder decoder) {}
