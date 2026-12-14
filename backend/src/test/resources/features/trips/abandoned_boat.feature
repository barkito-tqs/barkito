@BRK-63
Feature: A boat left still during a trip is abandoned
  As an end user, I want my trip to end when I leave the boat still for too long, so that the boat
  is not stuck on the canal and I am charged only until it stopped.

  A boat is stationary when its readings stay within 10 m of where it stopped: the end user is
  warned at 5 minutes, and the trip ends at 10 minutes, charged until the boat stopped (BR15) per started minute (BR11).
  Outside a dock the boat goes RETURN_REQUIRED and pays the recovery fee of its boat type (BR15),
  taken from the deposit (BR13). At a dock it is moored in the lowest free berth and follows BR20.

  @BR15 @BR13 @BRK-3048
  Scenario: A Standard boat left on the canal is warned, then ended and recovered
    Given the end user is on a trip on the STANDARD boat "AB-01" since 10:00
    And telemetry reports the boat "AB-01" on the canal with 80 % battery at 10:20:00
    And telemetry reports the boat "AB-01" on the canal with 80 % battery at 10:21:00
    When the abandoned-boat check runs at 10:25:00
    Then the end user is told 1 time that the boat "AB-01" is stationary
    When the abandoned-boat check runs at 10:30:00
    Then the trip on the boat "AB-01" has ended at 10:20:00 with no berth and a price of 31.00 €
    And the deposit pays 30.00 € and 1.00 € is charged to the card
    And the boat "AB-01" is RETURN_REQUIRED with an open RETURN ticket
    And the end user is told the trip on the boat "AB-01" ended as abandoned

  @BR15 @BRK-3049
  Scenario: An XL boat left on the canal ends with the XL recovery fee
    Given the end user is on a trip on the XL boat "AB-02" since 10:00
    And telemetry reports the boat "AB-02" on the canal with 80 % battery at 10:05:00
    When the abandoned-boat check runs at 10:15:00
    Then the trip on the boat "AB-02" has ended at 10:05:00 with no berth and a price of 47.00 €
    And the deposit pays 47.00 € and 13.00 € of it is released

  @BR15 @BR20 @BRK-3050
  Scenario: A boat left at its dock is moored in the lowest free berth without a recovery fee
    Given the boat's home dock has 2 berths in service
    And the end user is on a trip on the STANDARD boat "AB-03" since 10:00
    And telemetry reports the boat "AB-03" at its home dock at 10:12:20
    When the abandoned-boat check runs at 10:22:20
    Then the trip on the boat "AB-03" has ended in the lowest berth at 10:12:20 with a price of 7.50 €
    And the boat "AB-03" is AVAILABLE and the lock command was sent

  @BR15 @BRK-3051
  Scenario: A boat that moves more than 10 m is warned again, not ended
    Given the end user is on a trip on the STANDARD boat "AB-04" since 10:00
    And telemetry reports the boat "AB-04" on the canal with 80 % battery at 10:20:00
    When the abandoned-boat check runs at 10:25:00
    Then the end user is told 1 time that the boat "AB-04" is stationary
    When telemetry reports the boat "AB-04" on the canal 50 m away at 10:27:00
    When the abandoned-boat check runs at 10:30:00
    Then the trip on the boat "AB-04" is still in progress and the boat IN_USE
    When the abandoned-boat check runs at 10:32:00
    Then the end user is told 2 times that the boat "AB-04" is stationary

  @BR15 @BRK-3052
  Scenario: The boundaries of the warning and the end
    Given the end user is on a trip on the STANDARD boat "AB-05" since 10:00
    And telemetry reports the boat "AB-05" on the canal with 80 % battery at 10:00:00
    When the abandoned-boat check runs at 10:04:59
    Then the end user is told 0 times that the boat "AB-05" is stationary
    When the abandoned-boat check runs at 10:09:59
    Then the trip on the boat "AB-05" is still in progress and the boat IN_USE
