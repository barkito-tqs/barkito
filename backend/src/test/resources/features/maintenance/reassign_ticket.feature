@BRK-60
Feature: Operator reassigns a ticket
  As an operator, I want to reassign a ticket to another technician,
  so that work continues when the assigned technician is unavailable.

  I am the Field Technician of the dev technician token; Rui Matos is the other technician.

  @BR17 @BRK-1309
  Scenario: A reassigned ticket moves to the list of its new technician
    Given the Field Technician "Rui Matos" has a CHARGE ticket for the boat "B-73" due in 2 hours
    When the operator reassigns the ticket of "B-73" to me
    And I open my tickets
    Then I see the ticket of "B-73"
