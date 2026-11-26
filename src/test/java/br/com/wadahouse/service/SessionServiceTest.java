package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionServiceTest {
    @Test void logoutInvalidatesPendingAuthenticationAndOlderAttemptsCannotReplaceNewerOnes() {
        UserRepository repository = mock(UserRepository.class);
        var profile = new UserProfile(1L, "session-test", "Teste", "", "", "", "", "", 0, 0, "", false);
        User user = new User(1L, profile.username(), Role.ADMIN, true, null, profile);
        when(repository.findById(1L)).thenReturn(Optional.of(user));
        SessionService session = new SessionService(repository);
        long pending = session.beginAuthentication();
        session.logout();
        assertThatThrownBy(() -> session.start(user, pending)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(session::requireUser).isInstanceOf(IllegalStateException.class);
        long older = session.beginAuthentication();
        long latest = session.beginAuthentication();
        assertThatThrownBy(() -> session.start(user, older)).isInstanceOf(IllegalStateException.class);
        session.start(user, latest);
        assertThat(session.requireUser()).isEqualTo(user);
        session.logout();
        assertThatThrownBy(session::requireUser).isInstanceOf(IllegalStateException.class);
    }
}
