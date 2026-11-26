package br.com.wadahouse.model;

/** Somente campos editáveis pelo próprio titular; nunca inclui papel ou identidade. */
public record AccountData(String name, String email, String phone, String birthDate,
        String postalCode, String street, String number, String complement, String neighborhood,
        String city, String state, String weight, String emergencyName, String emergencyPhone) { }
