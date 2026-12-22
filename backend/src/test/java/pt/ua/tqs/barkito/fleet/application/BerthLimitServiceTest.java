package pt.ua.tqs.barkito.fleet.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.InvalidBerthCountException;
import pt.ua.tqs.barkito.fleet.models.TestDocks;
import pt.ua.tqs.barkito.fleet.repository.BerthRepository;
import pt.ua.tqs.barkito.fleet.repository.BoatRepository;
import pt.ua.tqs.barkito.fleet.repository.DockRepository;

/** US-27: the client manager sets how many boats each dock takes (BR14). */
@ExtendWith(MockitoExtension.class)
@Requirement("BRK-69")
class BerthLimitServiceTest {

  private static final int PHYSICAL_BERTHS = 4;
  private static final long MOORED = 2;

  @Mock private DockRepository docks;

  @Mock private BerthRepository berths;

  @Mock private BoatRepository boats;

  @InjectMocks private BerthLimitService service;

  private final Dock dock = TestDocks.dock("Old Market", PHYSICAL_BERTHS);

  /**
   * Old Market has 4 berths, 2 of them with a boat. The dock is found only through the locking
   * query, so reading it without the lock fails these tests.
   */
  @BeforeEach
  void aDockWithFourBerthsAndTwoBoats() {
    List<Berth> all =
        IntStream.rangeClosed(1, PHYSICAL_BERTHS)
            .mapToObj(number -> Berth.create(dock.id(), number))
            .toList();
    lenient().when(docks.findLockedById(dock.id())).thenReturn(Optional.of(dock));
    lenient().when(berths.findByDockIdOrderByNumberAsc(dock.id())).thenReturn(all);
    lenient().when(berths.findFreeByDockId(dock.id())).thenReturn(all.subList(2, PHYSICAL_BERTHS));
    lenient().when(boats.countMooredAtDock(dock.id())).thenReturn(MOORED);
  }

  /** The free berths never go below 0, even with the limit below the boats already moored. */
  @ParameterizedTest
  @CsvSource({"4, 2", "3, 1", "2, 0", "1, 0", "0, 0"})
  void changesTheBerthLimitAndCountsTheFreeBerthsWithinIt(int limit, long free) {
    DockBerths changed = service.change(dock.id(), limit);

    assertThat(dock.berthLimit()).isEqualTo(limit);
    assertThat(changed.details().dock()).isEqualTo(dock);
    assertThat(changed.details().berths()).hasSize(PHYSICAL_BERTHS);
    assertThat(changed.mooredBoats()).isEqualTo(MOORED);
    assertThat(changed.freeBerths()).isEqualTo(free);
  }

  @Test
  void moreThanThePhysicalBerthsIsRefusedAndChangesNothing() {
    UUID id = dock.id();

    assertThatThrownBy(() -> service.change(id, PHYSICAL_BERTHS + 1))
        .isInstanceOf(InvalidBerthCountException.class);
    assertThat(dock.berthLimit()).isEqualTo(PHYSICAL_BERTHS);
  }

  @Test
  void anUnknownDockIsNotFound() {
    UUID unknown = UUID.randomUUID();

    assertThatThrownBy(() -> service.change(unknown, 1)).isInstanceOf(DockNotFoundException.class);
  }

  @Test
  void listsEveryDockWithItsBoatsAndFreeBerths() {
    when(docks.findAllByOrderByNameAsc()).thenReturn(List.of(dock));

    assertThat(service.findAll())
        .singleElement()
        .satisfies(
            listed -> {
              assertThat(listed.details().dock()).isEqualTo(dock);
              assertThat(listed.mooredBoats()).isEqualTo(MOORED);
              assertThat(listed.freeBerths()).isEqualTo(2);
            });
  }
}
