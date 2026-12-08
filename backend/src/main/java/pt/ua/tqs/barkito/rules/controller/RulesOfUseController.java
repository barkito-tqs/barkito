package pt.ua.tqs.barkito.rules.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.barkito.rules.application.RulesService;

/** Client manager endpoints to read and change the rules of use (US-26). */
@RestController
@RequestMapping("/api/v1/rules-of-use")
@Tag(name = "Rules of use", description = "The client manager sets the city's rules of use")
public class RulesOfUseController {

  private final RulesService rules;

  public RulesOfUseController(RulesService rules) {
    this.rules = rules;
  }

  @Operation(
      summary = "The rules of use in force",
      description =
          "US-26: the maximum trip duration (BR12), the operating hours (BR6) and the minimum"
              + " driver age per boat type (BR1).")
  @ApiResponse(responseCode = "200", description = "The rules of use")
  @GetMapping
  public RulesOfUseResponse current() {
    return RulesOfUseResponse.from(rules.current());
  }

  @Operation(
      summary = "Change the rules of use",
      description =
          "US-26: replaces the rules (last write wins). They apply to the next reservations, trips"
              + " and tickets; trips in progress keep their maximum.")
  @ApiResponse(responseCode = "200", description = "The rules of use now in force")
  @ApiResponse(responseCode = "400", description = "A field is missing or malformed")
  @ApiResponse(
      responseCode = "422",
      description =
          "Maximum of 10 min or less, hours that do not open before they close with more than 15"
              + " min between, or a minimum age under 16 or missing for a boat type")
  @PutMapping
  public RulesOfUseResponse change(@Valid @RequestBody RulesOfUseRequest request) {
    return RulesOfUseResponse.from(rules.change(request.toRules()));
  }
}
