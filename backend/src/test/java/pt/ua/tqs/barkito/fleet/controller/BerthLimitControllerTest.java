package pt.ua.tqs.barkito.fleet.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BerthLimitService;
import pt.ua.tqs.barkito.fleet.application.DockBerths;
import pt.ua.tqs.barkito.fleet.application.DockDetails;
import pt.ua.tqs.barkito.fleet.application.DockNotFoundException;
import pt.ua.tqs.barkito.fleet.models.Berth;
import pt.ua.tqs.barkito.fleet.models.Dock;
import pt.ua.tqs.barkito.fleet.models.InvalidBerthCountException;
import pt.ua.tqs.barkito.fleet.models.TestDocks;

/** US-27: the client manager reads and changes the berth limit of each dock. */
@WebMvcTest(BerthLimitController.class)
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-69")
class BerthLimitControllerTest {

  private static final int LIMIT = 2;

  @Autowired private MockMvc mockMvc;

  @MockitoBean private BerthLimitService berthLimits;

  private final Dock dock = TestDocks.dock("Old Market", LIMIT);

  /** Three berths, a limit of 2 and one boat. */
  private DockBerths oldMarket() {
    List<Berth> berths =
        List.of(Berth.create(dock.id(), 1), Berth.create(dock.id(), 2), Berth.create(dock.id(), 3));
    return new DockBerths(new DockDetails(dock, berths), 1, 1);
  }

  private ResultActions change(UUID id, String body) throws Exception {
    return mockMvc.perform(
        put("/api/v1/docks/{id}/berth-limit", id)
            .with(as(Role.CLIENT_MANAGER))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  @Test
  void listsTheDocksWithTheirBerthLimits() throws Exception {
    when(berthLimits.findAll()).thenReturn(List.of(oldMarket()));

    mockMvc
        .perform(get("/api/v1/docks/berth-limits").with(as(Role.CLIENT_MANAGER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(dock.id().toString()))
        .andExpect(jsonPath("$[0].name").value("Old Market"))
        .andExpect(jsonPath("$[0].berthCount").value(3))
        .andExpect(jsonPath("$[0].berthLimit").value(LIMIT))
        .andExpect(jsonPath("$[0].mooredBoats").value(1))
        .andExpect(jsonPath("$[0].freeBerths").value(1));
  }

  @Test
  void changingTheBerthLimitReturnsTheDock() throws Exception {
    when(berthLimits.change(dock.id(), LIMIT)).thenReturn(oldMarket());

    change(dock.id(), "{\"limit\": 2}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.berthLimit").value(LIMIT));
  }

  @Test
  void aRequestWithoutALimitIs400() throws Exception {
    change(dock.id(), "{}").andExpect(status().isBadRequest());

    verifyNoInteractions(berthLimits);
  }

  @Test
  void anUnknownDockIs404() throws Exception {
    UUID unknown = UUID.randomUUID();
    when(berthLimits.change(unknown, 1)).thenThrow(new DockNotFoundException(unknown));

    change(unknown, "{\"limit\": 1}").andExpect(status().isNotFound());
  }

  @Test
  void aLimitAboveThePhysicalBerthsIs422() throws Exception {
    when(berthLimits.change(dock.id(), 4))
        .thenThrow(InvalidBerthCountException.limitOutOfRange(dock, 4, 3));

    change(dock.id(), "{\"limit\": 4}")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.detail").value("Old Market takes from 0 to 3 boats; got 4."));
  }
}
