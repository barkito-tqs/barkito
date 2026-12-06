package pt.ua.tqs.barkito.accounts.models;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;
import java.util.UUID;

/**
 * An end user's account, identified by the subject of their identity provider token. US-16 keeps
 * only what payments need: the payment gateway's customer, the saved payment method with its
 * expiry, and the debt. US-01 adds the profile (name, email, birth date) and the registration time,
 * all fixed when the account is registered.
 */
@Entity
@Table(name = "customer")
public class Customer {

  /** BR2: the highest debt, in cents, with which an account may still reserve or unlock. */
  public static final int MAX_DEBT_CENTS = 0;

  @Id private UUID id;

  @Column(name = "idp_subject", nullable = false, unique = true)
  private String idpSubject;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private String email;

  @Column(name = "birth_date", nullable = false)
  private LocalDate birthDate;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "gateway_customer_id")
  private String gatewayCustomerId;

  @Column(name = "payment_method_id")
  private String paymentMethodId;

  /** The last month the card can be charged in, stored as the first day of that month. */
  @Convert(converter = YearMonthAsFirstDay.class)
  @Column(name = "payment_method_expiry")
  private YearMonth paymentMethodExpiry;

  @Column(name = "debt_cents", nullable = false)
  private int debtCents;

  protected Customer() {}

  private Customer(
      UUID id,
      String idpSubject,
      String name,
      String email,
      LocalDate birthDate,
      Instant createdAt,
      String gatewayCustomerId,
      String paymentMethodId,
      YearMonth paymentMethodExpiry,
      int debtCents) {
    if ((paymentMethodId == null) != (paymentMethodExpiry == null)) {
      throw new IllegalArgumentException("A payment method and its expiry go together");
    }
    this.id = Objects.requireNonNull(id);
    this.idpSubject = Objects.requireNonNull(idpSubject);
    this.name = Objects.requireNonNull(name);
    this.email = Objects.requireNonNull(email);
    this.birthDate = Objects.requireNonNull(birthDate);
    this.createdAt = Objects.requireNonNull(createdAt);
    this.gatewayCustomerId = gatewayCustomerId;
    this.paymentMethodId = paymentMethodId;
    this.paymentMethodExpiry = paymentMethodExpiry;
    this.debtCents = debtCents;
  }

  /** A new account with no payment method and no debt. */
  public static Customer register(
      String idpSubject, String name, String email, LocalDate birthDate, Instant createdAt) {
    return new Customer(
        UUID.randomUUID(), idpSubject, name, email, birthDate, createdAt, null, null, null, 0);
  }

  /** Rebuilds an account in a known state, for persistence and tests. */
  public static Customer restore(
      UUID id,
      String idpSubject,
      String name,
      String email,
      LocalDate birthDate,
      Instant createdAt,
      String gatewayCustomerId,
      String paymentMethodId,
      YearMonth paymentMethodExpiry,
      int debtCents) {
    return new Customer(
        id,
        idpSubject,
        name,
        email,
        birthDate,
        createdAt,
        gatewayCustomerId,
        paymentMethodId,
        paymentMethodExpiry,
        debtCents);
  }

  /** Links the account to its customer at the payment gateway, created on the first card setup. */
  public void linkGatewayCustomer(String newGatewayCustomerId) {
    gatewayCustomerId = Objects.requireNonNull(newGatewayCustomerId);
  }

  /**
   * US-16: saves a payment method, replacing the previous one. The expiry is the last month the
   * card can be charged in, as the payment gateway reports it.
   */
  public void savePaymentMethod(String newPaymentMethodId, YearMonth expiry) {
    if (gatewayCustomerId == null) {
      throw new IllegalStateException("A payment method needs a gateway customer first");
    }
    paymentMethodId = Objects.requireNonNull(newPaymentMethodId);
    paymentMethodExpiry = Objects.requireNonNull(expiry);
  }

  /** US-16: removes the saved payment method. */
  public void removePaymentMethod() {
    paymentMethodId = null;
    paymentMethodExpiry = null;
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

  /**
   * BR2: adds an amount that could not be charged to the card to the pending debt.
   *
   * @throws IllegalArgumentException when the amount is negative
   */
  public void addDebt(int cents) {
    if (cents < 0) {
      throw new IllegalArgumentException("Debt cannot be negative");
    }
    debtCents += cents;
  }

  public UUID id() {
    return id;
  }

  public String idpSubject() {
    return idpSubject;
  }

  public String name() {
    return name;
  }

  public String email() {
    return email;
  }

  public LocalDate birthDate() {
    return birthDate;
  }

  public Instant createdAt() {
    return createdAt;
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

  @Override
  public boolean equals(Object other) {
    return other instanceof Customer customer && id.equals(customer.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
