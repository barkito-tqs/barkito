package pt.ua.tqs.barkito.trips.controller;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.barkito.fleet.models.BoatProblemReported;
import pt.ua.tqs.barkito.fleet.models.ProblemCategory;

/** US-38: a problem the end user reports with the boat when ending the trip. */
public record ProblemRequest(
    @NotNull ProblemCategory category,
    @Size(max = BoatProblemReported.MAX_NOTE_LENGTH) String note) {}
