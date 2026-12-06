package br.com.wadahouse;
import br.com.wadahouse.view.BrazilianDates;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class BrazilianDatesTest {
 @Test void strictCivilDatesAndChronologicalOrderAreIndependentOfDisplayText(){
  assertThat(BrazilianDates.date(LocalDate.of(2024,2,9))).isEqualTo("09/02/2024");
  assertThat(BrazilianDates.parse("29/02/2024")).isEqualTo(LocalDate.of(2024,2,29));
  for(String invalid:List.of("29/02/2025","31/02/2026","31/04/2026","2026-12-06"))assertThatThrownBy(()->BrazilianDates.parse(invalid)).hasMessageContaining("data válida");
  assertThat(BrazilianDates.parse("")).isNull();
  assertThat(List.of("01/01/2026","31/12/2025","09/02/2024").stream().sorted(BrazilianDates.chronologicalOrder()).toList()).containsExactly("09/02/2024","31/12/2025","01/01/2026");
 }
 @Test void instantUsesOperationalZoneWhileCivilDateStaysUnchanged(){
  assertThat(BrazilianDates.instant(Instant.parse("2026-01-01T01:30:00Z"),ZoneId.of("America/Fortaleza"))).isEqualTo("31/12/2025 22:30:00");
  assertThat(BrazilianDates.date(LocalDate.of(2026,1,1))).isEqualTo("01/01/2026");
  assertThat(BrazilianDates.time(LocalTime.of(9,5))).isEqualTo("09:05");
 }
}
