package pt.ua.tqs.barkito.fleet.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.AvailableBoatService;
import pt.ua.tqs.barkito.fleet.application.DockNotFoundException;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;

@WebMvcTest(AvailableBoatController.class)
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-46")
class AvailableBoatControllerTest {

  private static final UUID DOCK = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
  private static final String URL = "/api/v1/docks/{dockId}/boats";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private AvailableBoatService availableBoats;

  private static Boat available(String code, BoatType type, int battery) {
    BoatStatus reading = new BoatStatus(battery, UUID.randomUUID(), null, true, false, List.of());
    return Boat.restore(UUID.randomUUID(), code, type, DOCK, BoatState.AVAILABLE, reading);
  }

  @Test
  void listsTheAvailableBoatsWithTheirTypeAndBattery() throws Exception {
    when(availableBoats.findAvailableAt(DOCK))
        .thenReturn(List.of(available("B-01", BoatType.XL, 64)));

    mockMvc
        .perform(get(URL, DOCK).with(as(Role.END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].code").value("B-01"))
        .andExpect(jsonPath("$[0].type").value("XL"))
        .andExpect(jsonPath("$[0].batteryPercent").value(64));
  }

  @Test
  void filtersByTypeWhenGiven() throws Exception {
    when(availableBoats.findAvailableAt(DOCK, BoatType.STANDARD))
        .thenReturn(List.of(available("B-02", BoatType.STANDARD, 80)));

    mockMvc
        .perform(get(URL, DOCK).param("type", "STANDARD").with(as(Role.END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].code").value("B-02"));
  }

  @Test
  void anUnknownDockReturns404() throws Exception {
    when(availableBoats.findAvailableAt(DOCK)).thenThrow(new DockNotFoundException(DOCK));

    mockMvc.perform(get(URL, DOCK).with(as(Role.END_USER))).andExpect(status().isNotFound());
  }

  @Test
  void aTypeOtherThanStandardOrXlReturns400() throws Exception {
    mockMvc
        .perform(get(URL, DOCK).param("type", "KAYAK").with(as(Role.END_USER)))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(availableBoats);
  }
}
