/** Dev tokens by role name, injected by vite.config.ts on the dev server only (empty otherwise). */
declare const __DEV_TOKENS__: Record<string, string>;

interface ImportMetaEnv {
  /** US-16: Stripe publishable key (test mode). Without it the wallet only works in FAKE mode. */
  readonly VITE_STRIPE_PUBLISHABLE_KEY?: string;
}
