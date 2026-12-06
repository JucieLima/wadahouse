package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.model.User;
import br.com.wadahouse.repository.UserRepository;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuthenticationService {
    private final UserRepository users;
    private final PasswordService passwords;
    private final SessionService session;
    private final AuthorizationService authorization;
    private final String dummyHash;
    private final org.springframework.beans.factory.ObjectProvider<AccessRecoveryService> recovery;

    public AuthenticationService(UserRepository users, PasswordService passwords,
                                 SessionService session, AuthorizationService authorization, org.springframework.beans.factory.ObjectProvider<AccessRecoveryService> recovery) {
        this.users = users; this.passwords = passwords; this.session = session; this.authorization = authorization;
        dummyHash = passwords.hash(UUID.randomUUID().toString());
        this.recovery=recovery;
    }

    public synchronized User login(String username, String password) {
        long attempt = session.beginAuthentication();
        var candidate = users.find(username == null ? "" : username.strip().toLowerCase(Locale.ROOT));
        String hash = candidate.map(user -> users.passwordHash(user.id())).orElse(dummyHash);
        boolean matches = passwords.matches(password, hash);
        long now = System.currentTimeMillis();
        if (candidate.isEmpty() || !candidate.get().active() || users.isLocked(candidate.get().id(), now) || !matches) {
            candidate.ifPresent(user -> users.recordFailure(user.id(), now));
            throw new IllegalArgumentException("Usuário ou senha inválidos. Após várias tentativas, aguarde um minuto.");
        }
        users.clearFailures(candidate.get().id());
        session.start(candidate.get(), attempt);
        return session.requireUser();
    }

    // Fachadas preservam as chamadas da interface existente.
    public User requireUser() { return session.requireUser(); }
    public void requireDashboardAccess() { authorization.require(Permission.VIEW_DASHBOARD); }
    public void logout() { session.logout(); }
    public AccessRecoveryService recovery(){return recovery.getObject();}

    public synchronized void changePassword(String existing, String replacement, String confirmation) {
        changePassword(session.currentGeneration(),existing,replacement,confirmation);
    }

    public synchronized void changePassword(long generation,String existing,String replacement,String confirmation) {
      synchronized(session) {
        if(!session.isCurrent(generation)) throw new SecurityException("A sessão mudou. Entre novamente antes de alterar a senha.");
        User user = session.requireUser();
        long now = System.currentTimeMillis();
        if (users.isLocked(user.id(), now)) throw new IllegalArgumentException("Muitas tentativas. Aguarde um minuto.");
        if (!passwords.matches(existing, users.passwordHash(user.id()))) {
            users.recordFailure(user.id(), now);
            throw new IllegalArgumentException("A senha atual não confere.");
        }
        if(user.role()==br.com.wadahouse.model.Role.ADMIN)passwords.validateAdministrative(replacement);else passwords.validateNew(replacement);
        if (!replacement.equals(confirmation)) throw new IllegalArgumentException("A confirmação da nova senha não confere.");
        if (passwords.matches(replacement, users.passwordHash(user.id()))) {
            throw new IllegalArgumentException("A nova senha deve ser diferente da atual.");
        }
        users.changePassword(user.id(), passwords.hash(replacement));
        session.refreshCredential(user.id());
        users.clearFailures(user.id());
      }
    }
}
