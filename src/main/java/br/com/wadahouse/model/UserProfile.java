package br.com.wadahouse.model;

/** Dados de apresentação: nunca expõe o hash da senha à interface. */
public record UserProfile(long id, String username, String name, String email, String phone,
                          String address, String birthDate, String belt, int degrees,
                          double weightKg, String emergencyContact, boolean passwordChangeRequired) {
}
