package pt.ua.tqs.barkito.accounts.models;

/** The token of an end user lacks a claim the account needs, so no account can be registered. */
public class IncompleteProfileException extends RuntimeException {

  public IncompleteProfileException(String message) {
    super(message);
  }
}
