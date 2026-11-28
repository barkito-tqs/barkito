package pt.ua.tqs.barkito.maintenance.adapter.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** US-22: what the Field Technician did or found. */
public record AddNoteRequest(@NotBlank @Size(max = AddNoteRequest.MAX_TEXT_LENGTH) String text) {

  /** A few sentences; longer reports belong outside the ticket. */
  static final int MAX_TEXT_LENGTH = 1000;
}
