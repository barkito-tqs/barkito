package pt.ua.tqs.barkito.rules.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import pt.ua.tqs.barkito.fleet.models.BoatType;

/** The rules of use of one boat type (US-26): the minimum age of its driver (BR1). */
@Entity
@Table(name = "boat_type_rules")
public class BoatTypeRules {

  @Id
  @Enumerated(EnumType.STRING)
  @Column(name = "type_code")
  private BoatType type;

  @Column(name = "min_driver_age")
  private int minDriverAge;

  protected BoatTypeRules() {}

  public void changeMinDriverAge(int age) {
    this.minDriverAge = age;
  }

  public BoatType type() {
    return type;
  }

  public int minDriverAge() {
    return minDriverAge;
  }
}
