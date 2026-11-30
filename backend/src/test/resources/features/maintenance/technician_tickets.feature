@BRK-59
Feature: Technician works on own tickets
  As a Field Technician, I want to see my tickets ordered by SLA deadline and record what I did,
  so that I handle the most urgent problems first without going back to an office.

  I am the Field Technician of the dev technician token; Rui Matos is the other technician.

  @BRK-680
  Scenario: A technician sees only their own tickets, the most urgent first
    Given I have a REPAIR ticket for the boat "B-60" due in 20 hours
    And I have a CHARGE ticket for the boat "B-61" due in 2 hours
    And the Field Technician "Rui Matos" has a CHARGE ticket for the boat "B-62" due in 1 hour
    When I open my tickets
    Then I see the ticket of "B-61" before the ticket of "B-60"
    And I do not see the ticket of "B-62"

  @BRK-681
  Scenario: A technician records a note and leaves the ticket open
    Given I have a REPAIR ticket for the boat "B-63" due in 20 hours
    When I add the note "Cracked seal, needs the workshop" to the ticket of "B-63"
    Then the ticket of "B-63" is open with the note "Cracked seal, needs the workshop"
    And the boat "B-63" is now in the state "REPAIR_REQUIRED"

  @BRK-682
  Scenario: Closing a CHARGE ticket starts charging the boat
    Given I have a CHARGE ticket for the boat "B-64" due in 2 hours
    And telemetry shows the boat "B-64" at 12 % battery, plugged in: yes
    When I close the ticket of "B-64"
    Then the ticket of "B-64" is closed with its closing time
    And the boat "B-64" is now in the state "CHARGING"

  @BR20 @BRK-683
  Scenario Outline: After a repair the boat follows the charger and the battery
    Given I have a REPAIR ticket for the boat "<code>" due in 20 hours
    And telemetry shows the boat "<code>" at <battery> % battery, plugged in: <plugged>
    When I close the ticket of "<code>"
    Then the ticket of "<code>" is closed with its closing time
    And the boat "<code>" is now in the state "<state>"

    Examples:
      | code | plugged | battery | state           |
      | B-65 | yes     | 29      | CHARGING        |
      | B-66 | no      | 29      | CHARGE_REQUIRED |
      | B-67 | no      | 30      | AVAILABLE       |

  @BR20 @BRK-684
  Scenario: A repaired boat that needs charging gets a CHARGE ticket
    Given I have a REPAIR ticket for the boat "B-54" due in 20 hours
    And telemetry shows the boat "B-54" at 29 % battery, plugged in: no
    When I close the ticket of "B-54"
    Then the boat "B-54" is now in the state "CHARGE_REQUIRED"
    And an open CHARGE ticket is opened for the boat "B-54"

  @BR20 @BRK-685
  Scenario: A repair is not closed while the boat still reports a fault
    Given I have a REPAIR ticket for the boat "B-68" due in 20 hours
    And the boat "B-68" still reports the fault "MOTOR_OVERHEAT"
    When I close the ticket of "B-68"
    Then my request is refused with the status 409
    And the ticket of "B-68" is still open

  @BRK-686
  Scenario: A technician cannot close another technician's ticket
    Given the Field Technician "Rui Matos" has a CHARGE ticket for the boat "B-69" due in 1 hour
    When I close the ticket of "B-69"
    Then my request is refused with the status 404
