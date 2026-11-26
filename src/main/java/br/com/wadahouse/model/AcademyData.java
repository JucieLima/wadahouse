package br.com.wadahouse.model;

import java.time.DayOfWeek;
import java.util.Set;

/** Cadastro institucional único. Datas ISO e horários HH:mm; vazio significa não informado. */
public record AcademyData(String name, String tradeName, String legalName, String cnpj,
        String foundedOn, String responsible, String postalCode, String street, String number,
        String complement, String neighborhood, String city, String state, String phone,
        String whatsapp, String email, String website, String instagram, String opensAt,
        String closesAt, String attendanceTarget, Set<DayOfWeek> days) {
    public AcademyData { days=days==null?Set.of():Set.copyOf(days); }
}
