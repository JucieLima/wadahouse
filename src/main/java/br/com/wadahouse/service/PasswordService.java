package br.com.wadahouse.service;

import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class PasswordService {
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
    public PasswordService(){PasswordPolicy.prepare();}

    public String hash(String password) {
        validateNew(password);
        return hashRecoverySecret(password);
    }

    /** Internal random tokens/dummy comparisons have their own entropy, never the password policy. */
    String hashRecoverySecret(String password) {
        if(password==null||password.isEmpty()||password.getBytes(StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException("A credencial deve ter de 1 a 72 bytes UTF-8.");
        return encoder.encode(password);
    }

    public boolean matches(String password, String hash) {
        return password != null && password.getBytes(StandardCharsets.UTF_8).length <= 72
                && encoder.matches(password, hash);
    }

    public void validateNew(String password) {
        PasswordPolicy.validate(password,null);
    }

    /** New administrative/recovery credentials; old BCrypt hashes and login policy stay compatible. */
    public void validateAdministrative(String password) {
        validateNew(password);
    }

    public void validateNew(String password,String username){PasswordPolicy.validate(password,username);}

    public void validateBootstrapHash(String hash) {
        if (hash == null || !hash.matches("\\$2[aby]\\$(12|13|14|15|16)\\$[./A-Za-z0-9]{53}")) {
            throw new IllegalArgumentException("Configure WADAHOUSE_BOOTSTRAP_PASSWORD_HASH com um hash BCrypt de custo 12 a 16.");
        }
    }
}
