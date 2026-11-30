@BRK-62
Feature: Assign Field Technicians to docks
  As an operator, I want to put each Field Technician in charge of one dock,
  so that tickets can be assigned automatically (US-21).

  A dock has at most one technician. A dock without one gets help from the technician of the
  nearest dock that has one. The docks of these scenarios are far from the others.

  Background:
    Given the dock "Sé" is at 41.2500, -8.6100
    And the dock "Cais" is at 41.2550, -8.6200
    And the dock "Ribeira" is at 41.2600, -8.6300
    And the Field Technician "Marta Sousa" is in charge of the dock "Sé"
    And the Field Technician "Nuno Reis" is in charge of the dock "Cais"

  @BR17 @BRK-915
  Scenario: The operator moves a technician to a dock without one
    When the operator puts "Marta Sousa" in charge of the dock "Ribeira"
    Then the operator sees "Marta Sousa" in charge of the dock "Ribeira"

  @BR17 @BRK-916
  Scenario: New tickets follow the move and open tickets keep their technician
    Given the boat "B-88" is AVAILABLE in a berth of the dock "Ribeira"
    And telemetry reports a fault on the boat "B-88"
    When the operator puts "Marta Sousa" in charge of the dock "Ribeira"
    And the boat "B-89" is AVAILABLE in a berth of the dock "Ribeira"
    And telemetry reports a fault on the boat "B-89"
    Then the operator sees an open REPAIR ticket for the boat "B-89" assigned to "Marta Sousa"
    And the operator sees an open REPAIR ticket for the boat "B-88" assigned to "Nuno Reis"

  @BR17 @BRK-917
  Scenario: A dock that already has a technician is refused
    When the operator puts "Nuno Reis" in charge of the dock "Sé"
    Then the assignment is refused with the status 409
    And the operator sees "Nuno Reis" in charge of the dock "Cais"
