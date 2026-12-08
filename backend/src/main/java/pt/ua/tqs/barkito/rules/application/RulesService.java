package pt.ua.tqs.barkito.rules.application;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.rules.models.BoatTypeRules;
import pt.ua.tqs.barkito.rules.models.RulesOfUse;
import pt.ua.tqs.barkito.rules.models.UsageRules;
import pt.ua.tqs.barkito.rules.repository.BoatTypeRulesRepository;
import pt.ua.tqs.barkito.rules.repository.UsageRulesRepository;

/**
 * The rules of use the client manager sets (US-26). Reservations, trips and the SLA clock read them
 * on every use, so a change applies to what starts next.
 */
@Service
public class RulesService {

  private final UsageRulesRepository usageRules;
  private final BoatTypeRulesRepository boatTypeRules;
  private final Clock clock;

  public RulesService(
      UsageRulesRepository usageRules, BoatTypeRulesRepository boatTypeRules, Clock clock) {
    this.usageRules = usageRules;
    this.boatTypeRules = boatTypeRules;
    this.clock = clock;
  }

  /** The rules in force now, read from the database on every call. */
  @Transactional(readOnly = true)
  public RulesOfUse current() {
    UsageRules rules = usageRules();
    Map<BoatType, Integer> ages = new EnumMap<>(BoatType.class);
    for (BoatTypeRules type : boatTypeRules.findAll()) {
      ages.put(type.type(), type.minDriverAge());
    }
    return new RulesOfUse(rules.maxTripMinutes(), rules.operatingHours(), ages);
  }

  /** Replaces the rules (last write wins); returns what is now in force. */
  @Transactional
  public RulesOfUse change(RulesOfUse rules) {
    usageRules().change(rules, clock.instant());
    for (BoatTypeRules type : boatTypeRules.findAll()) {
      type.changeMinDriverAge(rules.minDriverAge(type.type()));
    }
    return current();
  }

  private UsageRules usageRules() {
    return usageRules
        .findById(UsageRules.ID)
        .orElseThrow(() -> new IllegalStateException("The rules of use are not seeded"));
  }
}
