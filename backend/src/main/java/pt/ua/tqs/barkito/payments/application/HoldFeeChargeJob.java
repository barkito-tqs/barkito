package pt.ua.tqs.barkito.payments.application;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * US-19: charges the hold fees of ended reservations that are still PENDING (BR8). Each one is
 * charged in a transaction of its own, so one failure does not stop the others; a hold fee the
 * gateway failed to charge stays PENDING and is tried again on the next run.
 */
@Component
@ConditionalOnProperty(name = HoldFeeChargeJob.ENABLED, matchIfMissing = true)
public class HoldFeeChargeJob {

  /** Set to false to turn the job off, for example in tests that charge the fees themselves. */
  public static final String ENABLED = "barkito.payments.hold-fee-job.enabled";

  /** How often the pending hold fees are charged, in seconds. */
  static final long CHARGE_EVERY_SECONDS = 10;

  private static final Logger LOG = LoggerFactory.getLogger(HoldFeeChargeJob.class);

  private final HoldFeeService holdFees;

  public HoldFeeChargeJob(HoldFeeService holdFees) {
    this.holdFees = holdFees;
  }

  @Scheduled(fixedDelay = CHARGE_EVERY_SECONDS, timeUnit = TimeUnit.SECONDS)
  public void chargePendingHoldFees() {
    List<UUID> pending;
    try {
      pending = holdFees.pendingHoldFees();
    } catch (RuntimeException e) {
      LOG.error(
          "Could not find the pending hold fees; trying again in {} s", CHARGE_EVERY_SECONDS, e);
      return;
    }
    for (UUID id : pending) {
      try {
        holdFees.charge(id);
      } catch (RuntimeException e) {
        LOG.error(
            "Could not charge hold fee {}; trying again in {} s", id, CHARGE_EVERY_SECONDS, e);
      }
    }
  }
}
