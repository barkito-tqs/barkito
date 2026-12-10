@BRK-49
Feature: Low-battery alerts during a trip
  As an end user and as an operator, I want to be warned when a boat's battery runs low during a
  trip, so that the user can return to the nearest dock in time and the operator can act.

  The end user is warned at 20 % or less and sent to the nearest dock with a free berth (BR14);
  the operators are alerted at 10 % or less. Each goes once per trip, over WebSocket.

  The dev profile seeds docks near Aveiro that always have free berths, so "no dock with a free
  berth" is covered by the unit tests of LowBatteryService instead. Each scenario's dock stands
  where the boat reports being, so it is always the nearest one.

  Background:
    Given the dock "Quay" at 40.64, -8.65 has 2 berths in service and 0 out of service
    And an end user is on a trip on the boat "LB-01"

  @BR7 @BRK-2882
  Scenario: At 21 % the end user is not warned
    When telemetry reports the boat "LB-01" on the canal with 21 % battery
    Then the end user is not warned of a low battery

  @BR7 @BR14 @BRK-2883
  Scenario: At 20 % the end user is warned and sent to the nearest dock with a free berth
    When telemetry reports the boat "LB-01" on the canal with 20 % battery
    Then the end user is warned of 20 % battery and sent to the dock "Quay" with 2 free berths
    And the operators are not alerted about the boat "LB-01"

  @BR7 @BRK-2884
  Scenario: At 11 % the operators are not alerted
    When telemetry reports the boat "LB-01" on the canal with 11 % battery
    Then the operators are not alerted about the boat "LB-01"

  @BR7 @BRK-2885
  Scenario: At 10 % the operators are alerted
    When telemetry reports the boat "LB-01" on the canal with 10 % battery
    Then the operators are alerted "LB-01 at 10 % battery on a trip"

  @BR7 @BRK-2886
  Scenario: Each alert is sent once per trip
    When telemetry reports the boat "LB-01" on the canal with 20 % battery
    And telemetry reports the boat "LB-01" on the canal with 19 % battery
    And telemetry reports the boat "LB-01" on the canal with 10 % battery
    And telemetry reports the boat "LB-01" on the canal with 9 % battery
    Then the end user has received 1 low-battery warning
    And the operators have received 1 alert about the boat "LB-01"

  @BR7 @BRK-2887
  Scenario: A drop past both limits sends both at once
    When telemetry reports the boat "LB-01" on the canal with 25 % battery
    And telemetry reports the boat "LB-01" on the canal with 9 % battery
    Then the end user is warned of 9 % battery and sent to the dock "Quay" with 2 free berths
    And the operators are alerted "LB-01 at 9 % battery on a trip"
