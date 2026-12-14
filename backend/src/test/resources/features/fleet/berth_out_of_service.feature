@BRK-3003
Feature: Put a berth out of service
  As an operator, I want to put a berth out of service when it fails, for example a broken charger,
  and back in service once it is fixed, so that no boat is left in a berth that cannot take it.

  @BRK-3004
  Scenario: A failed berth is out of service until it is fixed
    Given the dock "Old Market" is registered with 3 berths
    When the operator puts berth 2 of the dock "Old Market" out of service
    Then berth 2 of the dock "Old Market" is out of service
    And the berths 1 and 3 are in service
    When the operator puts berth 2 of the dock "Old Market" back in service
    Then the berths 1, 2 and 3 are in service
