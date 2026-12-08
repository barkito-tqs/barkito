@BRK-47
Feature: Register and sign in
  As a visitor, I want to sign in with my identity-provider account,
  so that Barkito knows who I am without a second registration.

  @BRK-1694
  Scenario: The first authenticated request creates the end user's profile
    Given a new end user "Ana Silva" with the email "ana.silva@example.com", born on 1990-05-15
    When the end user makes the first authenticated request
    Then the first request is accepted
    And the profile of the end user is stored with the name "Ana Silva", the email "ana.silva@example.com" and the birth date 1990-05-15
    And the account has the role END_USER

  @BRK-1695
  Scenario: A token without a birth date is refused
    Given a new end user whose token has no birth date
    When the end user makes the first authenticated request
    Then the first request is refused with the status 403
    And no profile is stored for the end user

  @BRK-1696
  Scenario: A request without a token is refused
    Given I am not signed in
    When I look for boats at a dock
    Then the request is refused with the status 401

  @BRK-1697
  Scenario: An under-age end user cannot reserve
    Given the dock "Old Market" exists
    And the boat "R-01" of type "STANDARD" is AVAILABLE at the dock "Old Market" with 80 % battery
    And it is 10:00
    And the user has a saved payment method
    And the user is 17 years old
    When the user reserves the boat "R-01"
    Then the reservation is refused with status 422
