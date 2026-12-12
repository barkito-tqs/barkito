@BRK-64
Feature: Empty battery or fault ends the trip
  As an end user, I want my trip to end when the boat runs out of battery or breaks down on the
  canal, so that I am not charged for time I cannot use the boat.

  The trip ends at the reading, charged until then (BR11) with no towing fee, and the boat waits
  for a tow (TOW_REQUIRED, BR16). At a dock nothing ends by itself: the end user ends the trip.

  @BR16 @BR11
  Scenario: The battery runs out on the canal
    Given the end user is on a trip on the STANDARD boat "IB-01" since 10:00
    When telemetry reports the boat "IB-01" on the canal with 0 % battery at 10:12:20
    Then the trip on the boat "IB-01" has ended at 10:12:20 with no berth and a price of 7.50 €
    And the deposit pays 7.50 € and 22.50 € of it is released
    And the boat "IB-01" is TOW_REQUIRED with an open TOW ticket
    And the end user is told the trip on the boat "IB-01" ended because the battery is empty, for 7.50 €

  @BR16
  Scenario: A fault on the canal ends the trip of an XL boat
    Given the end user is on a trip on the XL boat "IB-02" since 10:00
    When telemetry reports the boat "IB-02" on the canal with 60 % battery and the fault "MOTOR_OVERHEAT" at 10:05:00
    Then the trip on the boat "IB-02" has ended at 10:05:00 with no berth and a price of 7.00 €
    And the deposit pays 7.00 € and 53.00 € of it is released
    And the boat "IB-02" is TOW_REQUIRED with an open TOW ticket
    And the end user is told the trip on the boat "IB-02" ended because the boat broke down, for 7.00 €

  @BR16
  Scenario: At 1 % on the canal the trip goes on
    Given the end user is on a trip on the STANDARD boat "IB-03" since 10:00
    When telemetry reports the boat "IB-03" on the canal with 1 % battery at 10:10:00
    Then the trip on the boat "IB-03" is still in progress and the boat IN_USE

  @BR16 @BR20
  Scenario: At a dock an empty battery does not end the trip
    Given the end user is on a trip on the STANDARD boat "IB-04" since 10:00
    When telemetry reports the boat "IB-04" at its home dock with 0 % battery at 10:10:00
    Then the trip on the boat "IB-04" is still in progress and the boat IN_USE

  @BR16
  Scenario: Readings after the end change nothing
    Given the end user is on a trip on the STANDARD boat "IB-05" since 10:00
    When telemetry reports the boat "IB-05" on the canal with 0 % battery at 10:12:20
    And telemetry reports the boat "IB-05" on the canal with 0 % battery at 10:13:00
    Then the deposit pays 7.50 € and 22.50 € of it is released
    And the boat "IB-05" has 1 ticket
    And the end user is told once that the trip on the boat "IB-05" ended

  @BR16
  Scenario: A boat waiting to be brought back runs out of battery
    Given the boat "IB-06" is RETURN_REQUIRED on the canal
    When telemetry reports the boat "IB-06" on the canal with 0 % battery at 11:00:00
    Then the boat "IB-06" is TOW_REQUIRED with an open TOW ticket
