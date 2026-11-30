package pt.ua.tqs.barkito.trips.repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.springframework.stereotype.Repository;
import pt.ua.tqs.barkito.trips.models.Reservation;
import pt.ua.tqs.barkito.trips.models.ReservationStatus;

@Repository
public class InMemoryReservationRepository implements ReservationRepository {

  private final Map<UUID, Reservation> reservations = new ConcurrentHashMap<>();

  @Override
  public Reservation save(Reservation reservation) {
    reservations.put(reservation.id(), reservation);
    return reservation;
  }

  @Override
  public Optional<Reservation> findById(UUID id) {
    return Optional.ofNullable(reservations.get(id));
  }

  @Override
  public Optional<Reservation> findActiveByCustomer(String customerId) {
    return ofCustomer(customerId)
        .filter(reservation -> reservation.status() == ReservationStatus.ACTIVE)
        .findFirst();
  }

  @Override
  public List<Reservation> findExpiredByCustomer(String customerId) {
    return ofCustomer(customerId)
        .filter(reservation -> reservation.status() == ReservationStatus.EXPIRED)
        .sorted(Comparator.comparing(Reservation::endedAt).reversed())
        .toList();
  }

  @Override
  public boolean replace(Reservation expected, Reservation updated) {
    return reservations.replace(expected.id(), expected, updated);
  }

  @Override
  public void delete(UUID id) {
    reservations.remove(id);
  }

  @Override
  public List<Reservation> findActive() {
    return reservations.values().stream().filter(InMemoryReservationRepository::isActive).toList();
  }

  @Override
  public List<Reservation> findActiveByBoat(UUID boatId) {
    return reservations.values().stream()
        .filter(InMemoryReservationRepository::isActive)
        .filter(reservation -> reservation.boatId().equals(boatId))
        .toList();
  }

  @Override
  public Optional<Reservation> findLatestByCustomer(String customerId) {
    return ofCustomer(customerId).max(Comparator.comparing(Reservation::startedAt));
  }

  private static boolean isActive(Reservation reservation) {
    return reservation.status() == ReservationStatus.ACTIVE;
  }

  private Stream<Reservation> ofCustomer(String customerId) {
    return reservations.values().stream()
        .filter(reservation -> reservation.customerId().equals(customerId));
  }
}
