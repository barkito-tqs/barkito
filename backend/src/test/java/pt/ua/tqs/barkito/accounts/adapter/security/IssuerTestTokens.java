package pt.ua.tqs.barkito.accounts.adapter.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Signs test tokens for the issuers of the resource server: RS256 tokens as Keycloak signs them,
 * with the public key served from a local JWKS endpoint, and HS256 tokens as the dev issuer.
 */
final class IssuerTestTokens {

  static final String KEYCLOAK_ISSUER = "http://keycloak.test/auth/realms/barkito";
  static final String DEV_ISSUER = "barkito-dev";
  static final String DEV_SECRET = "a-test-secret-of-at-least-32-bytes-long";

  private static final int RSA_KEY_BITS = 2048;
  private static final Duration LIFETIME = Duration.ofHours(1);
  private static final RSAKey KEY = generateKey();
  private static final HttpServer JWKS_SERVER = startJwksServer();

  private IssuerTestTokens() {}

  static String jwkSetUri() {
    return "http://localhost:" + JWKS_SERVER.getAddress().getPort() + "/jwks";
  }

  /** A token as Keycloak issues it: RS256, with the roles in {@code realm_access.roles}. */
  static String keycloakToken(String issuer, String role) {
    try {
      return sign(new RSASSASigner(KEY), JWSAlgorithm.RS256, issuer, role);
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  /** A token signed with the shared dev secret. */
  static String devToken(String issuer, String role) {
    try {
      return sign(
          new MACSigner(DEV_SECRET.getBytes(StandardCharsets.UTF_8)),
          JWSAlgorithm.HS256,
          issuer,
          role);
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String sign(JWSSigner signer, JWSAlgorithm algorithm, String issuer, String role) {
    JWTClaimsSet claims =
        new JWTClaimsSet.Builder()
            .subject("test-subject")
            .issuer(issuer)
            .issueTime(new Date())
            .expirationTime(Date.from(Instant.now().plus(LIFETIME)))
            .claim("realm_access", Map.of("roles", List.of(role)))
            .build();
    try {
      SignedJWT jwt =
          new SignedJWT(new JWSHeader.Builder(algorithm).keyID(KEY.getKeyID()).build(), claims);
      jwt.sign(signer);
      return jwt.serialize();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  private static RSAKey generateKey() {
    try {
      return new RSAKeyGenerator(RSA_KEY_BITS).keyID("test-key").generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  private static HttpServer startJwksServer() {
    try {
      HttpServer server =
          HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
      server.createContext(
          "/jwks",
          exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
