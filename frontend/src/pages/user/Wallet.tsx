import { useEffect, useState, type FormEvent } from 'react';
import { Elements, PaymentElement, useElements, useStripe } from '@stripe/react-stripe-js';
import type { Stripe } from '@stripe/stripe-js';
import { loadStripe } from '@stripe/stripe-js/pure';
import { CreditCard, ShieldCheck } from 'lucide-react';
import { useUser } from '../../auth/session';
import { Alert, PageHead } from '../../components/ui';
import {
  ApiError,
  loadPaymentMethod,
  removeCard,
  saveCard,
  startCardSetup,
  type CardSetupResponse,
} from '../../api/store';
import type { CardSummary } from '../../domain/types';
import { PRICES, formatCents } from '../../domain/pricing';

const PUBLISHABLE_KEY = import.meta.env.VITE_STRIPE_PUBLISHABLE_KEY;

/** Stripe.js is loaded only the first time a real card setup needs it. */
let stripePromise: Promise<Stripe | null> | null = null;
function stripe(): Promise<Stripe | null> | null {
  if (!PUBLISHABLE_KEY) return null;
  stripePromise ??= loadStripe(PUBLISHABLE_KEY);
  return stripePromise;
}

function messageOf(e: unknown): string {
  return e instanceof ApiError ? e.message : 'Something went wrong. Try again.';
}

function cardLabel(card: CardSummary): string {
  const brand = card.brand.charAt(0).toUpperCase() + card.brand.slice(1);
  return `${brand} ending ${card.last4}`;
}

function expiry(card: CardSummary): string {
  const CENTURY = 100;
  return `${String(card.expiryMonth).padStart(2, '0')}/${String(card.expiryYear % CENTURY).padStart(2, '0')}`;
}

/** The Stripe Elements card form: the card details go from the browser straight to Stripe. */
function StripeCardForm({
  onConfirmed,
  onCancel,
}: {
  onConfirmed: (setupId: string) => Promise<void>;
  onCancel: () => void;
}) {
  const stripeJs = useStripe();
  const elements = useElements();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!stripeJs || !elements) return;
    setBusy(true);
    setError(null);
    const result = await stripeJs.confirmSetup({ elements, redirect: 'if_required' });
    if (result.error) {
      setError(result.error.message ?? 'The card could not be saved.');
      setBusy(false);
      return;
    }
    await onConfirmed(result.setupIntent.id);
    setBusy(false);
  }

  return (
    <form className="stack" onSubmit={submit}>
      <PaymentElement />
      {error && <Alert tone="danger">{error}</Alert>}
      <div className="row">
        <button type="submit" className="btn btn-primary" disabled={!stripeJs || busy}>
          Save Card
        </button>
        <button type="button" className="btn btn-ghost" onClick={onCancel} disabled={busy}>
          Cancel
        </button>
      </div>
    </form>
  );
}

/**
 * US-16: saved payment method. The card form is Stripe.js (Elements), so card details go straight
 * to Stripe and never reach the backend, which keeps only the payment method's id. When the
 * backend has no Stripe key (FAKE mode), a test card is saved instead.
 */
export function Wallet() {
  const user = useUser();
  const [card, setCard] = useState<CardSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [setup, setSetup] = useState<CardSetupResponse | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    loadPaymentMethod(user.id)
      .then(setCard)
      .catch((e: unknown) => setError(messageOf(e)))
      .finally(() => setLoading(false));
  }, [user.id]);

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
    }
  }

  const begin = () =>
    run(async () => {
      const started = await startCardSetup();
      if (started.mode === 'STRIPE' && !PUBLISHABLE_KEY) {
        throw new ApiError(500, 'Stripe is not configured in the web UI.');
      }
      setSetup(started);
    });

  const confirm = (setupId: string) =>
    run(async () => {
      setCard(await saveCard(user.id, setupId));
      setSetup(null);
    });

  const remove = () =>
    run(async () => {
      await removeCard(user.id);
      setCard(null);
    });

  return (
    <>
      <PageHead eyebrow="Wallet" title="Payment Method and Balance" />
      <div className="grid-2">
        <section className="card stack" aria-labelledby="card-title">
          <div className="card-head">
            <h2 id="card-title">Saved Card</h2>
            <ShieldCheck aria-hidden="true" className="muted" />
          </div>
          {loading ? (
            <p className="small muted">Loading your card…</p>
          ) : card ? (
            <div className="saved-card">
              <CreditCard aria-hidden="true" />
              <div>
                <strong>{cardLabel(card)}</strong>
                <p className="small muted">Expires {expiry(card)}</p>
              </div>
            </div>
          ) : (
            <Alert tone="warn">Add a card before you reserve or unlock a boat.</Alert>
          )}
          {error && <Alert tone="danger">{error}</Alert>}

          {setup?.mode === 'STRIPE' && (
            <Elements stripe={stripe()} options={{ clientSecret: setup.clientSecret }}>
              <StripeCardForm onConfirmed={confirm} onCancel={() => setSetup(null)} />
            </Elements>
          )}
          {setup?.mode === 'FAKE' && (
            <div className="stack">
              <Alert tone="info">
                Test mode: no Stripe key is configured, so a Visa test card is saved.
              </Alert>
              <div className="row">
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => confirm(setup.setupId)}
                  disabled={busy}
                >
                  Use Test Card
                </button>
                <button
                  type="button"
                  className="btn btn-ghost"
                  onClick={() => setSetup(null)}
                  disabled={busy}
                >
                  Cancel
                </button>
              </div>
            </div>
          )}

          <p className="small muted">
            Card details are typed into Stripe&rsquo;s secure form and go straight to Stripe.
            Barkito keeps only a reference to the card.
          </p>
          {!setup && !loading && (
            <div className="row">
              <button type="button" className="btn btn-secondary" onClick={begin} disabled={busy}>
                {card ? 'Replace Card' : 'Add Card'}
              </button>
              {card && (
                <button type="button" className="btn btn-danger" onClick={remove} disabled={busy}>
                  Remove Card
                </button>
              )}
            </div>
          )}
        </section>

        <section className="card stack" aria-labelledby="balance-title">
          <h2 id="balance-title">Balance</h2>
          {user.debtCents > 0 ? (
            <Alert tone="danger">
              You owe {formatCents(user.debtCents)}. Settle it to reserve or unlock boats again.
            </Alert>
          ) : (
            <Alert tone="ok">No pending debt. You can reserve and unlock boats.</Alert>
          )}
          <dl className="facts">
            <div>
              <dt>Deposit on a Standard trip</dt>
              <dd>{formatCents(PRICES.deposit.STANDARD)}</dd>
            </div>
            <div>
              <dt>Deposit on an XL trip</dt>
              <dd>{formatCents(PRICES.deposit.XL)}</dd>
            </div>
          </dl>
          <p className="small muted">
            The deposit is held when you unlock a boat and released when you end the trip, minus
            what you owe. Anything above the deposit becomes debt.
          </p>
        </section>
      </div>
    </>
  );
}
