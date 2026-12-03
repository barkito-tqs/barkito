@BRK-66
Feature: Overdue tickets alert the operator
  As an operator, I want to be alerted when a ticket misses its SLA deadline,
  so that I can act before the SLA with the municipality is broken.

  A CHARGE ticket must be closed within 2 hours of operating time, so one opened at 10:00 is due
  at 12:00. A TOW ticket must be closed within 2 hours whatever the time of day. "I" am the Field
  Technician of the ticket. The time is set first, so the overdue check that runs every few seconds
  sees the ticket at that time.

  @BR18 @BRK-1294
  Scenario: A ticket closed at its SLA deadline meets the SLA
    Given it is 12:00:00
    And I have a CHARGE ticket for the boat "B-70" opened at "10:00"
    And telemetry shows the boat "B-70" at 12 % battery, plugged in: yes
    When I close the ticket of "B-70"
    Then the ticket of "B-70" is closed with its closing time
    And the operator sees the ticket of "B-70" as overdue: no
    And the operator is not alerted about the ticket of "B-70"

  @BR18 @BRK-1295
  Scenario: A ticket closed one second after its SLA deadline is overdue and alerts the operator
    Given it is 12:00:01
    And I have a CHARGE ticket for the boat "B-71" opened at "10:00"
    And telemetry shows the boat "B-71" at 12 % battery, plugged in: yes
    When I close the ticket of "B-71"
    Then the ticket of "B-71" is closed with its closing time
    And the operator sees the ticket of "B-71" as overdue: yes
    And the operator is alerted that the ticket of "B-71" missed its SLA deadline

  @BR18 @BRK-1296
  Scenario: A towing ticket still open after closing time is overdue and alerts the operator
    Given it is 23:00:01
    And I have a TOW ticket for the boat "B-72" opened at "21:00"
    When the SLA deadlines are checked
    Then the operator sees the ticket of "B-72" as overdue: yes
    And the operator is alerted that the ticket of "B-72" missed its SLA deadline
