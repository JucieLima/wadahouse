package br.com.wadahouse;
import br.com.wadahouse.service.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class PasswordPolicyTest {
 private final PasswordService passwords=new PasswordService();
 @Test void unifiedPolicyAllowsPassphrasesAccentsSpacesAndExactUtf8Limit(){
  assertThatCode(()->passwords.validateNew(" Café com chuva 42! ","operador")).doesNotThrowAnyException();
  assertThatCode(()->passwords.validateNew("長い個人的な言葉 Aa12!", "operador")).doesNotThrowAnyException();
  String edge="Áa1!"+"é".repeat(33);assertThatCode(()->passwords.validateNew(edge)).doesNotThrowAnyException();
  assertThatThrownBy(()->passwords.validateNew(edge+"é")).hasMessageContaining("72 bytes");
  String hash=passwords.hash(" Café com chuva 42! ");assertThat(passwords.matches(" Café com chuva 42! ",hash)).isTrue();assertThat(passwords.matches("Café com chuva 42!",hash)).isFalse();
 }
 @Test void rejectsMissingRequirementsAndPredictableVariants(){
  for(String value:new String[]{null,"","Curta12!","apenasminuscula12!","APENASMAIUSCULA12!","Sem algarismo aqui!","SemEspecialAqui42 ","Password123!","WadaHouse2026!","Senha123456!","WadaHouse123!","Abcdef123456!","Aa1234567890!","Aa11111111111!"})assertThatThrownBy(()->passwords.validateNew(value)).isInstanceOf(IllegalArgumentException.class);
  assertThatThrownBy(()->passwords.validateNew("AliceAdmin2026!","alice.admin")).hasMessageContaining("previsível");
  assertThatCode(()->passwords.validateNew("Passeio com Alice 42!","alice")).doesNotThrowAnyException();
 }
 @Test void existingSixCharacterBcryptPasswordsStillAuthenticate(){String hash=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(12).encode("abc123");assertThat(passwords.matches("abc123",hash)).isTrue();assertThatThrownBy(()->passwords.validateNew("abc123")).isInstanceOf(IllegalArgumentException.class);assertThat(passwords.matches("a".repeat(73),hash)).isFalse();}
}
