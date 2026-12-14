@BRK-73
Feature: Client business KPIs
  As a client manager, I want to see the business KPIs of the service,
  so that I can report to the city council with evidence.

  Trips and repairs are measured within the operating hours (08:00–22:00).

  @BR18 @BRK-3111
  Scenario: The client manager reads the KPIs of a period
    Given the boat "KPI-1" made these trips:
      | from             | to               |
      | 2025-04-06 10:00 | 2025-04-06 11:00 |
      | 2025-04-07 10:00 | 2025-04-07 11:30 |
      | 2025-04-08 21:30 | 2025-04-08 22:15 |
    And the boat "KPI-1" had these REPAIR tickets:
      | opened           | due              | closed           |
      | 2025-04-07 10:00 | 2025-04-08 20:00 | 2025-04-07 12:00 |
      | 2025-04-06 20:00 | 2025-04-08 16:00 | 2025-04-08 18:00 |
      | 2025-04-06 12:00 | 2025-04-07 22:00 |                  |
    When the client manager asks for the KPIs from 2025-04-07 to 2025-04-08
    Then the KPIs show 2 trips, 1 on 2025-04-07 and 1 on 2025-04-08
    And 2.0 hours of the operating time of the boats in service were spent on trips
    And 1 of the 3 tickets due was closed by its SLA deadline
    And the average time to repair is 14 hours beside an SLA deadline of 24 hours
