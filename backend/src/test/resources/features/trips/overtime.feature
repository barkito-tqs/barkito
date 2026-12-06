@BRK-65
Feature: Overtime
  As an end user, I want to be warned before my trip reaches the maximum duration,
  so that I can avoid paying overtime.

  @BR12
  Scenario Outline: Minutes past the maximum are charged as overtime, shown apart
    When a trip on a <type> boat with a maximum of 90 minutes lasts <lasted>
    Then the trip charges <unlock> € to unlock, <normal> minutes for <normalCost> € and <overtime> minutes of overtime for <overtimeCost> €

    Examples:
      | type     | lasted | unlock | normal | normalCost | overtime | overtimeCost |
      | STANDARD | 90:00  | 1.00   | 90     | 45.00      | 0        | 0.00         |
      | STANDARD | 95:00  | 1.00   | 90     | 45.00      | 5        | 3.75         |
      | XL       | 95:00  | 2.00   | 90     | 90.00      | 5        | 7.50         |
