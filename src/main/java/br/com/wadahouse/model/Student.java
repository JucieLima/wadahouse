package br.com.wadahouse.model;

import java.time.LocalDate;

public record Student(Long id, String fullName, String phone, String email, LocalDate birthDate,
                      Belt belt, LocalDate enrollmentDate, boolean active) {
}
