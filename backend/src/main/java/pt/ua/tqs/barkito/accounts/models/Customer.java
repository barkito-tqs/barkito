package pt.ua.tqs.barkito.accounts.models;

import java.time.YearMonth;
import java.util.Objects;
import java.util.UUID;

/**
 * An end user's account, identified by the subject of their identity provider token. US-16 keeps
 * only what payments need: the payment gateway's customer, the saved payment method with its
 * expiry, and the debt. US-01 adds the profile (name, email, birth date).
 */
public final class Customer {

  /** BR2: the highest debt, in cents, with which an account may still reserve or unlock. */
  public static final int MAX_DEBT_CENTS = 0;

  private final UUID id;
  private final String idpSubject;
  private final String gatewayCustomerId;
  private final String paymentMethodId;
  private final YearMonth paymentMethodExpiry;
  private final int debtCents;

  private Customer(
      UUID id,
      String idpSubject,
      String gatewayCustomerId,
      String paymentMethodId,
      YearMonth paymentMethodExpiry,
      int debtCents) {
    if ((paymentMethodId == null) != (paymentMethodExpiry == null)) {
      throw new IllegalArgumentException("A payment method and its expiry go together");
    }
    this.id = Objects.requireNonNull(id);
    this.idpSubject = Objects.requireNonNull(idpSubject);
    this.gatewayCustomerId = gatewayCustomerId;
    this.paymentMethodId = paymentMethodId;
    this.paymentMethodExpiry = paymentMethodExpiry;
    this.debtCents = debtCents;
  }

  /** A new account with no payment method and no debt. */
  public static Customer register(String idpSubject) {
    return new Customer(UUID.randomUUID(), idpSubject, null, null, null, 0);
  }

  /** Rebuilds an account in a known state, for persistence and tests. */
  public static Customer restore(
      UUID id,
      String idpSubject,
      String gatewayCustomerId,
      String paymentMethodId,
      YearMonth paymentMethodExpiry,
      int debtCents) {
    return new Customer(
        id, idpSubject, gatewayCustomerId, paymentMethodId, paymentMethodExpiry, debtCents);
  }

  /** Links the account to its customer at the payment gateway, created on the first card setup. */
  public Customer linkGatewayCustomer(String newGatewayCustomerId) {
    return new Customer(
        id,
        idpSubject,
        Objects.requireNonNull(newGatewayCustomerId),
        paymentMethodId,
        paymentMethodExpiry,
        debtCents);
  }

  /**
   * US-16: saves a payment method, replacing the previous one. The expiry is the last month the
   * card can be charged in, as the payment gateway reports it.
   */
  public Customer savePaymentMethod(String newPaymentMethodId, YearMonth expiry) {
    if (gatewayCustomerId == null) {
      throw new IllegalStateException("A payment method needs a gateway customer first");
    }
    return new Customer(
        id,
        idpSubject,
        gatewayCustomerId,
        Objects.requireNonNull(newPaymentMethodId),
        Objects.requireNonNull(expiry),
        debtCents);
  }

  /** US-16: removes the saved payment method. */
  public Customer removePaymentMethod() {
    return new Customer(id, idpSubject, gatewayCustomerId, null, null, debtCents);
  }

  /**
   * BR2: an account can reserve or unlock a boat only with a valid payment method and no pending
   * debt. A card is valid until the end of its expiry month.
   *
   * @param currentMonth the month it is now, in Ria Nova
   * @throws ReserveOrUnlockRefusedException when there is no card, it has expired, or there is debt
   */
  public void requireCanReserveOrUnlock(YearMonth currentMonth) {
    if (paymentMethodId == null) {
      throw new ReserveOrUnlockRefusedException(
          "Add a payment method before you reserve or unlock a boat.");
    }
    if (paymentMethodExpiry.isBefore(currentMonth)) {
      throw new ReserveOrUnlockRefusedException(
          "Your card has expired. Add a new card before you reserve or unlock a boat.");
    }
    if (debtCents > MAX_DEBT_CENTS) {
      throw new ReserveOrUnlockRefusedException(
          "Settle your pending debt before you reserve or unlock a boat.");
    }
  }

  public UUID id() {
    return id;
  }

  public String idpSubject() {
    return idpSubject;
  }

  public String gatewayCustomerId() {
    return gatewayCustomerId;
  }

  public String paymentMethodId() {
    return paymentMethodId;
  }

  public YearMonth paymentMethodExpiry() {
    return paymentMethodExpiry;
  }

  public int debtCents() {
    return debtCents;
  }
}
