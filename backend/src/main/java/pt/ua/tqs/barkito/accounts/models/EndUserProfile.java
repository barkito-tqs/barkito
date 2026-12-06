package pt.ua.tqs.barkito.accounts.models;

import java.time.LocalDate;

/**
 * Who an end user is, as their identity provider says: the token subject and the profile the
 * account is registered with the first time the end user makes a request (D4, D8).
 */
public record EndUserProfile(String idpSubject, String name, String email, LocalDate birthDate) {}
