@BRK-53
Feature: End a trip at a dock
  As an end user, I want to end my trip in a free berth I choose at the dock where the boat is,
  so that I stop paying and leave the boat where others can use it.

  Telemetry reports the dock the boat is at, never the berth: the end user chooses the berth.

  The scenarios share the database with the docks the dev profile seeds near Aveiro, so the docks
  of the refusals stand far from them, near Lisbon. Those seeded docks always have free berths, so
  "no dock with a free berth" is covered by the unit tests of DockService and TripService instead.

  @BR14 @BRK-1219
  Scenario: Each dock shows how many of its berths in service are free
    Given the dock "Old Market" has 3 berths in service and 1 out of service
    And a boat is moored in berth 1 of the dock "Old Market"
    And a boat is moored in berth 4 of the dock "Old Market"
    When the user looks at the free berths of each dock
    Then the dock "Old Market" shows 2 free berths

  @BRK-1220
  Scenario: The end user sees the trip in progress
    Given the dock "Old Market" has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with 45 % battery, not plugged in
    When the end user looks at their trip at 10:05
    Then the trip on the boat "T-01" that started at 10:00 is shown with 45 % battery

  @BR11 @BRK-1221
  Scenario: Ending the trip locks the boat and settles the price from the deposit
    Given the dock "Old Market" has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 1 of the dock "Old Market" at 10:12:20
    Then the trip ends with a price of 7.50 €
    And a lock command is sent to the boat "T-01"
    And the deposit pays 7.50 € and 22.50 € of it is released

  @BR20 @BRK-1222
  Scenario Outline: After the trip, the boat state follows faults, the charger and the battery
    Given the dock "Old Market" has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with <battery> % battery, <charger><fault>
    When the end user ends the trip in berth 1 of the dock "Old Market" at 10:12:20
    Then the boat "T-01" is left <state>

    Examples:
      | battery | charger        | fault              | state           |
      | 29      | plugged in     |                    | CHARGING        |
      | 30      | plugged in     |                    | AVAILABLE       |
      | 29      | not plugged in |                    | CHARGE_REQUIRED |
      | 30      | not plugged in |                    | AVAILABLE       |
      | 80      | plugged in     | , with a fault     | REPAIR_REQUIRED |

  @BRK-1223
  Scenario: Without a trip in progress there is nothing to end
    When the end user ends the trip in berth 1 of the dock "Old Market" at 10:12:20
    Then the request is refused because there is no trip in progress

  @BR14 @BRK-1224
  Scenario: A boat that is not moored in a berth cannot end the trip
    Given the dock "Old Market" at 38.7000, -9.1400 has 2 berths in service and 0 out of service
    And the dock "Fish Quay" at 38.7100, -9.1300 has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being on the canal at 38.7090, -9.1310
    When the end user ends the trip in berth 1 of the dock "Fish Quay" at 10:12:20
    Then the end is refused because the boat is NOT_MOORED
    And the nearest dock with a free berth is "Fish Quay"
    And the trip is still in progress, with the boat in use and nothing charged

  @BR14 @BRK-1225
  Scenario: A boat moored in a berth out of service cannot end the trip
    Given the dock "Old Market" at 38.7000, -9.1400 has 1 berths in service and 1 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 2 of the dock "Old Market" at 10:12:20
    Then the end is refused because the boat is BERTH_NOT_IN_SERVICE
    And the nearest dock with a free berth is "Old Market"
    And the trip is still in progress, with the boat in use and nothing charged

  @BR14 @BRK-1226
  Scenario: A boat cannot end the trip in a berth another boat is moored in
    Given the dock "Old Market" at 38.7000, -9.1400 has 2 berths in service and 0 out of service
    And a boat is moored in berth 1 of the dock "Old Market"
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 1 of the dock "Old Market" at 10:12:20
    Then the end is refused because the boat is BERTH_TAKEN
    And the nearest dock with a free berth is "Old Market"
    And the trip is still in progress, with the boat in use and nothing charged

  @BR14 @BRK-1701
  Scenario: A trip cannot end in a berth of another dock than the one the boat is at
    Given the dock "Old Market" at 38.7000, -9.1400 has 2 berths in service and 0 out of service
    And the dock "Fish Quay" at 38.7100, -9.1300 has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 1 of the dock "Fish Quay" at 10:12:20
    Then the end is refused because the boat is WRONG_DOCK
    And the trip is still in progress, with the boat in use and nothing charged

  @BR14 @BRK-1702
  Scenario: The boat is left in the berth the end user chose
    Given the dock "Old Market" has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 2 of the dock "Old Market" at 10:12:20
    Then the boat "T-01" is moored in berth 2 of the dock "Old Market"

  @BR6 @BRK-1227
  Scenario: A trip in progress at closing time continues and ends after it
    Given the dock "Old Market" has 2 berths in service and 0 out of service
    And the end user is on a trip on the STANDARD boat "T-01" since 21:50
    And the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the end user ends the trip in berth 1 of the dock "Old Market" at 22:30:00
    Then the trip ends with a price of 21.00 €
