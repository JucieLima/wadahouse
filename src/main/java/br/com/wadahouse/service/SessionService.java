package br.com.wadahouse.service;

import br.com.wadahouse.model.User;
import br.com.wadahouse.repository.UserRepository;
import org.springframework.stereotype.Service;

@Service
public class SessionService {
    private final UserRepository users;
    private Long userId;
    private long generation;

    public SessionService(UserRepository users) { this.users = users; }

    // Apenas a autenticação, no mesmo pacote, pode estabelecer uma sessão.
    synchronized long beginAuthentication() {
        userId = null;
        return ++generation;
    }

    synchronized void start(User user, long attempt) {
        if (attempt != generation) throw new IllegalStateException("A tentativa de login foi cancelada.");
        userId = user.id();
    }

    public synchronized User requireUser() {
        if (userId == null) throw new IllegalStateException("Entre na sua conta para continuar.");
        User user = users.findById(userId).orElse(null);
        if (user == null || !user.active()) {
            userId = null;
            throw new IllegalStateException("Sua sessão foi encerrada. Entre novamente.");
        }
        // Reconsulta papel e situação: revogações não ficam presas a um snapshot antigo.
        return user;
    }

    public synchronized void logout() { userId = null; generation++; }

    /** Identifies the authenticated session across asynchronous hardware operations. */
    public synchronized long generation() { requireUser(); return generation; }

    /** Marcador sem I/O para descartar callbacks de telas antigas na thread gráfica. */
    public synchronized long currentGeneration() { return generation; }
    public synchronized boolean isCurrent(long expected) { return userId != null && generation == expected; }
}
