@BRK-71
Feature: User dashboard
  As an end user, I want to see my active and past trips with their charges, so that I know what I
  paid and why.

  Each past trip shows the dock it went from and to, and its price as it was charged: the unlock
  fee, the minutes up to the maximum, the overtime minutes past it and the hold fee of its
  reservation, apart, then the total (BR8, BR11, BR12).

  Background:
    Given the dock "Old Market" has 1 berth in service and 0 out of service
    And the dock "University" has 1 berth in service and 0 out of service

  @BR11 @BRK-2877
  Scenario: The past trips show their charges apart, the last one first
    Given the user ended a 12-minute trip on the STANDARD boat "D-01" from "Old Market" to "University" at 09:12
    And the user ended a 20-minute trip on the XL boat "D-02" from "University" to "Old Market" at 11:20
    When the user looks at their past trips
    Then the user sees 2 past trips
    And past trip 1 went on the boat "D-02" from "University" to "Old Market"
    And past trip 1 costs 2.00 € to unlock, 20 minutes for 20.00 €, 0 overtime minutes for 0.00 €, a hold fee of 0.00 € and 22.00 € in total
    And past trip 2 went on the boat "D-01" from "Old Market" to "University"
    And past trip 2 costs 1.00 € to unlock, 12 minutes for 6.00 €, 0 overtime minutes for 0.00 €, a hold fee of 0.00 € and 7.00 € in total

  @BR8 @BR12 @BRK-2878
  Scenario: The overtime and the hold fee are shown apart
    Given the user ended a 100-minute trip on the STANDARD boat "D-03" from "Old Market" to "University" at 12:00 with a hold fee of 1.25 €
    When the user looks at their past trips
    Then the user sees 1 past trip
    And past trip 1 costs 1.00 € to unlock, 90 minutes for 45.00 €, 10 overtime minutes for 7.50 €, a hold fee of 1.25 € and 54.75 € in total

  @BRK-2879
  Scenario: The trip in progress is not a past trip
    Given the user is on a trip on the STANDARD boat "D-04" from "Old Market" since 12:00
    When the user looks at their past trips
    Then the user sees 0 past trips
