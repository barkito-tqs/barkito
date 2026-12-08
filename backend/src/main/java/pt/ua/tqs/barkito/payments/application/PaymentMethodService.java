package pt.ua.tqs.barkito.payments.application;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.Customer;
import pt.ua.tqs.barkito.payments.models.CardSetup;
import pt.ua.tqs.barkito.payments.models.CardSetupRefusedException;
import pt.ua.tqs.barkito.payments.models.CardSummary;
import pt.ua.tqs.barkito.payments.models.PaymentGatewayException;
import pt.ua.tqs.barkito.payments.port.PaymentGateway;

/**
 * US-16: an end user saves, replaces and removes the card they pay with. The card details go from
 * the web UI straight to the payment gateway; Barkito keeps only the gateway's customer id and the
 * payment method id.
 */
@Service
public class PaymentMethodService {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentMethodService.class);

  private final CustomerService customers;
  private final PaymentGateway gateway;

  public PaymentMethodService(CustomerService customers, PaymentGateway gateway) {
    this.customers = customers;
    this.gateway = gateway;
  }

  /** Starts a card setup, creating the account's customer at the gateway the first time. */
  public CardSetup startCardSetup(String idpSubject) {
    Customer customer = customers.find(idpSubject);
    if (customer.gatewayCustomerId() == null) {
      customer = customers.linkGatewayCustomer(idpSubject, gateway.createCustomer(customer.id()));
    }
    return gateway.startCardSetup(customer.gatewayCustomerId());
  }

  /**
   * Saves the payment method of a confirmed card setup with its expiry (BR2), and detaches the card
   * it replaces. The detach is best effort: the account is already updated, so a gateway failure
   * there is logged and not reported to the user.
   *
   * @throws CardSetupRefusedException when the setup did not succeed or is not this user's
   */
  public CardSummary save(String idpSubject, String setupId) {
    Customer customer = customers.find(idpSubject);
    if (customer.gatewayCustomerId() == null) {
      throw new CardSetupRefusedException("Start a card setup before you save a card.");
    }
    String paymentMethodId = gateway.confirmedPaymentMethod(setupId, customer.gatewayCustomerId());
    CardSummary card = gateway.describe(paymentMethodId);
    String replaced = customer.paymentMethodId();
    customers.savePaymentMethod(idpSubject, paymentMethodId, card.expiry());
    if (replaced != null && !replaced.equals(paymentMethodId)) {
      detachQuietly(replaced);
    }
    return card;
  }

  /** The saved card, if there is one. */
  public Optional<CardSummary> current(String idpSubject) {
    return Optional.ofNullable(customers.find(idpSubject).paymentMethodId()).map(gateway::describe);
  }

  /**
   * Removes the saved card, if there is one, and detaches it at the gateway. As in {@link #save},
   * the detach is best effort.
   */
  public void remove(String idpSubject) {
    String paymentMethodId = customers.find(idpSubject).paymentMethodId();
    if (paymentMethodId != null) {
      customers.removePaymentMethod(idpSubject);
      detachQuietly(paymentMethodId);
    }
  }

  private void detachQuietly(String paymentMethodId) {
    try {
      gateway.detach(paymentMethodId);
    } catch (PaymentGatewayException e) {
      // The id refers to an end user's card, so it is not logged (Quality Manual 3.1); the request
      // id of the log line finds the request.
      LOG.warn("Could not detach a payment method at the gateway", e);
    }
  }
}
