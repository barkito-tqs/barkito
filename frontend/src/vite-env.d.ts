interface ImportMetaEnv {
  /** US-16: Stripe publishable key (test mode). Without it the wallet only works in FAKE mode. */
  readonly VITE_STRIPE_PUBLISHABLE_KEY?: string;
  /** Base URL of Keycloak, including its /auth path. Defaults to the local one, http://localhost:8180/auth. */
  readonly VITE_KEYCLOAK_URL?: string;
}
