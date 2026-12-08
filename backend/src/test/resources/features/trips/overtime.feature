@BRK-65
Feature: Overtime
  As an end user, I want to be warned before my trip reaches the maximum duration,
  so that I can avoid paying overtime.

  @BR12 @BRK-1476
  Scenario Outline: Minutes past the maximum are charged as overtime, shown apart
    When a trip on a <type> boat with a maximum of 90 minutes lasts <lasted>
    Then the trip charges <unlock> € to unlock, <normal> minutes for <normalCost> € and <overtime> minutes of overtime for <overtimeCost> €

    Examples:
      | type     | lasted | unlock | normal | normalCost | overtime | overtimeCost |
      | STANDARD | 90:00  | 1.00   | 90     | 45.00      | 0        | 0.00         |
      | STANDARD | 95:00  | 1.00   | 90     | 45.00      | 5        | 3.75         |
      | XL       | 95:00  | 2.00   | 90     | 90.00      | 5        | 7.50         |

  @BR12 @BRK-1477
  Scenario: The end user is warned 10 minutes before the maximum and at the maximum
    Given an end user started a trip on a STANDARD boat with a maximum of 90 minutes at 10:00
    When the trips are checked for overtime warnings at 11:19:59
    Then the end user has received no overtime warning
    When the trips are checked for overtime warnings at 11:20:00
    Then the end user has received the APPROACHING warning, with overtime at 0.75 € per minute
    When the trips are checked for overtime warnings at 11:25:00
    Then the end user has received 1 overtime warning
    When the trips are checked for overtime warnings at 11:30:00
    Then the end user has received the LIMIT_REACHED warning, with overtime at 0.75 € per minute
    And the end user has received 2 overtime warnings
