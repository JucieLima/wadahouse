package br.com.wadahouse;
import br.com.wadahouse.view.BrazilianDates;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class BrazilianDatesTest {
 @Test void crossYearPeriodPreservesInclusiveLimit(){
  var from=BrazilianDates.parse("06/12/2026");var to=BrazilianDates.parse("05/01/2027");
  assertThat(java.time.temporal.ChronoUnit.DAYS.between(from,to)).isEqualTo(30);
  assertThatCode(()->br.com.wadahouse.service.TrainingSessionService.validatePeriod(from,to)).doesNotThrowAnyException();
  assertThatCode(()->br.com.wadahouse.service.TrainingSessionService.validatePeriod(from,from.plusDays(366))).doesNotThrowAnyException();
  assertThatThrownBy(()->br.com.wadahouse.service.TrainingSessionService.validatePeriod(from,from.plusDays(367))).hasMessageContaining("até 367 dias");
  assertThatThrownBy(()->br.com.wadahouse.service.TrainingSessionService.validatePeriod(to,from)).hasMessageContaining("anterior ou igual");
  assertThatThrownBy(()->br.com.wadahouse.service.TrainingSessionService.validatePeriod(null,to)).hasMessageContaining("data inicial e a data final");
 }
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
