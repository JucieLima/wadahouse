package br.com.wadahouse;

import br.com.wadahouse.service.PasswordService;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PasswordPolicyTest {
    private final PasswordService passwords=new PasswordService();
    @Test void administrativePolicyAcceptsPassphrasesAndCountsUnicodeWithoutTruncation(){
        assertThatCode(()->passwords.validateAdministrative("uma frase longa e pessoal! ")).doesNotThrowAnyException();
        assertThatCode(()->passwords.validateAdministrative("á".repeat(36))).doesNotThrowAnyException();
        assertThatCode(()->passwords.validateAdministrative("😀".repeat(15))).doesNotThrowAnyException();
        assertThatThrownBy(()->passwords.validateAdministrative("á".repeat(37))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("72 bytes");
    }
    @Test void shortAdministrativePasswordsHaveContextualFifteenCharacterGuidance(){
        for(String value:new String[]{null,"","curta","12345678901234"})
            assertThatThrownBy(()->passwords.validateAdministrative(value)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("15 caracteres");
    }
    @Test void existingSixCharacterBcryptPasswordsStillAuthenticate(){
        String hash=passwords.hash("abc123");assertThat(passwords.matches("abc123",hash)).isTrue();
        assertThatThrownBy(()->passwords.validateAdministrative("abc123")).isInstanceOf(IllegalArgumentException.class);
        assertThat(passwords.matches("a".repeat(73),hash)).isFalse();
    }
}
