@BRK-69
Feature: Set the berth limit of a dock
  As a client manager, I want to set how many boats each dock takes,
  so that crowded docks do not fill up.

  The limit closes no berth in particular: below it, a boat may take any berth in service.

  @BR14 @BRK-3002
  Scenario: Once a dock reaches its berth limit, no trip can end there
    Given the dock "Old Market" has 3 berths in service and 0 out of service
    And a boat is moored in berth 1 of the dock "Old Market"
    And the end user is on a trip on the STANDARD boat "T-01" since 10:00
    And the boat "T-01" reports being at the dock "Old Market" with 80 % battery, plugged in
    When the client manager sets the berth limit of the dock "Old Market" to 1
    And the user looks at the free berths of each dock
    Then the dock "Old Market" shows 0 free berths
    When the end user ends the trip in berth 2 of the dock "Old Market" at 10:12:20
    Then the end is refused because the boat is DOCK_FULL
    And the trip is still in progress, with the boat in use and nothing charged
