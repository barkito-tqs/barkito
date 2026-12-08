@BRK-70
Feature: Set SLA deadlines
  As a client manager, I want to set the SLA deadline for each ticket type,
  so that the operator works to the service levels agreed in the contract.

  The clock of a REPAIR ticket runs only within the operating hours (08:00–22:00).

  Background:
    Given the dock "Alfama" is at 41.1700, -8.6200
    And the Field Technician "Marta Costa" is in charge of the dock "Alfama"
    And it is 10:00:00
    And the boat "SLA-1" is AVAILABLE in a berth of the dock "Alfama"
    And the boat "SLA-2" is AVAILABLE in a berth of the dock "Alfama"

  @BR18 @BRK-1689
  Scenario: A new SLA deadline applies to the tickets opened afterwards
    Given telemetry reports a fault on the boat "SLA-1"
    When the client manager sets the REPAIR SLA deadline to 3 hours
    And telemetry reports a fault on the boat "SLA-2"
    Then the ticket of the boat "SLA-2" is due today at "13:00"
    And the ticket of the boat "SLA-1" is due tomorrow at "20:00"
