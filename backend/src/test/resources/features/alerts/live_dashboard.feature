@BRK-72
Feature: Operator dashboard updates live
  As an operator, I want to see the state of the fleet and the open tickets at a glance,
  so that I can plan the day's work.

  The dashboard is told what changed over WebSocket and reloads it. The docks of these scenarios
  are far from the docks seeded by the dev profile.

  Background:
    Given the dock "Cais Novo" is at 41.4500, -8.7500

  @BRK-1438
  Scenario: A boat that needs a technician updates the fleet and the tickets
    Given the boat "B-80" is AVAILABLE in a berth of the dock "Cais Novo"
    When telemetry reports a fault on the boat "B-80"
    Then the operator dashboard is told that the boat "B-80" changed
    And the operator dashboard is told that the tickets of the boat "B-80" changed

  @BRK-1439
  Scenario: A reading that keeps the state still updates the fleet, for its battery level
    Given the boat "B-81" is AVAILABLE in a berth of the dock "Cais Novo"
    When telemetry reports the boat "B-81" charged to 70 %
    Then the boat "B-81" is now in the state "AVAILABLE"
    And the operator dashboard is told that the boat "B-81" changed
