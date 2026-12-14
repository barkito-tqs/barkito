@BRK-67
Feature: Towing and recovery
  As a Field Technician, I want to record that I towed or brought back a boat left on the canal,
  so that it returns to service or goes to repair.

  A TOW ticket gives me 30 minutes to be on site, whatever the time of day. "I" am the Field
  Technician of the ticket. The time is set first, so the check that runs every few seconds sees
  the ticket at that time.

  @BR18 @BRK-3005
  Scenario: Arriving on site 30 minutes after the ticket opened meets the target
    Given it is 21:30:00
    And I have a TOW ticket for the boat "B-80" opened at "21:00"
    When I record my arrival on site for the ticket of "B-80"
    And the SLA deadlines are checked
    Then the operator is not alerted about the ticket of "B-80"

  @BR18 @BRK-3006
  Scenario: Nobody on site one second after the target alerts the operator
    Given it is 21:30:01
    And I have a TOW ticket for the boat "B-81" opened at "21:00"
    When the SLA deadlines are checked
    Then the operator is alerted that the ticket of "B-81" missed its on-site target
