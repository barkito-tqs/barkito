@BRK-58
Feature: Tickets opened and assigned automatically
  As an operator, I want a ticket to be opened and assigned automatically whenever a boat needs a technician,
  so that every problem has an owner and a deadline.

  Each technician is in charge of one dock; a dock without one gets help from the technician of
  the nearest dock that has one. The docks of these scenarios are far from the docks seeded by
  the dev profile, so the nearest one is always one of them.

  Background:
    Given the dock "Rossio" is at 41.1500, -8.6100
    And the dock "Ponte" is at 41.1480, -8.6000
    And the dock "Barra" is at 41.1600, -8.6800
    And the Field Technician "Inês Rocha" is in charge of the dock "Rossio"
    And the Field Technician "Duarte Lopes" is in charge of the dock "Barra"

  @BR17 @BR18 @BRK-418
  Scenario: A boat with a fault gets a repair ticket from the technician of its dock
    Given the boat "B-50" is AVAILABLE in a berth of the dock "Rossio"
    When telemetry reports a fault on the boat "B-50"
    Then the boat "B-50" is now in the state "REPAIR_REQUIRED"
    And the operator sees an open REPAIR ticket for the boat "B-50" assigned to "Inês Rocha"
    And the ticket of the boat "B-50" has an SLA deadline after it was opened

  @BR17 @BRK-419
  Scenario: A dock without a technician gets the technician of the nearest dock that has one
    Given the boat "B-51" is CHARGING in a berth of the dock "Ponte"
    When telemetry reports a fault on the boat "B-51"
    Then the operator sees an open REPAIR ticket for the boat "B-51" assigned to "Inês Rocha"

  @BRK-420
  Scenario: A boat that does not need a technician gets no ticket
    Given the boat "B-52" is CHARGING in a berth of the dock "Rossio"
    When telemetry reports the boat "B-52" charged to 80 %
    Then the boat "B-52" is now in the state "AVAILABLE"
    And the boat "B-52" has no ticket

  @BRK-421
  Scenario: A boat already waiting for a repair gets no second ticket
    Given the boat "B-53" is AVAILABLE in a berth of the dock "Rossio"
    And telemetry reports a fault on the boat "B-53"
    When telemetry reports a fault on the boat "B-53"
    Then the boat "B-53" has 1 ticket

  @BR17 @BRK-914
  Scenario: A technician at the maximum of open tickets is skipped
    Given the dock "Foz" is at 41.3500, -8.7000
    And the dock "Leça" is at 41.3600, -8.7100
    And the Field Technician "Sara Lima" is in charge of the dock "Foz"
    And the Field Technician "Pedro Alves" is in charge of the dock "Leça"
    And "Sara Lima" has the maximum of open tickets
    And the boat "B-90" is AVAILABLE in a berth of the dock "Foz"
    When telemetry reports a fault on the boat "B-90"
    Then the operator sees an open REPAIR ticket for the boat "B-90" assigned to "Pedro Alves"
