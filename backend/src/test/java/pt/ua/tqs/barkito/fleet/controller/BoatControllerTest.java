package pt.ua.tqs.barkito.fleet.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pt.ua.tqs.barkito.accounts.adapter.security.TestRoles.as;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.barkito.accounts.adapter.security.SecuredWebMvcTestConfig;
import pt.ua.tqs.barkito.accounts.models.Role;
import pt.ua.tqs.barkito.fleet.application.BoatService;
import pt.ua.tqs.barkito.fleet.models.Boat;
import pt.ua.tqs.barkito.fleet.models.BoatState;
import pt.ua.tqs.barkito.fleet.models.BoatStatus;
import pt.ua.tqs.barkito.fleet.models.BoatType;
import pt.ua.tqs.barkito.fleet.models.Position;

@WebMvcTest(BoatController.class)
@Import(SecuredWebMvcTestConfig.class)
@Requirement("BRK-42")
class BoatControllerTest {

  private static final UUID DOCK = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private BoatService boatService;

  private static String body(String code, String type, Object dock) {
    return """
				{"code": "%s", "type": "%s", "homeDockId": "%s"}
				"""
        .formatted(code, type, dock);
  }

  @Test
  void aBlankCodeIsRefusedWith400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/boats")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(" ", "XL", DOCK))
                .with(as(Role.OPERATOR)))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(boatService);
  }

  /** BR19: the operator chooses the berth the boat is put into service in. */
  @Test
  @Requirement("BRK-44")
  void theBoatIsActivatedInTheBerthTheOperatorChose() throws Exception {
    Boat boat = Boat.register("B-16", BoatType.XL, DOCK);
    UUID berth = UUID.randomUUID();
    when(boatService.activate(boat.id(), berth)).thenReturn(boat);

    mockMvc
        .perform(
            post("/api/v1/boats/" + boat.id() + "/activation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"berthId\":\"%s\"}".formatted(berth))
                .with(as(Role.OPERATOR)))
        .andExpect(status().isOk());

    verify(boatService).activate(boat.id(), berth);
  }

  @Test
  @Requirement("BRK-44")
  void activatingWithoutABerthIsRefusedWith400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/boats/" + UUID.randomUUID() + "/activation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(as(Role.OPERATOR)))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(boatService);
  }

  @Test
  void anUnknownBoatIdReturns404() throws Exception {
    UUID id = UUID.randomUUID();
    when(boatService.findById(id)).thenReturn(Optional.empty());

    mockMvc
        .perform(get("/api/v1/boats/" + id).with(as(Role.OPERATOR)))
        .andExpect(status().isNotFound());
  }

  @Test
  void aKnownBoatIdReturnsTheBoat() throws Exception {
    Boat boat = Boat.register("B-16", BoatType.XL, DOCK);
    when(boatService.findById(any(UUID.class))).thenReturn(Optional.of(boat));

    mockMvc
        .perform(get("/api/v1/boats/" + boat.id()).with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("B-16"));
  }

  @Test
  @Requirement("BRK-52")
  void theOperatorSeesTheUnlockCodeToPrintBelowTheQrCode() throws Exception {
    Boat boat = Boat.register("B-16", BoatType.XL, DOCK);
    when(boatService.findById(any(UUID.class))).thenReturn(Optional.of(boat));

    mockMvc
        .perform(get("/api/v1/boats/" + boat.id()).with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.unlockCode").value(boat.unlockCode()));
  }

  @Test
  @Requirement("BRK-45")
  void aBoatWithAStatusShowsIt() throws Exception {
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            DOCK,
            BoatState.CHARGING,
            new BoatStatus(
                64, DOCK, new Position(40.64, -8.65), true, true, List.of("MOTOR_OVERHEAT")));
    when(boatService.findById(any(UUID.class))).thenReturn(Optional.of(boat));

    mockMvc
        .perform(get("/api/v1/boats/" + boat.id()).with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status.batteryPercent").value(64))
        .andExpect(jsonPath("$.status.dockId").value(DOCK.toString()))
        .andExpect(jsonPath("$.status.latitude").value(40.64))
        .andExpect(jsonPath("$.status.longitude").value(-8.65))
        .andExpect(jsonPath("$.status.locked").value(true))
        .andExpect(jsonPath("$.status.pluggedIn").value(true))
        .andExpect(jsonPath("$.status.faults[0]").value("MOTOR_OVERHEAT"));
  }

  @Test
  @Requirement("BRK-44")
  void aMooredBoatShowsItsBerth() throws Exception {
    UUID berth = UUID.randomUUID();
    Boat boat =
        Boat.restore(
            UUID.randomUUID(),
            "B-16",
            BoatType.XL,
            DOCK,
            BoatState.IN_USE,
            new BoatStatus(64, DOCK, null, true, true, List.of()));
    boat.endTrip(berth, false);
    when(boatService.findById(any(UUID.class))).thenReturn(Optional.of(boat));

    mockMvc
        .perform(get("/api/v1/boats/" + boat.id()).with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.berthId").value(berth.toString()));
  }

  @Test
  @Requirement("BRK-45")
  void aBoatWithoutAStatusHasNoStatus() throws Exception {
    Boat boat = Boat.register("B-16", BoatType.XL, DOCK);
    when(boatService.findById(any(UUID.class))).thenReturn(Optional.of(boat));

    mockMvc
        .perform(get("/api/v1/boats/" + boat.id()).with(as(Role.OPERATOR)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").doesNotExist());
  }
}
