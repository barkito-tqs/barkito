@BRK-2874
Feature: Free the berth when a boat is unlocked
  As an end user, I want the berth a boat leaves to be free while the boat is on a trip, so that
  another boat can end its trip there.

  A boat is moored in the berth chosen when it was put into service or when its last trip ended
  (BR14, BR19). Unlocking it means it leaves the dock, so its berth is free again.

  Background:
    Given the dock "Quay" has 2 berths in service and 0 out of service
    And the AVAILABLE boat "Q-01" is moored in berth 1 of the dock "Quay" with 80 % battery
    And it is 10:00
    And the user has a saved payment method

  @BR14 @BRK-2875
  Scenario: The berth a boat leaves is free once it is unlocked
    When the user unlocks the boat "Q-01" with 1 passenger
    And the user looks at the free berths of each dock
    Then the dock "Quay" shows 2 free berths

  @BR14 @BRK-2876
  Scenario: A boat that does not open keeps its berth
    Given the boat "Q-01" does not answer the unlock command
    When the user unlocks the boat "Q-01" with 1 passenger
    Then the unlock is refused with status 504
    When the user looks at the free berths of each dock
    Then the dock "Quay" shows 1 free berth
