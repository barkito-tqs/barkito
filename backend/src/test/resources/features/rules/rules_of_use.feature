@BRK-68
Feature: Set the rules of use
  As a client manager, I want to set the maximum trip duration, the operating hours and the
  minimum age per boat type, so that the service follows the city's rules.

  Background:
    Given the dock "Old Market" exists
    And the boat "R-01" of type "STANDARD" is AVAILABLE at the dock "Old Market" with 80 % battery
    And the user has a saved payment method

  @BR6 @BRK-1478
  Scenario Outline: Reservations close one hold before the closing time the client set
    Given the client manager sets the operating hours to 08:00–20:00
    And it is <time>
    When the user reserves the boat "R-01"
    Then the reservation is <outcome>

    Examples:
      | time  | outcome                 |
      | 19:45 | accepted                |
      | 19:46 | refused with status 422 |
