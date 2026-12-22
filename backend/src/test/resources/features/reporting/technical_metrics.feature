@BRK-74
Feature: Client technical metrics
  As a client manager, I want to see the platform's technical metrics,
  so that I can check that the service is reliable.

  SLO1: finding boats under 300 ms (p95). SLO2: each trip loop step under 500 ms (p95)
  and under 1 % server errors. SLO3: telemetry lag under 2 s (p95).

  @BRK-3307
  Scenario: The client manager checks the SLOs of the last 24 hours
    Given the metrics store measured over the last 24 hours:
      | metric                | value  |
      | API latency p95       | 150 ms |
      | API error rate        | 0.2 %  |
      | finding boats p95     | 180 ms |
      | trip loop latency p95 | 620 ms |
      | trip loop error rate  | 0.4 %  |
      | telemetry lag p95     | 1.2 s  |
    When the client manager asks for the technical metrics of the last 24 hours
    Then finding boats meets its SLO with 180 ms
    And the trip loop latency breaks its SLO with 620 ms
    And the trip loop error rate meets its SLO with 0.4 %
    And the telemetry lag meets its SLO with 1200 ms

  @BRK-3308
  Scenario: The metrics store cannot be reached
    Given the metrics store cannot be reached
    When the client manager asks for the technical metrics of the last 24 hours
    Then the client manager is told that the metrics store cannot be reached
