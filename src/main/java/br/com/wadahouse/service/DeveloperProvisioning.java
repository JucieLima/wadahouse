package br.com.wadahouse.service;

import br.com.wadahouse.model.Role;
import br.com.wadahouse.repository.UserRepository;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@org.springframework.context.annotation.Profile("!production")
public class DeveloperProvisioning implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(DeveloperProvisioning.class);
    private final UserRepository users;
    private final PasswordService passwords;
    private final Environment environment;

    public DeveloperProvisioning(UserRepository users, PasswordService passwords, Environment environment) {
        this.users = users; this.passwords = passwords; this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.isDeveloperProvisioned()) return;
        String username = environment.getProperty("wadahouse.bootstrap.username", "").strip().toLowerCase(Locale.ROOT);
        String name = environment.getProperty("wadahouse.bootstrap.name", "Desenvolvedor").strip();
        String hash = environment.getProperty("wadahouse.bootstrap.password-hash", "");
        // Uma atualização não deve impedir o acesso a contas já cadastradas.
        // Não marca o provisionamento como concluído nem concede novos privilégios.
        if (username.isBlank() && hash.isBlank() && users.hasUsers()) {
            LOG.warn("Provisionamento de DEVELOPER pendente. Login disponível para as contas existentes, mantendo seus papéis.");
            return;
        }
        // Marcador e conta são gravados na mesma transação. Falhas não consomem a primeira execução.
        if (!users.claimDeveloperProvisioning()) return;
        if (!username.matches("[a-z0-9][a-z0-9._-]{2,63}") || name.isBlank() || name.length() > 150) {
            throw new IllegalStateException("Primeira inicialização: configure WADAHOUSE_BOOTSTRAP_USERNAME (3 a 64 caracteres) e, opcionalmente, WADAHOUSE_BOOTSTRAP_NAME.");
        }
        passwords.validateBootstrapHash(hash);
        if (users.find(username).isPresent()) {
            throw new IllegalStateException("O nome de usuário de provisionamento já existe. Escolha outro; contas existentes não são promovidas automaticamente.");
        }
        users.insert(username, name, hash, Role.DEVELOPER, true, null);
    }
}
