package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserManagementService {
    private final UserRepository users;
    private final StudentRepository students;
    private final AuthorizationService authorization;
    private final PasswordService passwords;

    public UserManagementService(UserRepository users, StudentRepository students,
            AuthorizationService authorization, PasswordService passwords) {
        this.users = users; this.students = students; this.authorization = authorization; this.passwords = passwords;
    }

    public List<User> list() {
        authorization.require(Permission.MANAGE_USERS);
        return users.list().stream().filter(user -> user.role() != Role.DEVELOPER).toList();
    }

    @Transactional
    public User save(Long id, String username, String name, Role role, boolean active, Long studentId, String initialPassword) {
        authorization.requireManageRole(role);
        if (id != null) {
            var existing = users.findById(id).orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));
            authorization.requireManageRole(existing.role());

            if(existing.active() && existing.role()==Role.ADMIN && (!active||role!=Role.ADMIN)
                    && users.list().stream().filter(u->u.active()&&u.role()==Role.ADMIN).count()<=1)
                throw new IllegalArgumentException("Não é permitido desativar ou rebaixar o último administrador ativo. Cadastre outro administrador primeiro.");
            if (id == authorization.currentUser().id() && (!active || role != existing.role()))
                throw new IllegalArgumentException("Não é permitido desativar ou alterar o próprio papel.");
        }
        username = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
        name = name == null ? "" : name.strip();
        if (!username.matches("[a-z0-9][a-z0-9._-]{2,63}"))
            throw new IllegalArgumentException("Usuário deve ter de 3 a 64 caracteres: letras, números, ponto, hífen ou sublinhado.");
        if (name.isBlank() || name.length() > 150) throw new IllegalArgumentException("Informe um nome com até 150 caracteres.");
        var duplicate = users.find(username);
        if (duplicate.isPresent() && (id == null || duplicate.get().id() != id))
            throw new IllegalArgumentException("Nome de usuário já utilizado.");
        if (studentId != null && (role != Role.STUDENT || students.find(studentId).isEmpty()))
            throw new IllegalArgumentException("Vínculo deve apontar para um aluno existente e perfil STUDENT.");
        if(id==null&&role==Role.ADMIN)passwords.validateAdministrative(initialPassword);
        if (id == null) id = users.insert(username, name, passwords.hash(initialPassword), role, active, studentId);
        else users.update(id, username, name, role, active, studentId);
        return users.findById(id).orElseThrow();
    }
}
