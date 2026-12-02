/**
 * Tokens by role name, injected by vite.config.ts: the dev tokens on the dev server, the demo
 * tokens in the deployment build (D4), empty otherwise.
 */
declare const __DEV_TOKENS__: Record<string, string>;

/** True only in the deployment build (D4), set by vite.config.ts. */
declare const __DEMO_BUILD__: boolean;

interface ImportMetaEnv {
  /** US-16: Stripe publishable key (test mode). Without it the wallet only works in FAKE mode. */
  readonly VITE_STRIPE_PUBLISHABLE_KEY?: string;
}
