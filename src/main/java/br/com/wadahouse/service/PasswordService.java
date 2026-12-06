package br.com.wadahouse.service;

import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class PasswordService {
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);

    public String hash(String password) {
        validateNew(password);
        return encoder.encode(password);
    }

    public boolean matches(String password, String hash) {
        return password != null && password.getBytes(StandardCharsets.UTF_8).length <= 72
                && encoder.matches(password, hash);
    }

    public void validateNew(String password) {
        if (password == null || password.isBlank() || password.codePointCount(0, password.length()) < 6
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Use uma senha com pelo menos 6 caracteres e no máximo 72 bytes UTF-8.");
        }
    }

    /** New administrative/recovery credentials; old BCrypt hashes and login policy stay compatible. */
    public void validateAdministrative(String password) {
        if(password==null||password.isBlank()||password.codePointCount(0,password.length())<15
                ||password.getBytes(StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException("Use uma frase-senha com pelo menos 15 caracteres e no máximo 72 bytes UTF-8.");
    }

    public void validateBootstrapHash(String hash) {
        if (hash == null || !hash.matches("\\$2[aby]\\$(12|13|14|15|16)\\$[./A-Za-z0-9]{53}")) {
            throw new IllegalArgumentException("Configure WADAHOUSE_BOOTSTRAP_PASSWORD_HASH com um hash BCrypt de custo 12 a 16.");
        }
    }
}
